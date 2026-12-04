package com.example.data.restaurants

import com.example.data.model.MenuItem
import com.example.data.model.Restaurant
import java.util.Locale
import kotlin.math.min

/**
 * Single source of truth enforcing Egypt-only geographic bounds and country metadata
 * across Geoapify API queries, local/scraped Apify menus, and search results.
 */
object EgyptGeoFilter {
    const val EGYPT_MIN_LAT = 21.9
    const val EGYPT_MAX_LAT = 31.8
    const val EGYPT_MIN_LNG = 24.6
    const val EGYPT_MAX_LNG = 37.0

    // Geoapify `rect` order: lon_min,lat_min,lon_max,lat_max
    const val EGYPT_RECT_FILTER = "rect:24.6,21.9,37.0,31.8"
    const val EGYPT_COUNTRY_FILTER = "countrycode:eg"

    private val EGYPT_COUNTRY_CODES = setOf("eg", "egy", "egypt")
    private val EGYPT_COUNTRY_NAMES = setOf(
        "egypt",
        "arab republic of egypt",
        "مصر",
        "جمهورية مصر العربية"
    )

    private val NON_EGYPT_PLACE_HINTS = setOf(
        "dubai", "uae", "united arab emirates", "abu dhabi", "sharjah",
        "india", "mumbai", "delhi", "bangalore", "chennai", "kolkata",
        "london", "uk", "united kingdom", "england",
        "paris", "france", "tokyo", "japan",
        "new york", "california", "usa", "united states",
        "riyadh", "jeddah", "saudi arabia", "ksa",
        "doha", "qatar", "kuwait", "bahrain", "muscat", "oman",
        "دبي", "الإمارات", "الهند", "لندن", "باريس", "طوكيو", "السعودية", "الرياض", "جدة"
    )

    fun isWithinEgyptBounds(lat: Double?, lng: Double?): Boolean {
        if (lat == null || lng == null) return false
        if (!lat.isFinite() || !lng.isFinite()) return false
        if (lat == 0.0 && lng == 0.0) return false
        return lat in EGYPT_MIN_LAT..EGYPT_MAX_LAT && lng in EGYPT_MIN_LNG..EGYPT_MAX_LNG
    }

    /**
     * Returns:
     * - `true` when metadata explicitly indicates Egypt
     * - `false` when metadata explicitly indicates a non-Egypt country
     * - `null` when both countryCode and countryName are absent/blank
     */
    fun isCountryEgypt(countryCode: String?, countryName: String?): Boolean? {
        val codeNorm = countryCode?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val nameNorm = countryName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (codeNorm.isBlank() && nameNorm.isBlank()) return null

        if (codeNorm.isNotBlank()) {
            if (codeNorm !in EGYPT_COUNTRY_CODES) return false
        }
        if (nameNorm.isNotBlank()) {
            val matchesEgypt = EGYPT_COUNTRY_NAMES.any { nameNorm == it || nameNorm.contains(it) }
            if (!matchesEgypt) return false
        }
        return true
    }

    fun isGeoapifyFeatureInEgypt(
        countryCode: String?,
        countryName: String?,
        lat: Double?,
        lng: Double?
    ): Boolean {
        if (!isWithinEgyptBounds(lat, lng)) return false
        return isCountryEgypt(countryCode, countryName) != false
    }

    /**
     * Validates scraped/local JSON records:
     * - Excludes any record whose country metadata or currency is non-Egypt
     * - Excludes any record whose coordinates are present and outside Egypt's bounds
     * - Excludes any record mentioning a known non-Egypt city/country in location text
     */
    fun isScrapedRecordAllowedInEgypt(
        countryCode: String?,
        countryName: String?,
        lat: Double?,
        lng: Double?,
        currency: String? = null,
        locationText: String? = null
    ): Boolean {
        val countryCheck = isCountryEgypt(countryCode, countryName)
        if (countryCheck == false) return false

        val currencyNorm = currency?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (currencyNorm.isNotBlank() && currencyNorm != "EGP") {
            return false
        }

        if (!locationText.isNullOrBlank()) {
            val locLower = locationText.lowercase(Locale.ROOT)
            if (NON_EGYPT_PLACE_HINTS.any { hint ->
                    Regex("(^|\\W)${Regex.escape(hint)}(\\W|$)").containsMatchIn(locLower)
                }
            ) {
                return false
            }
        }

        if (lat != null && lng != null) {
            return isWithinEgyptBounds(lat, lng)
        }
        return true
    }

