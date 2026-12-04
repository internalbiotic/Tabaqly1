package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DataProvenance
import com.example.data.model.MenuItem
import com.example.data.model.PlanLabel
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.nutrition.MenuNutritionLookupResult
import com.example.nutrition.NutritionCalculator
import com.example.ui.components.AllergenNoticeCard
import com.example.ui.components.MenuNutritionCard
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.PlanLabelBadge
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.Under18NutritionSafetyBanner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealDetailScreen(
    restaurant: Restaurant?,
    item: MenuItem,
    reasonText: String? = null,
    userProfile: UserProfile,
    isMealSaved: Boolean,
    isRestaurantFavorite: Boolean,
    isMarkedUseful: Boolean,
    hideNutritionDetails: Boolean,
    isArabic: Boolean,
    nutritionResult: MenuNutritionLookupResult? = item.nutrition?.let {
        MenuNutritionLookupResult.Available(it, isStale = false)
    },
    onResolveNutrition: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onToggleSaveMeal: () -> Unit,
    onToggleFavoriteRestaurant: (() -> Unit)? = null,
    onMarkUseful: () -> Unit,
    onMarkNotForMe: () -> Unit,
    onOpenRestaurant: (() -> Unit)? = null
) {
    LaunchedEffect(restaurant?.id, item.id) {
        onResolveNutrition(false)
    }

    val resolvedNutrition = (nutritionResult as? MenuNutritionLookupResult.Available)?.nutrition

    val usableTargets = remember(userProfile) {
        val label = userProfile.resolvedPlanLabel()
        val cal = userProfile.targetCalories?.toInt()
        if (cal != null && label != PlanLabel.NONE && !(userProfile.underEighteen && label == PlanLabel.ESTIMATED)) {
            NutritionCalculator.NutritionTargets(
                dailyCaloriesKcal = cal,
                proteinG = (userProfile.targetProteinG ?: 0L).toInt(),
                carbsG = (userProfile.targetCarbsG ?: 0L).toInt(),
                fatG = (userProfile.targetFatG ?: 0L).toInt(),
                label = label
            )
        } else null
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.meal_detail_title),
                            maxLines = 1,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("meal_detail_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onToggleSaveMeal,
                            modifier = Modifier.testTag("meal_detail_save_button")
                        ) {
                            Icon(
                                imageVector = if (isMealSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = stringResource(
                                    if (isMealSaved) R.string.meal_saved_btn else R.string.meal_save_btn
                                ),
                                tint = if (isMealSaved) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (restaurant != null && onToggleFavoriteRestaurant != null) {
                            IconButton(
                                onClick = onToggleFavoriteRestaurant,
                                modifier = Modifier.testTag("meal_detail_favorite_restaurant_button")
                            ) {
                                Icon(
                                    imageVector = if (isRestaurantFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    contentDescription = stringResource(R.string.save_restaurant_cd),
                                    tint = if (isRestaurantFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 650.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val heroRes = item.imageRes ?: restaurant?.heroImageRes
                if (heroRes != null) {
                    item {
                        Image(
                            painter = painterResource(id = heroRes),
                            contentDescription = item.localizedName(isArabic),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(RoundedCornerShape(22.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProvenanceBadge(provenance = item.provenance)
                            Text(
                                text = item.priceEgp?.let { stringResource(R.string.currency_egp, it) }
                                    ?: stringResource(R.string.meal_price_unavailable),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = item.localizedName(isArabic),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )

                        if (restaurant != null) {
                            val distPart = restaurant.distanceKm?.let {
                                " • ${stringResource(R.string.distance_km, it)}"
                            }.orEmpty()
                            Text(
                                text = "${restaurant.localizedName(isArabic)} • ${restaurant.localizedNeighborhood(isArabic)}$distPart",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = item.localizedDescription(isArabic),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!reasonText.isNullOrBlank()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.meal_why_suggested_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = reasonText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                // Portion & Known Ingredients
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.meal_portion_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = item.localizedPortion(isArabic)
                                    ?: stringResource(R.string.meal_portion_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Text(
                                text = stringResource(R.string.meal_ingredients_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            val ingredients = item.localizedIngredients(isArabic)
                            Text(
                                text = if (ingredients.isNotEmpty()) {
                                    ingredients.joinToString(", ")
                                } else {
                                    stringResource(R.string.meal_ingredients_unavailable)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    AllergenNoticeCard()
                }

                if (userProfile.underEighteen) {
                    item {
                        Under18NutritionSafetyBanner()
                    }
                }

                // Nutrition + Transparent Provenance
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.meal_nutrition_section_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )

                            MenuNutritionCard(
                                itemTagId = item.id,
                                result = nutritionResult,
                                hideNutritionDetails = hideNutritionDetails,
                                compact = false,
                                onCheckOrRefresh = { onResolveNutrition(true) }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = stringResource(R.string.meal_nutrition_source_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val explainRes = when {
                                        item.provenance == DataProvenance.SCANNED_UNVERIFIED ->
                                            R.string.provenance_explain_scanned
                                        resolvedNutrition == null ->
                                            R.string.provenance_explain_unavailable
                                        else -> when (resolvedNutrition.provenance) {
                                            DataProvenance.VERIFIED_RESTAURANT -> R.string.provenance_explain_verified
                                            DataProvenance.GEOAPIFY_OSM -> R.string.provenance_explain_geoapify
                                            DataProvenance.CALCULATED_RECIPE -> R.string.provenance_explain_calculated
                                            DataProvenance.USER_ENTERED -> R.string.provenance_explain_user
                                            DataProvenance.ESTIMATED -> R.string.provenance_explain_estimated
                                            DataProvenance.DEMO_DATASET -> R.string.provenance_explain_demo
                                            DataProvenance.SCANNED_UNVERIFIED -> R.string.provenance_explain_scanned
                                        }
                                    }
                                    Text(
                                        text = stringResource(explainRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Plan Comparison (only when both nutrition and applicable saved plan values exist)
                if (!hideNutritionDetails && resolvedNutrition != null && usableTargets != null) {
                    val comparison = NutritionCalculator.compareNutritionToTargets(resolvedNutrition, usableTargets)
                    if (comparison != null) {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.meal_plan_compare_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        PlanLabelBadge(planLabel = usableTargets.label)
                                    }

                                    MealPlanBarRow(
                                        label = stringResource(R.string.field_calories),
                                        itemValue = "${resolvedNutrition.caloriesKcal} kcal",
                                        targetValue = "${usableTargets.dailyCaloriesKcal} kcal",
                                        percent = comparison.caloriesPercent
                                    )
                                    if (usableTargets.proteinG > 0) {
                                        MealPlanBarRow(
                                            label = stringResource(R.string.field_protein),
                                            itemValue = "${resolvedNutrition.proteinG}g",
                                            targetValue = "${usableTargets.proteinG}g",
                                            percent = comparison.proteinPercent
                                        )
                                    }
                                    if (usableTargets.carbsG > 0) {
                                        MealPlanBarRow(
                                            label = stringResource(R.string.field_carbs),
                                            itemValue = "${resolvedNutrition.carbsG}g",
                                            targetValue = "${usableTargets.carbsG}g",
                                            percent = comparison.carbsPercent
                                        )
                                    }
                                    if (usableTargets.fatG > 0) {
                                        MealPlanBarRow(
                                            label = stringResource(R.string.field_fat),
                                            itemValue = "${resolvedNutrition.fatG}g",
                                            targetValue = "${usableTargets.fatG}g",
                                            percent = comparison.fatPercent
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (item.customizations.isNotEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.customization_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                item.customizations.forEach { tip ->
                                    Text(
                                        text = "• ${tip.localized(isArabic)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Non-intrusive Feedback + Actions
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onMarkUseful,
                                shape = CircleShape,
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (isMarkedUseful) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surface,
                                    contentColor = if (isMarkedUseful) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isMarkedUseful) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("meal_detail_useful_btn")
                            ) {
                                Icon(
                                    imageVector = if (isMarkedUseful) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    stringResource(
                                        if (isMarkedUseful) R.string.feedback_useful_active else R.string.feedback_useful
                                    )
                                )
                            }

                            OutlinedButton(
                                onClick = onMarkNotForMe,
                                shape = CircleShape,
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("meal_detail_not_for_me_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ThumbDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.feedback_not_for_me))
                            }
                        }

                        if (restaurant != null) {
                            MinimalPrimaryPillButton(
                                text = stringResource(if (isMealSaved) R.string.meal_saved_btn else R.string.meal_save_btn),
                                onClick = onToggleSaveMeal
                            )
                        }

                        if (restaurant != null && onOpenRestaurant != null) {
                            OutlinedButton(
                                onClick = onOpenRestaurant,
                                shape = CircleShape,
                                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.tertiary
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("meal_detail_open_restaurant_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Restaurant,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.meal_view_restaurant_btn))
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MealPlanBarRow(
    label: String,
    itemValue: String,
    targetValue: String,
    percent: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("$label ($itemValue / $targetValue)", style = MaterialTheme.typography.bodySmall)
            Text(
                stringResource(R.string.compare_share_of_day, percent),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        LinearProgressIndicator(
            progress = { (percent / 100f).coerceIn(0f, 1f) },
            color = MaterialTheme.colorScheme.tertiary,
            trackColor = MaterialTheme.colorScheme.outline,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
        )
    }
}
