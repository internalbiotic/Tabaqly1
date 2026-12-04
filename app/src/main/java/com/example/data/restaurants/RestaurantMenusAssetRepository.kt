package com.example.data.restaurants

import android.content.Context
import com.example.data.model.Restaurant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * Loads bundled Apify restaurant and menu records from `assets/restaurant_menus.json`
 * and matches them onto restaurants shown in the app using IDs, coordinates, or names.
 */
class RestaurantMenusAssetRepository(
    private val context: Context,
    private val assetFileName: String = DEFAULT_ASSET_FILE
) {
    suspend fun loadParsedRestaurants(): List<ParsedApifyRestaurant> = withContext(Dispatchers.IO) {
        try {
            context.assets.open(assetFileName).use { inputStream ->
                ApifyRestaurantMenuParser.parseStream(inputStream)
                    .filter { EgyptGeoFilter.isRestaurantInEgypt(it.restaurant) }
            }
        } catch (_: FileNotFoundException) {
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        const val DEFAULT_ASSET_FILE = "restaurant_menus.json"
    }
}

object RestaurantMenuMatcher {

    /**
     * Finds the best matching record in [assetCatalog] for [target], prioritizing:
     * 1. Exact ID / branchId / externalRestaurantId match
     * 2. Close coordinates (<= 0.35 km) with compatible name tokens (or <= 0.05 km with partial match)
     * 3. Normalized name / branch name match (breaking ties by neighborhood/city/coordinates)
     */
    fun findMatch(
        target: Restaurant,
        assetCatalog: List<ParsedApifyRestaurant>
    ): ParsedApifyRestaurant? {
        if (assetCatalog.isEmpty()) return null

        val targetIds = buildSet {
            add(target.id)
            if (target.id.startsWith("geo_")) add(target.id.removePrefix("geo_"))
            if (target.id.startsWith("apify_")) add(target.id.removePrefix("apify_"))
        }.map { it.trim() }.filter { it.isNotBlank() }.toSet()

        // 1. Exact ID match
        assetCatalog.firstOrNull { entry ->
            val entryIds = listOfNotNull(
                entry.restaurant.id,
                entry.branchId,
                entry.externalRestaurantId
            )
            entryIds.any { it in targetIds }
        }?.let { return it }

        val targetNameNorms = listOf(
            ApifyRestaurantMenuParser.normalizeName(target.nameEn),
            ApifyRestaurantMenuParser.normalizeName(target.nameAr)
        ).filter { it.isNotBlank() }.distinct()

        // 2. Coordinate proximity + name compatibility match
        if (target.hasValidCoordinates()) {
            val nearbyCandidates = assetCatalog.mapNotNull { entry ->
                val rest = entry.restaurant
                if (!rest.hasValidCoordinates()) return@mapNotNull null
                val distKm = GeoDistance.haversineKm(
                    target.latitude!!,
                    target.longitude!!,
                    rest.latitude!!,
                    rest.longitude!!
                )
                if (distKm > 0.35) return@mapNotNull null
                val score = nameMatchScore(targetNameNorms, entry)
                if (score >= 0.5 || (distKm <= 0.08 && score > 0.0)) {
                    Triple(entry, score, distKm)
                } else {
                    null
                }
            }
            nearbyCandidates
                .sortedWith(compareByDescending<Triple<ParsedApifyRestaurant, Double, Double>> { it.second }.thenBy { it.third })
                .firstOrNull()
                ?.let { return it.first }
        }

        // 3. Normalized name / branch name fallback
        if (targetNameNorms.isEmpty()) return null
        val namedCandidates = assetCatalog.mapNotNull { entry ->
            val score = nameMatchScore(targetNameNorms, entry)
            if (score < 0.75) return@mapNotNull null
            val areaBonus = areaSimilarityBonus(target, entry.restaurant)
            val distTiebreak = if (target.hasValidCoordinates() && entry.restaurant.hasValidCoordinates()) {
                GeoDistance.haversineKm(
                    target.latitude!!,
                    target.longitude!!,
                    entry.restaurant.latitude!!,
                    entry.restaurant.longitude!!
                )
            } else {
                Double.MAX_VALUE
            }
            Triple(entry, score + areaBonus, distTiebreak)
        }

        return namedCandidates
            .sortedWith(compareByDescending<Triple<ParsedApifyRestaurant, Double, Double>> { it.second }.thenBy { it.third })
            .firstOrNull()
            ?.first
    }

    /**
     * Attaches matching menu items (and missing metadata like rating/website) from [assetCatalog]
     * onto each restaurant in [baseRestaurants]. Preserves each base restaurant's existing fields
     * and avoids duplicate dishes.
     */
    fun enrichRestaurants(
        baseRestaurants: List<Restaurant>,
        assetCatalog: List<ParsedApifyRestaurant>
    ): List<Restaurant> {
        if (baseRestaurants.isEmpty() || assetCatalog.isEmpty()) return baseRestaurants
        return baseRestaurants.map { base ->
            enrichSingleRestaurant(base, assetCatalog)
        }
    }

    fun enrichSingleRestaurant(
        base: Restaurant,
        assetCatalog: List<ParsedApifyRestaurant>
    ): Restaurant {
        if (assetCatalog.isEmpty()) return base
        val match = findMatch(base, assetCatalog) ?: return base
        val assetRest = match.restaurant
        if (assetRest.menuItems.isEmpty() && base.menuItems.isNotEmpty()) return base

        val attachedItems = assetRest.menuItems.map { item ->
            if (item.restaurantId == base.id) item else item.copy(restaurantId = base.id)
        }
        val mergedItems = if (base.menuItems.isEmpty()) {
            attachedItems
        } else {
            (attachedItems + base.menuItems).distinctBy {
                ApifyRestaurantMenuParser.normalizeName(it.nameEn).ifBlank { it.id }
            }
        }

        return base.copy(
            menuItems = mergedItems,
            rating = base.rating ?: assetRest.rating,
            websiteUrl = base.websiteUrl ?: assetRest.websiteUrl,
            typicalMealMinEgp = base.typicalMealMinEgp ?: assetRest.typicalMealMinEgp,
            typicalMealMaxEgp = base.typicalMealMaxEgp ?: assetRest.typicalMealMaxEgp,
            openStatus = if (base.openStatus == com.example.data.model.OpenStatus.UNKNOWN) {
                assetRest.openStatus
            } else {
                base.openStatus
            },
            provenance = if (base.menuItems.isEmpty() && attachedItems.isNotEmpty() &&
                base.provenance == com.example.data.model.DataProvenance.GEOAPIFY_OSM
            ) {
                com.example.data.model.DataProvenance.VERIFIED_RESTAURANT
            } else {
                base.provenance
            },
            scrapedAt = base.scrapedAt ?: match.scrapedAt ?: assetRest.scrapedAt
        )
    }

    /**
     * Combines [enrichedPrimary] with any unmatched restaurants from [assetCatalog]
     * (excluding entries already matched to avoid duplicate branches in lists/search).
     */
    fun combineWithUnmatchedAssetRestaurants(
        enrichedPrimary: List<Restaurant>,
        assetCatalog: List<ParsedApifyRestaurant>
    ): List<Restaurant> {
        if (assetCatalog.isEmpty()) return enrichedPrimary
        val matchedIds = enrichedPrimary.mapNotNull { findMatch(it, assetCatalog)?.restaurant?.id }.toSet()
        val unmatchedAsset = assetCatalog
            .asSequence()
            .map { it.restaurant }
            .filter { it.id !in matchedIds }
            .toList()
        return (enrichedPrimary + unmatchedAsset).distinctBy { it.id }
    }

    private fun nameMatchScore(
        targetNorms: List<String>,
        entry: ParsedApifyRestaurant
    ): Double {
        val candidateRaw = listOfNotNull(
            entry.restaurantName,
            entry.restaurant.nameEn,
            entry.branchName,
            entry.branchName?.substringBefore(",")?.trim()
        )
        val candidateNorms = candidateRaw
            .map { ApifyRestaurantMenuParser.normalizeName(it) }
            .filter { it.isNotBlank() }
            .distinct()

        var best = 0.0
        for (t in targetNorms) {
            val tShort = ApifyRestaurantMenuParser.normalizeName(t.substringBefore(",").substringBefore("-"))
            val tTokens = t.split(" ").filter { it.length >= 2 }.toSet()
            for (c in candidateNorms) {
                if (t == c) return 1.0
                if (tShort.isNotBlank() && tShort == c) {
                    best = maxOf(best, 0.92)
                    continue
                }
                if (t.length >= 4 && c.length >= 4 && (c.contains(t) || t.contains(c))) {
                    best = maxOf(best, 0.85)
                    continue
                }
                val cTokens = c.split(" ").filter { it.length >= 2 }.toSet()
                if (tTokens.isNotEmpty() && cTokens.isNotEmpty()) {
                    val intersection = tTokens.intersect(cTokens).size.toDouble()
                    val union = tTokens.union(cTokens).size.toDouble()
                    val jaccard = if (union > 0.0) intersection / union else 0.0
                    if (jaccard > best) best = jaccard
                }
            }
        }
        return best
    }

    private fun areaSimilarityBonus(a: Restaurant, b: Restaurant): Double {
        val aNeighborhood = ApifyRestaurantMenuParser.normalizeName(a.neighborhoodEn)
        val bNeighborhood = ApifyRestaurantMenuParser.normalizeName(b.neighborhoodEn)
        val aCity = ApifyRestaurantMenuParser.normalizeName(a.cityEn)
        val bCity = ApifyRestaurantMenuParser.normalizeName(b.cityEn)
        var bonus = 0.0
        if (aNeighborhood.isNotBlank() && bNeighborhood.isNotBlank() &&
            (aNeighborhood.contains(bNeighborhood) || bNeighborhood.contains(aNeighborhood))
        ) {
            bonus += 0.25
        }
        if (aCity.isNotBlank() && bCity.isNotBlank() &&
            (aCity.contains(bCity) || bCity.contains(aCity))
        ) {
            bonus += 0.1
        }
        return bonus
    }
}
