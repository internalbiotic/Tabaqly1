package com.example.data.restaurants

import com.example.data.location.DeviceLocationResult
import com.example.data.location.DeviceLocationService
import com.example.data.model.EgyptArea
import com.example.data.model.Restaurant
import com.example.data.sample.EgyptSampleData
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Decoupled restaurant data source interface for local/demo or custom hosted datasets.
 * Kept independent of MapLibre map rendering.
 */
interface RestaurantDataSource {
    val isDemoDataset: Boolean
    fun getSupportedAreas(): List<EgyptArea>
    suspend fun getRestaurants(
        areaQuery: String?,
        centerLat: Double,
        centerLng: Double
    ): List<Restaurant>
}

enum class DiscoverySourceMode {
    LIVE_GEOAPIFY,
    DEMO_CATALOG,
    CUSTOM_PROVIDER
}

enum class LocationResolutionIssue {
    NONE,
    PERMISSION_NEEDED,
    PERMISSION_DENIED,
    LOCATION_UNAVAILABLE,
    LOCATION_IMPRECISE,
    OUTSIDE_EGYPT,
    AREA_NOT_FOUND
}

enum class ProviderIssue {
    MISSING_API_KEY,
    QUOTA_EXCEEDED,
    NETWORK_OR_API_ERROR
}

data class DiscoveryLoadResult(
    val restaurants: List<Restaurant>,
    val isUsingDemoData: Boolean,
    val sourceMode: DiscoverySourceMode = if (isUsingDemoData) DiscoverySourceMode.DEMO_CATALOG else DiscoverySourceMode.LIVE_GEOAPIFY,
    val centerLat: Double?,
    val centerLng: Double?,
    val radiusKm: Double = RestaurantDiscoveryRepository.DEFAULT_RADIUS_KM,
    val areaLabel: String?,
    val reverseGeocodeFailed: Boolean = false,
    val matchedArea: EgyptArea? = null,
    val locationIssue: LocationResolutionIssue = LocationResolutionIssue.NONE,
    val locationAccuracyMeters: Float? = null,
    val providerIssue: ProviderIssue? = null,
    val errorMessage: String? = null,
    val attributionText: String? = null,
    val textQuery: String? = null,
    val noMatchesInEgypt: Boolean = false
) {
    val hasResolvedCenter: Boolean
        get() = centerLat != null && centerLng != null &&
            centerLat.isFinite() && centerLng.isFinite()
}

/**
 * Demo dataset source backed by EgyptSampleData.
 * Always marked isDemoDataset = true; never invents nearby results outside the radius or outside Egypt.
 */
class DemoEgyptRestaurantDataSource : RestaurantDataSource {

    override val isDemoDataset: Boolean = true

    override fun getSupportedAreas(): List<EgyptArea> = EgyptSampleData.egyptAreas

    override suspend fun getRestaurants(
        areaQuery: String?,
        centerLat: Double,
        centerLng: Double
    ): List<Restaurant> {
        if (!EgyptGeoFilter.isWithinEgyptBounds(centerLat, centerLng)) {
            return emptyList()
        }
        // Compute straight-line distances from the active search center; caller enforces radius filter.
        return EgyptSampleData.restaurants
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it, requireCoordinates = true) }
            .map { restaurant ->
                val dist = GeoDistance.haversineKm(
                    centerLat,
                    centerLng,
                    restaurant.latitude!!,
                    restaurant.longitude!!
                )
                restaurant.copy(distanceKm = dist)
            }
            .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
    }
}

object NearbyDistanceFilter {
    /**
     * Enforces Egypt-only coordinate presence, recalculates straight-line Haversine distance
     * from the exact search/map center, removes places outside radiusKm or outside Egypt,
     * and sorts nearest-first.
     */
    fun filterAndSort(
        restaurants: List<Restaurant>,
        centerLat: Double,
        centerLng: Double,
        radiusKm: Double
    ): List<Restaurant> {
        if (!EgyptGeoFilter.isWithinEgyptBounds(centerLat, centerLng)) {
            return emptyList()
        }
        return restaurants
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it, requireCoordinates = true) }
            .map { restaurant ->
                val dist = GeoDistance.haversineKm(
                    centerLat,
                    centerLng,
                    restaurant.latitude!!,
                    restaurant.longitude!!
                )
                restaurant.copy(distanceKm = dist)
            }
            .filter { (it.distanceKm ?: Double.MAX_VALUE) <= radiusKm }
            .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
    }
}

