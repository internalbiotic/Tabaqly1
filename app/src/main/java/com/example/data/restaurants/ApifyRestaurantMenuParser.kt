package com.example.data.restaurants

import android.util.JsonReader
import android.util.JsonToken
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.FoodCategory
import com.example.data.model.MenuItem
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Metadata-preserving wrapper around a parsed [Restaurant] from Apify Talabat JSON exports
 * so matching can use real branchId / restaurantId / coordinates before falling back to names.
 */
data class ParsedApifyRestaurant(
    val restaurant: Restaurant,
    val branchId: String? = null,
    val externalRestaurantId: String? = null,
    val branchName: String? = null,
    val restaurantName: String? = null,
    val rawSections: List<String> = emptyList(),
    val scrapedAt: String? = null
)

private data class RawApifyRestaurantBuilder(
    var branchId: String? = null,
    var externalRestaurantId: String? = null,
    var chainId: String? = null,
    var name: String? = null,
    var branchName: String? = null,
    var description: String? = null,
    val cuisines: MutableList<String> = mutableListOf(),
    var deliveryAreaName: String? = null,
    var cityName: String? = null,
    var countryCode: String? = null,
    var countryName: String? = null,
    var currency: String? = null,
    var latitude: Double? = null,
    var longitude: Double? = null,
    var rating: Double? = null,
    var isOpen: Boolean? = null,
    var openStatusRaw: String? = null,
    var websiteUrl: String? = null,
    var scrapedAt: String? = null,
    var priceMin: Double? = null,
    var priceMax: Double? = null,
    val rawSections: LinkedHashSet<String> = linkedSetOf(),
    val dishesByKey: LinkedHashMap<String, MenuItem> = linkedMapOf()
)

private data class RawApifyDishRecord(
    val branchKey: String,
    val branchId: String?,
    val externalRestaurantId: String?,
    val restaurantName: String?,
    val branchName: String?,
    val countryCode: String?,
    val countryName: String?,
    val dishKey: String,
    val dishId: String?,
    val name: String,
    val description: String,
    val section: String?,
    val sections: List<String>,
    val priceEgp: Int?,
    val isVegetarianHint: Boolean
)

/**
 * Streaming parser for Apify Talabat restaurant & menu JSON datasets stored in assets.
 * Supports:
 * - Empty array `[]`
 * - Top-level JSON array containing `"type": "restaurant"` (with nested `menu.dishes` / `menu.sections`),
 *   `"type": "dish"` standalone rows, and `"coverage"` / `"summary"` metadata rows (ignored)
 * - Wrapper objects `{ "items": [...] }` / `{ "data": [...] }`
 * - Missing, null, or unexpected JSON field types without throwing or inventing nutrition/prices.
 */
object ApifyRestaurantMenuParser {

    fun parseJsonString(json: String): List<ParsedApifyRestaurant> {
        val cleaned = json.trimStart('\uFEFF').trim()
        if (cleaned.isBlank()) return emptyList()
        return parseReader(StringReader(cleaned))
    }

    fun parseStream(inputStream: InputStream): List<ParsedApifyRestaurant> {
        return InputStreamReader(inputStream, StandardCharsets.UTF_8).use { reader ->
            parseReader(reader)
        }
    }

