package com.example.nutrition

import com.example.data.model.DataProvenance
import com.example.data.model.NutritionFacts
import com.example.data.model.NutritionVerificationStatus
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface MenuNutritionLookupResult {
    data object Loading : MenuNutritionLookupResult
    data class Available(
        val nutrition: NutritionFacts,
        val isStale: Boolean = false,
        val fetchedAtEpochMs: Long = 0L
    ) : MenuNutritionLookupResult

    data class Unavailable(
        val reasonCode: String? = null,
        val fetchedAtEpochMs: Long = 0L
    ) : MenuNutritionLookupResult

    data class Error(val message: String) : MenuNutritionLookupResult
}

data class VerifiedEgyptianNutritionEntry(
    val market: String = "Egypt",
    val restaurantName: String,
    val itemName: String,
    val caloriesKcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int? = null,
    val servingSize: String,
    val sourceName: String,
    val updatedAt: String
)

data class AiIngredientEstimate(
    val nameEn: String,
    val usdaSearchQuery: String,
    val grams: Double
)

data class AiBreakdownPayload(
    val servingSize: String,
    val totalEstimatedGrams: Int,
    val ingredients: List<AiIngredientEstimate>,
    val assumptions: List<String>,
    val uncertainty: String
)

data class UsdaNutrientPer100g(
    val description: String,
    val fdcId: Long?,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val carbsPer100g: Double,
    val fatPer100g: Double
)

data class ScaledIngredientInput(
    val ingredient: AiIngredientEstimate,
    val usdaPer100g: UsdaNutrientPer100g?
)

/**
 * Pure Kotlin nutrition source-matching, Gemini breakdown validation,
 * USDA FoodData Central portion scaling, macro summation, and cache key engine.
 */
object MenuNutritionEngine {

    const val ESTIMATED_TTL_MS: Long = 14L * 24L * 60L * 60L * 1000L
    const val VERIFIED_TTL_MS: Long = 30L * 24L * 60L * 60L * 1000L
    const val UNAVAILABLE_TTL_MS: Long = 6L * 60L * 60L * 1000L
    private const val MIN_USDA_WEIGHT_COVERAGE = 0.60

    fun normalizeText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim()
            .lowercase(Locale.ROOT)
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun buildItemIdentityKey(restaurantKey: String, itemKey: String): String {
        val rNorm = normalizeText(restaurantKey).ifBlank { restaurantKey.trim().lowercase(Locale.ROOT) }
        val iNorm = normalizeText(itemKey).ifBlank { itemKey.trim().lowercase(Locale.ROOT) }
        return "$rNorm::$iNorm"
    }

    fun buildCacheKey(
        restaurantOrBranchKey: String,
        menuItemKey: String,
        servingSize: String?,
        sourceScope: String?
    ): String {
        val restNorm = normalizeText(restaurantOrBranchKey).ifBlank { "unknown_branch" }
        val itemNorm = normalizeText(menuItemKey).ifBlank { "unknown_item" }
        val servNorm = normalizeText(servingSize).ifBlank { "standard_serving" }
        val srcNorm = normalizeText(sourceScope).ifBlank { "auto" }
        return "$restNorm::$itemNorm::$servNorm::$srcNorm"
    }

    fun isCacheEntryStale(
        fetchedAtEpochMs: Long,
        status: NutritionVerificationStatus,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (fetchedAtEpochMs <= 0L) return true
        val ageMs = (nowEpochMs - fetchedAtEpochMs).coerceAtLeast(0L)
        val ttl = when (status) {
            NutritionVerificationStatus.VERIFIED -> VERIFIED_TTL_MS
            NutritionVerificationStatus.ESTIMATED -> ESTIMATED_TTL_MS
            NutritionVerificationStatus.UNAVAILABLE -> UNAVAILABLE_TTL_MS
        }
        return ageMs > ttl
    }

