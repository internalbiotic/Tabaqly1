package com.example.nutrition

import com.example.data.model.AvoidedFood
import com.example.data.model.CravingOccasion
import com.example.data.model.EatingStyle
import com.example.data.model.FoodCategory
import com.example.data.model.LovedFoodCatalog
import com.example.data.model.MenuItem
import com.example.data.model.PlanLabel
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import kotlin.math.roundToInt

/**
 * Dedicated, pure-Kotlin nutrition calculation and recommendation module for Tabaqly.
 *
 * Units:
 * - Height: centimeters (cm)
 * - Weight: kilograms (kg)
 * - Energy: kilocalories (kcal/day)
 * - Macronutrients: grams (g/day)
 *
 * Standard equation used for adult BMR estimates:
 * Mifflin-St Jeor (1990):
 * - Male:   (10 * weightKg) + (6.25 * heightCm) - (5 * ageYears) + 5
 * - Female: (10 * weightKg) + (6.25 * heightCm) - (5 * ageYears) - 161
 * - Unspecified (optional gender omitted): (10 * weightKg) + (6.25 * heightCm) - (5 * ageYears) - 78
 *   (midpoint between +5 and -161).
 */
object NutritionCalculator {

    const val MIN_ADULT_AGE = 18
    const val MIN_HEIGHT_CM = 120.0
    const val MAX_HEIGHT_CM = 230.0
    const val MIN_WEIGHT_KG = 35.0
    const val MAX_WEIGHT_KG = 250.0
    const val MIN_TIMELINE_WEEKS = 1
    const val MAX_TIMELINE_WEEKS = 104

    // Safety thresholds to prevent extreme or rapid weight-change recommendations
    const val MAX_SAFE_WEEKLY_LOSS_KG = 1.0
    const val MAX_SAFE_WEEKLY_GAIN_KG = 0.75
    const val MIN_SAFE_GOAL_BMI = 18.5
    const val MIN_SAFE_KCAL_FEMALE_OR_UNSPECIFIED = 1200
    const val MIN_SAFE_KCAL_MALE = 1500
    const val KCAL_PER_KG_BODY_WEIGHT = 7700.0

    enum class ActivityLevel(val multiplier: Double) {
        SEDENTARY(1.2),
        LIGHT(1.375),
        MODERATE(1.55),
        ACTIVE(1.725),
        VERY_ACTIVE(1.9)
    }

    enum class BiologicalSexOption {
        PREFER_NOT_TO_SAY,
        FEMALE,
        MALE
    }

    data class AdultNutritionInput(
        val birthYear: Int,
        val birthMonth: Int = 1,
        val birthDay: Int = 1,
        val currentYear: Int,
        val currentMonth: Int = 1,
        val currentDay: Int = 1,
        val heightCm: Double,
        val currentWeightKg: Double,
        val goalWeightKg: Double,
        val timelineWeeks: Int,
        val activityLevel: ActivityLevel,
        val sexOption: BiologicalSexOption = BiologicalSexOption.PREFER_NOT_TO_SAY
    )

    data class NutritionTargets(
        val dailyCaloriesKcal: Int,
        val proteinG: Int,
        val carbsG: Int,
        val fatG: Int,
        val label: PlanLabel
    )

    sealed interface CalculationResult {
        data class Success(
            val targets: NutritionTargets,
            val estimatedBmrKcal: Int,
            val estimatedTdeeKcal: Int,
            val weeklyChangeKg: Double
        ) : CalculationResult

        data object Under18NotAllowed : CalculationResult
        data class InvalidInput(val field: String) : CalculationResult
        data class UnsafeGoal(val reason: UnsafeReason) : CalculationResult
    }

    enum class UnsafeReason {
        RAPID_WEIGHT_LOSS,
        RAPID_WEIGHT_GAIN,
        LOW_GOAL_BMI,
        BELOW_MINIMUM_CALORIES
    }

    fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> {
            val isLeap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)
            if (isLeap) 29 else 28
        }
        else -> 30
    }

    fun calculateAge(
        birthYear: Int,
        birthMonth: Int,
        birthDay: Int,
        currentYear: Int,
        currentMonth: Int,
        currentDay: Int
    ): Int {
        val safeMonth = birthMonth.coerceIn(1, 12)
        val safeDay = birthDay.coerceIn(1, daysInMonth(birthYear, safeMonth))
        var age = currentYear - birthYear
        if (currentMonth < safeMonth || (currentMonth == safeMonth && currentDay < safeDay)) {
            age -= 1
        }
        return age.coerceAtLeast(0)
    }

    fun isUnder18(
        birthYear: Int,
        birthMonth: Int,
        birthDay: Int,
        currentYear: Int,
        currentMonth: Int,
        currentDay: Int
    ): Boolean {
        return calculateAge(birthYear, birthMonth, birthDay, currentYear, currentMonth, currentDay) < MIN_ADULT_AGE
    }

    fun isUnder18(birthYear: Int, currentYear: Int): Boolean {
        return (currentYear - birthYear) < MIN_ADULT_AGE
    }

    fun calculateAdultTargets(input: AdultNutritionInput): CalculationResult {
        val age = calculateAge(
            birthYear = input.birthYear,
            birthMonth = input.birthMonth,
            birthDay = input.birthDay,
            currentYear = input.currentYear,
            currentMonth = input.currentMonth,
            currentDay = input.currentDay
        )
        if (age < MIN_ADULT_AGE) {
            return CalculationResult.Under18NotAllowed
        }
        if (input.heightCm !in MIN_HEIGHT_CM..MAX_HEIGHT_CM) {
            return CalculationResult.InvalidInput("heightCm")
        }
        if (input.currentWeightKg !in MIN_WEIGHT_KG..MAX_WEIGHT_KG) {
            return CalculationResult.InvalidInput("currentWeightKg")
        }
        if (input.goalWeightKg !in MIN_WEIGHT_KG..MAX_WEIGHT_KG) {
            return CalculationResult.InvalidInput("goalWeightKg")
        }
        if (input.timelineWeeks !in MIN_TIMELINE_WEEKS..MAX_TIMELINE_WEEKS) {
            return CalculationResult.InvalidInput("timelineWeeks")
        }

        val heightMeters = input.heightCm / 100.0
        val goalBmi = input.goalWeightKg / (heightMeters * heightMeters)
        if (input.goalWeightKg < input.currentWeightKg && goalBmi < MIN_SAFE_GOAL_BMI) {
            return CalculationResult.UnsafeGoal(UnsafeReason.LOW_GOAL_BMI)
        }

        val totalDeltaKg = input.goalWeightKg - input.currentWeightKg
        val weeklyChangeKg = totalDeltaKg / input.timelineWeeks.toDouble()

        if (weeklyChangeKg < -MAX_SAFE_WEEKLY_LOSS_KG) {
            return CalculationResult.UnsafeGoal(UnsafeReason.RAPID_WEIGHT_LOSS)
        }
        if (weeklyChangeKg > MAX_SAFE_WEEKLY_GAIN_KG) {
            return CalculationResult.UnsafeGoal(UnsafeReason.RAPID_WEIGHT_GAIN)
        }

        val sexOffset = when (input.sexOption) {
            BiologicalSexOption.MALE -> 5.0
            BiologicalSexOption.FEMALE -> -161.0
            BiologicalSexOption.PREFER_NOT_TO_SAY -> -78.0
        }

        val bmr = (10.0 * input.currentWeightKg) + (6.25 * input.heightCm) - (5.0 * age) + sexOffset
        val tdee = bmr * input.activityLevel.multiplier
        val dailyCalorieDelta = (weeklyChangeKg * KCAL_PER_KG_BODY_WEIGHT) / 7.0
        val targetCalories = (tdee + dailyCalorieDelta).roundToInt()

        val minSafeCalories = if (input.sexOption == BiologicalSexOption.MALE) {
            MIN_SAFE_KCAL_MALE
        } else {
            MIN_SAFE_KCAL_FEMALE_OR_UNSPECIFIED
        }

        if (targetCalories < minSafeCalories) {
            return CalculationResult.UnsafeGoal(UnsafeReason.BELOW_MINIMUM_CALORIES)
        }

        // Balanced macro distribution: 25% protein (4 kcal/g), 28% fat (9 kcal/g), 47% carbs (4 kcal/g)
        val proteinG = ((targetCalories * 0.25) / 4.0).roundToInt()
        val fatG = ((targetCalories * 0.28) / 9.0).roundToInt()
        val carbsG = ((targetCalories * 0.47) / 4.0).roundToInt()

        return CalculationResult.Success(
            targets = NutritionTargets(
                dailyCaloriesKcal = targetCalories,
                proteinG = proteinG,
                carbsG = carbsG,
                fatG = fatG,
                label = PlanLabel.ESTIMATED
            ),
            estimatedBmrKcal = bmr.roundToInt(),
            estimatedTdeeKcal = tdee.roundToInt(),
            weeklyChangeKg = weeklyChangeKg
        )
    }

    data class MealComparison(
        val caloriesPercent: Int,
        val proteinPercent: Int,
        val carbsPercent: Int,
        val fatPercent: Int
    )

    fun compareItemToTargets(
        item: MenuItem,
        targets: NutritionTargets
    ): MealComparison? {
        val nutrition = item.nutrition ?: return null
        return compareNutritionToTargets(nutrition, targets)
    }

    fun compareNutritionToTargets(
        nutrition: com.example.data.model.NutritionFacts,
        targets: NutritionTargets
    ): MealComparison? {
        if (targets.dailyCaloriesKcal <= 0) return null
        val calPct = ((nutrition.caloriesKcal.toDouble() / targets.dailyCaloriesKcal) * 100.0).roundToInt()
        val proPct = if (targets.proteinG > 0) {
            ((nutrition.proteinG.toDouble() / targets.proteinG) * 100.0).roundToInt()
        } else 0
        val carbPct = if (targets.carbsG > 0) {
            ((nutrition.carbsG.toDouble() / targets.carbsG) * 100.0).roundToInt()
        } else 0
        val fatPct = if (targets.fatG > 0) {
            ((nutrition.fatG.toDouble() / targets.fatG) * 100.0).roundToInt()
        } else 0
        return MealComparison(
            caloriesPercent = calPct,
            proteinPercent = proPct,
            carbsPercent = carbPct,
            fatPercent = fatPct
        )
    }
}

