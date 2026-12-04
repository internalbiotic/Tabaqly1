package com.example

import com.example.data.model.AvoidedFood
import com.example.data.model.CravingOccasion
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.FoodCategory
import com.example.data.model.PlanLabel
import com.example.data.restaurants.DetectedMenuDish
import com.example.data.restaurants.MenuScannerRepository
import com.example.data.sample.EgyptSampleData
import com.example.nutrition.MealRecommendationEngine
import com.example.nutrition.NutritionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NutritionCalculatorTest {

    @Test
    fun `isUnder18 detects minors accurately from full birth date`() {
        // Year-only sanity check
        assertTrue(NutritionCalculator.isUnder18(birthYear = 2010, currentYear = 2026))
        assertTrue(NutritionCalculator.isUnder18(birthYear = 2009, currentYear = 2026))
        assertFalse(NutritionCalculator.isUnder18(birthYear = 2008, currentYear = 2026))
        assertFalse(NutritionCalculator.isUnder18(birthYear = 1995, currentYear = 2026))

        // Full date boundary: current date = 2026-06-15
        // Born 2008-06-15 -> turns 18 today (not under 18)
        assertFalse(NutritionCalculator.isUnder18(2008, 6, 15, 2026, 6, 15))
        // Born 2008-06-16 -> turns 18 tomorrow (still 17 -> under 18)
        assertTrue(NutritionCalculator.isUnder18(2008, 6, 16, 2026, 6, 15))
        // Born 2008-07-01 -> birthday next month (still 17 -> under 18)
        assertTrue(NutritionCalculator.isUnder18(2008, 7, 1, 2026, 6, 15))
        // Leap day handling
        assertEquals(29, NutritionCalculator.daysInMonth(2024, 2))
        assertEquals(28, NutritionCalculator.daysInMonth(2025, 2))
    }

    @Test
    fun `calculateAdultTargets rejects under-18 users`() {
        val result = NutritionCalculator.calculateAdultTargets(
            NutritionCalculator.AdultNutritionInput(
                birthYear = 2008,
                birthMonth = 12,
                birthDay = 20,
                currentYear = 2026,
                currentMonth = 6,
                currentDay = 15,
                heightCm = 165.0,
                currentWeightKg = 60.0,
                goalWeightKg = 58.0,
                timelineWeeks = 8,
                activityLevel = NutritionCalculator.ActivityLevel.MODERATE
            )
        )
        assertEquals(NutritionCalculator.CalculationResult.Under18NotAllowed, result)
    }

    @Test
    fun `calculateAdultTargets computes Mifflin-St Jeor estimate for adult`() {
        val result = NutritionCalculator.calculateAdultTargets(
            NutritionCalculator.AdultNutritionInput(
                birthYear = 1996,
                currentYear = 2026, // age 30
                heightCm = 175.0,
                currentWeightKg = 75.0,
                goalWeightKg = 72.0,
                timelineWeeks = 12, // -0.25 kg/week (-275 kcal/day)
                activityLevel = NutritionCalculator.ActivityLevel.MODERATE,
                sexOption = NutritionCalculator.BiologicalSexOption.MALE
            )
        )
        assertTrue(result is NutritionCalculator.CalculationResult.Success)
        val success = result as NutritionCalculator.CalculationResult.Success
        // Male BMR = 10*75 + 6.25*175 - 5*30 + 5 = 750 + 1093.75 - 150 + 5 = 1698.75 -> 1699
        assertEquals(1699, success.estimatedBmrKcal)
        assertEquals(PlanLabel.ESTIMATED, success.targets.label)
        assertTrue(success.targets.dailyCaloriesKcal in 2200..2500)
        assertTrue(success.targets.proteinG > 100)
    }

    @Test
    fun `calculateAdultTargets blocks rapid weight loss and extreme low calorie goals`() {
        val rapidLoss = NutritionCalculator.calculateAdultTargets(
            NutritionCalculator.AdultNutritionInput(
                birthYear = 1994,
                currentYear = 2026,
                heightCm = 165.0,
                currentWeightKg = 75.0,
                goalWeightKg = 60.0,
                timelineWeeks = 5, // -3 kg/week -> unsafe
                activityLevel = NutritionCalculator.ActivityLevel.LIGHT
            )
        )
        assertEquals(
            NutritionCalculator.CalculationResult.UnsafeGoal(
                NutritionCalculator.UnsafeReason.RAPID_WEIGHT_LOSS
            ),
            rapidLoss
        )

        val lowBmi = NutritionCalculator.calculateAdultTargets(
            NutritionCalculator.AdultNutritionInput(
                birthYear = 1994,
                currentYear = 2026,
                heightCm = 175.0,
                currentWeightKg = 60.0,
                goalWeightKg = 50.0, // BMI 16.3 < 18.5
                timelineWeeks = 20,
                activityLevel = NutritionCalculator.ActivityLevel.MODERATE
            )
        )
        assertEquals(
            NutritionCalculator.CalculationResult.UnsafeGoal(
                NutritionCalculator.UnsafeReason.LOW_GOAL_BMI
            ),
            lowBmi
        )
    }

    @Test
    fun `recommendation engine excludes avoided allergens and ignores estimated plans for minors`() {
        val recs = MealRecommendationEngine.recommendMeals(
            restaurants = EgyptSampleData.restaurants,
            eatingStyles = setOf(EatingStyle.VEGETARIAN),
            lovedCategories = setOf(FoodCategory.MAIN_DISHES, FoodCategory.BREAKFAST),
            lovedFoods = setOf("koshary", "ful_taameya"),
            avoidedFoods = setOf(AvoidedFood.SESAME_TAHINI),
            underEighteen = true,
            savedTargets = NutritionCalculator.NutritionTargets(
                dailyCaloriesKcal = 1500,
                proteinG = 100,
                carbsG = 160,
                fatG = 50,
                label = PlanLabel.ESTIMATED
            )
        )
        assertTrue(recs.isNotEmpty())
        assertTrue(recs.none { AvoidedFood.SESAME_TAHINI in it.item.allergensPresent })
        assertTrue(recs.all { EatingStyle.VEGETARIAN in it.item.dietaryTags || EatingStyle.VEGAN in it.item.dietaryTags })
    }

    @Test
    fun `recommendation engine supports craving filter, savedPreferencesOnly, and meal feedback`() {
        val dessertFilter = MealRecommendationEngine.ForYouFilters(
            craving = CravingOccasion.DESSERT
        )
        assertEquals(1, dessertFilter.activeFilterCount)

        val dessertRecs = MealRecommendationEngine.recommendMeals(
            restaurants = EgyptSampleData.restaurants,
            eatingStyles = setOf(EatingStyle.NO_SPECIFIC),
            lovedCategories = emptySet(),
            avoidedFoods = emptySet(),
            underEighteen = false,
            savedTargets = null,
            forYouFilters = dessertFilter
        )
        assertTrue(dessertRecs.isNotEmpty())
        assertTrue(dessertRecs.all { CravingOccasion.DESSERT in it.item.resolvedCravingTags() })

        val hiddenId = dessertRecs.first().item.id
        val usefulId = dessertRecs.last().item.id
        val feedbackRecs = MealRecommendationEngine.recommendMeals(
            restaurants = EgyptSampleData.restaurants,
            eatingStyles = setOf(EatingStyle.NO_SPECIFIC),
            lovedCategories = emptySet(),
            avoidedFoods = emptySet(),
            underEighteen = false,
            savedTargets = null,
            forYouFilters = dessertFilter,
            usefulMealIds = setOf(usefulId),
            dislikedMealIds = setOf(hiddenId)
        )
        assertTrue(feedbackRecs.none { it.item.id == hiddenId })
        assertTrue(feedbackRecs.any { it.item.id == usefulId })
    }

    @Test
    fun `menu scanner matcher maps known dishes and leaves unknown dishes honestly unverified`() {
        val dishes = listOf(
            DetectedMenuDish(
                id = "d1",
                visibleName = "Baladi Ful",
                visiblePriceText = "95 EGP",
                visiblePriceEgp = 95,
                category = FoodCategory.BREAKFAST,
                selected = true
            ),
            DetectedMenuDish(
                id = "d2",
                visibleName = "Mystery House Pasta",
                visiblePriceText = "210 EGP",
                visiblePriceEgp = 210,
                category = FoodCategory.MAIN_DISHES,
                selected = true
            ),
            DetectedMenuDish(
                id = "d3",
                visibleName = "Unchecked Item",
                selected = false
            )
        )

        val matches = MenuScannerRepository.matchReviewedDishesToRestaurants(
            reviewedDishes = dishes,
            availableRestaurants = EgyptSampleData.restaurants,
            preferredRestaurantId = "zooba_zamalek"
        )

        assertEquals(2, matches.size)
        assertTrue(matches[0].isMatchedToKnownMenu)
        assertEquals("zooba_zamalek", matches[0].matchedRestaurant?.id)

        assertFalse(matches[1].isMatchedToKnownMenu)
        assertEquals(DataProvenance.SCANNED_UNVERIFIED, matches[1].menuItem.provenance)
        assertNull(matches[1].menuItem.nutrition)
        assertTrue(matches[1].menuItem.ingredientsEn.isEmpty())
        assertEquals(210, matches[1].menuItem.priceEgp)
    }

    @Test
    fun `onboarding data has 5 popular brands, rich food categories, and no halal filter`() {
        assertEquals(
            listOf(
                "Bazooka Fried Chicken",
                "Buffalo Burger",
                "McDonald’s",
                "Karam El Sham",
                "Willy’s"
            ),
            EgyptSampleData.favoriteOnboardingRestaurants.map { it.nameEn }
        )

        val mainDishIds = com.example.data.model.LovedFoodCatalog
            .optionsFor(FoodCategory.MAIN_DISHES)
            .map { it.id }
            .toSet()
        assertTrue(mainDishIds.size >= 8)
        assertTrue(
            listOf("shawarma", "koshary", "pizza", "burgers", "grilled_chicken", "pasta", "sandwiches", "fatta")
                .all { it in mainDishIds }
        )
        FoodCategory.entries.forEach { category ->
            assertTrue(com.example.data.model.LovedFoodCatalog.optionsFor(category).isNotEmpty())
        }

        assertFalse(EatingStyle.entries.any { it.name == "HALAL_ONLY" })
        assertEquals(EatingStyle.NO_SPECIFIC, EatingStyle.fromRaw("HALAL_ONLY"))
    }
}