    /**
     * Source Order #1: Match verified restaurant nutrition specifically published for the Egyptian market.
     * Never matches non-Egypt markets or US chain items onto Egyptian branches.
     */
    fun matchVerifiedEgyptianRecord(
        restaurantName: String?,
        itemName: String?,
        catalog: List<VerifiedEgyptianNutritionEntry>
    ): NutritionFacts? {
        val targetItem = normalizeText(itemName)
        if (targetItem.isBlank() || catalog.isEmpty()) return null
        val targetRest = normalizeText(restaurantName)

        val match = catalog.firstOrNull { entry ->
            if (!normalizeText(entry.market).equals("egypt", ignoreCase = true)) return@firstOrNull false
            val entryItem = normalizeText(entry.itemName)
            val entryRest = normalizeText(entry.restaurantName)
            if (entryItem != targetItem) return@firstOrNull false
            if (targetRest.isNotBlank() && entryRest.isNotBlank()) {
                entryRest == targetRest ||
                    targetRest.contains(entryRest) ||
                    entryRest.contains(targetRest)
            } else {
                entryRest.isBlank()
            }
        } ?: return null

        if (match.servingSize.isBlank() || match.sourceName.isBlank()) return null

        return NutritionFacts(
            caloriesKcal = match.caloriesKcal.coerceAtLeast(0),
            proteinG = match.proteinG.coerceAtLeast(0),
            carbsG = match.carbsG.coerceAtLeast(0),
            fatG = match.fatG.coerceAtLeast(0),
            fiberG = match.fiberG,
            provenance = DataProvenance.VERIFIED_RESTAURANT,
            isApproximate = false,
            sourceName = match.sourceName,
            market = "Egypt",
            servingSize = match.servingSize,
            retrievedOrUpdatedDate = match.updatedAt,
            assumptionsNote = null
        )
    }

    /**
     * Parses and strictly validates Gemini's structured ingredient + gram weight JSON.
     * Rejects malformed JSON, missing ingredients, or invalid weights.
     */
    fun parseGeminiIngredientBreakdown(rawJson: String?): AiBreakdownPayload? {
        if (rawJson.isNullOrBlank()) return null
        val cleaned = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val obj = runCatching { JSONObject(cleaned) }.getOrNull() ?: return null
        val confidence = obj.optString("confidence", "").trim().lowercase(Locale.ROOT)
        if (confidence == "insufficient") return null

        val servingSize = obj.optString("servingSize", "").trim()
        if (servingSize.isBlank()) return null

        val arr = obj.optJSONArray("ingredients") ?: return null
        if (arr.length() == 0) return null

        val ingredients = mutableListOf<AiIngredientEstimate>()
        for (i in 0 until minOf(arr.length(), 12)) {
            val ingObj = arr.optJSONObject(i) ?: return null
            val nameEn = ingObj.optString("nameEn", "").trim()
            val usdaQuery = ingObj.optString("usdaSearchQuery", "").trim().ifBlank { nameEn }
            val grams = ingObj.optDouble("grams", Double.NaN)
            if (nameEn.isBlank() || usdaQuery.isBlank() || !grams.isFinite() || grams <= 0.0 || grams > 2500.0) {
                return null
            }
            ingredients += AiIngredientEstimate(
                nameEn = nameEn,
                usdaSearchQuery = usdaQuery,
                grams = (grams * 10.0).roundToInt() / 10.0
            )
        }
        if (ingredients.isEmpty()) return null

        val totalGrams = ingredients.sumOf { it.grams }
        if (totalGrams <= 0.0 || totalGrams > 4000.0) return null

        val assumptionsArr = obj.optJSONArray("assumptions")
        val assumptions = buildList {
            if (assumptionsArr != null) {
                for (i in 0 until minOf(assumptionsArr.length(), 4)) {
                    val text = assumptionsArr.optString(i, "").trim()
                    if (text.isNotBlank()) add(text)
                }
            }
        }
        val uncertaintyRaw = obj.optString("uncertainty", "medium").trim().lowercase(Locale.ROOT)
        val uncertainty = if (uncertaintyRaw in setOf("low", "medium", "high")) uncertaintyRaw else "medium"

        return AiBreakdownPayload(
            servingSize = servingSize,
            totalEstimatedGrams = totalGrams.roundToInt(),
            ingredients = ingredients,
            assumptions = assumptions,
            uncertainty = uncertainty
        )
    }

