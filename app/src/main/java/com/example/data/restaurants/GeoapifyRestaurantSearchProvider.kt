package com.example.data.restaurants

import com.example.BuildConfig
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.EgyptArea
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

sealed interface RestaurantProviderResult {
    data class Success(
        val restaurants: List<Restaurant>,
        val isDemoData: Boolean,
        val attributionText: String? = null
    ) : RestaurantProviderResult

    data class MissingApiKey(
        val messageEn: String,
        val messageAr: String
    ) : RestaurantProviderResult

    data class QuotaExceeded(
        val messageEn: String,
        val messageAr: String
    ) : RestaurantProviderResult

    data class NetworkOrApiError(
        val messageEn: String,
        val messageAr: String
    ) : RestaurantProviderResult
}

/**
 * Decoupled restaurant search provider contract.
 * Completely independent of MapLibre map rendering so either provider can be swapped independently.
 */
interface RestaurantSearchProvider {
    fun hasConfiguredKey(): Boolean

    suspend fun searchNearby(
        centerLat: Double,
        centerLng: Double,
        radiusKm: Double,
        languageCode: String,
        forceRefresh: Boolean = false
    ): RestaurantProviderResult

    suspend fun searchPlacesByName(
        nameQuery: String,
        centerLat: Double?,
        centerLng: Double?,
        radiusKm: Double,
        languageCode: String,
        forceRefresh: Boolean = false
    ): RestaurantProviderResult = RestaurantProviderResult.Success(
        restaurants = emptyList(),
        isDemoData = false,
        attributionText = null
    )

    suspend fun reverseGeocodeArea(
        latitude: Double,
        longitude: Double,
        languageCode: String,
        forceRefresh: Boolean = false
    ): String?

    suspend fun forwardGeocodeArea(
        query: String,
        languageCode: String
    ): EgyptArea?
}

/**
 * Geoapify Places API (free plan) + Geocoding API provider.
 * Strictly scoped to Egypt (countrycode:eg + Egypt bounding rect).
 * Uses configurable BuildConfig.GEOAPIFY_API_KEY (never hardcoded in source code),
 * caches responses briefly to respect daily free-plan credits, and enforces attribution.
 */
