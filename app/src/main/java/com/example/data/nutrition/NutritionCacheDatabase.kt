package com.example.data.nutrition

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.DataProvenance
import com.example.data.model.NutritionFacts
import com.example.data.model.NutritionVerificationStatus
import com.example.nutrition.MenuNutritionEngine
import com.example.nutrition.MenuNutritionLookupResult
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "menu_nutrition_cache")
data class CachedNutritionEntity(
    @PrimaryKey val cacheKey: String,
    val itemIdentityKey: String,
    val restaurantKey: String,
    val itemKey: String,
    val servingSizeKey: String,
    val sourceScope: String,
    val status: String,
    val caloriesKcal: Int?,
    val proteinG: Int?,
    val carbsG: Int?,
    val fatG: Int?,
    val fiberG: Int?,
    val caloriesMinKcal: Int?,
    val caloriesMaxKcal: Int?,
    val proteinMinG: Int?,
    val proteinMaxG: Int?,
    val carbsMinG: Int?,
    val carbsMaxG: Int?,
    val fatMinG: Int?,
    val fatMaxG: Int?,
    val isApproximate: Boolean,
    val sourceName: String?,
    val market: String?,
    val servingSize: String?,
    val retrievedOrUpdatedDate: String?,
    val assumptionsNote: String?,
    val reasonCode: String?,
    val fetchedAtEpochMs: Long
) {
    fun toLookupResult(nowEpochMs: Long = System.currentTimeMillis()): MenuNutritionLookupResult {
        val statusEnum = runCatching { NutritionVerificationStatus.valueOf(status) }
            .getOrDefault(NutritionVerificationStatus.UNAVAILABLE)
        val stale = MenuNutritionEngine.isCacheEntryStale(fetchedAtEpochMs, statusEnum, nowEpochMs)

        if (statusEnum == NutritionVerificationStatus.UNAVAILABLE ||
            caloriesKcal == null || proteinG == null || carbsG == null || fatG == null
        ) {
            return MenuNutritionLookupResult.Unavailable(
                reasonCode = reasonCode,
                fetchedAtEpochMs = fetchedAtEpochMs
            )
        }

        val isVerified = statusEnum == NutritionVerificationStatus.VERIFIED
        return MenuNutritionLookupResult.Available(
            nutrition = NutritionFacts(
                caloriesKcal = caloriesKcal,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                fiberG = fiberG,
                provenance = if (isVerified) DataProvenance.VERIFIED_RESTAURANT else DataProvenance.ESTIMATED,
                caloriesMinKcal = caloriesMinKcal,
                caloriesMaxKcal = caloriesMaxKcal,
                proteinMinG = proteinMinG,
                proteinMaxG = proteinMaxG,
                carbsMinG = carbsMinG,
                carbsMaxG = carbsMaxG,
                fatMinG = fatMinG,
                fatMaxG = fatMaxG,
                isApproximate = !isVerified || isApproximate,
                sourceName = sourceName,
                market = market,
                servingSize = servingSize,
                retrievedOrUpdatedDate = retrievedOrUpdatedDate,
                assumptionsNote = assumptionsNote
            ),
            isStale = stale,
            fetchedAtEpochMs = fetchedAtEpochMs
        )
    }
}

@Dao
interface NutritionCacheDao {
    @Query("SELECT * FROM menu_nutrition_cache ORDER BY fetchedAtEpochMs DESC")
    fun observeAll(): Flow<List<CachedNutritionEntity>>

    @Query("SELECT * FROM menu_nutrition_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByCacheKey(cacheKey: String): CachedNutritionEntity?

    @Query("SELECT * FROM menu_nutrition_cache WHERE itemIdentityKey = :itemIdentityKey ORDER BY fetchedAtEpochMs DESC LIMIT 1")
    suspend fun getLatestForItem(itemIdentityKey: String): CachedNutritionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedNutritionEntity)

    @Query("DELETE FROM menu_nutrition_cache WHERE itemIdentityKey = :itemIdentityKey")
    suspend fun deleteForItem(itemIdentityKey: String)
}

@Database(entities = [CachedNutritionEntity::class], version = 1, exportSchema = false)
abstract class NutritionCacheDatabase : RoomDatabase() {
    abstract fun nutritionCacheDao(): NutritionCacheDao

    companion object {
        @Volatile
        private var instance: NutritionCacheDatabase? = null

        fun getInstance(context: Context): NutritionCacheDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NutritionCacheDatabase::class.java,
                    "tabaqly_nutrition_cache.db"
                ).build().also { instance = it }
            }
        }
    }
}
