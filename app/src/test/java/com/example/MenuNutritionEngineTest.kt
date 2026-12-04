package com.example

import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AvoidedFood
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.FoodCategory
import com.example.data.model.MenuItem
import com.example.data.model.NutritionFacts
import com.example.data.model.NutritionVerificationStatus
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.nutrition.MenuNutritionRepository
import com.example.data.nutrition.NutritionCacheDatabase
import com.example.nutrition.AiBreakdownPayload
import com.example.nutrition.AiIngredientEstimate
import com.example.nutrition.MenuNutritionEngine
import com.example.nutrition.MenuNutritionLookupResult
import com.example.nutrition.ScaledIngredientInput
import com.example.nutrition.VerifiedEgyptianNutritionEntry
import com.example.ui.components.MenuNutritionCard
import com.example.ui.components.Under18NutritionSafetyBanner
import com.example.ui.theme.TabaqlyTheme
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MenuNutritionEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var cacheDb: NutritionCacheDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        cacheDb = Room.inMemoryDatabaseBuilder(context, NutritionCacheDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        cacheDb.close()
    }

    @Test
    fun `verified source matching prioritizes Egyptian market and rejects US entries`() {
        val catalog = listOf(
            VerifiedEgyptianNutritionEntry(
                market = "US",
                restaurantName = "McDonald's",
                itemName = "Big Mac",
                caloriesKcal = 590,
                proteinG = 25,
                carbsG = 46,
                fatG = 34,
                servingSize = "1 sandwich (219g)",
                sourceName = "McDonald's USA Guide",
                updatedAt = "2026-01-10"
            ),
            VerifiedEgyptianNutritionEntry(
                market = "Egypt",
                restaurantName = "Zooba",
                itemName = "Baladi Ful",
                caloriesKcal = 430,
                proteinG = 18,
                carbsG = 56,
                fatG = 14,
                servingSize = "1 bowl (320g)",
                sourceName = "Zooba Egypt Official Nutrition Guide",
                updatedAt = "2026-10-01"
            )
        )

        val usOnlyMatch = MenuNutritionEngine.matchVerifiedEgyptianRecord(
            restaurantName = "McDonald's Egypt",
            itemName = "Big Mac",
            catalog = catalog
        )
        assertNull(usOnlyMatch)

        val egMatch = MenuNutritionEngine.matchVerifiedEgyptianRecord(
            restaurantName = "Zooba Zamalek",
            itemName = "Baladi Ful",
            catalog = catalog
        )
        assertNotNull(egMatch)
        assertEquals(NutritionVerificationStatus.VERIFIED, egMatch!!.verificationStatus)
        assertFalse(egMatch.isApproximate)
        assertEquals(430, egMatch.caloriesKcal)
        assertEquals("Egypt", egMatch.market)
        assertEquals("1 bowl (320g)", egMatch.servingSize)
        assertEquals("Zooba Egypt Official Nutrition Guide", egMatch.sourceName)
        assertEquals("2026-10-01", egMatch.retrievedOrUpdatedDate)
    }

    @Test
    fun `portion scaling and macro summation compute exact scaled totals and uncertainty ranges`() {
        val chickenUsda = MenuNutritionEngine.extractUsdaPer100g(
            JSONObject().apply {
                put("fdcId", 171477)
                put("description", "Chicken, breast, grilled")
                put(
                    "foodNutrients",
                    JSONArray().apply {
                        put(JSONObject().put("nutrientId", 1008).put("value", 165.0))
                        put(JSONObject().put("nutrientId", 1003).put("value", 31.0))
                        put(JSONObject().put("nutrientId", 1005).put("value", 0.0))
                        put(JSONObject().put("nutrientId", 1004).put("value", 3.6))
                    }
                )
            }
        )
        val riceUsda = MenuNutritionEngine.extractUsdaPer100g(
            JSONObject().apply {
                put("fdcId", 168878)
                put("description", "Rice, white, cooked")
                put(
                    "foodNutrients",
                    JSONArray().apply {
                        put(JSONObject().put("nutrientId", 1008).put("value", 130.0))
                        put(JSONObject().put("nutrientId", 1003).put("value", 2.7))
                        put(JSONObject().put("nutrientId", 1005).put("value", 28.2))
                        put(JSONObject().put("nutrientId", 1004).put("value", 0.3))
                    }
                )
            }
        )

        assertNotNull(chickenUsda)
        assertNotNull(riceUsda)

        val breakdown = AiBreakdownPayload(
            servingSize = "1 plate (~350g)",
            totalEstimatedGrams = 350,
            ingredients = listOf(
                AiIngredientEstimate("Grilled chicken breast", "chicken breast grilled", 200.0),
                AiIngredientEstimate("Cooked rice", "white rice cooked", 150.0)
            ),
            assumptions = listOf("Standard grilled portion with light oil."),
            uncertainty = "medium"
        )

        val calculated = MenuNutritionEngine.calculateMealNutritionFromIngredients(
            breakdown = breakdown,
            scaledEntries = listOf(
                ScaledIngredientInput(breakdown.ingredients[0], chickenUsda),
                ScaledIngredientInput(breakdown.ingredients[1], riceUsda)
            ),
            retrievedDateIso = "2026-12-04"
        )

        assertNotNull(calculated)
        // Chicken (2.0x): 330 kcal, 62g P, 0g C, 7.2g F
        // Rice    (1.5x): 195 kcal, 4.05g P, 42.3g C, 0.45g F
        // Totals:         525 kcal, 66g P, 42g C, 8g F
        assertEquals(525, calculated!!.caloriesKcal)
        assertEquals(66, calculated.proteinG)
        assertEquals(42, calculated.carbsG)
        assertEquals(8, calculated.fatG)
        assertEquals(NutritionVerificationStatus.ESTIMATED, calculated.verificationStatus)
        assertTrue(calculated.isApproximate)
        assertTrue(calculated.hasCalorieRange())
        assertEquals(446, calculated.caloriesMinKcal) // 525 * 0.85
        assertEquals(604, calculated.caloriesMaxKcal) // 525 * 1.15
        assertTrue(calculated.assumptionsNote!!.contains("vary", ignoreCase = true))
    }

    @Test
    fun `missing USDA nutrients or insufficient coverage returns null instead of zeroing out`() {
        val incompleteUsda = MenuNutritionEngine.extractUsdaPer100g(
            JSONObject().apply {
                put("fdcId", 999)
                put("description", "Mystery spice")
                put(
                    "foodNutrients",
                    JSONArray().apply {
                        put(JSONObject().put("nutrientId", 1008).put("value", 20.0))
                        // Missing protein, carbs, fat
                    }
                )
            }
        )
        assertNull(incompleteUsda)

        val validUsda = MenuNutritionEngine.extractUsdaPer100g(
            JSONObject().apply {
                put("fdcId", 100)
                put("description", "Parsley")
                put(
                    "foodNutrients",
                    JSONArray().apply {
                        put(JSONObject().put("nutrientId", 1008).put("value", 36.0))
                        put(JSONObject().put("nutrientId", 1003).put("value", 3.0))
                        put(JSONObject().put("nutrientId", 1005).put("value", 6.3))
                        put(JSONObject().put("nutrientId", 1004).put("value", 0.8))
                    }
                )
            }
        )

        val breakdown = AiBreakdownPayload(
            servingSize = "1 platter (~400g)",
            totalEstimatedGrams = 400,
            ingredients = listOf(
                AiIngredientEstimate("Unknown main", "unknown main", 350.0),
                AiIngredientEstimate("Parsley garnish", "parsley", 50.0)
            ),
            assumptions = emptyList(),
            uncertainty = "high"
        )

        // Only 50g / 400g (12.5%) matched — well below 60% threshold
        val result = MenuNutritionEngine.calculateMealNutritionFromIngredients(
            breakdown = breakdown,
            scaledEntries = listOf(
                ScaledIngredientInput(breakdown.ingredients[0], null),
                ScaledIngredientInput(breakdown.ingredients[1], validUsda)
            ),
            retrievedDateIso = "2026-12-04"
        )
        assertNull(result)
    }

    @Test
    fun `malformed AI output and invalid backend JSON fail safely as null or Unavailable`() {
        assertNull(MenuNutritionEngine.parseGeminiIngredientBreakdown("not json at all"))
        assertNull(MenuNutritionEngine.parseGeminiIngredientBreakdown("""{"confidence":"insufficient"}"""))
        assertNull(
            MenuNutritionEngine.parseGeminiIngredientBreakdown(
                """{"servingSize":"1 bowl","ingredients":[{"nameEn":"Rice","grams":-50}]}"""
            )
        )
        assertNull(
            MenuNutritionEngine.parseGeminiIngredientBreakdown(
                """{"servingSize":"","ingredients":[{"nameEn":"Rice","grams":150}]}"""
            )
        )

        val malformedBackend = MenuNutritionEngine.parseBackendNutritionResponse("{bad json")
        assertTrue(malformedBackend is MenuNutritionLookupResult.Unavailable)

        val incompleteBackend = MenuNutritionEngine.parseBackendNutritionResponse(
            """{"status":"estimated","caloriesKcal":300,"servingSize":"1 bowl"}"""
        )
        assertTrue(incompleteBackend is MenuNutritionLookupResult.Unavailable)
    }

    @Test
    fun `Room cache avoids duplicate backend requests, respects forceRefresh, and handles 429`() = runTest {
        var backendCalls = 0
        var return429 = false
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                backendCalls++
                if (return429) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(429)
                        .message("Too Many Requests")
                        .body("""{"status":"unavailable","reason":"RATE_LIMITED"}""".toResponseBody("application/json".toMediaType()))
                        .build()
                } else {
                    val body = """
                        {
                          "status": "estimated",
                          "isVerified": false,
                          "isApproximate": true,
                          "caloriesKcal": 510,
                          "proteinG": 34,
                          "carbsG": 48,
                          "fatG": 18,
                          "caloriesMinKcal": 434,
                          "caloriesMaxKcal": 587,
                          "proteinMinG": 29,
                          "proteinMaxG": 39,
                          "carbsMinG": 41,
                          "carbsMaxG": 55,
                          "fatMinG": 15,
                          "fatMaxG": 21,
                          "servingSize": "1 wrap (~280g)",
                          "sourceName": "Estimated (Gemini ingredients + USDA FoodData Central)",
                          "market": "Egypt",
                          "retrievedAt": "2026-12-04",
                          "assumptionsNote": "Portions and restaurant recipes vary."
                        }
                    """.trimIndent()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
            .build()

        val repo = MenuNutritionRepository(
            cacheDao = cacheDb.nutritionCacheDao(),
            backendBaseUrlProvider = { "https://nutrition.example.com" },
            httpClient = client
        )

        val restaurant = sampleRestaurant("r_maadi")
        val item = sampleMenuItem("i_shawarma", "Chicken Shawarma Wrap", "r_maadi")

        val first = repo.resolveNutrition(restaurant, item, forceRefresh = false)
        assertTrue(first is MenuNutritionLookupResult.Available)
        val firstAvail = first as MenuNutritionLookupResult.Available
        assertEquals(NutritionVerificationStatus.ESTIMATED, firstAvail.nutrition.verificationStatus)
        assertEquals(510, firstAvail.nutrition.caloriesKcal)
        assertEquals(1, backendCalls)

        // Second lookup must hit Room cache without calling backend again
        val second = repo.resolveNutrition(restaurant, item, forceRefresh = false)
        assertTrue(second is MenuNutritionLookupResult.Available)
        assertEquals(1, backendCalls)

        // Force refresh calls backend again
        val refreshed = repo.resolveNutrition(restaurant, item, forceRefresh = true)
        assertTrue(refreshed is MenuNutritionLookupResult.Available)
        assertEquals(2, backendCalls)

        // New uncached item under HTTP 429 returns Unavailable(RATE_LIMITED) safely
        return429 = true
        val item2 = sampleMenuItem("i_kofta", "Grilled Kofta Plate", "r_maadi")
        val rateLimited = repo.resolveNutrition(restaurant, item2, forceRefresh = false)
        assertTrue(rateLimited is MenuNutritionLookupResult.Unavailable)
        assertEquals("RATE_LIMITED", (rateLimited as MenuNutritionLookupResult.Unavailable).reasonCode)
    }

    @Test
    fun `UI cards distinguish Verified vs Estimated vs Unavailable and display under-18 notice`() {
        val verified = NutritionFacts(
            caloriesKcal = 430,
            proteinG = 18,
            carbsG = 56,
            fatG = 14,
            provenance = DataProvenance.VERIFIED_RESTAURANT,
            isApproximate = false,
            sourceName = "Zooba Egypt Guide",
            market = "Egypt",
            servingSize = "1 bowl (320g)",
            retrievedOrUpdatedDate = "2026-10-01"
        )
        val estimated = NutritionFacts(
            caloriesKcal = 500,
            proteinG = 30,
            carbsG = 45,
            fatG = 18,
            provenance = DataProvenance.ESTIMATED,
            caloriesMinKcal = 425,
            caloriesMaxKcal = 575,
            proteinMinG = 26,
            proteinMaxG = 35,
            carbsMinG = 38,
            carbsMaxG = 52,
            fatMinG = 15,
            fatMaxG = 21,
            isApproximate = true,
            sourceName = "Estimated (Gemini + USDA)",
            market = "Egypt",
            servingSize = "1 sandwich (~250g)",
            retrievedOrUpdatedDate = "2026-12-04",
            assumptionsNote = "Portions and restaurant recipes vary."
        )

        composeRule.setContent {
            TabaqlyTheme(isArabic = false) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    MenuNutritionCard(
                        itemTagId = "item_v",
                        result = MenuNutritionLookupResult.Available(verified),
                        hideNutritionDetails = false
                    )
                    MenuNutritionCard(
                        itemTagId = "item_e",
                        result = MenuNutritionLookupResult.Available(estimated),
                        hideNutritionDetails = false
                    )
                    MenuNutritionCard(
                        itemTagId = "item_u",
                        result = MenuNutritionLookupResult.Unavailable("NO_DATA"),
                        hideNutritionDetails = false
                    )
                    Under18NutritionSafetyBanner()
                }
            }
        }

        composeRule.onNodeWithTag("nutrition_status_badge_item_v").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Verified").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("430 kcal • 18g P • 56g C • 14g F").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("nutrition_status_badge_item_e").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Estimated").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("~425–575 kcal (approx.) • 26–35g P • 38–52g C • 15–21g F").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("nutrition_unavailable_item_u").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Nutrition information unavailable").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("under18_nutrition_safety_banner").performScrollTo().assertIsDisplayed()
    }

    private fun sampleRestaurant(id: String) = Restaurant(
        id = id,
        nameEn = "Cairo Grill House",
        nameAr = "بيت المشويات",
        cuisineEn = "Egyptian",
        cuisineAr = "مصري",
        neighborhoodEn = "Maadi",
        neighborhoodAr = "المعادي",
        cityEn = "Cairo",
        cityAr = "القاهرة",
        addressEn = "Road 9, Maadi",
        addressAr = "شارع ٩، المعادي",
        latitude = 29.9602,
        longitude = 31.2569,
        priceTier = PriceTier.MODERATE,
        typicalMealMinEgp = 150,
        typicalMealMaxEgp = 300,
        openStatus = OpenStatus.OPEN,
        hoursEn = "10:00 - 23:00",
        hoursAr = "١٠:٠٠ - ٢٣:٠٠",
        dietarySupport = setOf(EatingStyle.HIGH_PROTEIN),
        menuItems = emptyList()
    )

    private fun sampleMenuItem(id: String, name: String, restaurantId: String) = MenuItem(
        id = id,
        restaurantId = restaurantId,
        nameEn = name,
        nameAr = name,
        descriptionEn = "Charcoal grilled with tahini",
        descriptionAr = "مشوي على الفحم مع طحينة",
        category = FoodCategory.MAIN_DISHES,
        portionSizeEn = "1 wrap",
        portionSizeAr = "ساندوتش",
        ingredientsEn = emptyList(),
        ingredientsAr = emptyList(),
        priceEgp = 140,
        nutrition = null,
        dietaryTags = emptySet(),
        allergensPresent = emptySet<AvoidedFood>(),
        customizations = emptyList()
    )
}
