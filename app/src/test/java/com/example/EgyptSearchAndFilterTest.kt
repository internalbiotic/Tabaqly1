package com.example

import com.example.data.model.DataProvenance
import com.example.data.model.EgyptArea
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.restaurants.ApifyRestaurantMenuParser
import com.example.data.restaurants.EgyptGeoFilter
import com.example.data.restaurants.GeoapifyRestaurantSearchProvider
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.restaurants.RestaurantProviderResult
import com.example.data.restaurants.RestaurantSearchProvider
import com.example.data.restaurants.RestaurantSearchRanker
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EgyptSearchAndFilterTest {

    @Test
    fun `Apify parser excludes non-Egypt records and keeps Egypt branches`() {
        val json = """
            [
              {
                "type": "restaurant",
                "branchId": "766669",
                "name": "Bakery Khan, Ard El Golf 2 TMP",
                "country": "Egypt",
                "country_code": "eg",
                "latitude": 30.07524625,
                "longitude": 31.3402885,
                "areaName": "Ard El Golf",
                "city": "Cairo"
              },
              {
                "type": "restaurant",
                "branchId": "999001",
                "name": "Bakery Khan Dubai",
                "country": "United Arab Emirates",
                "countryCode": "AE",
                "latitude": 25.2048,
                "longitude": 55.2708,
                "areaName": "Downtown",
                "city": "Dubai"
              },
              {
                "type": "restaurant",
                "branchId": "999002",
                "name": "Mumbai Chai House",
                "country": "India",
                "latitude": 19.0760,
                "longitude": 72.8777,
                "city": "Mumbai"
              },
              {
                "type": "dish",
                "branchId": "999001",
                "name": "Dubai Croissant",
                "price": 85.0
              },
              {
                "type": "dish",
                "branchId": "766669",
                "name": "Butter Croissant",
                "price": 65.0
              }
            ]
        """.trimIndent()

        val parsed = ApifyRestaurantMenuParser.parseStream(json.byteInputStream())
        assertEquals(1, parsed.size)
        assertEquals("766669", parsed.first().branchId)
        assertEquals("Bakery Khan, Ard El Golf 2 TMP", parsed.first().restaurant.nameEn)
        assertEquals(1, parsed.first().restaurant.menuItems.size)
        assertEquals("Butter Croissant", parsed.first().restaurant.menuItems.first().nameEn)
    }

    @Test
    fun `Bakery Khan text search ranks exact match first, excludes unrelated bakeries, and prioritizes closer branches`() {
        val heliopolisCenter = 30.0897 to 31.3292 // ~1.9 km from Ard El Golf, ~22 km from Maadi
        val maadiBranch = testRestaurant(
            id = "bk_maadi",
            name = "Bakery Khan - Maadi",
            lat = 29.9602,
            lng = 31.2569,
            neighborhood = "Maadi"
        )
        val ardElGolfBranch = testRestaurant(
            id = "bk_golf",
            name = "Bakery Khan, Ard El Golf 2 TMP",
            lat = 30.07524625,
            lng = 31.3402885,
            neighborhood = "Ard El Golf"
        )
        val unrelatedBakery = testRestaurant(
            id = "al_barbary",
            name = "Al Barbary Bakery",
            lat = 30.065412,
            lng = 31.333496,
            neighborhood = "Heliopolis"
        )
        val outsideEgyptBakery = testRestaurant(
            id = "bk_dubai",
            name = "Bakery Khan Dubai",
            lat = 25.2048,
            lng = 55.2708,
            neighborhood = "Downtown",
            city = "Dubai"
        )

        val ranked = RestaurantSearchRanker.rankRestaurants(
            query = "Bakery Khan",
            candidates = listOf(unrelatedBakery, maadiBranch, outsideEgyptBakery, ardElGolfBranch),
            referenceCenter = heliopolisCenter,
            radiusKm = 5.0
        )

        assertEquals(listOf("bk_golf", "bk_maadi"), ranked.map { it.id })
        assertFalse(ranked.any { it.id == "al_barbary" })
        assertFalse(ranked.any { it.id == "bk_dubai" })
    }

    @Test
    fun `Geoapify searchPlacesByName sends countrycode_eg and rect bounds and filters out Dubai or India features`() = runTest {
        val urls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                urls += url
                val body = """
                    {
                      "type": "FeatureCollection",
                      "features": [
                        {
                          "type": "Feature",
                          "properties": {
                            "place_id": "dubai_place",
                            "name": "Bakery Khan Dubai",
                            "city": "Dubai",
                            "country": "United Arab Emirates",
                            "country_code": "ae",
                            "lat": 25.2048,
                            "lon": 55.2708,
                            "categories": ["commercial.food_and_drink.bakery"]
                          }
                        },
                        {
                          "type": "Feature",
                          "properties": {
                            "place_id": "cairo_place",
                            "name": "Bakery Khan, Ard El Golf",
                            "city": "Cairo",
                            "country": "Egypt",
                            "country_code": "eg",
                            "lat": 30.0752,
                            "lon": 31.3402,
                            "categories": ["commercial.food_and_drink.bakery"]
                          }
                        }
                      ]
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
            .build()

        val provider = GeoapifyRestaurantSearchProvider(
            apiKeyProvider = { "test-key" },
            httpClient = client
        )
        val result = provider.searchPlacesByName(
            nameQuery = "Bakery Khan",
            centerLat = 30.0897,
            centerLng = 31.3292,
            radiusKm = 5.0,
            languageCode = "en"
        ) as RestaurantProviderResult.Success

        assertTrue(urls.last().contains(EgyptGeoFilter.EGYPT_COUNTRY_FILTER))
        assertTrue(urls.last().contains(EgyptGeoFilter.EGYPT_RECT_FILTER))
        assertEquals(listOf("geo_cairo_place"), result.restaurants.map { it.id })
    }

    @Test
    fun `unmatched or non-Egypt query in repository sets noMatchesInEgypt instead of returning unrelated places`() = runTest {
        val provider = object : RestaurantSearchProvider {
            override fun hasConfiguredKey(): Boolean = true
            override suspend fun searchNearby(
                centerLat: Double,
                centerLng: Double,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult = RestaurantProviderResult.Success(emptyList(), false)

            override suspend fun searchPlacesByName(
                nameQuery: String,
                centerLat: Double?,
                centerLng: Double?,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult = RestaurantProviderResult.Success(
                restaurants = listOf(
                    testRestaurant("al_barbary", "Al Barbary Bakery", 30.0654, 31.3335, "Heliopolis")
                ),
                isDemoData = false
            )

            override suspend fun reverseGeocodeArea(latitude: Double, longitude: Double, languageCode: String, forceRefresh: Boolean): String? = null
            override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
        }

        val repo = RestaurantDiscoveryRepository(searchProvider = provider)

        val nonEgypt = repo.loadRestaurants(
            areaQuery = "Dubai",
            userCoordinates = 30.0609 to 31.2197,
            languageCode = "en"
        )
        assertTrue(nonEgypt.noMatchesInEgypt)
        assertTrue(nonEgypt.restaurants.isEmpty())

        val bakeryKhanMiss = repo.loadRestaurants(
            areaQuery = "Bakery Khan",
            userCoordinates = 30.0897 to 31.3292,
            languageCode = "en",
            localRestaurants = emptyList()
        )
        assertTrue(bakeryKhanMiss.noMatchesInEgypt)
        assertTrue(bakeryKhanMiss.restaurants.isEmpty())
    }

    private fun testRestaurant(
        id: String,
        name: String,
        lat: Double,
        lng: Double,
        neighborhood: String,
        city: String = "Cairo"
    ): Restaurant = Restaurant(
        id = id,
        nameEn = name,
        nameAr = name,
        cuisineEn = "Bakery & Pastry",
        cuisineAr = "مخبوزات",
        neighborhoodEn = neighborhood,
        neighborhoodAr = neighborhood,
        cityEn = city,
        cityAr = city,
        addressEn = "$neighborhood, $city",
        addressAr = "$neighborhood، $city",
        latitude = lat,
        longitude = lng,
        distanceKm = null,
        priceTier = PriceTier.MODERATE,
        typicalMealMinEgp = null,
        typicalMealMaxEgp = null,
        openStatus = OpenStatus.UNKNOWN,
        hoursEn = null,
        hoursAr = null,
        dietarySupport = emptySet(),
        menuItems = emptyList(),
        provenance = DataProvenance.VERIFIED_RESTAURANT
    )
}