    fun extractUsdaPer100g(foodObj: JSONObject): UsdaNutrientPer100g? {
        val nutrients = foodObj.optJSONArray("foodNutrients") ?: return null
        var kcal: Double? = null
        var kj: Double? = null
        var protein: Double? = null
        var carbs: Double? = null
        var fat: Double? = null

        for (i in 0 until nutrients.length()) {
            val n = nutrients.optJSONObject(i) ?: continue
            val id = n.optInt("nutrientId", -1)
            val num = n.optString("nutrientNumber", n.optString("number", "")).trim()
            val name = n.optString("nutrientName", n.optString("name", "")).lowercase(Locale.ROOT)
            val unit = n.optString("unitName", "").lowercase(Locale.ROOT)
            val value = when {
                n.has("value") && !n.isNull("value") -> n.optDouble("value", Double.NaN)
                n.has("amount") && !n.isNull("amount") -> n.optDouble("amount", Double.NaN)
                else -> Double.NaN
            }
            if (!value.isFinite() || value < 0.0) continue

            when {
                id == 1008 || id == 2047 || id == 2048 || num == "208" ||
                    (name.contains("energy") && unit == "kcal") -> if (kcal == null) kcal = value
                id == 1062 || (name.contains("energy") && unit == "kj") -> if (kj == null) kj = value
                id == 1003 || num == "203" || name.startsWith("protein") -> if (protein == null) protein = value
                id == 1005 || num == "205" || name.contains("carbohydrate") -> if (carbs == null) carbs = value
                id == 1004 || num == "204" || name.startsWith("total lipid") -> if (fat == null) fat = value
            }
        }

        val finalKcal = kcal ?: kj?.let { it / 4.184 } ?: return null
        val finalProtein = protein ?: return null
        val finalCarbs = carbs ?: return null
        val finalFat = fat ?: return null

        return UsdaNutrientPer100g(
            description = foodObj.optString("description", "").trim(),
            fdcId = if (foodObj.has("fdcId") && !foodObj.isNull("fdcId")) foodObj.optLong("fdcId") else null,
            kcalPer100g = finalKcal,
            proteinPer100g = finalProtein,
            carbsPer100g = finalCarbs,
            fatPer100g = finalFat
        )
    }

    /**
     * Scales per-100g USDA nutrients to estimated gram weights and sums totals in code.
     * Never silently replaces missing nutrients with zero.
     */
    fun calculateMealNutritionFromIngredients(
        breakdown: AiBreakdownPayload,
        scaledEntries: List<ScaledIngredientInput>,
        retrievedDateIso: String
    ): NutritionFacts? {
        if (scaledEntries.isEmpty()) return null

        var totalGrams = 0.0
        var matchedGrams = 0.0
        var totalKcal = 0.0
        var totalProtein = 0.0
        var totalCarbs = 0.0
        var totalFat = 0.0
        var matchedCount = 0

        for (entry in scaledEntries) {
            val grams = entry.ingredient.grams
            if (!grams.isFinite() || grams <= 0.0) continue
            totalGrams += grams

            val usda = entry.usdaPer100g ?: continue
            val factor = grams / 100.0
            totalKcal += usda.kcalPer100g * factor
            totalProtein += usda.proteinPer100g * factor
            totalCarbs += usda.carbsPer100g * factor
            totalFat += usda.fatPer100g * factor
            matchedGrams += grams
            matchedCount++
        }

        if (matchedCount == 0 || totalGrams <= 0.0) return null
        if ((matchedGrams / totalGrams) < MIN_USDA_WEIGHT_COVERAGE) return null

        val pct = when (breakdown.uncertainty) {
            "low" -> 0.10
            "high" -> 0.22
            else -> 0.15
        }

        val note = if (breakdown.assumptions.isNotEmpty()) {
            "${breakdown.assumptions.joinToString(" ")} Portions and restaurant recipes vary."
        } else {
            "Estimated from ingredient weights and USDA FoodData Central. Portions and restaurant recipes vary."
        }

        return NutritionFacts(
            caloriesKcal = totalKcal.roundToInt(),
            proteinG = totalProtein.roundToInt(),
            carbsG = totalCarbs.roundToInt(),
            fatG = totalFat.roundToInt(),
            fiberG = null,
            provenance = DataProvenance.ESTIMATED,
            caloriesMinKcal = max(0, (totalKcal * (1.0 - pct)).roundToInt()),
            caloriesMaxKcal = (totalKcal * (1.0 + pct)).roundToInt(),
            proteinMinG = max(0, (totalProtein * (1.0 - pct)).roundToInt()),
            proteinMaxG = (totalProtein * (1.0 + pct)).roundToInt(),
            carbsMinG = max(0, (totalCarbs * (1.0 - pct)).roundToInt()),
            carbsMaxG = (totalCarbs * (1.0 + pct)).roundToInt(),
            fatMinG = max(0, (totalFat * (1.0 - pct)).roundToInt()),
            fatMaxG = (totalFat * (1.0 + pct)).roundToInt(),
            isApproximate = true,
            sourceName = "Estimated (Gemini ingredients + USDA FoodData Central)",
            market = "Egypt (localized estimate)",
            servingSize = breakdown.servingSize,
            retrievedOrUpdatedDate = retrievedDateIso,
            assumptionsNote = note
        )
    }