    fun parseReader(reader: Reader): List<ParsedApifyRestaurant> {
        return runCatching {
            val jsonReader = JsonReader(reader).apply { isLenient = true }
            val restaurantBuilders = linkedMapOf<String, RawApifyRestaurantBuilder>()
            val excludedBranchKeys = hashSetOf<String>()
            val standaloneDishes = mutableListOf<RawApifyDishRecord>()

            when (jsonReader.peek()) {
                JsonToken.BEGIN_ARRAY -> {
                    parseRecordArray(jsonReader, restaurantBuilders, excludedBranchKeys, standaloneDishes)
                }
                JsonToken.BEGIN_OBJECT -> {
                    jsonReader.beginObject()
                    var parsedInnerArray = false
                    while (jsonReader.hasNext()) {
                        val key = jsonReader.nextName()
                        if ((key == "items" || key == "data" || key == "restaurants") &&
                            jsonReader.peek() == JsonToken.BEGIN_ARRAY
                        ) {
                            parseRecordArray(jsonReader, restaurantBuilders, excludedBranchKeys, standaloneDishes)
                            parsedInnerArray = true
                        } else {
                            jsonReader.skipValue()
                        }
                    }
                    jsonReader.endObject()
                    if (!parsedInnerArray) return emptyList()
                }
                else -> return emptyList()
            }

            // Merge standalone `"type": "dish"` rows into matching restaurant builders
            for (dish in standaloneDishes) {
                val targetKey = resolveBuilderKeyForDish(dish, restaurantBuilders)
                if (targetKey in excludedBranchKeys || dish.branchKey in excludedBranchKeys) continue
                val builder = restaurantBuilders.getOrPut(targetKey) {
                    RawApifyRestaurantBuilder(
                        branchId = dish.branchId,
                        externalRestaurantId = dish.externalRestaurantId,
                        name = dish.restaurantName ?: dish.branchName,
                        branchName = dish.branchName,
                        countryCode = dish.countryCode,
                        countryName = dish.countryName
                    )
                }
                if (builder.name.isNullOrBlank() && !dish.restaurantName.isNullOrBlank()) {
                    builder.name = dish.restaurantName
                }
                if (builder.branchName.isNullOrBlank() && !dish.branchName.isNullOrBlank()) {
                    builder.branchName = dish.branchName
                }
                if (builder.countryCode.isNullOrBlank() && !dish.countryCode.isNullOrBlank()) {
                    builder.countryCode = dish.countryCode
                }
                if (builder.countryName.isNullOrBlank() && !dish.countryName.isNullOrBlank()) {
                    builder.countryName = dish.countryName
                }
                dish.sections.forEach { sec ->
                    if (sec.isNotBlank()) builder.rawSections.add(sec)
                }
                if (!dish.section.isNullOrBlank()) {
                    builder.rawSections.add(dish.section)
                }

                val restaurantCanonicalId = builder.canonicalRestaurantId()
                if (!builder.dishesByKey.containsKey(dish.dishKey)) {
                    builder.dishesByKey[dish.dishKey] = dish.toMenuItem(restaurantCanonicalId)
                }
            }

            restaurantBuilders.values.mapNotNull { it.toParsedRestaurant() }
        }.getOrElse { emptyList() }
    }

    private fun parseRecordArray(
        reader: JsonReader,
        restaurants: LinkedHashMap<String, RawApifyRestaurantBuilder>,
        excludedBranchKeys: MutableSet<String>,
        standaloneDishes: MutableList<RawApifyDishRecord>
    ) {
        reader.beginArray()
        var dishOrdinal = 0
        while (reader.hasNext()) {
            when (reader.peek()) {
                JsonToken.BEGIN_OBJECT -> {
                    parseTopLevelObject(reader, restaurants, excludedBranchKeys, standaloneDishes, dishOrdinal++)
                }
                else -> reader.skipValue()
            }
        }
        reader.endArray()
    }

