package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FavoriteRestaurant
import com.example.data.model.MenuItem
import com.example.data.model.PlanLabel
import com.example.data.model.Restaurant
import com.example.data.model.SavedMeal
import com.example.data.model.UserProfile
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.PlanLabelBadge

@Composable
fun SavedScreen(
    savedMeals: List<SavedMeal>,
    favorites: List<FavoriteRestaurant>,
    allRestaurants: List<Restaurant>,
    userProfile: UserProfile,
    hideNutritionDetails: Boolean,
    isGuest: Boolean,
    isArabic: Boolean,
    onSignInRequested: () -> Unit,
    onMealClick: (Restaurant, MenuItem) -> Unit,
    onRemoveSavedMeal: (String) -> Unit,
    onRestaurantClick: (Restaurant) -> Unit,
    onRemoveFavorite: (Restaurant) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.saved_title),
                style = MaterialTheme.typography.headlineSmall
            )
        }

        if (isGuest) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            stringResource(R.string.guest_save_required_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            stringResource(R.string.guest_save_required_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        MinimalPrimaryPillButton(
                            text = stringResource(R.string.sign_in_google),
                            onClick = onSignInRequested
                        )
                    }
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.saved_plan_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        PlanLabelBadge(planLabel = userProfile.resolvedPlanLabel())
                    }

                    if (userProfile.underEighteen) {
                        InfoBannerCard(text = stringResource(R.string.under18_nutrition_notice))
                    }

                    val cal = userProfile.targetCalories
                    if (cal != null && userProfile.resolvedPlanLabel() != PlanLabel.NONE) {
                        Text(
                            text = stringResource(
                                R.string.nutrition_macros_format,
                                cal.toInt(),
                                (userProfile.targetProteinG ?: 0L).toInt(),
                                (userProfile.targetCarbsG ?: 0L).toInt(),
                                (userProfile.targetFatG ?: 0L).toInt()
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.compare_no_plan),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Saved Meals Section
        item {
            Text(
                text = stringResource(R.string.saved_meals_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (savedMeals.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Text(stringResource(R.string.saved_meals_empty_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.saved_meals_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(savedMeals, key = { it.mealKey }) { saved ->
                val matchedRestaurant = allRestaurants.firstOrNull { it.id == saved.restaurantId }
                val matchedItem = matchedRestaurant?.menuItems?.firstOrNull { it.id == saved.mealId }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = matchedRestaurant != null && matchedItem != null) {
                            if (matchedRestaurant != null && matchedItem != null) {
                                onMealClick(matchedRestaurant, matchedItem)
                            }
                        }
                        .testTag("saved_meal_${saved.mealKey}"),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = saved.localizedMealName(isArabic),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = saved.localizedRestaurantName(isArabic),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val metaParts = buildList {
                                saved.priceEgp?.let { add(stringResource(R.string.currency_egp, it)) }
                                if (!hideNutritionDetails) {
                                    saved.caloriesKcal?.let { add("$it kcal") }
                                }
                            }
                            if (metaParts.isNotEmpty()) {
                                Text(
                                    text = metaParts.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { onRemoveSavedMeal(saved.mealKey) }) {
                            Icon(
                                imageVector = Icons.Filled.Bookmark,
                                contentDescription = stringResource(R.string.remove_saved_meal_cd),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }
        }

        // Saved Restaurants Section
        item {
            Text(
                text = stringResource(R.string.saved_restaurants_section_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        if (favorites.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FavoriteBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Text(stringResource(R.string.saved_empty_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(R.string.saved_empty_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(favorites, key = { it.restaurantId }) { fav ->
                val matched = allRestaurants.firstOrNull { it.id == fav.restaurantId }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = matched != null) { matched?.let(onRestaurantClick) },
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = fav.localizedName(isArabic),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${fav.localizedCuisine(isArabic)} • ${fav.localizedNeighborhood(isArabic)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (matched != null) {
                            IconButton(onClick = { onRemoveFavorite(matched) }) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = stringResource(R.string.filter_favorites_only),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