    fun parseBackendNutritionResponse(
        rawJson: String,
        fetchedAtEpochMs: Long = System.currentTimeMillis()
    ): MenuNutritionLookupResult {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull()
            ?: return MenuNutritionLookupResult.Unavailable("MALFORMED_BACKEND_JSON", fetchedAtEpochMs)

        val status = obj.optString("status", "").trim().lowercase(Locale.ROOT)
        if (status == "unavailable") {
            return MenuNutritionLookupResult.Unavailable(
                reasonCode = obj.optString("reason", "UNAVAILABLE").takeIf { it.isNotBlank() },
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        }
        if (status != "verified" && status != "estimated") {
            return MenuNutritionLookupResult.Unavailable("UNKNOWN_STATUS", fetchedAtEpochMs)
        }

        if (!obj.has("caloriesKcal") || obj.isNull("caloriesKcal") ||
            !obj.has("proteinG") || obj.isNull("proteinG") ||
            !obj.has("carbsG") || obj.isNull("carbsG") ||
            !obj.has("fatG") || obj.isNull("fatG")
        ) {
            return MenuNutritionLookupResult.Unavailable("INCOMPLETE_MACROS", fetchedAtEpochMs)
        }

        val calories = obj.optInt("caloriesKcal", -1)
        val protein = obj.optInt("proteinG", -1)
        val carbs = obj.optInt("carbsG", -1)
        val fat = obj.optInt("fatG", -1)
        if (calories < 0 || protein < 0 || carbs < 0 || fat < 0) {
            return MenuNutritionLookupResult.Unavailable("NEGATIVE_MACROS", fetchedAtEpochMs)
        }

        val isVerified = status == "verified" && obj.optBoolean("isVerified", false)
        val servingSize = obj.optString("servingSize", "").trim().takeIf { it.isNotBlank() && it != "null" }
            ?: return MenuNutritionLookupResult.Unavailable("MISSING_SERVING_SIZE", fetchedAtEpochMs)
        val sourceName = obj.optString("sourceName", "").trim().takeIf { it.isNotBlank() && it != "null" }
            ?: if (isVerified) "Verified Egyptian restaurant source" else "Estimated (Gemini + USDA)"
        val market = obj.optString("market", "Egypt").trim().takeIf { it.isNotBlank() && it != "null" }
        val retrievedAt = obj.optString("retrievedAt", "").trim().takeIf { it.isNotBlank() && it != "null" }
        val assumptions = obj.optString("assumptionsNote", "").trim().takeIf { it.isNotBlank() && it != "null" }

        val facts = NutritionFacts(
            caloriesKcal = calories,
            proteinG = protein,
            carbsG = carbs,
            fatG = fat,
            fiberG = if (obj.has("fiberG") && !obj.isNull("fiberG")) obj.optInt("fiberG") else null,
            provenance = if (isVerified) DataProvenance.VERIFIED_RESTAURANT else DataProvenance.ESTIMATED,
            caloriesMinKcal = obj.optIntOrNull("caloriesMinKcal"),
            caloriesMaxKcal = obj.optIntOrNull("caloriesMaxKcal"),
            proteinMinG = obj.optIntOrNull("proteinMinG"),
            proteinMaxG = obj.optIntOrNull("proteinMaxG"),
            carbsMinG = obj.optIntOrNull("carbsMinG"),
            carbsMaxG = obj.optIntOrNull("carbsMaxG"),
            fatMinG = obj.optIntOrNull("fatMinG"),
            fatMaxG = obj.optIntOrNull("fatMaxG"),
            isApproximate = !isVerified || obj.optBoolean("isApproximate", true),
            sourceName = sourceName,
            market = market,
            servingSize = servingSize,
            retrievedOrUpdatedDate = retrievedAt,
            assumptionsNote = assumptions
        )
        return MenuNutritionLookupResult.Available(
            nutrition = facts,
            isStale = false,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null
}