    fun isRestaurantInEgypt(restaurant: Restaurant, requireCoordinates: Boolean = false): Boolean {
        if (restaurant.hasValidCoordinates()) {
            if (!isWithinEgyptBounds(restaurant.latitude, restaurant.longitude)) return false
        } else if (requireCoordinates) {
            return false
        }

        val locJoined = "${restaurant.cityEn} ${restaurant.addressEn} ${restaurant.neighborhoodEn}"
            .lowercase(Locale.ROOT)
        if (NON_EGYPT_PLACE_HINTS.any { hint ->
                Regex("(^|\\W)${Regex.escape(hint)}(\\W|$)").containsMatchIn(locJoined)
            }
        ) {
            return false
        }
        return true
    }

    fun isExplicitlyNonEgyptQuery(query: String): Boolean {
        val norm = ApifyRestaurantMenuParser.normalizeName(query)
        if (norm.isBlank()) return false
        return norm in NON_EGYPT_PLACE_HINTS
    }
}

/**
 * Relevance-first and proximity-aware text search ranker for Egyptian restaurants and dishes.
 * Ensures multi-word queries like "Bakery Khan" require strong matches on distinctive tokens
 * and never flood results with unrelated bakeries or distant partial matches.
 */
object RestaurantSearchRanker {

    private val STOP_WORDS = setOf(
        "the", "el", "al", "and", "of", "in", "at", "for", "by",
        "من", "في", "و", "ال", "على", "عن"
    )

    private val GENERIC_CATEGORY_WORDS = setOf(
        "restaurant", "restaurants", "cafe", "cafes", "coffee",
        "bakery", "bakeries", "pastry", "kitchen", "grill", "house",
        "corner", "shop", "store", "place", "bistro", "diner",
        "food", "eatery", "bar", "lounge", "sweet", "sweets",
        "مطعم", "كافيه", "مخبز", "مطبخ", "مشويات"
    )

    data class RankedRestaurant(
        val restaurant: Restaurant,
        val textScore: Int,
        val withinRadius: Boolean,
        val distanceKm: Double?
    )

    fun rankRestaurants(
        query: String,
        candidates: List<Restaurant>,
        referenceCenter: Pair<Double, Double>?,
        radiusKm: Double
    ): List<Restaurant> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return emptyList()

        val validRef = referenceCenter?.takeIf {
            EgyptGeoFilter.isWithinEgyptBounds(it.first, it.second)
        }