    private fun parseTopLevelObject(
        reader: JsonReader,
        restaurants: LinkedHashMap<String, RawApifyRestaurantBuilder>,
        excludedBranchKeys: MutableSet<String>,
        standaloneDishes: MutableList<RawApifyDishRecord>,
        ordinal: Int
    ) {
        var recordType: String? = null
        var branchId: String? = null
        var externalRestaurantId: String? = null
        var chainId: String? = null
        var name: String? = null
        var restaurantName: String? = null
        var branchName: String? = null
        var description: String? = null
        val cuisines = mutableListOf<String>()
        var deliveryAreaName: String? = null
        var cityName: String? = null
        var countryCode: String? = null
        var countryName: String? = null
        var currency: String? = null
        var latitude: Double? = null
        var longitude: Double? = null
        var rating: Double? = null
        var isOpen: Boolean? = null
        var openStatusRaw: String? = null
        var websiteUrl: String? = null
        var scrapedAt: String? = null
        var dishId: String? = null
        var rawId: String? = null
        var section: String? = null
        val sections = mutableListOf<String>()
        var price: Double? = null
        var priceFrom: Double? = null
        var priceShownAsZero = false
        var menuPriceMin: Double? = null
        var menuPriceMax: Double? = null
        val nestedSections = mutableListOf<String>()
        val nestedDishes = mutableListOf<RawApifyDishRecord>()
        var sawMenuObject = false

        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            when (key) {
                "type" -> recordType = readStringOrNull(reader)
                "branchId" -> branchId = readStringOrNull(reader)
                "restaurantId" -> externalRestaurantId = readStringOrNull(reader)
                "chainId" -> chainId = readStringOrNull(reader)
                "name" -> name = readStringOrNull(reader)
                "restaurantName" -> restaurantName = readStringOrNull(reader)
                "branchName" -> branchName = readStringOrNull(reader)
                "description" -> description = readStringOrNull(reader)
                "cuisines" -> readStringArrayInto(reader, cuisines)
                "deliveryArea", "area" -> {
                    val area = readObjectNameOrString(reader)
                    if (!area.isNullOrBlank() && deliveryAreaName.isNullOrBlank()) {
                        deliveryAreaName = area
                    }
                }
                "city" -> cityName = readObjectNameOrString(reader)
                "countryCode", "country_code" -> {
                    val cc = readStringOrNull(reader)
                    if (!cc.isNullOrBlank()) countryCode = cc
                }
                "country" -> {
                    when (reader.peek()) {
                        JsonToken.BEGIN_OBJECT -> {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "name" -> countryName = readStringOrNull(reader)
                                    "code", "iso" -> {
                                        val cc = readStringOrNull(reader)
                                        if (countryCode.isNullOrBlank() && !cc.isNullOrBlank()) {
                                            countryCode = cc
                                        }
                                    }
                                    "currency" -> {
                                        val countryCurrency = readStringOrNull(reader)
                                        if (currency.isNullOrBlank()) {
                                            currency = countryCurrency
                                        }
                                    }
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        }
                        else -> countryName = readStringOrNull(reader)
                    }
                }
                "currency" -> currency = readStringOrNull(reader)
                "latitude" -> latitude = readDoubleOrNull(reader)
                "longitude" -> longitude = readDoubleOrNull(reader)
                "rating" -> rating = readDoubleOrNull(reader)
                "isOpen" -> isOpen = readBooleanOrNull(reader)
                "openStatus" -> openStatusRaw = readStringOrNull(reader)
                "brandUrl", "url" -> {
                    val url = readStringOrNull(reader)
                    if (websiteUrl.isNullOrBlank() && !url.isNullOrBlank()) {
                        websiteUrl = url
                    }
                }
                "scrapedAt" -> scrapedAt = readStringOrNull(reader)
                "dishId" -> dishId = readStringOrNull(reader)
                "id" -> rawId = readStringOrNull(reader)
                "section" -> section = readStringOrNull(reader)
                "sections" -> readStringArrayInto(reader, sections)
                "price" -> price = readDoubleOrNull(reader)
                "priceFrom" -> priceFrom = readDoubleOrNull(reader)
                "priceShownAsZero" -> priceShownAsZero = readBooleanOrNull(reader) ?: false
                "menu" -> {
                    if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                        sawMenuObject = true
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "priceMin" -> menuPriceMin = readDoubleOrNull(reader)
                                "priceMax" -> menuPriceMax = readDoubleOrNull(reader)
                                "sections" -> readStringArrayInto(reader, nestedSections)
                                "dishes" -> {
                                    if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                        reader.beginArray()
                                        var nestedOrd = 0
                                        while (reader.hasNext()) {
                                            if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                                                parseDishObject(reader, branchId ?: "row_$ordinal", nestedOrd++)
                                                    ?.let { nestedDishes.add(it) }
                                            } else {
                                                reader.skipValue()
                                            }
                                        }
                                        reader.endArray()
                                    } else {
                                        reader.skipValue()
                                    }
                                }
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                    } else {
                        reader.skipValue()
                    }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val typeNorm = recordType?.trim()?.lowercase(Locale.ROOT)
        if (typeNorm == "coverage" || typeNorm == "summary" || typeNorm == "status") {
            return
        }