class GeoapifyRestaurantSearchProvider(
    private val apiKeyProvider: () -> String = { BuildConfig.GEOAPIFY_API_KEY },
    private val httpClient: OkHttpClient = defaultHttpClient()
) : RestaurantSearchProvider {

    private data class CachedPlacesEntry(
        val createdAtMs: Long,
        val restaurants: List<Restaurant>
    )

    private val placesCache = ConcurrentHashMap<String, CachedPlacesEntry>()
    private val reverseGeoCache = ConcurrentHashMap<String, String>()
    private val forwardGeoCache = ConcurrentHashMap<String, EgyptArea>()

    private fun configuredApiKey(): String? {
        val key = apiKeyProvider().trim()
        if (key.isBlank() ||
            key.equals(PLACEHOLDER_KEY, ignoreCase = true) ||
            key.startsWith("YOUR_", ignoreCase = true)
        ) {
            return null
        }
        return key
    }

    override fun hasConfiguredKey(): Boolean = configuredApiKey() != null

    override suspend fun searchNearby(
        centerLat: Double,
        centerLng: Double,
        radiusKm: Double,
        languageCode: String,
        forceRefresh: Boolean
    ): RestaurantProviderResult = withContext(Dispatchers.IO) {
        if (!EgyptGeoFilter.isWithinEgyptBounds(centerLat, centerLng)) {
            return@withContext RestaurantProviderResult.Success(
                restaurants = emptyList(),
                isDemoData = false,
                attributionText = GEOAPIFY_ATTRIBUTION
            )
        }

        val apiKey = configuredApiKey()
            ?: return@withContext RestaurantProviderResult.MissingApiKey(
                messageEn = "Live restaurant search requires a Geoapify API key in the AI Studio Secrets panel (GEOAPIFY_API_KEY).",
                messageAr = "يتطلب البحث المباشر عن المطاعم إضافة مفتاح Geoapify في لوحة الأسرار في AI Studio (GEOAPIFY_API_KEY)."
            )

        val safeLang = if (languageCode == "ar") "ar" else "en"
        val radiusMeters = (radiusKm * 1000.0).roundToInt().coerceIn(500, 50_000)
        val cacheKey = String.format(
            Locale.US,
            "nearby:%.3f,%.3f:%d:%s",
            centerLat,
            centerLng,
            radiusMeters,
            safeLang
        )

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            placesCache[cacheKey]?.let { cached ->
                if (now - cached.createdAtMs <= CACHE_TTL_MS) {
                    return@withContext RestaurantProviderResult.Success(
                        restaurants = cached.restaurants,
                        isDemoData = false,
                        attributionText = GEOAPIFY_ATTRIBUTION
                    )
                }
            }
        }

        val url = String.format(
            Locale.US,
            "https://api.geoapify.com/v2/places?categories=%s&filter=circle:%.6f,%.6f,%d%%7C%s&bias=proximity:%.6f,%.6f&limit=40&lang=%s&apiKey=%s",
            PLACES_CATEGORIES,
            centerLng,
            centerLat,
            radiusMeters,
            EgyptGeoFilter.EGYPT_COUNTRY_FILTER,
            centerLng,
            centerLat,
            safeLang,
            URLEncoder.encode(apiKey, "UTF-8")
        )

        executePlacesRequest(url, cacheKey, now)
    }

    override suspend fun searchPlacesByName(
        nameQuery: String,
        centerLat: Double?,
        centerLng: Double?,
        radiusKm: Double,
        languageCode: String,
        forceRefresh: Boolean
    ): RestaurantProviderResult = withContext(Dispatchers.IO) {
        val clean = nameQuery.trim()
        if (clean.isBlank() || EgyptGeoFilter.isExplicitlyNonEgyptQuery(clean)) {
            return@withContext RestaurantProviderResult.Success(
                restaurants = emptyList(),
                isDemoData = false,
                attributionText = GEOAPIFY_ATTRIBUTION
            )
        }

        val apiKey = configuredApiKey()
            ?: return@withContext RestaurantProviderResult.MissingApiKey(
                messageEn = "Live restaurant search requires a Geoapify API key in the AI Studio Secrets panel (GEOAPIFY_API_KEY).",
                messageAr = "يتطلب البحث المباشر عن المطاعم إضافة مفتاح Geoapify في لوحة الأسرار في AI Studio (GEOAPIFY_API_KEY)."
            )

        val safeLang = if (languageCode == "ar") "ar" else "en"
        val hasValidCenter = centerLat != null && centerLng != null &&
            EgyptGeoFilter.isWithinEgyptBounds(centerLat, centerLng)
        val cacheKey = String.format(
            Locale.US,
            "name:%s:%s:%s:%s",
            clean.lowercase(Locale.ROOT),
            if (hasValidCenter) String.format(Locale.US, "%.2f", centerLat) else "none",
            if (hasValidCenter) String.format(Locale.US, "%.2f", centerLng) else "none",
            safeLang
        )

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            placesCache[cacheKey]?.let { cached ->
                if (now - cached.createdAtMs <= CACHE_TTL_MS) {
                    return@withContext RestaurantProviderResult.Success(
                        restaurants = cached.restaurants,
                        isDemoData = false,
                        attributionText = GEOAPIFY_ATTRIBUTION
                    )
                }
            }
        }

        val biasParam = if (hasValidCenter) {
            String.format(Locale.US, "&bias=proximity:%.6f,%.6f", centerLng, centerLat)
        } else {
            ""
        }

        val url = String.format(
            Locale.US,
            "https://api.geoapify.com/v2/places?categories=%s&name=%s&filter=%s%%7C%s%s&limit=30&lang=%s&apiKey=%s",
            PLACES_CATEGORIES,
            URLEncoder.encode(clean, "UTF-8"),
            EgyptGeoFilter.EGYPT_RECT_FILTER,
            EgyptGeoFilter.EGYPT_COUNTRY_FILTER,
            biasParam,
            safeLang,
            URLEncoder.encode(apiKey, "UTF-8")
        )

        executePlacesRequest(url, cacheKey, now)
    }

    private fun executePlacesRequest(
        url: String,
        cacheKey: String,
        now: Long
    ): RestaurantProviderResult {
        val request = Request.Builder().url(url).get().build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (response.code == 429 || response.code == 402 ||
                    bodyStr.contains("quota", ignoreCase = true) ||
                    bodyStr.contains("limit exceeded", ignoreCase = true) ||
                    bodyStr.contains("credits", ignoreCase = true)
                ) {
                    return@use RestaurantProviderResult.QuotaExceeded(
                        messageEn = "Geoapify free-plan request quota was reached. Try another area or browse demo areas below.",
                        messageAr = "تم بلوغ الحد اليومي لخطة Geoapify المجانية. جرّب منطقة أخرى أو تصفح المناطق التجريبية أدناه."
                    )
                }
                if (response.code == 401 || response.code == 403) {
                    return@use RestaurantProviderResult.NetworkOrApiError(
                        messageEn = "Geoapify rejected the configured API key (HTTP ${response.code}). Check GEOAPIFY_API_KEY in Secrets.",
                        messageAr = "تم رفض مفتاح Geoapify المُعد (HTTP ${response.code}). تحقق من GEOAPIFY_API_KEY في الأسرار."
                    )
                }
                if (!response.isSuccessful) {
                    return@use RestaurantProviderResult.NetworkOrApiError(
                        messageEn = "Could not load nearby places from Geoapify (HTTP ${response.code}).",
                        messageAr = "تعذر تحميل الأماكن القريبة من Geoapify (HTTP ${response.code})."
                    )
                }

                val parsed = parseGeoapifyPlacesJson(bodyStr)
                if (placesCache.size >= MAX_CACHE_ENTRIES) {
                    placesCache.clear()
                }
                placesCache[cacheKey] = CachedPlacesEntry(now, parsed)

                RestaurantProviderResult.Success(
                    restaurants = parsed,
                    isDemoData = false,
                    attributionText = GEOAPIFY_ATTRIBUTION
                )
            }
        } catch (e: IOException) {
            RestaurantProviderResult.NetworkOrApiError(
                messageEn = "Network unavailable while reaching Geoapify. Check your connection or browse demo areas.",
                messageAr = "الاتصال بالشبكة غير متاح للوصول إلى Geoapify. تحقق من الاتصال أو تصفح المناطق التجريبية."
            )
        } catch (e: Exception) {
            RestaurantProviderResult.NetworkOrApiError(
                messageEn = "Unexpected error reading Geoapify nearby places: ${e.localizedMessage ?: "unknown"}",
                messageAr = "حدث خطأ غير متوقع أثناء قراءة الأماكن من Geoapify."
            )
        }
    }

    override suspend fun reverseGeocodeArea(
        latitude: Double,
        longitude: Double,
        languageCode: String,
        forceRefresh: Boolean
    ): String? = withContext(Dispatchers.IO) {
        if (!EgyptGeoFilter.isWithinEgyptBounds(latitude, longitude)) {
            return@withContext null
        }
        val apiKey = configuredApiKey() ?: return@withContext null
        val safeLang = if (languageCode == "ar") "ar" else "en"
        val cacheKey = String.format(Locale.US, "%.3f,%.3f:%s", latitude, longitude, safeLang)
        if (!forceRefresh) {
            reverseGeoCache[cacheKey]?.let { return@withContext it }
        }

        val url = String.format(
            Locale.US,
            "https://api.geoapify.com/v1/geocode/reverse?lat=%.6f&lon=%.6f&lang=%s&limit=1&apiKey=%s",
            latitude,
            longitude,
            safeLang,
            URLEncoder.encode(apiKey, "UTF-8")
        )
        return@withContext try {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val label = parseGeoapifyReverseAreaName(body)
                if (!label.isNullOrBlank()) {
                    if (reverseGeoCache.size >= MAX_CACHE_ENTRIES) reverseGeoCache.clear()
                    reverseGeoCache[cacheKey] = label
                }
                label
            }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun forwardGeocodeArea(
        query: String,
        languageCode: String
    ): EgyptArea? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank() || EgyptGeoFilter.isExplicitlyNonEgyptQuery(clean)) {
            return@withContext null
        }
        val apiKey = configuredApiKey() ?: return@withContext null
        val safeLang = if (languageCode == "ar") "ar" else "en"
        val cacheKey = "${clean.lowercase(Locale.ROOT)}:$safeLang"
        forwardGeoCache[cacheKey]?.let { return@withContext it }

        val url = String.format(
            Locale.US,
            "https://api.geoapify.com/v1/geocode/search?text=%s&filter=%s%%7C%s&limit=5&lang=%s&apiKey=%s",
            URLEncoder.encode(clean, "UTF-8"),
            EgyptGeoFilter.EGYPT_RECT_FILTER,
            EgyptGeoFilter.EGYPT_COUNTRY_FILTER,
            safeLang,
            URLEncoder.encode(apiKey, "UTF-8")
        )
        return@withContext try {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val area = parseGeoapifyGeocodeJson(body, fallbackId = clean.lowercase(Locale.ROOT).replace(" ", "_"))
                if (area != null) {
                    if (forwardGeoCache.size >= MAX_CACHE_ENTRIES) forwardGeoCache.clear()
                    forwardGeoCache[cacheKey] = area
                }
                area
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val PLACEHOLDER_KEY = "GEOAPIFY_API_KEY_DEFAULT_VALUE"
        const val GEOAPIFY_ATTRIBUTION = "Powered by Geoapify | © OpenStreetMap contributors"
        private const val PLACES_CATEGORIES =
            "catering.restaurant,catering.fast_food,catering.cafe,commercial.food_and_drink.bakery"
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CACHE_ENTRIES = 48

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "TabaqlyAndroid/1.0 (Geoapify Places Client)")
                    .build()
                chain.proceed(req)
            }
            .build()

        fun parseGeoapifyPlacesJson(jsonBody: String): List<Restaurant> {
            if (jsonBody.isBlank()) return emptyList()
            val root = JSONObject(jsonBody)
            val features = root.optJSONArray("features") ?: return emptyList()
            val results = mutableListOf<Restaurant>()

            for (i in 0 until features.length()) {
                val feature = features.optJSONObject(i) ?: continue
                val props = feature.optJSONObject("properties") ?: continue
                val raw = props.optJSONObject("datasource")?.optJSONObject("raw")

                val defaultName = props.optString("name").trim()
                val nameEn = raw?.optString("name:en")?.trim().orEmpty().ifBlank { defaultName }
                val nameAr = raw?.optString("name:ar")?.trim().orEmpty().ifBlank { defaultName }
                if (nameEn.isBlank() && nameAr.isBlank()) continue

                val coords = extractCoordinates(props, feature.optJSONObject("geometry")) ?: continue
                val lat = coords.first
                val lon = coords.second
                val countryCode = props.optString("country_code").trim()
                val countryName = props.optString("country").trim()
                if (!EgyptGeoFilter.isGeoapifyFeatureInEgypt(countryCode, countryName, lat, lon)) {
                    continue
                }

                val categories = buildList {
                    val arr = props.optJSONArray("categories")
                    if (arr != null) {
                        for (c in 0 until arr.length()) {
                            arr.optString(c)?.takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }

                val (cuisineEn, cuisineAr) = resolveCuisineLabels(
                    rawCuisine = raw?.optString("cuisine"),
                    categories = categories
                )

                val neighborhood = props.optString("neighbourhood").trim()
                    .ifBlank { props.optString("suburb").trim() }
                    .ifBlank { props.optString("district").trim() }
                    .ifBlank { props.optString("town").trim() }
                    .ifBlank { props.optString("village").trim() }
                    .ifBlank { props.optString("city").trim() }

                val city = props.optString("city").trim()
                    .ifBlank { props.optString("town").trim() }
                    .ifBlank { props.optString("state").trim() }
                    .ifBlank { props.optString("country").trim() }

                val formattedAddress = props.optString("formatted").trim().ifBlank {
                    listOf(
                        props.optString("address_line1").trim(),
                        props.optString("address_line2").trim()
                    ).filter { it.isNotBlank() }.joinToString(", ")
                }

                val dietarySupport = mutableSetOf<EatingStyle>()
                if (raw?.optString("diet:vegetarian")?.lowercase() in setOf("yes", "only")) {
                    dietarySupport += EatingStyle.VEGETARIAN
                }
                if (raw?.optString("diet:vegan")?.lowercase() in setOf("yes", "only")) {
                    dietarySupport += EatingStyle.VEGAN
                    dietarySupport += EatingStyle.VEGETARIAN
                }
                if (raw?.optString("diet:gluten_free")?.lowercase() in setOf("yes", "only")) {
                    dietarySupport += EatingStyle.GLUTEN_CONSCIOUS
                }

                val openingHours = raw?.optString("opening_hours")?.trim()?.takeIf { it.isNotBlank() }
                val phone = raw?.optString("phone")?.trim()
                    ?.ifBlank { raw.optString("contact:phone").trim() }
                    ?.takeIf { it.isNotBlank() }
                val website = raw?.optString("website")?.trim()
                    ?.ifBlank { raw.optString("contact:website").trim() }
                    ?.takeIf { it.isNotBlank() }

                val placeId = props.optString("place_id").trim()
                    .ifBlank { "geoapify_${i}_${nameEn.hashCode()}" }

                val priceTier = if (categories.any { it.contains("fast_food") || it.contains("cafe") }) {
                    PriceTier.BUDGET
                } else {
                    PriceTier.MODERATE
                }

                val restaurant = Restaurant(
                    id = "geo_$placeId",
                    nameEn = nameEn.ifBlank { nameAr },
                    nameAr = nameAr.ifBlank { nameEn },
                    cuisineEn = cuisineEn,
                    cuisineAr = cuisineAr,
                    neighborhoodEn = neighborhood,
                    neighborhoodAr = neighborhood,
                    cityEn = city,
                    cityAr = city,
                    addressEn = formattedAddress.ifBlank { "$neighborhood, $city" },
                    addressAr = formattedAddress.ifBlank { "$neighborhood، $city" },
                    latitude = lat,
                    longitude = lon,
                    distanceKm = null,
                    priceTier = priceTier,
                    typicalMealMinEgp = null,
                    typicalMealMaxEgp = null,
                    openStatus = OpenStatus.UNKNOWN,
                    hoursEn = openingHours,
                    hoursAr = openingHours,
                    phone = phone,
                    websiteUrl = website,
                    rating = null,
                    dietarySupport = dietarySupport,
                    menuItems = emptyList(),
                    provenance = DataProvenance.GEOAPIFY_OSM
                )
                if (EgyptGeoFilter.isRestaurantInEgypt(restaurant, requireCoordinates = true)) {
                    results += restaurant
                }
            }
            return results
        }

        fun parseGeoapifyReverseAreaName(jsonBody: String): String? {
            if (jsonBody.isBlank()) return null
            val root = JSONObject(jsonBody)
            val features = root.optJSONArray("features") ?: return null
            val first = features.optJSONObject(0) ?: return null
            val props = first.optJSONObject("properties") ?: return null
            val coords = extractCoordinates(props, first.optJSONObject("geometry"))
            val countryCode = props.optString("country_code").trim()
            val countryName = props.optString("country").trim()
            if (coords != null && !EgyptGeoFilter.isGeoapifyFeatureInEgypt(countryCode, countryName, coords.first, coords.second)) {
                return null
            }
            if (coords == null && EgyptGeoFilter.isCountryEgypt(countryCode, countryName) == false) {
                return null
            }

            val primary = props.optString("suburb").trim()
                .ifBlank { props.optString("neighbourhood").trim() }
                .ifBlank { props.optString("district").trim() }
                .ifBlank { props.optString("town").trim() }
                .ifBlank { props.optString("village").trim() }
                .ifBlank { props.optString("city").trim() }
                .ifBlank { props.optString("municipality").trim() }
                .ifBlank { props.optString("county").trim() }
            val secondary = props.optString("city").trim()
                .ifBlank { props.optString("state").trim() }
                .ifBlank { props.optString("country").trim() }
            return listOf(primary, secondary)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(", ")
                .takeIf { it.isNotBlank() }
        }

        fun parseGeoapifyGeocodeJson(jsonBody: String, fallbackId: String): EgyptArea? {
            if (jsonBody.isBlank()) return null
            val root = JSONObject(jsonBody)
            val features = root.optJSONArray("features") ?: return null
            for (i in 0 until features.length()) {
                val feature = features.optJSONObject(i) ?: continue
                val props = feature.optJSONObject("properties") ?: continue
                val coords = extractCoordinates(props, feature.optJSONObject("geometry")) ?: continue
                val countryCode = props.optString("country_code").trim()
                val countryName = props.optString("country").trim()
                if (!EgyptGeoFilter.isGeoapifyFeatureInEgypt(countryCode, countryName, coords.first, coords.second)) {
                    continue
                }
                val resultType = props.optString("result_type").trim().lowercase(Locale.ROOT)
                if (resultType in setOf("amenity", "poi", "building")) {
                    continue
                }
                val rank = props.optJSONObject("rank")
                val matchType = rank?.optString("match_type")?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val confidence = rank?.optDouble("confidence", 1.0) ?: 1.0
                if (matchType == "inner_part" && confidence < 0.6) {
                    continue
                }

                val label = props.optString("suburb").trim()
                    .ifBlank { props.optString("neighbourhood").trim() }
                    .ifBlank { props.optString("district").trim() }
                    .ifBlank { props.optString("town").trim() }
                    .ifBlank { props.optString("city").trim() }
                    .ifBlank { props.optString("state").trim() }
                    .ifBlank { props.optString("formatted").trim() }
                    .ifBlank { continue }
                val city = props.optString("city").trim()
                val display = if (city.isNotBlank() && !label.contains(city, ignoreCase = true)) {
                    "$label, $city"
                } else {
                    label
                }
                return EgyptArea(
                    id = fallbackId,
                    nameEn = display,
                    nameAr = display,
                    latitude = coords.first,
                    longitude = coords.second
                )
            }
            return null
        }

        private fun extractCoordinates(props: JSONObject, geometry: JSONObject?): Pair<Double, Double>? {
            val propLat = if (props.has("lat") && !props.isNull("lat")) props.optDouble("lat", Double.NaN) else Double.NaN
            val propLon = if (props.has("lon") && !props.isNull("lon")) props.optDouble("lon", Double.NaN) else Double.NaN
            val (lat, lon) = if (propLat.isFinite() && propLon.isFinite()) {
                propLat to propLon
            } else {
                val arr = geometry?.optJSONArray("coordinates")
                if (arr != null && arr.length() >= 2) {
                    arr.optDouble(1, Double.NaN) to arr.optDouble(0, Double.NaN)
                } else {
                    Double.NaN to Double.NaN
                }
            }
            if (!lat.isFinite() || !lon.isFinite()) return null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            if (lat == 0.0 && lon == 0.0) return null
            return lat to lon
        }

        private fun resolveCuisineLabels(rawCuisine: String?, categories: List<String>): Pair<String, String> {
            val cleaned = rawCuisine?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.split(";", ",")
                ?.map { it.trim().replace("_", " ") }
                ?.filter { it.isNotBlank() }
                ?.take(2)
                ?.joinToString(", ") { token ->
                    token.replaceFirstChar { ch -> ch.titlecase(Locale.getDefault()) }
                }
            if (!cleaned.isNullOrBlank()) {
                return cleaned to cleaned
            }
            return when {
                categories.any { it.contains("fast_food") } -> "Fast Food" to "وجبات سريعة"
                categories.any { it.contains("bakery") } -> "Bakery & Pastry" to "مخبوزات وحلويات"
                categories.any { it.contains("cafe") } -> "Cafe & Drinks" to "كافيه ومشروبات"
                else -> "Restaurant" to "مطعم"
            }
        }
    }
}