        val scored = candidates
            .asSequence()
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it) }
            .mapNotNull { r ->
                val textScore = scoreRestaurantMatch(cleanQuery, r)
                if (textScore <= 0) return@mapNotNull null

                val computedDist = if (validRef != null && r.hasValidCoordinates()) {
                    GeoDistance.haversineKm(
                        validRef.first,
                        validRef.second,
                        r.latitude!!,
                        r.longitude!!
                    )
                } else {
                    r.distanceKm
                }
                val updated = if (computedDist != null) r.copy(distanceKm = computedDist) else r
                val withinRadius = computedDist != null && computedDist <= radiusKm
                RankedRestaurant(
                    restaurant = updated,
                    textScore = textScore,
                    withinRadius = withinRadius,
                    distanceKm = computedDist
                )
            }
            .sortedWith(
                compareByDescending<RankedRestaurant> { scoreBucket(it.textScore) }
                    .thenByDescending { it.withinRadius }
                    .thenByDescending { it.textScore }
                    .thenBy { it.distanceKm ?: Double.MAX_VALUE }
                    .thenBy { it.restaurant.nameEn }
            )
            .map { it.restaurant }
            .distinctBy { it.id }
            .toList()

        return scored
    }

    fun rankMenuLookup(
        query: String,
        candidates: List<Restaurant>,
        referenceCenter: Pair<Double, Double>?,
        radiusKm: Double,
        maxItems: Int = 60
    ): List<Pair<Restaurant, MenuItem>> {
        val cleanQuery = query.trim()
        val validRef = referenceCenter?.takeIf {
            EgyptGeoFilter.isWithinEgyptBounds(it.first, it.second)
        }
        val egyptRestaurants = candidates
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it) }
            .map { r ->
                if (validRef != null && r.hasValidCoordinates()) {
                    r.copy(
                        distanceKm = GeoDistance.haversineKm(
                            validRef.first,
                            validRef.second,
                            r.latitude!!,
                            r.longitude!!
                        )
                    )
                } else {
                    r
                }
            }

        if (cleanQuery.isBlank()) {
            return egyptRestaurants
                .sortedWith(
                    compareBy<Restaurant> { it.distanceKm == null || it.distanceKm > radiusKm }
                        .thenBy { it.distanceKm ?: Double.MAX_VALUE }
                )
                .filter { it.menuItems.isNotEmpty() }
                .take(4)
                .flatMap { r -> r.menuItems.take(2).map { r to it } }
        }

        data class ScoredDishEntry(
            val restaurant: Restaurant,
            val item: MenuItem,
            val score: Int,
            val withinRadius: Boolean,
            val distanceKm: Double?
        )

        val entries = mutableListOf<ScoredDishEntry>()
        for (restaurant in egyptRestaurants) {
            val restScore = scoreRestaurantMatch(cleanQuery, restaurant)
            val areaMatch = restScore == 0 && (
                restaurant.neighborhoodEn.equals(cleanQuery, ignoreCase = true) ||
                    restaurant.neighborhoodAr == cleanQuery ||
                    restaurant.cityEn.equals(cleanQuery, ignoreCase = true) ||
                    restaurant.cityAr == cleanQuery
                )
            val effectiveRestScore = if (areaMatch) 500 else restScore
            val withinRadius = restaurant.distanceKm != null && restaurant.distanceKm <= radiusKm

            for (item in restaurant.menuItems) {
                val dishScore = scoreDishMatch(cleanQuery, item)
                val bestScore = maxOf(effectiveRestScore, dishScore)
                if (bestScore > 0) {
                    entries += ScoredDishEntry(
                        restaurant = restaurant,
                        item = item,
                        score = bestScore,
                        withinRadius = withinRadius,
                        distanceKm = restaurant.distanceKm
                    )
                }
            }
        }

        return entries
            .sortedWith(
                compareByDescending<ScoredDishEntry> { scoreBucket(it.score) }
                    .thenByDescending { it.withinRadius }
                    .thenByDescending { it.score }
                    .thenBy { it.distanceKm ?: Double.MAX_VALUE }
            )
            .take(maxItems)
            .map { it.restaurant to it.item }
    }

    private fun scoreBucket(score: Int): Int = when {
        score >= 900 -> 3 // Exact / brand-exact match
        score >= 700 -> 2 // Close phrase / ordered all-token match
        score >= 450 -> 1 // Unordered all-token / strong partial match
        else -> 0
    }

    fun scoreRestaurantMatch(query: String, restaurant: Restaurant): Int {
        val candidates = listOf(
            restaurant.nameEn,
            restaurant.nameAr,
            restaurant.nameEn.substringBefore(",").substringBefore("-").trim(),
            restaurant.addressEn.substringBefore(",").trim()
        ).filter { it.isNotBlank() }.distinct()

        return candidates.maxOfOrNull { scoreTextMatch(query, it) } ?: 0
    }

    fun scoreDishMatch(query: String, item: MenuItem): Int {
        val nameBest = listOf(item.nameEn, item.nameAr)
            .filter { it.isNotBlank() }
            .distinct()
            .maxOfOrNull { scoreTextMatch(query, it) } ?: 0
        if (nameBest > 0) return nameBest

        val descBest = listOf(item.descriptionEn, item.descriptionAr)
            .filter { it.isNotBlank() }
            .distinct()
            .maxOfOrNull { scoreTextMatch(query, it) } ?: 0
        return if (descBest >= 650) (descBest - 150) else 0
    }

    fun scoreTextMatch(query: String, target: String): Int {
        val qNorm = ApifyRestaurantMenuParser.normalizeName(query)
        val tNorm = ApifyRestaurantMenuParser.normalizeName(target)
        if (qNorm.isBlank() || tNorm.isBlank()) return 0

        if (tNorm == qNorm) return 1000
        if (tNorm.startsWith("$qNorm ")) return 950

        val qRawTokens = qNorm.split(" ").filter { it.isNotBlank() }
        val qTokens = qRawTokens.filter { it !in STOP_WORDS }.ifEmpty { qRawTokens }
        val tTokens = tNorm.split(" ").filter { it.isNotBlank() }
        if (qTokens.isEmpty() || tTokens.isEmpty()) return 0

        val distinctiveTokens = qTokens.filter { it !in GENERIC_CATEGORY_WORDS }

        if (qTokens.size == 1) {
            val qt = qTokens.first()
            val tokenMatch = bestTokenMatchScore(qt, tNorm, tTokens)
            return when {
                tokenMatch >= 1.0 -> if (tTokens.first() == qt) 940 else 860
                tokenMatch >= 0.88 -> if (tTokens.first().startsWith(qt)) 880 else 790
                tokenMatch >= 0.72 -> 700
                tokenMatch >= 0.65 -> 520
                else -> 0
            }
        }

        // Multi-word query (e.g., "Bakery Khan"):
        // Every distinctive non-generic word (like "khan") MUST match strongly.
        if (distinctiveTokens.isNotEmpty()) {
            val allDistinctiveMatched = distinctiveTokens.all { dt ->
                bestTokenMatchScore(dt, tNorm, tTokens) >= 0.65
            }
            if (!allDistinctiveMatched) return 0
        }

        val tokenScores = qTokens.map { qt -> bestTokenMatchScore(qt, tNorm, tTokens) }
        val matchedCount = tokenScores.count { it >= 0.65 }
        val coverage = matchedCount.toDouble() / qTokens.size.toDouble()

        // For 2-token queries (e.g., "Bakery Khan"), require BOTH tokens to match.
        if (qTokens.size == 2 && matchedCount < 2) return 0
        // For 3+ token queries, require at least 75% token coverage and max 1 missing token.
        if (qTokens.size >= 3 && (coverage < 0.75 || matchedCount < qTokens.size - 1)) return 0

        val containsPhrase = Regex("(^|\\s)${Regex.escape(qNorm)}(\\s|$)").containsMatchIn(tNorm) ||
            tNorm.contains(qNorm)
        if (containsPhrase) return 860

        val avgTokenScore = tokenScores.average()
        if (matchedCount == qTokens.size && tokensAppearInOrder(qTokens, tTokens)) {
            return (740 + (avgTokenScore * 60.0).toInt()).coerceAtMost(840)
        }
        if (matchedCount == qTokens.size) {
            return (640 + (avgTokenScore * 60.0).toInt()).coerceAtMost(730)
        }
        return (480 + (coverage * 120.0).toInt()).coerceAtMost(620)
    }

    private fun bestTokenMatchScore(
        qt: String,
        targetNorm: String,
        targetTokens: List<String>
    ): Double {
        if (targetTokens.any { it == qt }) return 1.0
        if (targetTokens.any { it.startsWith(qt) || (it.length >= 4 && qt.startsWith(it)) }) return 0.88
        if (qt.length >= 4 && targetNorm.contains(qt)) return 0.72
        if (qt.length >= 5 && targetTokens.any { tt ->
                kotlin.math.abs(tt.length - qt.length) <= 1 && levenshtein(tt, qt) <= 1
            }
        ) {
            return 0.65
        }
        return 0.0
    }

    private fun tokensAppearInOrder(queryTokens: List<String>, targetTokens: List<String>): Boolean {
        var searchFrom = 0
        for (qt in queryTokens) {
            var foundIdx = -1
            for (i in searchFrom until targetTokens.size) {
                val tt = targetTokens[i]
                if (tt == qt || tt.startsWith(qt) || (qt.length >= 5 && levenshtein(tt, qt) <= 1)) {
                    foundIdx = i
                    break
                }
            }
            if (foundIdx == -1) return false
            searchFrom = foundIdx + 1
        }
        return true
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            System.arraycopy(curr, 0, prev, 0, n + 1)
        }
        return prev[n]
    }
}
