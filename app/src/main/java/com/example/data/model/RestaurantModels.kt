package com.example.data.model

import androidx.annotation.DrawableRes

enum class DataProvenance {
    VERIFIED_RESTAURANT,
    GEOAPIFY_OSM,
    CALCULATED_RECIPE,
    USER_ENTERED,
    ESTIMATED,
    DEMO_DATASET,
    SCANNED_UNVERIFIED
}

enum class CravingOccasion {
    SAVORY,
    QUICK_MEAL,
    LIGHT_FRESH,
    HEARTY,
    DESSERT
}

enum class PriceTier(val symbol: String, val minEgp: Int, val maxEgp: Int) {
    BUDGET("EGP", 45, 130),
    MODERATE("EGP EGP", 130, 320),
    UPSCALE("EGP EGP EGP", 320, 750)
}

enum class OpenStatus {
    OPEN,
    CLOSED,
    UNKNOWN
}

enum class NutritionVerificationStatus {
    VERIFIED,
    ESTIMATED,
    UNAVAILABLE
}

data class NutritionFacts(
    val caloriesKcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
    val fiberG: Int? = null,
    val provenance: DataProvenance = DataProvenance.VERIFIED_RESTAURANT,
    val caloriesMinKcal: Int? = null,
    val caloriesMaxKcal: Int? = null,
    val proteinMinG: Int? = null,
    val proteinMaxG: Int? = null,
    val carbsMinG: Int? = null,
    val carbsMaxG: Int? = null,
    val fatMinG: Int? = null,
    val fatMaxG: Int? = null,
    val isApproximate: Boolean = provenance != DataProvenance.VERIFIED_RESTAURANT,
    val sourceName: String? = null,
    val market: String? = "Egypt",
    val servingSize: String? = null,
    val retrievedOrUpdatedDate: String? = null,
    val assumptionsNote: String? = null
) {
    val verificationStatus: NutritionVerificationStatus
        get() = if (provenance == DataProvenance.VERIFIED_RESTAURANT && !isApproximate) {
            NutritionVerificationStatus.VERIFIED
        } else {
            NutritionVerificationStatus.ESTIMATED
        }

    fun hasCalorieRange(): Boolean =
        caloriesMinKcal != null && caloriesMaxKcal != null && caloriesMinKcal < caloriesMaxKcal
}

data class CustomizationSuggestion(
    val textEn: String,
    val textAr: String
) {
    fun localized(isArabic: Boolean): String = if (isArabic) textAr else textEn
}

data class MenuItem(
    val id: String,
    val restaurantId: String,
    val nameEn: String,
    val nameAr: String,
    val descriptionEn: String,
    val descriptionAr: String,
    val category: FoodCategory,
    val portionSizeEn: String?,
    val portionSizeAr: String?,
    val ingredientsEn: List<String>,
    val ingredientsAr: List<String>,
    val priceEgp: Int?,
    val nutrition: NutritionFacts?,
    val dietaryTags: Set<EatingStyle>,
    val allergensPresent: Set<AvoidedFood>,
    val customizations: List<CustomizationSuggestion>,
    @DrawableRes val imageRes: Int? = null,
    val provenance: DataProvenance = DataProvenance.DEMO_DATASET
) {
    fun localizedName(isArabic: Boolean): String = if (isArabic) nameAr else nameEn
    fun localizedDescription(isArabic: Boolean): String = if (isArabic) descriptionAr else descriptionEn
    fun localizedPortion(isArabic: Boolean): String? = if (isArabic) portionSizeAr else portionSizeEn
    fun localizedIngredients(isArabic: Boolean): List<String> = if (isArabic) ingredientsAr else ingredientsEn

    fun resolvedCravingTags(): Set<CravingOccasion> {
        val text = "$nameEn $descriptionEn".lowercase()
        val tags = mutableSetOf<CravingOccasion>()
        if (category == FoodCategory.DESSERT ||
            listOf("sweet", "chocolate", "honey", "konafa", "basbousa", "om ali", "ice cream").any { text.contains(it) }
        ) {
            tags += CravingOccasion.DESSERT
        }
        if (category != FoodCategory.DESSERT && category != FoodCategory.DRINKS) {
            tags += CravingOccasion.SAVORY
        }
        if (category in setOf(FoodCategory.BREAKFAST, FoodCategory.SIDES, FoodCategory.DRINKS) ||
            listOf("sandwich", "wrap", "burger", "bowl", "salad", "soup", "taameya", "ful", "shawarma").any { text.contains(it) }
        ) {
            tags += CravingOccasion.QUICK_MEAL
        }
        val calories = nutrition?.caloriesKcal
        if (category == FoodCategory.SIDES ||
            listOf("salad", "grilled", "steamed", "soup", "sea bream", "salmon", "mint tea", "water", "hibiscus").any { text.contains(it) } ||
            (calories != null && calories <= 450 && category != FoodCategory.DESSERT)
        ) {
            tags += CravingOccasion.LIGHT_FRESH
        }
        if (category in setOf(FoodCategory.MAIN_DISHES, FoodCategory.PROTEINS) &&
            (calories == null || calories >= 450)
        ) {
            tags += CravingOccasion.HEARTY
        }
        return tags
    }
}

data class Restaurant(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val cuisineEn: String,
    val cuisineAr: String,
    val neighborhoodEn: String,
    val neighborhoodAr: String,
    val cityEn: String,
    val cityAr: String,
    val addressEn: String,
    val addressAr: String,
    val latitude: Double?,
    val longitude: Double?,
    val distanceKm: Double? = null,
    val priceTier: PriceTier,
    val typicalMealMinEgp: Int?,
    val typicalMealMaxEgp: Int?,
    val openStatus: OpenStatus,
    val hoursEn: String?,
    val hoursAr: String?,
    val phone: String? = null,
    val websiteUrl: String? = null,
    val rating: Double? = null,
    val dietarySupport: Set<EatingStyle>,
    @DrawableRes val heroImageRes: Int? = null,
    val menuItems: List<MenuItem>,
    val provenance: DataProvenance = DataProvenance.DEMO_DATASET,
    val scrapedAt: String? = null
) {
    fun hasValidCoordinates(): Boolean {
        val lat = latitude ?: return false
        val lng = longitude ?: return false
        return lat.isFinite() && lng.isFinite() &&
            lat in -90.0..90.0 && lng in -180.0..180.0 &&
            !(lat == 0.0 && lng == 0.0)
    }

    fun localizedName(isArabic: Boolean): String = if (isArabic) nameAr else nameEn
    fun localizedCuisine(isArabic: Boolean): String = if (isArabic) cuisineAr else cuisineEn
    fun localizedNeighborhood(isArabic: Boolean): String = if (isArabic) neighborhoodAr else neighborhoodEn
    fun localizedCity(isArabic: Boolean): String = if (isArabic) cityAr else cityEn
    fun localizedAddress(isArabic: Boolean): String = if (isArabic) addressAr else addressEn
    fun localizedHours(isArabic: Boolean): String? = if (isArabic) hoursAr else hoursEn
}

data class EgyptArea(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val latitude: Double,
    val longitude: Double
) {
    fun localizedName(isArabic: Boolean): String = if (isArabic) nameAr else nameEn
}
