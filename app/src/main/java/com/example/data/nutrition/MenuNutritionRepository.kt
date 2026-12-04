package com.example.data.nutrition

import com.example.BuildConfig
import com.example.data.model.DataProvenance
import com.example.data.model.MenuItem
import com.example.data.model.NutritionVerificationStatus
import com.example.data.model.Restaurant
import com.example.nutrition.MenuNutritionEngine
import com.example.nutrition.MenuNutritionLookupResult
import com.example.nutrition.VerifiedEgyptianNutritionEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Resolves and caches nutrition for menu items following the required source priority:
 * 1. Verified published Egyptian restaurant data
 * 2. Cached result (Room, keyed by branch/restaurant + item + serving size + source)
 * 3. Server-side nutrition backend endpoint (optional FatSecret EG -> Gemini ingredients + USDA FDC)
 * 4. Unavailable ("Nutrition unavailable" — never invents values or zeroes out missing macros)
 */
class MenuNutritionRepository(
    private val cacheDao: NutritionCacheDao? = null,
    private val verifiedCatalog: List<VerifiedEgyptianNutritionEntry> = emptyList(),
    private val backendBaseUrlProvider: () -> String = { BuildConfig.NUTRITION_BACKEND_URL },
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    fun observeCachedByItemIdentity(): Flow<Map<String, MenuNutritionLookupResult>>? {
        return cacheDao?.observeAll()?.map { rows ->
            val now = System.currentTimeMillis()
            rows.groupBy { it.itemIdentityKey }
                .mapValues { (_, list) -> list.first().toLookupResult(now) }
        }
    }

    suspend fun resolveNutrition(
        restaurant: Restaurant?,
        item: MenuItem,
        forceRefresh: Boolean = false
    ): MenuNutritionLookupResult = withContext(Dispatchers.IO) {
        val restaurantKey = restaurant?.id ?: item.restaurantId
        val itemKey = item.nameEn.ifBlank { item.id }
        val itemIdentityKey = MenuNutritionEngine.buildItemIdentityKey(restaurantKey, itemKey)
        val servingHint = item.portionSizeEn?.trim()?.takeIf { it.isNotBlank() } ?: "standard_serving"

        // 0. If the item already has pre-bundled verified nutrition in-model, honor it directly
        val bundled = item.nutrition
        if (bundled != null && bundled.provenance == DataProvenance.VERIFIED_RESTAURANT && !bundled.isApproximate) {
            return@withContext MenuNutritionLookupResult.Available(
                nutrition = bundled,
                isStale = false,
                fetchedAtEpochMs = System.currentTimeMillis()
            )
        }

        // 1. Check Verified Published Egyptian Restaurant Catalog
        val verifiedEg = MenuNutritionEngine.matchVerifiedEgyptianRecord(
            restaurantName = restaurant?.nameEn,
            itemName = item.nameEn,
            catalog = verifiedCatalog
        )
        if (verifiedEg != null) {
            val now = System.currentTimeMillis()
            persistAvailableResult(
                restaurantKey = restaurantKey,
                itemKey = itemKey,
                itemIdentityKey = itemIdentityKey,
                result = MenuNutritionLookupResult.Available(verifiedEg, isStale = false, fetchedAtEpochMs = now),
                sourceScope = verifiedEg.sourceName ?: "verified_eg"
            )
            return@withContext MenuNutritionLookupResult.Available(verifiedEg, isStale = false, fetchedAtEpochMs = now)
        }

        // 2. Check persistent Room cache unless forceRefresh requested
        val existingCached = cacheDao?.getLatestForItem(itemIdentityKey)
        if (!forceRefresh && existingCached != null) {
            val cachedResult = existingCached.toLookupResult()
            val isStale = when (cachedResult) {
                is MenuNutritionLookupResult.Available -> cachedResult.isStale
                is MenuNutritionLookupResult.Unavailable ->
                    MenuNutritionEngine.isCacheEntryStale(
                        cachedResult.fetchedAtEpochMs,
                        NutritionVerificationStatus.UNAVAILABLE
                    )
                else -> true
            }
            if (!isStale) {
                return@withContext cachedResult
            }
        }

        // 3. Call server-side backend endpoint (never embeds Gemini/USDA/FatSecret keys in APK)
        val rawUrl = backendBaseUrlProvider().trim().trimEnd('/')
        val isConfigured = rawUrl.isNotBlank() &&
            !rawUrl.equals(PLACEHOLDER_BACKEND_URL, ignoreCase = true) &&
            (rawUrl.startsWith("https://", ignoreCase = true) || rawUrl.startsWith("http://", ignoreCase = true))
        if (!isConfigured) {
            // Preserve existing or stale cached data if available rather than replacing with Unavailable
            if (existingCached != null) {
                return@withContext existingCached.toLookupResult()
            }
            if (bundled != null) {
                return@withContext MenuNutritionLookupResult.Available(bundled, isStale = false)
            }
            return@withContext MenuNutritionLookupResult.Unavailable(reasonCode = "BACKEND_UNCONFIGURED")
        }
        val baseUrl = rawUrl

        val remoteResult = fetchFromBackend(
            baseUrl = baseUrl,
            restaurantName = restaurant?.nameEn ?: "",
            itemName = item.nameEn,
            description = item.descriptionEn,
            servingSizeHint = servingHint
        )

        when (remoteResult) {
            is MenuNutritionLookupResult.Available -> {
                persistAvailableResult(
                    restaurantKey = restaurantKey,
                    itemKey = itemKey,
                    itemIdentityKey = itemIdentityKey,
                    result = remoteResult,
                    sourceScope = remoteResult.nutrition.sourceName ?: "backend"
                )
                remoteResult
            }
            is MenuNutritionLookupResult.Unavailable -> {
                val now = System.currentTimeMillis()
                cacheDao?.upsert(
                    CachedNutritionEntity(
                        cacheKey = MenuNutritionEngine.buildCacheKey(
                            restaurantOrBranchKey = restaurantKey,
                            menuItemKey = itemKey,
                            servingSize = servingHint,
                            sourceScope = "unavailable"
                        ),
                        itemIdentityKey = itemIdentityKey,
                        restaurantKey = restaurantKey,
                        itemKey = itemKey,
                        servingSizeKey = servingHint,
                        sourceScope = "unavailable",
                        status = NutritionVerificationStatus.UNAVAILABLE.name,
                        caloriesKcal = null,
                        proteinG = null,
                        carbsG = null,
                        fatG = null,
                        fiberG = null,
                        caloriesMinKcal = null,
                        caloriesMaxKcal = null,
                        proteinMinG = null,
                        proteinMaxG = null,
                        carbsMinG = null,
                        carbsMaxG = null,
                        fatMinG = null,
                        fatMaxG = null,
                        isApproximate = false,
                        sourceName = null,
                        market = "Egypt",
                        servingSize = null,
                        retrievedOrUpdatedDate = null,
                        assumptionsNote = null,
                        reasonCode = remoteResult.reasonCode,
                        fetchedAtEpochMs = now
                    )
                )
                remoteResult
            }
            is MenuNutritionLookupResult.Error -> {
                // If network fails or rate-limited, keep stale cache if we have it rather than wiping data
                if (existingCached != null) {
                    existingCached.toLookupResult()
                } else {
                    remoteResult
                }
            }
            MenuNutritionLookupResult.Loading -> remoteResult
        }
    }

    private suspend fun persistAvailableResult(
        restaurantKey: String,
        itemKey: String,
        itemIdentityKey: String,
        result: MenuNutritionLookupResult.Available,
        sourceScope: String
    ) {
        val dao = cacheDao ?: return
        val n = result.nutrition
        val serving = n.servingSize ?: "standard_serving"
        val cacheKey = MenuNutritionEngine.buildCacheKey(
            restaurantOrBranchKey = restaurantKey,
            menuItemKey = itemKey,
            servingSize = serving,
            sourceScope = sourceScope
        )
        dao.upsert(
            CachedNutritionEntity(
                cacheKey = cacheKey,
                itemIdentityKey = itemIdentityKey,
                restaurantKey = restaurantKey,
                itemKey = itemKey,
                servingSizeKey = serving,
                sourceScope = sourceScope,
                status = n.verificationStatus.name,
                caloriesKcal = n.caloriesKcal,
                proteinG = n.proteinG,
                carbsG = n.carbsG,
                fatG = n.fatG,
                fiberG = n.fiberG,
                caloriesMinKcal = n.caloriesMinKcal,
                caloriesMaxKcal = n.caloriesMaxKcal,
                proteinMinG = n.proteinMinG,
                proteinMaxG = n.proteinMaxG,
                carbsMinG = n.carbsMinG,
                carbsMaxG = n.carbsMaxG,
                fatMinG = n.fatMinG,
                fatMaxG = n.fatMaxG,
                isApproximate = n.isApproximate,
                sourceName = n.sourceName,
                market = n.market,
                servingSize = n.servingSize,
                retrievedOrUpdatedDate = n.retrievedOrUpdatedDate,
                assumptionsNote = n.assumptionsNote,
                reasonCode = null,
                fetchedAtEpochMs = result.fetchedAtEpochMs
            )
        )
    }

    private fun fetchFromBackend(
        baseUrl: String,
        restaurantName: String,
        itemName: String,
        description: String,
        servingSizeHint: String
    ): MenuNutritionLookupResult {
        return try {
            val payload = JSONObject().apply {
                put("restaurantName", restaurantName)
                put("itemName", itemName)
                put("description", description)
                put("servingSizeHint", servingSizeHint)
                put("market", "Egypt")
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/api/nutrition/resolve")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 429) {
                    return MenuNutritionLookupResult.Unavailable(reasonCode = "RATE_LIMITED")
                }
                if (!response.isSuccessful) {
                    return MenuNutritionLookupResult.Error("HTTP_${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return MenuNutritionLookupResult.Unavailable(reasonCode = "EMPTY_RESPONSE")
                }
                MenuNutritionEngine.parseBackendNutritionResponse(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MenuNutritionLookupResult.Error(e.message ?: "NETWORK_ERROR")
        }
    }

    companion object {
        const val PLACEHOLDER_BACKEND_URL = "NUTRITION_BACKEND_URL_UNCONFIGURED"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }
}