class RestaurantDiscoveryRepository(
    private val deviceLocationService: DeviceLocationService? = null,
    private val searchProvider: RestaurantSearchProvider = GeoapifyRestaurantSearchProvider(),
    private val customDataSource: RestaurantDataSource? = null,
    private val demoDataSource: RestaurantDataSource = DemoEgyptRestaurantDataSource()
) {

    fun supportedAreas(): List<EgyptArea> =
        (customDataSource ?: demoDataSource).getSupportedAreas()

    fun hasLocationPermission(): Boolean =
        deviceLocationService?.hasLocationPermission() ?: false

    suspend fun getActualDeviceLocation(forceFresh: Boolean = true): DeviceLocationResult {
        val service = deviceLocationService ?: return DeviceLocationResult.Unavailable
        return service.getCurrentCoordinates(forceFresh = forceFresh)
    }

    suspend fun loadRestaurants(
        areaQuery: String?,
        userCoordinates: Pair<Double, Double>?,
        languageCode: String,
        radiusKm: Double = DEFAULT_RADIUS_KM,
        permissionDenied: Boolean = false,
        locationUnavailable: Boolean = false,
        locationImprecise: Boolean = false,
        locationAccuracyMeters: Float? = null,
        useDemoCatalog: Boolean = false,
        forceRefresh: Boolean = false,
        localRestaurants: List<Restaurant> = emptyList(),
        referenceEgyptianCoordinates: Pair<Double, Double>? = null
    ): DiscoveryLoadResult {
        val trimmedQuery = areaQuery?.trim().orEmpty()
        val egyptLocalRestaurants = localRestaurants.filter { EgyptGeoFilter.isRestaurantInEgypt(it) }
        val validEgyptRefCenter = when {
            userCoordinates != null &&
                !locationImprecise &&
                EgyptGeoFilter.isWithinEgyptBounds(userCoordinates.first, userCoordinates.second) ->
                userCoordinates
            referenceEgyptianCoordinates != null &&
                EgyptGeoFilter.isWithinEgyptBounds(
                    referenceEgyptianCoordinates.first,
                    referenceEgyptianCoordinates.second
                ) ->
                referenceEgyptianCoordinates
            else -> null
        }

        // 1. Resolve search center or Egypt restaurant text query.
        // Never run worldwide searches and never silently substitute a location outside Egypt.
        var matchedArea: EgyptArea? = null
        val centerLat: Double?
        val centerLng: Double?
        var resolvedAreaLabel: String? = null
        var reverseGeocodeFailed = false

        if (trimmedQuery.isNotBlank()) {
            if (EgyptGeoFilter.isExplicitlyNonEgyptQuery(trimmedQuery)) {
                return DiscoveryLoadResult(
                    restaurants = emptyList(),
                    isUsingDemoData = useDemoCatalog,
                    sourceMode = resolveMode(useDemoCatalog),
                    centerLat = validEgyptRefCenter?.first,
                    centerLng = validEgyptRefCenter?.second,
                    radiusKm = radiusKm,
                    areaLabel = trimmedQuery,
                    matchedArea = null,
                    locationIssue = LocationResolutionIssue.NONE,
                    textQuery = trimmedQuery,
                    noMatchesInEgypt = true
                )
            }

            val exactAreaMatch = findExactAreaByQuery(trimmedQuery)
            val strongRestaurantMatch = egyptLocalRestaurants.any {
                RestaurantSearchRanker.scoreRestaurantMatch(trimmedQuery, it) >= 900
            } || (useDemoCatalog && EgyptSampleData.restaurants.any {
                RestaurantSearchRanker.scoreRestaurantMatch(trimmedQuery, it) >= 900
            })

            matchedArea = when {
                exactAreaMatch != null -> exactAreaMatch
                strongRestaurantMatch -> null
                else -> findAreaByQuery(trimmedQuery)
                    ?: if (!useDemoCatalog && customDataSource == null) {
                        searchProvider.forwardGeocodeArea(trimmedQuery, languageCode)
                    } else {
                        null
                    }
            }

            if (matchedArea != null && !EgyptGeoFilter.isWithinEgyptBounds(matchedArea.latitude, matchedArea.longitude)) {
                matchedArea = null
            }

            if (matchedArea == null) {
                return executeEgyptTextSearch(
                    query = trimmedQuery,
                    refCenter = validEgyptRefCenter,
                    radiusKm = radiusKm,
                    languageCode = languageCode,
                    useDemoCatalog = useDemoCatalog,
                    forceRefresh = forceRefresh,
                    egyptLocalRestaurants = egyptLocalRestaurants
                )
            }
            centerLat = matchedArea.latitude
            centerLng = matchedArea.longitude
            resolvedAreaLabel = matchedArea.localizedName(languageCode == "ar")
        } else if (userCoordinates != null && !locationImprecise) {
            if (!EgyptGeoFilter.isWithinEgyptBounds(userCoordinates.first, userCoordinates.second)) {
                return DiscoveryLoadResult(
                    restaurants = emptyList(),
                    isUsingDemoData = useDemoCatalog,
                    sourceMode = resolveMode(useDemoCatalog),
                    centerLat = null,
                    centerLng = null,
                    radiusKm = radiusKm,
                    areaLabel = null,
                    matchedArea = null,
                    locationIssue = LocationResolutionIssue.OUTSIDE_EGYPT
                )
            }
            centerLat = userCoordinates.first
            centerLng = userCoordinates.second
            resolvedAreaLabel = resolveCurrentAreaLabel(centerLat, centerLng, languageCode, forceRefresh)
            reverseGeocodeFailed = resolvedAreaLabel.isNullOrBlank()
        } else {
            val issue = when {
                permissionDenied -> LocationResolutionIssue.PERMISSION_DENIED
                locationImprecise -> LocationResolutionIssue.LOCATION_IMPRECISE
                locationUnavailable -> LocationResolutionIssue.LOCATION_UNAVAILABLE
                else -> LocationResolutionIssue.PERMISSION_NEEDED
            }
            return DiscoveryLoadResult(
                restaurants = emptyList(),
                isUsingDemoData = useDemoCatalog,
                sourceMode = resolveMode(useDemoCatalog),
                centerLat = null,
                centerLng = null,
                radiusKm = radiusKm,
                areaLabel = null,
                matchedArea = null,
                locationIssue = issue,
                locationAccuracyMeters = locationAccuracyMeters
            )
        }

        // 2. Query the selected provider around Egyptian coordinates (centerLat, centerLng)
        if (customDataSource != null) {
            val raw = customDataSource.getRestaurants(
                areaQuery = trimmedQuery.ifBlank { null },
                centerLat = centerLat,
                centerLng = centerLng
            )
            val filtered = NearbyDistanceFilter.filterAndSort(raw, centerLat, centerLng, radiusKm)
            return DiscoveryLoadResult(
                restaurants = filtered,
                isUsingDemoData = customDataSource.isDemoDataset,
                sourceMode = if (customDataSource.isDemoDataset) {
                    DiscoverySourceMode.DEMO_CATALOG
                } else {
                    DiscoverySourceMode.CUSTOM_PROVIDER
                },
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                areaLabel = resolvedAreaLabel,
                reverseGeocodeFailed = reverseGeocodeFailed,
                matchedArea = matchedArea
            )
        }

        if (useDemoCatalog) {
            val raw = demoDataSource.getRestaurants(
                areaQuery = trimmedQuery.ifBlank { null },
                centerLat = centerLat,
                centerLng = centerLng
            )
            val filtered = NearbyDistanceFilter.filterAndSort(raw, centerLat, centerLng, radiusKm)
            return DiscoveryLoadResult(
                restaurants = filtered,
                isUsingDemoData = true,
                sourceMode = DiscoverySourceMode.DEMO_CATALOG,
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                areaLabel = resolvedAreaLabel,
                reverseGeocodeFailed = reverseGeocodeFailed,
                matchedArea = matchedArea
            )
        }

        // 3. Default live provider: Geoapify free-plan Places API (restricted to Egypt)
        return when (
            val providerRes = searchProvider.searchNearby(
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                languageCode = languageCode,
                forceRefresh = forceRefresh
            )
        ) {
            is RestaurantProviderResult.Success -> {
                val filtered = NearbyDistanceFilter.filterAndSort(
                    restaurants = providerRes.restaurants,
                    centerLat = centerLat,
                    centerLng = centerLng,
                    radiusKm = radiusKm
                )
                DiscoveryLoadResult(
                    restaurants = filtered,
                    isUsingDemoData = providerRes.isDemoData,
                    sourceMode = DiscoverySourceMode.LIVE_GEOAPIFY,
                    centerLat = centerLat,
                    centerLng = centerLng,
                    radiusKm = radiusKm,
                    areaLabel = resolvedAreaLabel,
                    reverseGeocodeFailed = reverseGeocodeFailed,
                    matchedArea = matchedArea,
                    attributionText = providerRes.attributionText
                )
            }

            is RestaurantProviderResult.MissingApiKey -> DiscoveryLoadResult(
                restaurants = emptyList(),
                isUsingDemoData = false,
                sourceMode = DiscoverySourceMode.LIVE_GEOAPIFY,
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                areaLabel = resolvedAreaLabel,
                matchedArea = matchedArea,
                providerIssue = ProviderIssue.MISSING_API_KEY,
                errorMessage = if (languageCode == "ar") providerRes.messageAr else providerRes.messageEn
            )

            is RestaurantProviderResult.QuotaExceeded -> DiscoveryLoadResult(
                restaurants = emptyList(),
                isUsingDemoData = false,
                sourceMode = DiscoverySourceMode.LIVE_GEOAPIFY,
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                areaLabel = resolvedAreaLabel,
                matchedArea = matchedArea,
                providerIssue = ProviderIssue.QUOTA_EXCEEDED,
                errorMessage = if (languageCode == "ar") providerRes.messageAr else providerRes.messageEn
            )

            is RestaurantProviderResult.NetworkOrApiError -> DiscoveryLoadResult(
                restaurants = emptyList(),
                isUsingDemoData = false,
                sourceMode = DiscoverySourceMode.LIVE_GEOAPIFY,
                centerLat = centerLat,
                centerLng = centerLng,
                radiusKm = radiusKm,
                areaLabel = resolvedAreaLabel,
                matchedArea = matchedArea,
                providerIssue = ProviderIssue.NETWORK_OR_API_ERROR,
                errorMessage = if (languageCode == "ar") providerRes.messageAr else providerRes.messageEn
            )
        }
    }

    private suspend fun executeEgyptTextSearch(
        query: String,
        refCenter: Pair<Double, Double>?,
        radiusKm: Double,
        languageCode: String,
        useDemoCatalog: Boolean,
        forceRefresh: Boolean,
        egyptLocalRestaurants: List<Restaurant>
    ): DiscoveryLoadResult {
        val customCandidates = if (customDataSource != null && refCenter != null) {
            customDataSource.getRestaurants(query, refCenter.first, refCenter.second)
        } else {
            emptyList()
        }

        val demoCandidates = if (useDemoCatalog) {
            EgyptSampleData.restaurants
        } else {
            emptyList()
        }

        val liveRes = if (!useDemoCatalog && customDataSource == null) {
            searchProvider.searchPlacesByName(
                nameQuery = query,
                centerLat = refCenter?.first,
                centerLng = refCenter?.second,
                radiusKm = radiusKm,
                languageCode = languageCode,
                forceRefresh = forceRefresh
            )
        } else {
            null
        }

        val livePlaces = (liveRes as? RestaurantProviderResult.Success)?.restaurants.orEmpty()
        val combinedCandidates = (livePlaces + egyptLocalRestaurants + customCandidates + demoCandidates)
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it) }
            .distinctBy { it.id }

        val ranked = RestaurantSearchRanker.rankRestaurants(
            query = query,
            candidates = combinedCandidates,
            referenceCenter = refCenter,
            radiusKm = radiusKm
        )

        if (ranked.isNotEmpty()) {
            val mapLat = refCenter?.first ?: ranked.firstOrNull { it.hasValidCoordinates() }?.latitude
            val mapLng = refCenter?.second ?: ranked.firstOrNull { it.hasValidCoordinates() }?.longitude
            return DiscoveryLoadResult(
                restaurants = ranked,
                isUsingDemoData = useDemoCatalog,
                sourceMode = resolveMode(useDemoCatalog),
                centerLat = mapLat,
                centerLng = mapLng,
                radiusKm = radiusKm,
                areaLabel = query,
                matchedArea = null,
                locationIssue = LocationResolutionIssue.NONE,
                attributionText = (liveRes as? RestaurantProviderResult.Success)?.attributionText,
                textQuery = query,
                noMatchesInEgypt = false
            )
        }

        val providerIssue = when (liveRes) {
            is RestaurantProviderResult.QuotaExceeded -> ProviderIssue.QUOTA_EXCEEDED
            is RestaurantProviderResult.NetworkOrApiError -> ProviderIssue.NETWORK_OR_API_ERROR
            is RestaurantProviderResult.MissingApiKey ->
                if (egyptLocalRestaurants.isEmpty()) ProviderIssue.MISSING_API_KEY else null
            else -> null
        }

        return DiscoveryLoadResult(
            restaurants = emptyList(),
            isUsingDemoData = useDemoCatalog,
            sourceMode = resolveMode(useDemoCatalog),
            centerLat = refCenter?.first,
            centerLng = refCenter?.second,
            radiusKm = radiusKm,
            areaLabel = query,
            matchedArea = null,
            locationIssue = LocationResolutionIssue.NONE,
            providerIssue = providerIssue,
            errorMessage = when (liveRes) {
                is RestaurantProviderResult.QuotaExceeded ->
                    if (languageCode == "ar") liveRes.messageAr else liveRes.messageEn
                is RestaurantProviderResult.NetworkOrApiError ->
                    if (languageCode == "ar") liveRes.messageAr else liveRes.messageEn
                is RestaurantProviderResult.MissingApiKey ->
                    if (providerIssue != null) {
                        if (languageCode == "ar") liveRes.messageAr else liveRes.messageEn
                    } else null
                else -> null
            },
            textQuery = query,
            noMatchesInEgypt = providerIssue == null
        )
    }

    private fun resolveMode(useDemoCatalog: Boolean): DiscoverySourceMode = when {
        customDataSource != null -> if (customDataSource.isDemoDataset) {
            DiscoverySourceMode.DEMO_CATALOG
        } else {
            DiscoverySourceMode.CUSTOM_PROVIDER
        }
        useDemoCatalog -> DiscoverySourceMode.DEMO_CATALOG
        else -> DiscoverySourceMode.LIVE_GEOAPIFY
    }

    private suspend fun resolveCurrentAreaLabel(
        latitude: Double,
        longitude: Double,
        languageCode: String,
        forceRefresh: Boolean
    ): String? {
        if (!EgyptGeoFilter.isWithinEgyptBounds(latitude, longitude)) return null

        // 1. Try Geoapify reverse geocoding at the exact obtained Egyptian coordinates
        val geoapifyLabel = searchProvider.reverseGeocodeArea(latitude, longitude, languageCode, forceRefresh)
        if (!geoapifyLabel.isNullOrBlank()) {
            return geoapifyLabel
        }

        // 2. Try Android platform Geocoder at the exact obtained Egyptian coordinates
        val androidLabel = deviceLocationService?.reverseGeocodeAreaName(latitude, longitude, languageCode)
        if (!androidLabel.isNullOrBlank()) {
            return androidLabel
        }

        // 3. Reverse geocoding failed — return null rather than inventing or substituting a location name
        return null
    }

    private fun findExactAreaByQuery(query: String?): EgyptArea? {
        if (query.isNullOrBlank()) return null
        val q = query.trim().lowercase(Locale.ROOT)
        val normalized = q
            .replace("el ", "")
            .replace("al ", "")
            .replace("city", "")
            .trim()
        return supportedAreas().firstOrNull { area ->
            val enLower = area.nameEn.lowercase(Locale.ROOT)
            val enPrimary = enLower.substringBefore(",").trim()
            val enPrimaryNorm = enPrimary.replace("el ", "").replace("al ", "").replace("city", "").trim()
            val arPrimary = area.nameAr.substringBefore("،").trim()
            area.id.equals(q, ignoreCase = true) ||
                enLower == q ||
                area.nameAr == q ||
                enPrimary == q ||
                enPrimaryNorm == normalized ||
                arPrimary == q
        }
    }

    fun findAreaByQuery(query: String?): EgyptArea? {
        if (query.isNullOrBlank()) return null
        findExactAreaByQuery(query)?.let { return it }

        val q = query.trim().lowercase(Locale.ROOT)
        val normalized = q
            .replace("el ", "")
            .replace("al ", "")
            .replace("city", "")
            .trim()
        val ignoredTokens = setOf("new", "old", "city", "area", "el", "al", "the", "of", "5th", "6th")
        val areas = supportedAreas()
        return areas.firstOrNull { area ->
            val enLower = area.nameEn.lowercase(Locale.ROOT)
            val enWords = enLower.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()
            enLower.contains(q) ||
                area.nameAr.contains(q) ||
                (normalized.length >= 4 && enLower.contains(normalized)) ||
                q.split(",", "،", " ").any { token ->
                    token.length >= 4 &&
                        token !in ignoredTokens &&
                        (token in enWords || area.nameAr.contains(token))
                }
        }
    }

    companion object {
        const val DEFAULT_RADIUS_KM = 5.0
        val EXPANDABLE_RADII_KM = listOf(5.0, 10.0, 20.0, 35.0)
    }
}

object GeoDistance {
    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return ((r * c) * 10.0).toInt() / 10.0
    }
}
