package com.example.data.restaurants

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.model.DataProvenance
import com.example.data.model.FoodCategory
import com.example.data.model.MenuItem
import com.example.data.model.Restaurant
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

data class DetectedMenuDish(
    val id: String = UUID.randomUUID().toString(),
    val visibleName: String,
    val visiblePriceText: String? = null,
    val visiblePriceEgp: Int? = null,
    val category: FoodCategory = FoodCategory.MAIN_DISHES,
    val selected: Boolean = true
)

data class MenuScanResult(
    val restaurantNameGuess: String?,
    val detectedDishes: List<DetectedMenuDish>
)

data class ReviewedMenuItemMatch(
    val detectedDish: DetectedMenuDish,
    val matchedRestaurant: Restaurant?,
    val menuItem: MenuItem,
    val isMatchedToKnownMenu: Boolean
)

class MenuScannerRepository {

    private val menuScanSchema = Schema.obj(
        properties = mapOf(
            "restaurantNameGuess" to Schema.string(
                description = "Restaurant name if clearly visible on the menu photo, otherwise null",
                nullable = true
            ),
            "dishes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "visibleName" to Schema.string(
                            description = "Exact dish name visible in the menu photo"
                        ),
                        "visiblePriceText" to Schema.string(
                            description = "Visible price string as printed (or null if absent)",
                            nullable = true
                        ),
                        "categoryGuess" to Schema.enumeration(
                            values = listOf(
                                "MAIN_DISHES",
                                "PROTEINS",
                                "BREAKFAST",
                                "SIDES",
                                "DRINKS",
                                "DESSERT"
                            ),
                            description = "Best matching menu category"
                        )
                    ),
                    optionalProperties = listOf("visiblePriceText")
                ),
                description = "Visible dish names read directly from the menu image (max 25 items). Never invent ingredients, portion sizes, calories, or macros."
            )
        ),
        optionalProperties = listOf("restaurantNameGuess")
    )

    private val generativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = menuScanSchema
                temperature = 0.1f
            }
        )
    }

    suspend fun decodeAndResizeMenuBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
            val maxDim = 1280
            var sampleSize = 1
            val longestSide = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
            while (longestSide / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode menu photo", e)
            null
        }
    }

    suspend fun extractVisibleDishesFromPhoto(bitmap: Bitmap): Result<MenuScanResult> {
        return try {
            val response = withTimeout(45_000L) {
                generativeModel.generateContent(
                    content {
                        image(bitmap)
                        text(
                            "Transcribe ONLY dish names and prices clearly visible in this restaurant menu photo. " +
                                "Preserve Arabic or English dish names as written. " +
                                "Do NOT invent or guess hidden ingredients, portion sizes, calories, or macronutrients. " +
                                "Return up to 25 clearly readable menu dishes."
                        )
                    }
                )
            }
            val rawJson = response.text
            if (rawJson.isNullOrBlank()) {
                return Result.failure(IllegalStateException("Menu reader returned an empty response."))
            }
            val parsed = parseScanJson(rawJson)
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Menu scan timed out", e)
            Result.failure(IllegalStateException("Menu photo scan timed out. Try searching manually or retrying.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Menu photo scan failed", e)
            Result.failure(e)
        }
    }

    private fun parseScanJson(rawJson: String): MenuScanResult {
        val obj = JSONObject(rawJson)
        val restaurantGuess = if (obj.isNull("restaurantNameGuess")) {
            null
        } else {
            obj.optString("restaurantNameGuess").trim().takeIf { it.isNotBlank() && it != "null" }
        }
        val dishesArr = obj.optJSONArray("dishes")
        val list = mutableListOf<DetectedMenuDish>()
        if (dishesArr != null) {
            for (i in 0 until dishesArr.length()) {
                val itemObj = dishesArr.optJSONObject(i) ?: continue
                val name = itemObj.optString("visibleName").trim()
                if (name.isBlank()) continue
                val priceText = if (itemObj.isNull("visiblePriceText")) {
                    null
                } else {
                    itemObj.optString("visiblePriceText").trim().takeIf { it.isNotBlank() && it != "null" }
                }
                val parsedEgp = priceText?.let { Regex("(\\d+)").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
                val catRaw = itemObj.optString("categoryGuess", FoodCategory.MAIN_DISHES.name)
                val cat = FoodCategory.fromRaw(catRaw)
                list += DetectedMenuDish(
                    visibleName = name,
                    visiblePriceText = priceText,
                    visiblePriceEgp = parsedEgp,
                    category = cat,
                    selected = true
                )
            }
        }
        return MenuScanResult(
            restaurantNameGuess = restaurantGuess,
            detectedDishes = list
        )
    }

    companion object {
        private const val TAG = "MenuScannerRepo"

        fun matchReviewedDishesToRestaurants(
            reviewedDishes: List<DetectedMenuDish>,
            availableRestaurants: List<Restaurant>,
            preferredRestaurantId: String? = null
        ): List<ReviewedMenuItemMatch> {
            val searchRestaurants = if (preferredRestaurantId != null) {
                val primary = availableRestaurants.filter { it.id == preferredRestaurantId }
                val others = availableRestaurants.filter { it.id != preferredRestaurantId }
                primary + others
            } else {
                availableRestaurants
            }

            return reviewedDishes.filter { it.selected && it.visibleName.isNotBlank() }.map { dish ->
                val cleanDishName = dish.visibleName.trim()
                var matchedRestaurant: Restaurant? = null
                var matchedItem: MenuItem? = null

                for (restaurant in searchRestaurants) {
                    val found = restaurant.menuItems.firstOrNull { item ->
                        item.nameEn.contains(cleanDishName, ignoreCase = true) ||
                            cleanDishName.contains(item.nameEn, ignoreCase = true) ||
                            item.nameAr.contains(cleanDishName) ||
                            cleanDishName.contains(item.nameAr)
                    }
                    if (found != null) {
                        matchedRestaurant = restaurant
                        matchedItem = found
                        break
                    }
                }

                if (matchedItem != null) {
                    ReviewedMenuItemMatch(
                        detectedDish = dish,
                        matchedRestaurant = matchedRestaurant,
                        menuItem = matchedItem,
                        isMatchedToKnownMenu = true
                    )
                } else {
                    val fallbackRestaurant = preferredRestaurantId?.let { id ->
                        availableRestaurants.firstOrNull { it.id == id }
                    }
                    ReviewedMenuItemMatch(
                        detectedDish = dish,
                        matchedRestaurant = fallbackRestaurant,
                        menuItem = MenuItem(
                            id = "scanned_${dish.id}",
                            restaurantId = fallbackRestaurant?.id ?: "scanned_menu",
                            nameEn = cleanDishName,
                            nameAr = cleanDishName,
                            descriptionEn = "Read from your menu photo. Exact ingredients, portion size, and nutrition details are uncertain and unavailable from a photo alone.",
                            descriptionAr = "تم استخراجه من صورة القائمة. المكونات الدقيقة وحجم الحصة والمعلومات الغذائية غير مؤكدة وغير متوفرة من الصورة وحدها.",
                            category = dish.category,
                            portionSizeEn = null,
                            portionSizeAr = null,
                            ingredientsEn = emptyList(),
                            ingredientsAr = emptyList(),
                            priceEgp = dish.visiblePriceEgp,
                            nutrition = null,
                            dietaryTags = emptySet(),
                            allergensPresent = emptySet(),
                            customizations = emptyList(),
                            provenance = DataProvenance.SCANNED_UNVERIFIED
                        ),
                        isMatchedToKnownMenu = false
                    )
                }
            }
        }
    }
}