        val looksLikeDish = typeNorm == "dish" ||
            (!sawMenuObject && typeNorm != "restaurant" &&
                (dishId != null || !restaurantName.isNullOrBlank() || section != null || price != null))

        if (looksLikeDish) {
            val cleanDishName = name?.trim().orEmpty()
            if (cleanDishName.isBlank()) return
            val validLat = validCoordOrNull(latitude, -90.0, 90.0)
            val validLng = validCoordOrNull(longitude, -180.0, 180.0)
            if (EgyptGeoFilter.isCountryEgypt(countryCode, countryName) == false) return
            if (validLat != null && validLng != null && !EgyptGeoFilter.isWithinEgyptBounds(validLat, validLng)) return

            val effectiveDishId = dishId ?: rawId
            val branchKey = resolveBranchKey(branchId, externalRestaurantId, branchName, restaurantName)
            val resolvedPrice = resolveEgpPrice(price, priceFrom, priceShownAsZero)
            val cleanDesc = description?.trim().orEmpty()
            val primarySection = section?.trim()?.takeIf { it.isNotBlank() }
                ?: sections.firstOrNull { it.isNotBlank() }
            val dishKey = buildDishDedupKey(effectiveDishId, primarySection, cleanDishName, ordinal)
            standaloneDishes += RawApifyDishRecord(
                branchKey = branchKey,
                branchId = branchId,
                externalRestaurantId = externalRestaurantId,
                restaurantName = restaurantName,
                branchName = branchName,
                countryCode = countryCode,
                countryName = countryName,
                dishKey = dishKey,
                dishId = effectiveDishId,
                name = cleanDishName,
                description = cleanDesc,
                section = primarySection,
                sections = sections,
                priceEgp = resolvedPrice,
                isVegetarianHint = looksVegetarian(cleanDishName, cleanDesc)
            )
            return
        }

        val cleanName = name?.trim()?.takeIf { it.isNotBlank() }
            ?: branchName?.trim()?.takeIf { it.isNotBlank() }
            ?: return

        val key = resolveBranchKey(branchId, externalRestaurantId, branchName, cleanName)
        val validLat = validCoordOrNull(latitude, -90.0, 90.0)?.takeUnless { it == 0.0 && longitude == 0.0 }
        val validLng = validCoordOrNull(longitude, -180.0, 180.0)?.takeUnless { latitude == 0.0 && it == 0.0 }
        if (!EgyptGeoFilter.isScrapedRecordAllowedInEgypt(
                countryCode = countryCode,
                countryName = countryName,
                lat = validLat,
                lng = validLng,
                currency = currency,
                locationText = "${cityName.orEmpty()} ${deliveryAreaName.orEmpty()} ${branchName.orEmpty()}"
            )
        ) {
            excludedBranchKeys += key
            restaurants.remove(key)
            return
        }

