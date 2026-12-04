package com.example.data.firestore

import android.content.Context
import com.example.R
import com.example.data.model.FavoriteRestaurant
import com.example.data.model.PlanLabel
import com.example.data.model.SavedMeal
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserProfileRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeFavorites(userId: String): Flow<List<FavoriteRestaurant>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val colRef = db.collection("users").document(userId).collection("favorites")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FavoriteRestaurant::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveUserProfile(profile: UserProfile): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val sanitized = sanitizeProfile(profile, uid)
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val existing = docRef.get().await()
            if (existing.exists()) {
                val updateMap = mutableMapOf<String, Any?>(
                    "displayName" to sanitized.displayName.takeIf { it.isNotBlank() }?.take(100),
                    "birthYear" to sanitized.birthYear,
                    "birthMonth" to sanitized.birthMonth,
                    "birthDay" to sanitized.birthDay,
                    "underEighteen" to sanitized.underEighteen,
                    "guardianPermissionGranted" to sanitized.guardianPermissionGranted,
                    "onboardingCompleted" to sanitized.onboardingCompleted,
                    "hideNutritionDetails" to sanitized.hideNutritionDetails,
                    "languageCode" to sanitized.languageCode,
                    "helpGoals" to sanitized.helpGoals.take(10),
                    "diningFrequency" to sanitized.diningFrequency.take(60),
                    "hardestPart" to sanitized.hardestPart.take(100),
                    "orderingHabit" to sanitized.orderingHabit.take(100),
                    "planSource" to sanitized.planSource.take(60),
                    "eatingStyles" to sanitized.eatingStyles.take(15),
                    "lovedCategories" to sanitized.lovedCategories.take(10),
                    "lovedFoods" to sanitized.lovedFoods.take(40),
                    "avoidedFoods" to sanitized.avoidedFoods.take(25),
                    "usefulMealIds" to sanitized.usefulMealIds.take(50),
                    "dislikedMealIds" to sanitized.dislikedMealIds.take(50),
                    "preferredNeighborhood" to sanitized.preferredNeighborhood.take(80),
                    "targetCalories" to sanitized.targetCalories,
                    "targetProteinG" to sanitized.targetProteinG,
                    "targetCarbsG" to sanitized.targetCarbsG,
                    "targetFatG" to sanitized.targetFatG,
                    "planLabel" to sanitized.planLabel,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                @Suppress("UNCHECKED_CAST")
                val filtered = updateMap.filterValues { it != null } as Map<String, Any>
                docRef.update(filtered).await()
            } else {
                docRef.set(sanitized.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateLanguageAndHideNutrition(
        languageCode: String? = null,
        hideNutritionDetails: Boolean? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) return Result.success(Unit)

            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (languageCode != null) {
                updates["languageCode"] = if (languageCode == "ar") "ar" else "en"
            }
            if (hideNutritionDetails != null) {
                updates["hideNutritionDetails"] = hideNutritionDetails
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addFavorite(favorite: FavoriteRestaurant): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/${favorite.restaurantId}"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(favorite.restaurantId)
            val docRef = db.collection("users").document(uid).collection("favorites").document(safeId)
            docPath = docRef.path
            docRef.set(favorite.copy(restaurantId = safeId).toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeFavorite(restaurantId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/favorites/$restaurantId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(restaurantId)
            val docRef = db.collection("users").document(uid).collection("favorites").document(safeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    fun observeSavedMeals(userId: String): Flow<List<SavedMeal>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val colRef = db.collection("users").document(uid).collection("savedMeals")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedMeal::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, colRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveMeal(savedMeal: SavedMeal): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/savedMeals/${savedMeal.mealKey}"
        return try {
            val uid = requireUserId()
            val safeKey = sanitizeDocId(savedMeal.mealKey)
            val docRef = db.collection("users").document(uid).collection("savedMeals").document(safeKey)
            docPath = docRef.path
            docRef.set(savedMeal.copy(mealKey = safeKey).toCreateMap()).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeSavedMeal(mealKey: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/savedMeals/$mealKey"
        return try {
            val uid = requireUserId()
            val safeKey = sanitizeDocId(mealKey)
            val docRef = db.collection("users").document(uid).collection("savedMeals").document(safeKey)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateMealFeedback(
        usefulMealIds: List<String>,
        dislikedMealIds: List<String>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) return Result.success(Unit)
            docRef.update(
                mapOf(
                    "usefulMealIds" to usefulMealIds.distinct().take(50),
                    "dislikedMealIds" to dislikedMealIds.distinct().take(50),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val favDocs = db.collection("users").document(uid).collection("favorites").get().await()
            for (doc in favDocs.documents) {
                doc.reference.delete().await()
            }
            val savedMealDocs = db.collection("users").document(uid).collection("savedMeals").get().await()
            for (doc in savedMealDocs.documents) {
                doc.reference.delete().await()
            }
            db.collection("users").document(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun sanitizeProfile(profile: UserProfile, uid: String): UserProfile {
        val safePlanLabel = if (profile.underEighteen && profile.planLabel == PlanLabel.ESTIMATED.name) {
            PlanLabel.NONE.name
        } else {
            profile.planLabel
        }
        val safeYear = profile.birthYear.coerceIn(1900, 2030)
        val safeMonth = profile.birthMonth.coerceIn(1, 12)
        val safeDay = profile.birthDay.coerceIn(1, 31)
        return profile.copy(
            userId = uid,
            birthYear = safeYear,
            birthMonth = safeMonth,
            birthDay = safeDay,
            languageCode = if (profile.languageCode == "ar") "ar" else "en",
            planLabel = safePlanLabel,
            targetCalories = profile.targetCalories?.coerceIn(600L, 6000L),
            targetProteinG = profile.targetProteinG?.coerceIn(0L, 500L),
            targetCarbsG = profile.targetCarbsG?.coerceIn(0L, 900L),
            targetFatG = profile.targetFatG?.coerceIn(0L, 300L)
        )
    }

    companion object {
        fun sanitizeDocId(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            return cleaned.take(128).ifBlank { "restaurant" }
        }
    }
}
