package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CravingOccasion
import com.example.data.model.FoodCategory
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.data.restaurants.DiscoveryLoadResult
import com.example.data.restaurants.DiscoverySourceMode
import com.example.data.restaurants.LocationResolutionIssue
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.sample.EgyptSampleData
import com.example.nutrition.MealRecommendationEngine
import com.example.nutrition.MenuNutritionLookupResult
import com.example.ui.TabaqlyViewModel
import com.example.ui.components.AllergenNoticeCard
import com.example.ui.components.MenuNutritionCard
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.Under18NutritionSafetyBanner
import com.example.ui.components.tabaqlyOutlinedTextFieldColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecommendationsScreen(
    recommendations: List<MealRecommendationEngine.RecommendedMeal>,
    allRestaurants: List<Restaurant>,
    userProfile: UserProfile,
    forYouFilters: MealRecommendationEngine.ForYouFilters,
    favoriteRestaurantIds: Set<String>,
    savedMealKeys: Set<String>,
    usefulMealIds: Set<String>,
    hideNutritionDetails: Boolean,
    isArabic: Boolean,
    discoveryResult: DiscoveryLoadResult? = null,
    nutritionStates: Map<String, MenuNutritionLookupResult> = emptyMap(),
    onResolveItemNutrition: (Restaurant?, com.example.data.model.MenuItem, Boolean) -> Unit = { _, _, _ -> },
    onUpdateFilters: ((MealRecommendationEngine.ForYouFilters) -> MealRecommendationEngine.ForYouFilters) -> Unit,
    onClearFilters: () -> Unit,
    onToggleHideNutrition: (Boolean) -> Unit,
    onToggleSaveMeal: (Restaurant, com.example.data.model.MenuItem, Boolean) -> Unit,
    onToggleFavoriteRestaurant: (Restaurant, Boolean) -> Unit,
    onMarkUseful: (String) -> Unit,
    onMarkNotForMe: (String) -> Unit,
    onMealClick: (MealRecommendationEngine.RecommendedMeal) -> Unit,
    onOpenMenuScan: () -> Unit = {},
    onBrowseDemoAreas: () -> Unit = {},
    onRadiusChange: (Double) -> Unit = { next -> onUpdateFilters { it.copy(maxDistanceKm = next) } },
    onSelectArea: (String) -> Unit = {}
) {
    var showFilterSheet by remember { mutableStateOf(false) }

    val availableCuisines = remember(allRestaurants, isArabic) {
        allRestaurants
            .map { it.localizedCuisine(isArabic) }
            .distinct()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.for_you_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (userProfile.underEighteen) {
                        stringResource(R.string.for_you_subtitle_under18)
                    } else {
                        stringResource(R.string.for_you_subtitle_adult)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            val activeCount = forYouFilters.activeFilterCount
            OutlinedButton(
                onClick = { showFilterSheet = true },
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (activeCount > 0) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surface,
                    contentColor = if (activeCount > 0) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurface
                ),
                border = BorderStroke(
                    width = if (activeCount > 0) 1.5.dp else 1.dp,
                    color = if (activeCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("for_you_filters_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    tint = if (activeCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (activeCount > 0) {
                        stringResource(R.string.filter_button_count, activeCount)
                    } else {
                        stringResource(R.string.filter_button_label)
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact single scrollable row: Saved preferences + Cravings + Clear
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MinimalChipPill(
                label = stringResource(R.string.filter_saved_preferences),
                selected = forYouFilters.savedPreferencesOnly,
                onClick = {
                    onUpdateFilters { it.copy(savedPreferencesOnly = !it.savedPreferencesOnly) }
                },
                modifier = Modifier.testTag("for_you_saved_prefs_pill")
            )
            cravingOccasionOptions().forEach { (craving, labelRes) ->
                MinimalChipPill(
                    label = stringResource(labelRes),
                    selected = forYouFilters.craving == craving,
                    onClick = {
                        onUpdateFilters {
                            it.copy(craving = if (it.craving == craving) null else craving)
                        }
                    }
                )
            }
            if (forYouFilters.activeFilterCount > 0) {
                TextButton(
                    onClick = onClearFilters,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                ) {
                    Text(stringResource(R.string.action_clear_filters))
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Compact category row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MinimalChipPill(
                label = stringResource(R.string.filter_all_categories),
                selected = forYouFilters.category == null,
                onClick = { onUpdateFilters { it.copy(category = null) } }
            )
            foodCategoryOptions().forEach { (cat, labelRes) ->
                MinimalChipPill(
                    label = stringResource(labelRes),
                    selected = forYouFilters.category == cat,
                    onClick = {
                        onUpdateFilters {
                            it.copy(category = if (it.category == cat) null else cat)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (discoveryResult != null && discoveryResult.hasResolvedCenter) {
            val centerText = if (!discoveryResult.areaLabel.isNullOrBlank()) {
                stringResource(R.string.searching_near_area, discoveryResult.areaLabel)
            } else {
                stringResource(
                    R.string.searching_near_coordinates,
                    discoveryResult.centerLat!!,
                    discoveryResult.centerLng!!
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "$centerText • ${stringResource(R.string.radius_km_pill, discoveryResult.radiusKm.roundToInt())}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (recommendations.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when {
                        discoveryResult != null && discoveryResult.noMatchesInEgypt -> {
                            Text(
                                stringResource(R.string.no_matching_restaurants_egypt),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(
                                    R.string.no_matching_restaurants_egypt_body,
                                    discoveryResult.textQuery ?: discoveryResult.areaLabel.orEmpty()
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                EgyptSampleData.egyptAreas.take(5).forEach { area ->
                                    MinimalChipPill(
                                        label = area.localizedName(isArabic),
                                        selected = false,
                                        onClick = { onSelectArea(area.nameEn) }
                                    )
                                }
                            }
                        }

                        discoveryResult != null &&
                            (!discoveryResult.hasResolvedCenter || discoveryResult.locationIssue != LocationResolutionIssue.NONE) -> {
                            val bannerRes = when (discoveryResult.locationIssue) {
                                LocationResolutionIssue.PERMISSION_DENIED -> R.string.location_denied_banner
                                LocationResolutionIssue.LOCATION_UNAVAILABLE -> R.string.location_unavailable_banner
                                LocationResolutionIssue.OUTSIDE_EGYPT -> R.string.location_outside_egypt_banner
                                LocationResolutionIssue.LOCATION_IMPRECISE -> R.string.location_permission_banner
                                else -> R.string.location_permission_banner
                            }
                            Text(
                                stringResource(R.string.location_prompt_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(bannerRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                EgyptSampleData.egyptAreas.take(5).forEach { area ->
                                    MinimalChipPill(
                                        label = area.localizedName(isArabic),
                                        selected = false,
                                        onClick = { onSelectArea(area.nameEn) }
                                    )
                                }
                            }
                        }

                        discoveryResult?.sourceMode == DiscoverySourceMode.LIVE_GEOAPIFY && allRestaurants.isNotEmpty() -> {
                            Text(
                                stringResource(R.string.for_you_live_no_menus_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(R.string.for_you_live_no_menus_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            MinimalPrimaryPillButton(
                                text = stringResource(R.string.open_menu_scan_btn),
                                onClick = onOpenMenuScan
                            )
                            OutlinedButton(
                                onClick = onBrowseDemoAreas,
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.tertiary
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(stringResource(R.string.browse_demo_areas_btn))
                            }
                        }

                        discoveryResult != null && allRestaurants.isEmpty() -> {
                            Text(
                                stringResource(R.string.empty_restaurants_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                stringResource(
                                    R.string.empty_restaurants_body,
                                    discoveryResult.radiusKm.roundToInt(),
                                    discoveryResult.areaLabel.orEmpty()
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RestaurantDiscoveryRepository.EXPANDABLE_RADII_KM
                                    .filter { it > discoveryResult.radiusKm + 0.5 }
                                    .take(2)
                                    .forEach { targetRadius ->
                                        Button(
                                            onClick = { onRadiusChange(targetRadius) },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            )
                                        ) {
                                            Text(stringResource(R.string.expand_radius_btn, targetRadius.roundToInt()))
                                        }
                                    }
                            }
                        }

                        else -> {
                            Text(
                                stringResource(R.string.empty_recommendations_title),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                stringResource(R.string.empty_recommendations_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (forYouFilters.activeFilterCount > 0) {
                                OutlinedButton(
                                    onClick = onClearFilters,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        contentColor = MaterialTheme.colorScheme.tertiary
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                                ) {
                                    Text(stringResource(R.string.action_clear_filters))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.hide_nutrition_toggle),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Switch(
                                checked = hideNutritionDetails,
                                onCheckedChange = onToggleHideNutrition,
                                colors = SwitchDefaults.colors(
                                    checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                                    checkedThumbColor = MaterialTheme.colorScheme.onTertiary,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surface,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedBorderColor = MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier.testTag("hide_nutrition_switch")
                            )
                        }
                    }
                }

                if (userProfile.underEighteen) {
                    item { Under18NutritionSafetyBanner() }
                }

                item { AllergenNoticeCard() }

                items(recommendations, key = { "${it.restaurant.id}_${it.item.id}" }) { rec ->
                    val mealKey = TabaqlyViewModel.mealStorageKey(rec.restaurant.id, rec.item.id)
                    val isMealSaved = mealKey in savedMealKeys
                    val isRestFav = rec.restaurant.id in favoriteRestaurantIds
                    val isUseful = rec.item.id in usefulMealIds

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onMealClick(rec) }
                            .testTag("for_you_meal_${rec.item.id}"),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Text(
                                        text = rec.localizedReason(isArabic),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onToggleSaveMeal(rec.restaurant, rec.item, isMealSaved) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("save_meal_btn_${rec.item.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isMealSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                            contentDescription = stringResource(R.string.save_meal_action),
                                            tint = if (isMealSaved) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onToggleFavoriteRestaurant(rec.restaurant, isRestFav) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("save_rest_btn_${rec.restaurant.id}_${rec.item.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isRestFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                            contentDescription = stringResource(R.string.save_restaurant_cd),
                                            tint = if (isRestFav) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = rec.item.localizedName(isArabic),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val distPart = rec.restaurant.distanceKm?.let {
                                " • ${stringResource(R.string.distance_km, it)}"
                            }.orEmpty()
                            Text(
                                text = "${rec.restaurant.localizedName(isArabic)} • ${rec.restaurant.localizedNeighborhood(isArabic)}$distPart",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            rec.item.localizedPortion(isArabic)?.let { portion ->
                                Text(
                                    text = stringResource(R.string.portion_label, portion),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                rec.item.priceEgp?.let { price ->
                                    Text(
                                        text = stringResource(R.string.currency_egp, price),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                ProvenanceBadge(provenance = rec.item.provenance)
                            }

                            val effectiveNutrition = TabaqlyViewModel.effectiveNutritionResult(
                                restaurant = rec.restaurant,
                                item = rec.item,
                                nutritionStates = nutritionStates
                            )
                            MenuNutritionCard(
                                itemTagId = rec.item.id,
                                result = effectiveNutrition,
                                hideNutritionDetails = hideNutritionDetails,
                                compact = true,
                                onCheckOrRefresh = {
                                    val force = effectiveNutrition is MenuNutritionLookupResult.Available
                                    onResolveItemNutrition(rec.restaurant, rec.item, force)
                                }
                            )

                            // Non-intrusive lightweight feedback row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = { onMarkUseful(rec.item.id) },
                                    shape = CircleShape,
                                    color = if (isUseful) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isUseful) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isUseful) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                            contentDescription = null,
                                            tint = if (isUseful) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.feedback_useful),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isUseful) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isUseful) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Surface(
                                    onClick = { onMarkNotForMe(rec.item.id) },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ThumbDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.feedback_not_for_me),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.filter_saved_preferences),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Switch(
                        checked = forYouFilters.savedPreferencesOnly,
                        onCheckedChange = { checked ->
                            onUpdateFilters { it.copy(savedPreferencesOnly = checked) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = MaterialTheme.colorScheme.tertiary,
                            checkedThumbColor = MaterialTheme.colorScheme.onTertiary,
                            uncheckedTrackColor = MaterialTheme.colorScheme.surface,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )
                }

                Text(stringResource(R.string.filter_area_label), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = forYouFilters.areaQuery,
                    onValueChange = { next -> onUpdateFilters { it.copy(areaQuery = next) } },
                    placeholder = { Text(stringResource(R.string.filter_area_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = tabaqlyOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.filter_distance) + ": ${forYouFilters.maxDistanceKm.roundToInt()} km",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = forYouFilters.maxDistanceKm.toFloat().coerceIn(2f, 50f),
                    onValueChange = { next -> onUpdateFilters { it.copy(maxDistanceKm = next.roundToInt().toDouble()) } },
                    valueRange = 2f..50f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline
                    )
                )

                Text(stringResource(R.string.filter_price), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PriceTier.entries.forEach { tier ->
                        MinimalChipPill(
                            label = "${tier.minEgp}–${tier.maxEgp}",
                            selected = forYouFilters.priceTier == tier,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(priceTier = if (it.priceTier == tier) null else tier)
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.filter_restaurant), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MinimalChipPill(
                        label = stringResource(R.string.filter_all_restaurants),
                        selected = forYouFilters.restaurantId == null,
                        onClick = { onUpdateFilters { it.copy(restaurantId = null) } }
                    )
                    allRestaurants.forEach { rest ->
                        MinimalChipPill(
                            label = rest.localizedName(isArabic),
                            selected = forYouFilters.restaurantId == rest.id,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(restaurantId = if (it.restaurantId == rest.id) null else rest.id)
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.filter_cuisine), style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MinimalChipPill(
                        label = stringResource(R.string.filter_all_cuisines),
                        selected = forYouFilters.cuisine == null,
                        onClick = { onUpdateFilters { it.copy(cuisine = null) } }
                    )
                    availableCuisines.forEach { cuisine ->
                        MinimalChipPill(
                            label = cuisine,
                            selected = forYouFilters.cuisine == cuisine,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(cuisine = if (it.cuisine == cuisine) null else cuisine)
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.craving_section_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    cravingOccasionOptions().forEach { (craving, resId) ->
                        MinimalChipPill(
                            label = stringResource(resId),
                            selected = forYouFilters.craving == craving,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(craving = if (it.craving == craving) null else craving)
                                }
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onClearFilters,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                    ) {
                        Text(stringResource(R.string.action_clear_filters))
                    }
                    MinimalPrimaryPillButton(
                        text = stringResource(R.string.action_close),
                        onClick = { showFilterSheet = false },
                        modifier = Modifier.width(140.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

fun cravingOccasionOptions(): List<Pair<CravingOccasion, Int>> = listOf(
    CravingOccasion.SAVORY to R.string.craving_savory,
    CravingOccasion.QUICK_MEAL to R.string.craving_quick_meal,
    CravingOccasion.LIGHT_FRESH to R.string.craving_light_fresh,
    CravingOccasion.HEARTY to R.string.craving_hearty,
    CravingOccasion.DESSERT to R.string.craving_dessert
)

