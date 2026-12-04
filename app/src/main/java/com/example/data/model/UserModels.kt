package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppGoal {
    FIND_PLAN_MEALS,
    COMPARE_CHOICES,
    DISCOVER_NEARBY,
    OTHER;

    companion object {
        fun fromRaw(raw: String): AppGoal =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class DiningFrequency {
    RARELY,
    ONE_TO_TWO,
    THREE_TO_FIVE,
    MOST_DAYS;

    companion object {
        fun fromRaw(raw: String): DiningFrequency =
            entries.firstOrNull { it.name == raw } ?: ONE_TO_TWO
    }
}

enum class HardestPart {
    MATCHING_PLAN,
    INGREDIENTS_AND_SAUCES,
    SOCIAL_DINING,
    BUDGET_AND_DISTANCE;

    companion object {
        fun fromRaw(raw: String): HardestPart =
            entries.firstOrNull { it.name == raw } ?: MATCHING_PLAN
    }
}

enum class OrderingHabit {
    CRAVINGS,
    FAMILIAR_FAVORITES,
    PRICE_AND_PORTION,
    NUTRITION_AND_INGREDIENTS;

    companion object {
        fun fromRaw(raw: String): OrderingHabit =
            entries.firstOrNull { it.name == raw } ?: FAMILIAR_FAVORITES
    }
}

enum class PlanSource {
    PROFESSIONAL_PLAN,
    EXPLORING,
    BALANCED_EATING,
    PREFER_NOT_TO_SAY;

    companion object {
        fun fromRaw(raw: String): PlanSource =
            entries.firstOrNull { it.name == raw } ?: EXPLORING
    }
}

enum class EatingStyle {
    NO_SPECIFIC,
    VEGETARIAN,
    VEGAN,
    PESCATARIAN,
    HIGH_PROTEIN,
    LOWER_CARB,
    MEDITERRANEAN,
    GLUTEN_CONSCIOUS,
    DAIRY_CONSCIOUS;

    companion object {
        fun fromRaw(raw: String): EatingStyle =
            entries.firstOrNull { it.name == raw } ?: NO_SPECIFIC
    }
}

enum class FoodCategory {
    MAIN_DISHES,
    PROTEINS,
    BREAKFAST,
    SIDES,
    DRINKS,
    DESSERT;

    companion object {
        fun fromRaw(raw: String): FoodCategory =
            entries.firstOrNull { it.name == raw } ?: MAIN_DISHES
    }
}

data class LovedFoodOption(
    val id: String,
    val category: FoodCategory,
    val labelEn: String,
    val labelAr: String,
    val matchKeywords: List<String> = emptyList()
) {
    fun localizedLabel(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
}

object LovedFoodCatalog {
    val optionsByCategory: Map<FoodCategory, List<LovedFoodOption>> = mapOf(
        FoodCategory.MAIN_DISHES to listOf(
            LovedFoodOption("shawarma", FoodCategory.MAIN_DISHES, "Shawarma", "شاورما", listOf("shawarma", "شاورما")),
            LovedFoodOption("koshary", FoodCategory.MAIN_DISHES, "Koshary", "كشري", listOf("koshary", "كشري")),
            LovedFoodOption("pizza", FoodCategory.MAIN_DISHES, "Pizza", "بيتزا", listOf("pizza", "بيتزا")),
            LovedFoodOption("burgers", FoodCategory.MAIN_DISHES, "Burgers", "برجر", listOf("burger", "برجر")),
            LovedFoodOption("grilled_chicken", FoodCategory.MAIN_DISHES, "Grilled chicken", "دجاج مشوي", listOf("grilled chicken", "chicken", "دجاج", "شيش")),
            LovedFoodOption("pasta", FoodCategory.MAIN_DISHES, "Pasta", "مكرونة وباستا", listOf("pasta", "مكرونة")),
            LovedFoodOption("sandwiches", FoodCategory.MAIN_DISHES, "Sandwiches", "ساندوتشات", listOf("sandwich", "wrap", "ساندوتش", "راب")),
            LovedFoodOption("fatta", FoodCategory.MAIN_DISHES, "Fatta", "فتة", listOf("fatta", "فتة")),
            LovedFoodOption("molokhia_rice", FoodCategory.MAIN_DISHES, "Molokhia & rice", "ملوخية وأرز", listOf("molokhia", "ملوخية")),
            LovedFoodOption("mahshi", FoodCategory.MAIN_DISHES, "Mahshi", "محشي", listOf("mahshi", "محشي"))
        ),
        FoodCategory.PROTEINS to listOf(
            LovedFoodOption("kofta_kebab", FoodCategory.PROTEINS, "Kofta & kebab", "كفتة وكباب", listOf("kofta", "kebab", "كفتة", "كباب")),
            LovedFoodOption("shish_tawook", FoodCategory.PROTEINS, "Shish tawook", "شيش طاووق", listOf("shish tawook", "شيش طاووق")),
            LovedFoodOption("fried_chicken", FoodCategory.PROTEINS, "Crispy fried chicken", "دجاج مقرمش", listOf("fried chicken", "crispy", "مقرمش", "فرايد تشيكن")),
            LovedFoodOption("beef_steak", FoodCategory.PROTEINS, "Beef steak", "ستيك لحم", listOf("steak", "beef", "ستيك", "لحم")),
            LovedFoodOption("grilled_fish", FoodCategory.PROTEINS, "Grilled fish & seafood", "سمك ومأكولات بحرية", listOf("salmon", "sea bream", "fish", "سمك", "سلمون")),
            LovedFoodOption("chicken_pane", FoodCategory.PROTEINS, "Chicken pane", "بانيه", listOf("pane", "بانيه"))
        ),
        FoodCategory.BREAKFAST to listOf(
            LovedFoodOption("ful_taameya", FoodCategory.BREAKFAST, "Ful & taameya", "فول وطعمية", listOf("ful", "taameya", "فول", "طعمية")),
            LovedFoodOption("eggs_shakshuka", FoodCategory.BREAKFAST, "Eggs & shakshuka", "بيض وشكشوكة", listOf("shakshuka", "egg", "شكشوكة", "بيض")),
            LovedFoodOption("feteer_cheese", FoodCategory.BREAKFAST, "Feteer & cheese", "فطير وجبن", listOf("feteer", "cheese", "فطير", "جبن")),
            LovedFoodOption("croissants_pastries", FoodCategory.BREAKFAST, "Croissants & pastries", "كرواسون ومخبوزات", listOf("croissant", "pastry", "كرواسون")),
            LovedFoodOption("oats_yogurt", FoodCategory.BREAKFAST, "Oats & yogurt bowls", "شوفان وزبادي", listOf("oats", "yogurt", "شوفان", "زبادي")),
            LovedFoodOption("manakish", FoodCategory.BREAKFAST, "Manakish", "مناقيش", listOf("manakish", "مناقيش"))
        ),
        FoodCategory.SIDES to listOf(
            LovedFoodOption("fries_wedges", FoodCategory.SIDES, "Fries & wedges", "بطاطس محمرة", listOf("fries", "بطاطس")),
            LovedFoodOption("green_salad", FoodCategory.SIDES, "Green & fattoush salad", "سلطة خضراء وفتوش", listOf("salad", "fattoush", "سلطة", "فتوش")),
            LovedFoodOption("hummus_tahini", FoodCategory.SIDES, "Hummus & tahini", "حمص وطحينة", listOf("hummus", "tahini", "حمص", "طحينة")),
            LovedFoodOption("warm_soups", FoodCategory.SIDES, "Lentil & warm soups", "شوربة عدس وشوربة دافئة", listOf("soup", "lentil", "شوربة", "عدس")),
            LovedFoodOption("garlic_bread_sambousek", FoodCategory.SIDES, "Garlic bread & sambousek", "خبز بالثوم وسمبوسك", listOf("sambousek", "garlic", "سمبوسك")),
            LovedFoodOption("rice_vermicelli", FoodCategory.SIDES, "Rice & vermicelli", "أرز بالشعرية", listOf("rice", "أرز"))
        ),
        FoodCategory.DRINKS to listOf(
            LovedFoodOption("fresh_juices", FoodCategory.DRINKS, "Fresh fruit juices", "عصائر فاكهة طازجة", listOf("juice", "mango", "عصير", "مانجو")),
            LovedFoodOption("coffee_lattes", FoodCategory.DRINKS, "Coffee & iced lattes", "قهوة ولاتيه مثلج", listOf("coffee", "latte", "قهوة", "لاتيه")),
            LovedFoodOption("mint_tea", FoodCategory.DRINKS, "Mint tea", "شاي بالنعناع", listOf("tea", "شاي")),
            LovedFoodOption("karkadeh", FoodCategory.DRINKS, "Hibiscus (Karkadeh)", "كركديه", listOf("karkadeh", "hibiscus", "كركديه")),
            LovedFoodOption("smoothies", FoodCategory.DRINKS, "Smoothies", "سموذي", listOf("smoothie", "سموذي")),
            LovedFoodOption("sparkling_water", FoodCategory.DRINKS, "Water & sparkling", "مياه ومياه فوارة", listOf("water", "مياه"))
        ),
        FoodCategory.DESSERT to listOf(
            LovedFoodOption("om_ali", FoodCategory.DESSERT, "Om Ali", "أم علي", listOf("om ali", "أم علي")),
            LovedFoodOption("konafa_basbousa", FoodCategory.DESSERT, "Konafa & basbousa", "كنافة وبسبوسة", listOf("konafa", "basbousa", "كنافة", "بسبوسة")),
            LovedFoodOption("ice_cream", FoodCategory.DESSERT, "Ice cream & gelato", "آيس كريم وجيلاتو", listOf("ice cream", "gelato", "آيس كريم")),
            LovedFoodOption("cakes_brownies", FoodCategory.DESSERT, "Cakes & brownies", "كيك وبراونيز", listOf("cake", "brownie", "كيك", "براونيز")),
            LovedFoodOption("waffles_crepes", FoodCategory.DESSERT, "Waffles & crepes", "وافل وكريب", listOf("waffle", "crepe", "وافل", "كريب")),
            LovedFoodOption("rice_pudding", FoodCategory.DESSERT, "Rice pudding", "أرز باللبن", listOf("rice pudding", "أرز باللبن"))
        )
    )

    val allOptions: List<LovedFoodOption> = optionsByCategory.values.flatten()

    fun optionsFor(category: FoodCategory): List<LovedFoodOption> =
        optionsByCategory[category].orEmpty()

    fun findById(id: String): LovedFoodOption? =
        allOptions.firstOrNull { it.id == id }
}

enum class AvoidedFood {
    PEANUTS,
    TREE_NUTS,
    SESAME_TAHINI,
    DAIRY,
    EGGS,
    GLUTEN,
    SOY,
    SHELLFISH,
    FISH,
    VERY_SPICY,
    RED_MEAT;

    companion object {
        fun fromRaw(raw: String): AvoidedFood? =
            entries.firstOrNull { it.name == raw }
    }
}

enum class PlanLabel {
    NONE,
    USER_ENTERED,
    ESTIMATED;

    companion object {
        fun fromRaw(raw: String): PlanLabel =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val userId: String = "",
    val displayName: String = "",
    val birthYear: Int = 1998,
    val birthMonth: Int = 6,
    val birthDay: Int = 15,
    val underEighteen: Boolean = false,
    val guardianPermissionGranted: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val hideNutritionDetails: Boolean = false,
    val languageCode: String = "en",
    val helpGoals: List<String> = emptyList(),
    val diningFrequency: String = DiningFrequency.ONE_TO_TWO.name,
    val hardestPart: String = HardestPart.MATCHING_PLAN.name,
    val orderingHabit: String = OrderingHabit.NUTRITION_AND_INGREDIENTS.name,
    val planSource: String = PlanSource.EXPLORING.name,
    val eatingStyles: List<String> = emptyList(),
    val lovedCategories: List<String> = emptyList(),
    val lovedFoods: List<String> = emptyList(),
    val avoidedFoods: List<String> = emptyList(),
    val usefulMealIds: List<String> = emptyList(),
    val dislikedMealIds: List<String> = emptyList(),
    val preferredNeighborhood: String = "Zamalek, Cairo",
    val targetCalories: Long? = null,
    val targetProteinG: Long? = null,
    val targetCarbsG: Long? = null,
    val targetFatG: Long? = null,
    val planLabel: String = PlanLabel.NONE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedPlanLabel(): PlanLabel = PlanLabel.fromRaw(planLabel)

    fun toCreateMap(uid: String): Map<String, Any> {
        val raw = mapOf<String, Any?>(
            "userId" to uid,
            "displayName" to displayName.takeIf { it.isNotBlank() }?.take(100),
            "birthYear" to birthYear,
            "birthMonth" to birthMonth,
            "birthDay" to birthDay,
            "underEighteen" to underEighteen,
            "guardianPermissionGranted" to guardianPermissionGranted,
            "onboardingCompleted" to onboardingCompleted,
            "hideNutritionDetails" to hideNutritionDetails,
            "languageCode" to if (languageCode == "ar") "ar" else "en",
            "helpGoals" to helpGoals.take(10),
            "diningFrequency" to diningFrequency.take(60),
            "hardestPart" to hardestPart.take(100),
            "orderingHabit" to orderingHabit.take(100),
            "planSource" to planSource.take(60),
            "eatingStyles" to eatingStyles.take(15),
            "lovedCategories" to lovedCategories.take(10),
            "lovedFoods" to lovedFoods.take(40),
            "avoidedFoods" to avoidedFoods.take(25),
            "usefulMealIds" to usefulMealIds.take(50),
            "dislikedMealIds" to dislikedMealIds.take(50),
            "preferredNeighborhood" to preferredNeighborhood.take(80),
            "targetCalories" to targetCalories,
            "targetProteinG" to targetProteinG,
            "targetCarbsG" to targetCarbsG,
            "targetFatG" to targetFatG,
            "planLabel" to planLabel,
            "createdAt" to (createdAt ?: FieldValue.serverTimestamp()),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class FavoriteRestaurant(
    val restaurantId: String = "",
    val restaurantNameEn: String = "",
    val restaurantNameAr: String = "",
    val cuisineEn: String = "",
    val cuisineAr: String = "",
    val neighborhoodEn: String = "",
    val neighborhoodAr: String = "",
    val demoData: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun localizedName(isArabic: Boolean): String = if (isArabic) restaurantNameAr else restaurantNameEn
    fun localizedCuisine(isArabic: Boolean): String = if (isArabic) cuisineAr else cuisineEn
    fun localizedNeighborhood(isArabic: Boolean): String = if (isArabic) neighborhoodAr else neighborhoodEn

    fun toCreateMap(): Map<String, Any> = mapOf(
        "restaurantId" to restaurantId,
        "restaurantNameEn" to restaurantNameEn.take(120),
        "restaurantNameAr" to restaurantNameAr.take(120),
        "cuisineEn" to cuisineEn.take(80),
        "cuisineAr" to cuisineAr.take(80),
        "neighborhoodEn" to neighborhoodEn.take(80),
        "neighborhoodAr" to neighborhoodAr.take(80),
        "demoData" to demoData,
        "createdAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SavedMeal(
    val mealKey: String = "",
    val mealId: String = "",
    val restaurantId: String = "",
    val mealNameEn: String = "",
    val mealNameAr: String = "",
    val restaurantNameEn: String = "",
    val restaurantNameAr: String = "",
    val category: String = FoodCategory.MAIN_DISHES.name,
    val priceEgp: Int? = null,
    val caloriesKcal: Int? = null,
    val demoData: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun localizedMealName(isArabic: Boolean): String = if (isArabic) mealNameAr else mealNameEn
    fun localizedRestaurantName(isArabic: Boolean): String = if (isArabic) restaurantNameAr else restaurantNameEn

    fun toCreateMap(): Map<String, Any> {
        val raw = mapOf<String, Any?>(
            "mealKey" to mealKey,
            "mealId" to mealId,
            "restaurantId" to restaurantId,
            "mealNameEn" to mealNameEn.take(160),
            "mealNameAr" to mealNameAr.take(160),
            "restaurantNameEn" to restaurantNameEn.take(120),
            "restaurantNameAr" to restaurantNameAr.take(120),
            "category" to category.take(40),
            "priceEgp" to priceEgp,
            "caloriesKcal" to caloriesKcal,
            "demoData" to demoData,
            "createdAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}