/**
 * Neutral, non-judgmental meal recommendation engine.
 * Never creates or recommends weight-loss/gain targets for under-18 users.
 */
object MealRecommendationEngine {

    data class ForYouFilters(
        val category: FoodCategory? = null,
        val restaurantId: String? = null,
        val cuisine: String? = null,
        val areaQuery: String = "",
        val maxDistanceKm: Double = 25.0,
        val priceTier: PriceTier? = null,
        val savedPreferencesOnly: Boolean = false,
        val craving: CravingOccasion? = null
    ) {
        val activeFilterCount: Int
            get() {
                var count = 0
                if (category != null) count++
                if (!restaurantId.isNullOrBlank()) count++
                if (!cuisine.isNullOrBlank()) count++
                if (areaQuery.isNotBlank()) count++
                if (maxDistanceKm < 24.5) count++
                if (priceTier != null) count++
                if (savedPreferencesOnly) count++
                if (craving != null) count++
                return count
            }
    }

    data class RecommendedMeal(
        val restaurant: Restaurant,
        val item: MenuItem,
        val matchScore: Int,
        val reasonEn: String,
        val reasonAr: String
    ) {
        fun localizedReason(isArabic: Boolean): String = if (isArabic) reasonAr else reasonEn
    }

    fun recommendMeals(
        restaurants: List<Restaurant>,
        eatingStyles: Set<EatingStyle>,
        lovedCategories: Set<FoodCategory>,
        lovedFoods: Set<String> = emptySet(),
        avoidedFoods: Set<AvoidedFood>,
        underEighteen: Boolean,
        savedTargets: NutritionCalculator.NutritionTargets?,
        categoryFilter: FoodCategory? = null,
        forYouFilters: ForYouFilters = ForYouFilters(),
        favoriteRestaurantIds: Set<String> = emptySet(),
        usefulMealIds: Set<String> = emptySet(),
        dislikedMealIds: Set<String> = emptySet()
    ): List<RecommendedMeal> {
        val effectiveCategory = forYouFilters.category ?: categoryFilter
        val effectiveStyles = eatingStyles.filter { it != EatingStyle.NO_SPECIFIC }.toSet()
        val selectedFoodOptions = lovedFoods.mapNotNull { LovedFoodCatalog.findById(it) }

        // For under-18 users, only honor USER_ENTERED plans provided by their professional; never ESTIMATED.
        val usableTargets = when {
            savedTargets == null -> null
            underEighteen && savedTargets.label != PlanLabel.USER_ENTERED -> null
            else -> savedTargets
        }

        val candidates = mutableListOf<RecommendedMeal>()

        for (restaurant in restaurants) {
            if (!forYouFilters.restaurantId.isNullOrBlank() && restaurant.id != forYouFilters.restaurantId) continue
            val restDist = restaurant.distanceKm
            if (restDist != null && restDist > forYouFilters.maxDistanceKm) continue
            if (forYouFilters.priceTier != null && restaurant.priceTier != forYouFilters.priceTier) continue
            if (!forYouFilters.cuisine.isNullOrBlank() &&
                !restaurant.cuisineEn.contains(forYouFilters.cuisine, ignoreCase = true) &&
                !restaurant.cuisineAr.contains(forYouFilters.cuisine)
            ) continue
            if (forYouFilters.areaQuery.isNotBlank()) {
                val q = forYouFilters.areaQuery.trim()
                val matchesArea = restaurant.neighborhoodEn.contains(q, ignoreCase = true) ||
                    restaurant.neighborhoodAr.contains(q) ||
                    restaurant.cityEn.contains(q, ignoreCase = true) ||
                    restaurant.cityAr.contains(q) ||
                    restaurant.nameEn.contains(q, ignoreCase = true) ||
                    restaurant.nameAr.contains(q)
                if (!matchesArea) continue
            }

            for (item in restaurant.menuItems) {
                if (effectiveCategory != null && item.category != effectiveCategory) continue
                if (item.id in dislikedMealIds) continue
                if (forYouFilters.craving != null && forYouFilters.craving !in item.resolvedCravingTags()) continue

                // Hard filter: exclude avoided allergens/ingredients
                if (item.allergensPresent.any { it in avoidedFoods }) continue

                // Hard filter for strict dietary patterns
                if (EatingStyle.VEGAN in effectiveStyles && EatingStyle.VEGAN !in item.dietaryTags) continue
                if (EatingStyle.VEGETARIAN in effectiveStyles &&
                    EatingStyle.VEGETARIAN !in item.dietaryTags &&
                    EatingStyle.VEGAN !in item.dietaryTags
                ) continue
                if (EatingStyle.PESCATARIAN in effectiveStyles &&
                    EatingStyle.PESCATARIAN !in item.dietaryTags &&
                    EatingStyle.VEGETARIAN !in item.dietaryTags &&
                    EatingStyle.VEGAN !in item.dietaryTags
                ) continue

                var score = 10
                var matchedPreference = false
                var reasonEn = "Matches your preferences nearby"
                var reasonAr = "يناسب تفضيلاتك بالقرب منك"

                if (restaurant.id in favoriteRestaurantIds) {
                    score += 14
                    matchedPreference = true
                    reasonEn = "From one of your favorite restaurants"
                    reasonAr = "من أحد مطاعمك المفضلة"
                }

                if (item.category in lovedCategories) {
                    score += 18
                    matchedPreference = true
                    reasonEn = "In your preferred ${friendlyCategoryEn(item.category)} category"
                    reasonAr = "ضمن فئة ${friendlyCategoryAr(item.category)} المفضلة لديك"
                }

                val matchedFood = selectedFoodOptions.firstOrNull { opt ->
                    val haystack = "${item.nameEn} ${item.descriptionEn} ${item.nameAr} ${item.descriptionAr}".lowercase()
                    opt.matchKeywords.any { kw -> haystack.contains(kw.lowercase()) }
                }
                if (matchedFood != null) {
                    score += 22
                    matchedPreference = true
                    reasonEn = "Matches your pick: ${matchedFood.labelEn}"
                    reasonAr = "يناسب اختيارك: ${matchedFood.labelAr}"
                }

                val matchedStyles = effectiveStyles.intersect(item.dietaryTags)
                if (matchedStyles.isNotEmpty()) {
                    score += 25
                    matchedPreference = true
                    val style = matchedStyles.first()
                    reasonEn = "Matches your ${friendlyStyleEn(style)} preference"
                    reasonAr = "يتوافق مع تفضيلك (${friendlyStyleAr(style)})"
                }

                val nutrition = item.nutrition
                if (usableTargets != null && nutrition != null) {
                    val mealCalShare = nutrition.caloriesKcal.toDouble() / usableTargets.dailyCaloriesKcal.coerceAtLeast(1)
                    if (mealCalShare in 0.18..0.42) {
                        score += 20
                        matchedPreference = true
                        reasonEn = "Fits comfortably within your saved daily plan range"
                        reasonAr = "ينسجم مع نطاق خطتك اليومية المحفوظة"
                    }
                    if (usableTargets.proteinG > 0 && nutrition.proteinG >= (usableTargets.proteinG * 0.22)) {
                        score += 15
                        matchedPreference = true
                        reasonEn = "Fits your saved protein range"
                        reasonAr = "يناسب نطاق البروتين المحفوظ في خطتك"
                    }
                }

                if (item.id in usefulMealIds) {
                    score += 18
                    matchedPreference = true
                    reasonEn = "You marked this meal useful"
                    reasonAr = "أشرت إلى أن هذه الوجبة مفيدة لك"
                }

                forYouFilters.craving?.let { mood ->
                    score += 8
                    if (!matchedPreference) {
                        reasonEn = friendlyCravingReasonEn(mood)
                        reasonAr = friendlyCravingReasonAr(mood)
                    }
                }

                if (forYouFilters.savedPreferencesOnly && !matchedPreference) continue

                // Closer restaurants get slight priority
                score += (10 - (restaurant.distanceKm?.toInt() ?: 10)).coerceIn(0, 10)

                candidates += RecommendedMeal(
                    restaurant = restaurant,
                    item = item,
                    matchScore = score,
                    reasonEn = reasonEn,
                    reasonAr = reasonAr
                )
            }
        }

        return candidates.sortedByDescending { it.matchScore }
    }