        val builder = restaurants.getOrPut(key) { RawApifyRestaurantBuilder() }
        builder.branchId = builder.branchId ?: branchId
        builder.externalRestaurantId = builder.externalRestaurantId ?: externalRestaurantId
        builder.chainId = builder.chainId ?: chainId
        builder.name = builder.name ?: cleanName
        builder.branchName = builder.branchName ?: branchName
        builder.description = builder.description ?: description
        if (cuisines.isNotEmpty() && builder.cuisines.isEmpty()) {
            builder.cuisines.addAll(cuisines)
        }
        builder.deliveryAreaName = builder.deliveryAreaName ?: deliveryAreaName
        builder.cityName = builder.cityName ?: cityName
        builder.countryCode = builder.countryCode ?: countryCode
        builder.countryName = builder.countryName ?: countryName
        builder.currency = builder.currency ?: currency
        builder.latitude = builder.latitude ?: validLat
        builder.longitude = builder.longitude ?: validLng
        builder.rating = builder.rating ?: rating?.takeIf { it.isFinite() && it in 0.0..5.0 }
        builder.isOpen = builder.isOpen ?: isOpen
        builder.openStatusRaw = builder.openStatusRaw ?: openStatusRaw
        builder.websiteUrl = builder.websiteUrl ?: websiteUrl
        builder.scrapedAt = builder.scrapedAt ?: scrapedAt
        builder.priceMin = builder.priceMin ?: menuPriceMin
        builder.priceMax = builder.priceMax ?: menuPriceMax
        nestedSections.forEach { if (it.isNotBlank()) builder.rawSections.add(it) }

