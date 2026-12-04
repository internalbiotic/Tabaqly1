package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.DataProvenance
import com.example.data.model.FoodCategory
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.restaurants.ApifyRestaurantMenuParser
import com.example.data.restaurants.RestaurantMenuMatcher
import com.example.data.restaurants.RestaurantMenusAssetRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApifyRestaurantMenuParserTest {

    @Test
    fun `bundled restaurant_menus asset loads safely and contains only Egypt restaurants`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = RestaurantMenusAssetRepository(context)
        val parsed = repo.loadParsedRestaurants()
        assertTrue(parsed.isNotEmpty())
        assertTrue(parsed.all { com.example.data.restaurants.EgyptGeoFilter.isRestaurantInEgypt(it.restaurant) })
        assertTrue(parsed.any { it.restaurant.nameEn.contains("Bakery Khan", ignoreCase = true) })
    }

    @Test
    fun `parser handles Apify Talabat schema with coverage, summary, restaurant, nested dishes, standalone dishes, and missing fields`() {
        val apifyJson = """
            [
              {
                "type": "coverage",
                "totalAreas": 12,
                "scrapedAt": "2026-12-02T08:28:39.711Z"
              },
              {
                "type": "restaurant",
                "branchId": "771234",
                "restaurantId": "99881",
                "chainId": "5501",
                "name": "Koshary El Tahrir",
                "branchName": "Koshary El Tahrir, Zamalek",
                "description": null,
                "cuisines": ["Egyptian", "Koshary"],
                "city": { "id": 1, "name": "Cairo" },
                "deliveryArea": { "id": 102, "name": "Zamalek", "slug": "zamalek" },
                "country": { "code": "EG", "currency": "EGP", "iso": "EGY", "name": "Egypt" },
                "latitude": 30.0609,
                "longitude": 31.2197,
                "rating": 4.6,
                "isOpen": true,
                "openStatus": "open",
                "brandUrl": "https://example.com/koshary-tahrir",
                "scrapedAt": "2026-12-02T08:25:00.000Z",
                "menu": {
                  "dishCount": 3,
                  "sections": ["Main Dishes", "Sides", "Desserts"],
                  "priceMin": 42.5,
                  "priceMax": 120.0,
                  "dishes": [
                    {
                      "dishId": "d100",
                      "name": "Classic Koshary Medium",
                      "description": null,
                      "price": 65.0,
                      "priceShownAsZero": false,
                      "section": "Main Dishes",
                      "sections": ["Main Dishes"]
                    },
                    {
                      "dishId": "d101",
                      "name": "Build Your Own Box",
                      "description": "Choice of toppings",
                      "price": 0,
                      "priceFrom": null,
                      "priceShownAsZero": true,
                      "section": "Main Dishes",
                      "sections": ["Main Dishes"]
                    },
                    {
                      "dishId": "d102",
                      "name": "Rice Pudding Bowl",
                      "description": "Creamy dessert",
                      "price": 42.5,
                      "priceShownAsZero": false,
                      "section": "Desserts",
                      "sections": ["Desserts"]
                    }
                  ]
                }
              },
              {
                "type": "dish",
                "branchId": "771234",
                "restaurantName": "Koshary El Tahrir",
                "branchName": "Koshary El Tahrir, Zamalek",
                "dishId": "d100",
                "name": "Classic Koshary Medium",
                "description": null,
                "price": 65.0,
                "priceShownAsZero": false,
                "section": "Main Dishes",
                "sections": ["Main Dishes"]
              },
              {
                "type": "dish",
                "branchId": "771234",
                "restaurantName": "Koshary El Tahrir",
                "branchName": "Koshary El Tahrir, Zamalek",
                "dishId": "d103",
                "name": "Fresh Hibiscus Drink",
                "description": "Chilled karkadeh",
                "price": 30,
                "priceShownAsZero": false,
                "section": "Drinks",
                "sections": ["Drinks"]
              },
              {
                "type": "dish",
                "branchId": "880099",
                "restaurantName": "Standalone Bakery",
                "branchName": "Standalone Bakery, Maadi",
                "dishId": "sb1",
                "name": "Cheese Croissant",
                "price": 45,
                "section": "Bakery & Breakfast",
                "sections": ["Bakery & Breakfast"]
              },
              {
                "type": "summary",
                "restaurantCount": 1
              }
            ]
        """.trimIndent()

        val parsed = ApifyRestaurantMenuParser.parseJsonString(apifyJson)
        assertEquals(2, parsed.size)

        val kosharyEntry = parsed.first { it.branchId == "771234" }
        val koshary = kosharyEntry.restaurant
        assertEquals("Koshary El Tahrir", koshary.nameEn)
        assertEquals("Egyptian, Koshary", koshary.cuisineEn)
        assertEquals("Zamalek", koshary.neighborhoodEn)
        assertEquals("Cairo", koshary.cityEn)
        assertEquals(OpenStatus.OPEN, koshary.openStatus)
        assertEquals(4.6, koshary.rating ?: 0.0, 0.001)
        assertEquals("https://example.com/koshary-tahrir", koshary.websiteUrl)
        assertEquals(DataProvenance.VERIFIED_RESTAURANT, koshary.provenance)

        // d100 was in both nested menu.dishes and standalone type=dish row -> deduplicated (4 total dishes)
        assertEquals(4, koshary.menuItems.size)

        val classic = koshary.menuItems.first { it.nameEn == "Classic Koshary Medium" }
        assertEquals(65, classic.priceEgp)
        assertEquals("", classic.descriptionEn)
        assertEquals(FoodCategory.MAIN_DISHES, classic.category)
        assertNull(classic.nutrition)

        // Zero price with priceShownAsZero = true and null priceFrom -> null (never 0 EGP)
        val customBox = koshary.menuItems.first { it.nameEn == "Build Your Own Box" }
        assertNull(customBox.priceEgp)
        assertNull(customBox.nutrition)

        // Float price rounded cleanly, Desserts section mapped to DESSERT
        val ricePudding = koshary.menuItems.first { it.nameEn == "Rice Pudding Bowl" }
        assertEquals(43, ricePudding.priceEgp)
        assertEquals(FoodCategory.DESSERT, ricePudding.category)
        assertNull(ricePudding.nutrition)

        // Standalone dish merged into branchId 771234 and Drinks section mapped to DRINKS
        val hibiscus = koshary.menuItems.first { it.nameEn == "Fresh Hibiscus Drink" }
        assertEquals(30, hibiscus.priceEgp)
        assertEquals(FoodCategory.DRINKS, hibiscus.category)
        assertNull(hibiscus.nutrition)

        // Orphan dish row synthesized a restaurant record safely
        val standalone = parsed.first { it.branchId == "880099" }.restaurant
        assertEquals("Standalone Bakery", standalone.nameEn)
        assertEquals("Maadi", standalone.neighborhoodEn)
        assertEquals(1, standalone.menuItems.size)
        assertEquals(FoodCategory.BREAKFAST, standalone.menuItems.first().category)
        assertNull(standalone.menuItems.first().nutrition)
    }

    @Test
    fun `matcher resolves restaurants by ID, coordinates, and name and enriches without duplicating`() {
        val apifyJson = """
            [
              {
                "type": "restaurant",
                "branchId": "445566",
                "restaurantId": "112233",
                "name": "Zooba",
                "branchName": "Zooba, Zamalek",
                "cuisines": ["Egyptian"],
                "city": { "name": "Cairo" },
                "deliveryArea": { "name": "Zamalek" },
                "latitude": 30.0615,
                "longitude": 31.2201,
                "menu": {
                  "dishes": [
                    { "dishId": "z1", "name": "Taameya Sandwich", "price": 55, "section": "Breakfast" }
                  ]
                }
              },
              {
                "type": "restaurant",
                "branchId": "990011",
                "name": "Abu El Sid",
                "branchName": "Abu El Sid, Zamalek",
                "latitude": 30.0622,
                "longitude": 31.2190,
                "menu": {
                  "dishes": [
                    { "dishId": "a1", "name": "Molokhia with Chicken", "price": 240, "section": "Main Dishes" }
                  ]
                }
              }
            ]
        """.trimIndent()
        val catalog = ApifyRestaurantMenuParser.parseJsonString(apifyJson)
        assertEquals(2, catalog.size)

        // 1. Match by Geoapify-style coordinates + name
        val geoPlace = Restaurant(
            id = "geo_osm_987",
            nameEn = "Zooba Zamalek",
            nameAr = "زوبا الزمالك",
            cuisineEn = "Egyptian",
            cuisineAr = "مصري",
            neighborhoodEn = "Zamalek",
            neighborhoodAr = "الزمالك",
            cityEn = "Cairo",
            cityAr = "القاهرة",
            addressEn = "26th of July St, Zamalek",
            addressAr = "شارع 26 يوليو، الزمالك",
            latitude = 30.0617,
            longitude = 31.2202,
            distanceKm = 0.4,
            priceTier = PriceTier.MODERATE,
            typicalMealMinEgp = null,
            typicalMealMaxEgp = null,
            openStatus = OpenStatus.UNKNOWN,
            hoursEn = null,
            hoursAr = null,
            phone = null,
            websiteUrl = null,
            rating = null,
            dietarySupport = emptySet(),
            menuItems = emptyList(),
            provenance = DataProvenance.GEOAPIFY_OSM
        )
        val enrichedGeo = RestaurantMenuMatcher.enrichSingleRestaurant(geoPlace, catalog)
        assertEquals(1, enrichedGeo.menuItems.size)
        assertEquals("Taameya Sandwich", enrichedGeo.menuItems.first().nameEn)
        assertEquals("geo_osm_987", enrichedGeo.menuItems.first().restaurantId)
        assertEquals(DataProvenance.VERIFIED_RESTAURANT, enrichedGeo.provenance)

        // 2. Match by ID directly
        val byIdPlace = geoPlace.copy(
            id = "445566",
            nameEn = "Different Branch Label",
            latitude = null,
            longitude = null
        )
        val idMatch = RestaurantMenuMatcher.findMatch(byIdPlace, catalog)
        assertNotNull(idMatch)
        assertEquals("445566", idMatch?.branchId)

        // 3. Combined list excludes matched Zooba entry from catalog so no duplicate appears, while keeping Abu El Sid
        val combined = RestaurantMenuMatcher.combineWithUnmatchedAssetRestaurants(listOf(enrichedGeo), catalog)
        assertEquals(2, combined.size)
        assertTrue(combined.any { it.id == "geo_osm_987" })
        assertTrue(combined.any { it.id == "apify_990011" })
    }

    @Test
    fun `malformed or empty inputs return empty list cleanly without throwing`() {
        assertTrue(ApifyRestaurantMenuParser.parseJsonString("").isEmpty())
        assertTrue(ApifyRestaurantMenuParser.parseJsonString("[]").isEmpty())
        assertTrue(ApifyRestaurantMenuParser.parseJsonString("{broken json").isEmpty())
        assertTrue(ApifyRestaurantMenuParser.parseJsonString("""{"items":[]}""").isEmpty())
    }
}