    private fun friendlyCravingReasonEn(craving: CravingOccasion): String = when (craving) {
        CravingOccasion.SAVORY -> "Savory dish matching your current filter"
        CravingOccasion.QUICK_MEAL -> "Quick meal option nearby"
        CravingOccasion.LIGHT_FRESH -> "Light & fresh option nearby"
        CravingOccasion.HEARTY -> "Hearty meal option nearby"
        CravingOccasion.DESSERT -> "Dessert option matching your craving"
    }

    private fun friendlyCravingReasonAr(craving: CravingOccasion): String = when (craving) {
        CravingOccasion.SAVORY -> "طبق مالح يناسب اختيارك الحالي"
        CravingOccasion.QUICK_MEAL -> "خيار وجبة سريعة قريب منك"
        CravingOccasion.LIGHT_FRESH -> "خيار خفيف وطازج قريب منك"
        CravingOccasion.HEARTY -> "وجبة مشبعة تناسب اختيارك"
        CravingOccasion.DESSERT -> "حلوى تناسب مزاجك الحالي"
    }

    private fun friendlyCategoryEn(category: FoodCategory): String = when (category) {
        FoodCategory.MAIN_DISHES -> "main dishes"
        FoodCategory.PROTEINS -> "proteins"
        FoodCategory.BREAKFAST -> "breakfast"
        FoodCategory.SIDES -> "sides"
        FoodCategory.DRINKS -> "drinks"
        FoodCategory.DESSERT -> "dessert"
    }

