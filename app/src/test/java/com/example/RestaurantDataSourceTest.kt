package com.example

import com.example.data.location.DeviceLocationResult
import com.example.data.location.DeviceLocationService
import com.example.data.model.DataProvenance
import com.example.data.model.EgyptArea
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.restaurants.DemoEgyptRestaurantDataSource
import com.example.data.restaurants.DiscoverySourceMode
import com.example.data.restaurants.GeoDistance
import com.example.data.restaurants.GeoapifyRestaurantSearchProvider
import com.example.data.restaurants.LocationResolutionIssue
import com.example.data.restaurants.NearbyDistanceFilter
import com.example.data.restaurants.ProviderIssue
import com.example.data.restaurants.RestaurantDataSource
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.restaurants.RestaurantProviderResult
import com.example.data.restaurants.RestaurantSearchProvider
import com.example.ui.components.OsmTileConfig
import com.example.ui.components.zoomForRadiusKm
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestaurantDataSourceTest {

    private val obourLat = 30.2286
    private val obourLng = 31.4799
    private val zamalekLat = 30.0615
    private val zamalekLng = 31.2211
    private val tokyoLat = 35.6595
    private val tokyoLng = 139.7004
    private val londonLat = 51.5074
    private val londonLng = -0.1278

    @Test
    fun `obour device location queries provider at exact coordinates and excludes distant Zamalek until expanded`() = runTest {
        var queriedLat = 0.0
        var queriedLng = 0.0
        var queriedRadius = 0.0

        val obourCandidates = listOf(
            samplePlace("obour_1", "Obour Grill House", 30.2310, 31.4810), // ~0.2 km from Obour center
            samplePlace("obour_2", "Obour Shawarma Corner", 30.2500, 31.4900), // ~2.5 km from Obour center
            samplePlace("shorouk_1", "El Shorouk Kitchen", 30.1450, 31.6050), // ~15.2 km from Obour center
            samplePlace("zamalek_far", "Zamalek River Spot", zamalekLat, zamalekLng), // ~31.1 km from Obour center
            samplePlace("no_coords", "Broken Unlocated Diner", null, null) // missing coordinates
        )

        val fakeLocationService = object : DeviceLocationService {
            override fun hasLocationPermission(): Boolean = true
            override fun hasFineLocationPermission(): Boolean = true
            override suspend fun getCurrentCoordinates(forceFresh: Boolean): DeviceLocationResult =
                DeviceLocationResult.Success(obourLat, obourLng, accuracyMeters = 12f, isApproximate = false)
            override suspend fun reverseGeocodeAreaName(latitude: Double, longitude: Double, languageCode: String): String =
                "1st District, Obour City"
        }

        val fakeProvider = object : RestaurantSearchProvider {
            override fun hasConfiguredKey(): Boolean = true
            override suspend fun searchNearby(
                centerLat: Double,
                centerLng: Double,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult {
                queriedLat = centerLat
                queriedLng = centerLng
                queriedRadius = radiusKm
                return RestaurantProviderResult.Success(
                    restaurants = obourCandidates,
                    isDemoData = false,
                    attributionText = GeoapifyRestaurantSearchProvider.GEOAPIFY_ATTRIBUTION
                )
            }

            override suspend fun reverseGeocodeArea(
                latitude: Double,
                longitude: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): String? = "1st District, Obour City"

            override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
        }

        val repo = RestaurantDiscoveryRepository(
            deviceLocationService = fakeLocationService,
            searchProvider = fakeProvider
        )

        val coordsRes = repo.getActualDeviceLocation() as DeviceLocationResult.Success
        assertEquals(obourLat, coordsRes.latitude, 0.0001)
        assertEquals(obourLng, coordsRes.longitude, 0.0001)

        // Default 5 km search around Obour
        val result5km = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = coordsRes.latitude to coordsRes.longitude,
            languageCode = "en"
        )
        assertTrue(result5km.hasResolvedCenter)
        assertEquals(obourLat, result5km.centerLat!!, 0.0001)
        assertEquals(obourLng, result5km.centerLng!!, 0.0001)
        assertEquals(5.0, result5km.radiusKm, 0.01)
        assertEquals(obourLat, queriedLat, 0.0001)
        assertEquals(obourLng, queriedLng, 0.0001)
        assertEquals(5.0, queriedRadius, 0.01)
        assertEquals("1st District, Obour City", result5km.areaLabel)
        assertFalse(result5km.reverseGeocodeFailed)
        assertFalse(result5km.isUsingDemoData)
        assertEquals(DiscoverySourceMode.LIVE_GEOAPIFY, result5km.sourceMode)

        // Only the 2 places inside 5 km remain, sorted nearest-first; Zamalek & Shorouk & null-coords are excluded
        assertEquals(listOf("obour_1", "obour_2"), result5km.restaurants.map { it.id })
        assertTrue(result5km.restaurants.all { (it.distanceKm ?: 99.0) <= 5.0 })
        assertTrue(result5km.restaurants[0].distanceKm!! <= result5km.restaurants[1].distanceKm!!)

        // 10 km: still excludes Shorouk (15.2 km) and Zamalek (31.1 km)
        val result10km = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = obourLat to obourLng,
            languageCode = "en",
            radiusKm = 10.0
        )
        assertEquals(listOf("obour_1", "obour_2"), result10km.restaurants.map { it.id })

        // 20 km: includes Shorouk (15.2 km), still excludes Zamalek (31.1 km)
        val result20km = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = obourLat to obourLng,
            languageCode = "en",
            radiusKm = 20.0
        )
        assertEquals(listOf("obour_1", "obour_2", "shorouk_1"), result20km.restaurants.map { it.id })

        // 35 km: now includes Zamalek at the end (~31.1 km)
        val result35km = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = obourLat to obourLng,
            languageCode = "en",
            radiusKm = 35.0
        )
        assertEquals(listOf("obour_1", "obour_2", "shorouk_1", "zamalek_far"), result35km.restaurants.map { it.id })
        assertTrue(result35km.restaurants.last().distanceKm!! in 30.0..33.0)
    }

    @Test
    fun `coordinates outside Egypt return OUTSIDE_EGYPT and never trigger worldwide searchNearby`() = runTest {
        val repo = RestaurantDiscoveryRepository(searchProvider = unusedSearchProvider())

        val tokyoRes = repo.loadRestaurants(null, tokyoLat to tokyoLng, "en", radiusKm = 5.0)
        assertFalse(tokyoRes.hasResolvedCenter)
        assertNull(tokyoRes.centerLat)
        assertNull(tokyoRes.centerLng)
        assertEquals(LocationResolutionIssue.OUTSIDE_EGYPT, tokyoRes.locationIssue)
        assertTrue(tokyoRes.restaurants.isEmpty())

        val londonRes = repo.loadRestaurants(null, londonLat to londonLng, "en", radiusKm = 5.0)
        assertFalse(londonRes.hasResolvedCenter)
        assertNull(londonRes.centerLat)
        assertNull(londonRes.centerLng)
        assertEquals(LocationResolutionIssue.OUTSIDE_EGYPT, londonRes.locationIssue)
        assertTrue(londonRes.restaurants.isEmpty())
    }

    @Test
    fun `reverse geocode failure does not invent or substitute sample area names`() = runTest {
        val nullReverseLocationService = object : DeviceLocationService {
            override fun hasLocationPermission(): Boolean = true
            override fun hasFineLocationPermission(): Boolean = true
            override suspend fun getCurrentCoordinates(forceFresh: Boolean): DeviceLocationResult =
                DeviceLocationResult.Success(obourLat, obourLng, 10f, false)
            override suspend fun reverseGeocodeAreaName(latitude: Double, longitude: Double, languageCode: String): String? = null
        }
        val nullReverseProvider = object : RestaurantSearchProvider {
            override fun hasConfiguredKey(): Boolean = true
            override suspend fun searchNearby(
                centerLat: Double,
                centerLng: Double,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult = RestaurantProviderResult.Success(
                restaurants = listOf(samplePlace("obour_1", "Obour Grill", 30.2300, 31.4800)),
                isDemoData = false,
                attributionText = GeoapifyRestaurantSearchProvider.GEOAPIFY_ATTRIBUTION
            )
            override suspend fun reverseGeocodeArea(
                latitude: Double,
                longitude: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): String? = null
            override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
        }

        val repo = RestaurantDiscoveryRepository(
            deviceLocationService = nullReverseLocationService,
            searchProvider = nullReverseProvider
        )
        // Even though coordinates are near Obour, reverse geocoding failure must NOT substitute "Obour City, Qalyubia"
        val res = repo.loadRestaurants(null, obourLat to obourLng, "en")
        assertTrue(res.hasResolvedCenter)
        assertEquals(obourLat, res.centerLat!!, 0.0001)
        assertEquals(obourLng, res.centerLng!!, 0.0001)
        assertNull(res.areaLabel)
        assertTrue(res.reverseGeocodeFailed)
        assertEquals(listOf("obour_1"), res.restaurants.map { it.id })
    }

    @Test
    fun `imprecise, denied, or unavailable location does not substitute California, Cairo, or Obour`() = runTest {
        val repo = RestaurantDiscoveryRepository(
            searchProvider = unusedSearchProvider()
        )

        val imprecise = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = obourLat to obourLng, // must still be blocked when marked imprecise
            languageCode = "en",
            locationImprecise = true,
            locationAccuracyMeters = 4500f
        )
        assertFalse(imprecise.hasResolvedCenter)
        assertEquals(LocationResolutionIssue.LOCATION_IMPRECISE, imprecise.locationIssue)
        assertEquals(4500f, imprecise.locationAccuracyMeters)
        assertTrue(imprecise.restaurants.isEmpty())

        val denied = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = null,
            languageCode = "en",
            permissionDenied = true
        )
        assertFalse(denied.hasResolvedCenter)
        assertNull(denied.centerLat)
        assertNull(denied.centerLng)
        assertEquals(LocationResolutionIssue.PERMISSION_DENIED, denied.locationIssue)
        assertTrue(denied.restaurants.isEmpty())

        val unavailable = repo.loadRestaurants(
            areaQuery = null,
            userCoordinates = null,
            languageCode = "ar",
            locationUnavailable = true
        )
        assertFalse(unavailable.hasResolvedCenter)
        assertEquals(LocationResolutionIssue.LOCATION_UNAVAILABLE, unavailable.locationIssue)
        assertTrue(unavailable.restaurants.isEmpty())
    }

    @Test
    fun `demo catalog around Obour returns empty within 5-20 km instead of faking Zamalek nearby`() = runTest {
        val repo = RestaurantDiscoveryRepository(
            demoDataSource = DemoEgyptRestaurantDataSource()
        )

        val obour5km = repo.loadRestaurants(
            areaQuery = "Obour",
            userCoordinates = null,
            languageCode = "en",
            radiusKm = 5.0,
            useDemoCatalog = true
        )
        assertTrue(obour5km.isUsingDemoData)
        assertTrue(obour5km.hasResolvedCenter)
        assertEquals(obourLat, obour5km.centerLat!!, 0.0001)
        assertEquals("Obour City, Qalyubia", obour5km.areaLabel)
        assertTrue(obour5km.restaurants.isEmpty())

        val obour35km = repo.loadRestaurants(
            areaQuery = "Obour",
            userCoordinates = null,
            languageCode = "en",
            radiusKm = 35.0,
            useDemoCatalog = true
        )
        assertTrue(obour35km.restaurants.isNotEmpty())
        assertTrue(obour35km.restaurants.all { (it.distanceKm ?: 99.0) <= 35.0 })
    }

    @Test
    fun `missing api key and quota exceeded return provider error and never substitute demo results`() = runTest {
        val missingKeyProvider = object : RestaurantSearchProvider {
            override fun hasConfiguredKey(): Boolean = false
            override suspend fun searchNearby(
                centerLat: Double,
                centerLng: Double,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult = RestaurantProviderResult.MissingApiKey("No key", "لا يوجد مفتاح")
            override suspend fun reverseGeocodeArea(latitude: Double, longitude: Double, languageCode: String, forceRefresh: Boolean): String? = null
            override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
        }
        val missingRepo = RestaurantDiscoveryRepository(searchProvider = missingKeyProvider)
        val missingRes = missingRepo.loadRestaurants("Obour", null, "en")
        assertEquals(ProviderIssue.MISSING_API_KEY, missingRes.providerIssue)
        assertTrue(missingRes.restaurants.isEmpty())
        assertFalse(missingRes.isUsingDemoData)

        val quotaProvider = object : RestaurantSearchProvider {
            override fun hasConfiguredKey(): Boolean = true
            override suspend fun searchNearby(
                centerLat: Double,
                centerLng: Double,
                radiusKm: Double,
                languageCode: String,
                forceRefresh: Boolean
            ): RestaurantProviderResult = RestaurantProviderResult.QuotaExceeded("Quota reached", "انتهت الحصة")
            override suspend fun reverseGeocodeArea(latitude: Double, longitude: Double, languageCode: String, forceRefresh: Boolean): String? = null
            override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
        }
        val quotaRepo = RestaurantDiscoveryRepository(searchProvider = quotaProvider)
        val quotaRes = quotaRepo.loadRestaurants("Obour", null, "en")
        assertEquals(ProviderIssue.QUOTA_EXCEEDED, quotaRes.providerIssue)
        assertTrue(quotaRes.restaurants.isEmpty())
        assertFalse(quotaRes.isUsingDemoData)
    }

    @Test
    fun `NearbyDistanceFilter drops places without coordinates and computes exact Haversine distance`() {
        val places = listOf(
            samplePlace("zero", "Zero Null Island", 0.0, 0.0),
            samplePlace("missing", "No Coordinates", null, 31.48),
            samplePlace("valid_near", "Near Obour", 30.2300, 31.4800),
            samplePlace("valid_far", "Maadi Far", 29.9602, 31.2569)
        )
        val filtered = NearbyDistanceFilter.filterAndSort(places, obourLat, obourLng, 5.0)
        assertEquals(listOf("valid_near"), filtered.map { it.id })
        assertTrue((filtered.first().distanceKm ?: 9.9) < 1.0)
    }

    @Test
    fun `repository works with a swapped custom RestaurantDataSource without changing map UI`() = runTest {
        val customSource = object : RestaurantDataSource {
            override val isDemoDataset: Boolean = false
            override fun getSupportedAreas(): List<EgyptArea> = listOf(
                EgyptArea("dokki", "Dokki, Giza", "الدقي، الجيزة", 30.0385, 31.2119)
            )

            override suspend fun getRestaurants(
                areaQuery: String?,
                centerLat: Double,
                centerLng: Double
            ): List<Restaurant> = listOf(
                Restaurant(
                    id = "hosted_1",
                    nameEn = "Nile Hosted Bistro",
                    nameAr = "بيسترو النيل",
                    cuisineEn = "Mediterranean",
                    cuisineAr = "متوسطي",
                    neighborhoodEn = "Dokki",
                    neighborhoodAr = "الدقي",
                    cityEn = "Giza",
                    cityAr = "الجيزة",
                    addressEn = "Dokki, Giza",
                    addressAr = "الدقي، الجيزة",
                    latitude = 30.0390,
                    longitude = 31.2125,
                    distanceKm = GeoDistance.haversineKm(centerLat, centerLng, 30.0390, 31.2125),
                    priceTier = PriceTier.MODERATE,
                    typicalMealMinEgp = 180,
                    typicalMealMaxEgp = 320,
                    openStatus = OpenStatus.OPEN,
                    hoursEn = "9:00 AM - 11:00 PM",
                    hoursAr = "٩:٠٠ ص - ١١:٠٠ م",
                    dietarySupport = emptySet(),
                    menuItems = emptyList(),
                    provenance = DataProvenance.VERIFIED_RESTAURANT
                )
            )
        }

        val repo = RestaurantDiscoveryRepository(customDataSource = customSource)
        val result = repo.loadRestaurants("Dokki", null, "en", radiusKm = 5.0)

        assertFalse(result.isUsingDemoData)
        assertEquals(DiscoverySourceMode.CUSTOM_PROVIDER, result.sourceMode)
        assertEquals(1, result.restaurants.size)
        assertEquals("hosted_1", result.restaurants.first().id)
    }

    @Test
    fun `osm tile config includes OpenStreetMap attribution and radius zoom scales smoothly`() {
        val config = OsmTileConfig()
        val styleJson = config.buildStyleJson()

        assertTrue(styleJson.contains("https://tile.openstreetmap.org/{z}/{x}/{y}.png"))
        assertTrue(styleJson.contains("\"tileSize\": 256"))
        assertTrue(styleJson.contains("© OpenStreetMap contributors"))
        assertTrue(zoomForRadiusKm(5.0) > zoomForRadiusKm(10.0))
        assertTrue(zoomForRadiusKm(10.0) > zoomForRadiusKm(20.0))
        assertTrue(zoomForRadiusKm(20.0) > zoomForRadiusKm(35.0))
    }

    private fun samplePlace(id: String, name: String, lat: Double?, lng: Double?): Restaurant = Restaurant(
        id = id,
        nameEn = name,
        nameAr = name,
        cuisineEn = "Grill",
        cuisineAr = "مشويات",
        neighborhoodEn = "Obour",
        neighborhoodAr = "العبور",
        cityEn = "Qalyubia",
        cityAr = "القليوبية",
        addressEn = name,
        addressAr = name,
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
        provenance = DataProvenance.GEOAPIFY_OSM
    )

    private fun unusedSearchProvider(): RestaurantSearchProvider = object : RestaurantSearchProvider {
        override fun hasConfiguredKey(): Boolean = false
        override suspend fun searchNearby(
            centerLat: Double,
            centerLng: Double,
            radiusKm: Double,
            languageCode: String,
            forceRefresh: Boolean
        ): RestaurantProviderResult = throw AssertionError("Provider should not be queried without resolved coordinates")

        override suspend fun reverseGeocodeArea(latitude: Double, longitude: Double, languageCode: String, forceRefresh: Boolean): String? = null
        override suspend fun forwardGeocodeArea(query: String, languageCode: String): EgyptArea? = null
    }
}