        val canonicalId = builder.canonicalRestaurantId()
        nestedDishes.forEach { dish ->
            dish.sections.forEach { if (it.isNotBlank()) builder.rawSections.add(it) }
            if (!dish.section.isNullOrBlank()) builder.rawSections.add(dish.section)
            if (!builder.dishesByKey.containsKey(dish.dishKey)) {
                builder.dishesByKey[dish.dishKey] = dish.toMenuItem(canonicalId)
            }
        }
    }

    private fun parseDishObject(
        reader: JsonReader,
        branchKey: String,
        ordinal: Int
    ): RawApifyDishRecord? {
        var dishId: String? = null
        var rawId: String? = null
        var name: String? = null
        var description: String? = null
        var section: String? = null
        val sections = mutableListOf<String>()
        var price: Double? = null
        var priceFrom: Double? = null
        var priceShownAsZero = false

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "dishId" -> dishId = readStringOrNull(reader)
                "id" -> rawId = readStringOrNull(reader)
                "name" -> name = readStringOrNull(reader)
                "description" -> description = readStringOrNull(reader)
                "section" -> section = readStringOrNull(reader)
                "sections" -> readStringArrayInto(reader, sections)
                "price" -> price = readDoubleOrNull(reader)
                "priceFrom" -> priceFrom = readDoubleOrNull(reader)
                "priceShownAsZero" -> priceShownAsZero = readBooleanOrNull(reader) ?: false
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val cleanName = name?.trim().orEmpty()
        if (cleanName.isBlank()) return null
        val effectiveId = dishId ?: rawId
        val primarySection = section?.trim()?.takeIf { it.isNotBlank() }
            ?: sections.firstOrNull { it.isNotBlank() }
        val cleanDesc = description?.trim().orEmpty()
        return RawApifyDishRecord(
            branchKey = branchKey,
            branchId = branchKey,
            externalRestaurantId = null,
            restaurantName = null,
            branchName = null,
            countryCode = null,
            countryName = null,
            dishKey = buildDishDedupKey(effectiveId, primarySection, cleanName, ordinal),
            dishId = effectiveId,
            name = cleanName,
            description = cleanDesc,
            section = primarySection,
            sections = sections,
            priceEgp = resolveEgpPrice(price, priceFrom, priceShownAsZero),
            isVegetarianHint = looksVegetarian(cleanName, cleanDesc)
        )
    }

    private fun resolveBuilderKeyForDish(
        dish: RawApifyDishRecord,
        builders: Map<String, RawApifyRestaurantBuilder>
    ): String {
        if (builders.containsKey(dish.branchKey)) return dish.branchKey
        val normBranch = normalizeName(dish.branchName)
        val normRest = normalizeName(dish.restaurantName)
        if (normBranch.isNotBlank()) {
            builders.entries.firstOrNull { (_, b) ->
                normalizeName(b.branchName) == normBranch
            }?.let { return it.key }
        }
        if (normRest.isNotBlank()) {
            builders.entries.firstOrNull { (_, b) ->
                normalizeName(b.name) == normRest
            }?.let { return it.key }
        }
        return dish.branchKey
    }

    private fun resolveBranchKey(
        branchId: String?,
        restaurantId: String?,
        branchName: String?,
        name: String?
    ): String {
        if (!branchId.isNullOrBlank()) return "b:${branchId.trim()}"
        val normBranch = normalizeName(branchName)
        if (normBranch.isNotBlank()) return "bn:$normBranch"
        if (!restaurantId.isNullOrBlank()) return "r:${restaurantId.trim()}"
        val normName = normalizeName(name)
        if (normName.isNotBlank()) return "n:$normName"
        return "unknown"
    }

    private fun RawApifyRestaurantBuilder.canonicalRestaurantId(): String {
        val seed = branchId?.takeIf { it.isNotBlank() }
            ?: externalRestaurantId?.takeIf { it.isNotBlank() }
            ?: normalizeName(branchName ?: name).ifBlank { "item" }
        return "apify_$seed"
    }

    private fun RawApifyRestaurantBuilder.toParsedRestaurant(): ParsedApifyRestaurant? {
        if (!EgyptGeoFilter.isScrapedRecordAllowedInEgypt(
                countryCode = countryCode,
                countryName = countryName,
                lat = latitude,
                lng = longitude,
                currency = currency,
                locationText = "${cityName.orEmpty()} ${deliveryAreaName.orEmpty()} ${branchName.orEmpty()}"
            )
        ) {
            return null
        }
        val displayName = name?.trim()?.takeIf { it.isNotBlank() }
            ?: branchName?.trim()?.takeIf { it.isNotBlank() }
            ?: return null

        val canonicalId = canonicalRestaurantId()
        val cuisineJoined = cuisines
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(2)
            .joinToString(", ")
            .ifBlank { "Restaurant" }

        val neighborhood = deliveryAreaName?.trim()?.takeIf { it.isNotBlank() }
            ?: branchName?.substringAfter(",", "")?.trim()?.takeIf { it.isNotBlank() }
            ?: ""
        val city = cityName?.trim()?.takeIf { it.isNotBlank() } ?: ""
        val address = listOfNotNull(
            branchName?.trim()?.takeIf { it.isNotBlank() },
            neighborhood.takeIf { it.isNotBlank() && branchName?.contains(it, ignoreCase = true) != true },
            city.takeIf { it.isNotBlank() && branchName?.contains(it, ignoreCase = true) != true }
        ).joinToString(", ").ifBlank { displayName }

        val items = dishesByKey.values.toList()
        val numericPrices = items.mapNotNull { it.priceEgp }
        val minEgp = priceMin?.roundToInt()?.takeIf { it > 0 } ?: numericPrices.minOrNull()
        val maxEgp = priceMax?.roundToInt()?.takeIf { it > 0 } ?: numericPrices.maxOrNull()
        val avgPrice = numericPrices.takeIf { it.isNotEmpty() }?.average()
        val priceTier = when {
            avgPrice != null && avgPrice <= 130.0 -> PriceTier.BUDGET
            avgPrice != null && avgPrice > 320.0 -> PriceTier.UPSCALE
            minEgp != null && maxEgp != null && (minEgp + maxEgp) / 2.0 <= 130.0 -> PriceTier.BUDGET
            minEgp != null && maxEgp != null && (minEgp + maxEgp) / 2.0 > 320.0 -> PriceTier.UPSCALE
            else -> PriceTier.MODERATE
        }

        val status = when {
            openStatusRaw.equals("open", ignoreCase = true) || isOpen == true -> OpenStatus.OPEN
            openStatusRaw.equals("closed", ignoreCase = true) || isOpen == false -> OpenStatus.CLOSED
            else -> OpenStatus.UNKNOWN
        }

        val restaurant = Restaurant(
            id = canonicalId,
            nameEn = displayName,
            nameAr = displayName,
            cuisineEn = cuisineJoined,
            cuisineAr = cuisineJoined,
            neighborhoodEn = neighborhood,
            neighborhoodAr = neighborhood,
            cityEn = city,
            cityAr = city,
            addressEn = address,
            addressAr = address,
            latitude = latitude,
            longitude = longitude,
            distanceKm = null,
            priceTier = priceTier,
            typicalMealMinEgp = minEgp,
            typicalMealMaxEgp = maxEgp,
            openStatus = status,
            hoursEn = null,
            hoursAr = null,
            phone = null,
            websiteUrl = websiteUrl,
            rating = rating,
            dietarySupport = emptySet(),
            heroImageRes = null,
            menuItems = items,
            provenance = DataProvenance.VERIFIED_RESTAURANT,
            scrapedAt = scrapedAt
        )

        return ParsedApifyRestaurant(
            restaurant = restaurant,
            branchId = branchId,
            externalRestaurantId = externalRestaurantId,
            branchName = branchName,
            restaurantName = displayName,
            rawSections = rawSections.toList(),
            scrapedAt = scrapedAt
        )
    }

    private fun RawApifyDishRecord.toMenuItem(restaurantCanonicalId: String): MenuItem {
        val cleanId = dishId?.trim()?.takeIf { it.isNotBlank() } ?: dishKey
        return MenuItem(
            id = "${restaurantCanonicalId}_$cleanId",
            restaurantId = restaurantCanonicalId,
            nameEn = name,
            nameAr = name,
            descriptionEn = description,
            descriptionAr = description,
            category = mapSectionToFoodCategory(section, sections, name),
            portionSizeEn = null,
            portionSizeAr = null,
            ingredientsEn = emptyList(),
            ingredientsAr = emptyList(),
            priceEgp = priceEgp,
            nutrition = null,
            dietaryTags = if (isVegetarianHint) setOf(EatingStyle.VEGETARIAN) else emptySet(),
            allergensPresent = emptySet(),
            customizations = emptyList(),
            imageRes = null,
            provenance = DataProvenance.VERIFIED_RESTAURANT
        )
    }

    internal fun mapSectionToFoodCategory(
        section: String?,
        sections: List<String>,
        dishName: String
    ): FoodCategory {
        val joined = buildString {
            if (!section.isNullOrBlank()) append(section).append(' ')
            sections.forEach { append(it).append(' ') }
        }.lowercase(Locale.ROOT)
        val combined = "$joined ${dishName.lowercase(Locale.ROOT)}"

        return when {
            listOf(
                "dessert", "sweet", "cake", "kunafa", "konafa", "basbousa", "baklava",
                "brownie", "donut", "دونات", "waffle", "crepe", "ice cream", "chocolate",
                "eclair", "اكلير", "muffin", "cinnamon", "om ali", "أم علي", "حلوي"
            ).any { joined.contains(it) || dishName.lowercase(Locale.ROOT).contains(it) } -> FoodCategory.DESSERT

            listOf(
                "drink", "beverage", "juice", "coffee", "tea", "latte", "espresso",
                "frappe", "milkshake", "smoothie", "soda", "water", "refreshment",
                "مشروب", "عصير", "قهوة", "شاي"
            ).any { joined.contains(it) || dishName.lowercase(Locale.ROOT).contains(it) } -> FoodCategory.DRINKS

            listOf(
                "breakfast", "morning", "bakery", "croissant", "pate", "ful", "taameya",
                "falafel", "egg", "omelette", "فطار", "فول", "طعمية", "مخبوزات"
            ).any { joined.contains(it) } -> FoodCategory.BREAKFAST

            listOf(
                "salad", "appetizer", "starter", "side", "soup", "fries", "dip",
                "سلطة", "مقبلات", "شوربة", "بطاطس"
            ).any { joined.contains(it) } -> FoodCategory.SIDES

            listOf(
                "grill", "chicken", "beef", "meat", "steak", "kofta", "kebab", "seafood",
                "fish", "poultry", "shish", "مشوي", "مشويات", "دجاج", "فراخ", "لحم", "سمك"
            ).any { joined.contains(it) } -> FoodCategory.PROTEINS

            listOf("salad", "soup", "fries").any { combined.contains(it) } -> FoodCategory.SIDES
            else -> FoodCategory.MAIN_DISHES
        }
    }

    private fun resolveEgpPrice(price: Double?, priceFrom: Double?, priceShownAsZero: Boolean): Int? {
        if (priceShownAsZero) {
            return priceFrom?.takeIf { it.isFinite() && it > 0.0 }?.roundToInt()
        }
        val primary = price?.takeIf { it.isFinite() && it > 0.0 }
        val fallback = priceFrom?.takeIf { it.isFinite() && it > 0.0 }
        return (primary ?: fallback)?.roundToInt()
    }

    private fun buildDishDedupKey(
        dishId: String?,
        section: String?,
        name: String,
        ordinal: Int
    ): String {
        val cleanId = dishId?.trim()?.takeIf { it.isNotBlank() }
        if (cleanId != null) return "id:$cleanId"
        val cleanName = normalizeName(name)
        val cleanSection = normalizeName(section)
        return if (cleanName.isNotBlank()) "ns:$cleanSection|$cleanName" else "idx:$ordinal"
    }

    private fun looksVegetarian(name: String, description: String): Boolean {
        val lower = "$name $description".lowercase(Locale.ROOT)
        val vegHints = listOf("vegetarian", "vegan", "salad", "lentil", "chickpea", "cheese", "falafel", "taameya")
        val meatHints = listOf("chicken", "beef", "meat", "fish", "salmon", "shrimp", "prawn", "tuna", "kofta", "shawarma", "burger")
        return vegHints.any { lower.contains(it) } && meatHints.none { lower.contains(it) }
    }

    private fun validCoordOrNull(value: Double?, min: Double, max: Double): Double? {
        if (value == null || !value.isFinite() || value !in min..max) return null
        return value
    }

    private fun readStringArrayInto(reader: JsonReader, target: MutableList<String>) {
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            reader.skipValue()
            return
        }
        reader.beginArray()
        while (reader.hasNext()) {
            val s = readStringOrNull(reader)
            if (!s.isNullOrBlank()) target.add(s)
        }
        reader.endArray()
    }

    private fun readObjectNameOrString(reader: JsonReader): String? {
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> {
                var found: String? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "name" -> found = readStringOrNull(reader)
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                found
            }
            else -> readStringOrNull(reader)
        }
    }

    private fun readStringOrNull(reader: JsonReader): String? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.STRING -> reader.nextString()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
            JsonToken.NUMBER -> reader.nextString()?.trim()?.takeIf { it.isNotEmpty() }
            JsonToken.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readDoubleOrNull(reader: JsonReader): Double? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.NUMBER, JsonToken.STRING -> reader.nextString()?.trim()?.toDoubleOrNull()
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    private fun readBooleanOrNull(reader: JsonReader): Boolean? {
        return when (reader.peek()) {
            JsonToken.NULL -> {
                reader.nextNull()
                null
            }
            JsonToken.BOOLEAN -> reader.nextBoolean()
            JsonToken.STRING -> when (reader.nextString()?.trim()?.lowercase(Locale.ROOT)) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> null
            }
            else -> {
                reader.skipValue()
                null
            }
        }
    }

    internal fun normalizeName(raw: String?): String {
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
}