    private fun friendlyCategoryAr(category: FoodCategory): String = when (category) {
        FoodCategory.MAIN_DISHES -> "الأطباق الرئيسية"
        FoodCategory.PROTEINS -> "البروتينات"
        FoodCategory.BREAKFAST -> "الفطار"
        FoodCategory.SIDES -> "المقبلات"
        FoodCategory.DRINKS -> "المشروبات"
        FoodCategory.DESSERT -> "الحلويات"
    }

    private fun friendlyStyleEn(style: EatingStyle): String = when (style) {
        EatingStyle.NO_SPECIFIC -> "general"
        EatingStyle.VEGETARIAN -> "vegetarian"
        EatingStyle.VEGAN -> "vegan"
        EatingStyle.PESCATARIAN -> "pescatarian"
        EatingStyle.HIGH_PROTEIN -> "higher-protein"
        EatingStyle.LOWER_CARB -> "lower-carb"
        EatingStyle.MEDITERRANEAN -> "Mediterranean"
        EatingStyle.GLUTEN_CONSCIOUS -> "gluten-conscious"
        EatingStyle.DAIRY_CONSCIOUS -> "dairy-conscious"
    }

    private fun friendlyStyleAr(style: EatingStyle): String = when (style) {
        EatingStyle.NO_SPECIFIC -> "عام"
        EatingStyle.VEGETARIAN -> "النباتي"
        EatingStyle.VEGAN -> "النباتي الصرف"
        EatingStyle.PESCATARIAN -> "الأسماك والنباتي"
        EatingStyle.HIGH_PROTEIN -> "البروتين الأعلى"
        EatingStyle.LOWER_CARB -> "الكربوهيدرات الأقل"
        EatingStyle.MEDITERRANEAN -> "نظام البحر المتوسط"
        EatingStyle.GLUTEN_CONSCIOUS -> "قليل الجلوتين"
        EatingStyle.DAIRY_CONSCIOUS -> "خالي/قليل الألبان"
    }
}
