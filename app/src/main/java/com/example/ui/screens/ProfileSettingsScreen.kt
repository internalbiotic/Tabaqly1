package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import com.example.data.model.AvoidedFood
import com.example.data.model.EatingStyle
import com.example.data.model.PlanLabel
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalChoiceCard
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.PlanLabelBadge

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsScreen(
    userProfile: UserProfile,
    allRestaurants: List<Restaurant>,
    favoriteRestaurantIds: Set<String>,
    userEmail: String?,
    isGuest: Boolean,
    isArabic: Boolean,
    languageCode: String,
    hideNutritionDetails: Boolean,
    onChangeLanguage: (String) -> Unit,
    onToggleHideNutrition: (Boolean) -> Unit,
    onQuickUpdatePreferences: (Set<EatingStyle>, Set<AvoidedFood>) -> Unit,
    onQuickUpdateFavorites: (List<Restaurant>) -> Unit,
    onResetFeedback: () -> Unit,
    onEditPreferences: () -> Unit,
    onUpdatePlanValues: (Long?, Long?, Long?, Long?, PlanLabel) -> Unit,
    onSignInClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onDeleteAccountConfirmed: () -> Unit
) {
    var showPlanEditor by remember { mutableStateOf(false) }
    var showQuickPrefsSheet by remember { mutableStateOf(false) }
    var showQuickFavoritesSheet by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var calText by remember(userProfile) { mutableStateOf(userProfile.targetCalories?.toString() ?: "") }
    var proText by remember(userProfile) { mutableStateOf(userProfile.targetProteinG?.toString() ?: "") }
    var carbText by remember(userProfile) { mutableStateOf(userProfile.targetCarbsG?.toString() ?: "") }
    var fatText by remember(userProfile) { mutableStateOf(userProfile.targetFatG?.toString() ?: "") }
    var planError by remember { mutableStateOf<String?>(null) }

    val calErr = stringResource(R.string.validation_calories_error)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = stringResource(R.string.profile_title),
            style = MaterialTheme.typography.headlineSmall
        )

        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isGuest) {
                        stringResource(R.string.account_guest_label)
                    } else {
                        stringResource(
                            R.string.account_signed_in_as,
                            userEmail ?: userProfile.displayName.ifBlank { "Google" }
                        )
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (isGuest) {
                    MinimalPrimaryPillButton(
                        text = stringResource(R.string.sign_in_google),
                        onClick = onSignInClick
                    )
                } else {
                    OutlinedButton(
                        onClick = onSignOutClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sign_out_button")
                    ) {
                        Text(stringResource(R.string.sign_out_btn))
                    }
                }
            }
        }

        // Language Switcher (English <-> Arabic RTL)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    stringResource(R.string.language_section_title),
                    style = MaterialTheme.typography.titleSmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MinimalChipPill(
                        label = stringResource(R.string.language_english),
                        selected = languageCode == "en",
                        onClick = { onChangeLanguage("en") },
                        modifier = Modifier.testTag("lang_en_chip")
                    )
                    MinimalChipPill(
                        label = stringResource(R.string.language_arabic),
                        selected = languageCode == "ar",
                        onClick = { onChangeLanguage("ar") },
                        modifier = Modifier.testTag("lang_ar_chip")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.hide_nutrition_toggle),
                        style = MaterialTheme.typography.bodyMedium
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
                        )
                    )
                }
            }
        }

        // Quick-edit Preferences, Favorite Restaurants & Plan
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.preferences_section_title),
                        style = MaterialTheme.typography.titleSmall
                    )
                    PlanLabelBadge(planLabel = userProfile.resolvedPlanLabel())
                }

                if (userProfile.underEighteen) {
                    InfoBannerCard(text = stringResource(R.string.under18_nutrition_notice))
                }

                val sectionBtnColors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )

                OutlinedButton(
                    onClick = { showQuickPrefsSheet = true },
                    shape = CircleShape,
                    colors = sectionBtnColors,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("quick_edit_preferences_button")
                ) {
                    Text(stringResource(R.string.quick_edit_preferences_btn))
                }

                OutlinedButton(
                    onClick = { showQuickFavoritesSheet = true },
                    shape = CircleShape,
                    colors = sectionBtnColors,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("quick_edit_favorites_button")
                ) {
                    Text(stringResource(R.string.quick_edit_favorites_btn))
                }

                OutlinedButton(
                    onClick = onEditPreferences,
                    shape = CircleShape,
                    colors = sectionBtnColors,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.edit_onboarding_btn))
                }

                OutlinedButton(
                    onClick = { showPlanEditor = !showPlanEditor },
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
                    Text(stringResource(R.string.edit_plan_btn))
                }

                if (showPlanEditor) {
                    PlanTargetInputFields(
                        calories = calText,
                        onCaloriesChange = { calText = it; planError = null },
                        protein = proText,
                        onProteinChange = { proText = it },
                        carbs = carbText,
                        onCarbsChange = { carbText = it },
                        fat = fatText,
                        onFatChange = { fatText = it }
                    )
                    planError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MinimalPrimaryPillButton(
                            text = stringResource(R.string.action_save),
                            onClick = {
                                val cal = calText.toLongOrNull()
                                if (cal == null || cal !in 1000L..6000L) {
                                    planError = calErr
                                    return@MinimalPrimaryPillButton
                                }
                                onUpdatePlanValues(
                                    cal,
                                    proText.toLongOrNull(),
                                    carbText.toLongOrNull(),
                                    fatText.toLongOrNull(),
                                    PlanLabel.USER_ENTERED
                                )
                                showPlanEditor = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                onUpdatePlanValues(null, null, null, null, PlanLabel.NONE)
                                showPlanEditor = false
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                        ) {
                            Text(stringResource(R.string.action_clear_filters))
                        }
                    }
                }
            }
        }

        // Recommendation Feedback Summary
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
                Text(
                    text = stringResource(R.string.feedback_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.feedback_summary_counts,
                        userProfile.usefulMealIds.size,
                        userProfile.dislikedMealIds.size
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (userProfile.usefulMealIds.isNotEmpty() || userProfile.dislikedMealIds.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onResetFeedback,
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reset_meal_feedback_btn")
                    ) {
                        Text(stringResource(R.string.feedback_reset_btn))
                    }
                }
            }
        }

        // Plain-language Privacy Explanation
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
                Text(
                    stringResource(R.string.privacy_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    stringResource(R.string.privacy_location_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.privacy_account_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.privacy_nutrition_explain),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!isGuest) {
            OutlinedButton(
                onClick = { showDeleteDialog = true },
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("delete_account_button")
            ) {
                Text(stringResource(R.string.delete_account_btn))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    if (showQuickPrefsSheet) {
        var draftStyles by remember(userProfile) {
            mutableStateOf(userProfile.eatingStyles.map { EatingStyle.fromRaw(it) }.toSet())
        }
        var draftAvoided by remember(userProfile) {
            mutableStateOf(userProfile.avoidedFoods.mapNotNull { AvoidedFood.fromRaw(it) }.toSet())
        }
        ModalBottomSheet(
            onDismissRequest = { showQuickPrefsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.quick_edit_preferences_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(stringResource(R.string.quick_edit_styles_label), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    eatingStyleOptions().forEach { (style, resId) ->
                        MinimalChipPill(
                            label = stringResource(resId),
                            selected = style in draftStyles,
                            onClick = {
                                draftStyles = if (style == EatingStyle.NO_SPECIFIC) {
                                    setOf(EatingStyle.NO_SPECIFIC)
                                } else {
                                    val withoutDefault = draftStyles - EatingStyle.NO_SPECIFIC
                                    if (style in withoutDefault) withoutDefault - style else withoutDefault + style
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.quick_edit_avoid_label), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    avoidedFoodOptions().forEach { (food, resId) ->
                        MinimalChipPill(
                            label = stringResource(resId),
                            selected = food in draftAvoided,
                            onClick = {
                                draftAvoided = if (food in draftAvoided) draftAvoided - food else draftAvoided + food
                            }
                        )
                    }
                }

                MinimalPrimaryPillButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        onQuickUpdatePreferences(draftStyles, draftAvoided)
                        showQuickPrefsSheet = false
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showQuickFavoritesSheet) {
        var draftFavIds by remember(favoriteRestaurantIds) { mutableStateOf(favoriteRestaurantIds) }
        ModalBottomSheet(
            onDismissRequest = { showQuickFavoritesSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.quick_edit_favorites_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                allRestaurants.forEach { rest ->
                    MinimalChoiceCard(
                        title = rest.localizedName(isArabic),
                        subtitle = "${rest.localizedCuisine(isArabic)} • ${rest.localizedNeighborhood(isArabic)}",
                        selected = rest.id in draftFavIds,
                        onClick = {
                            draftFavIds = if (rest.id in draftFavIds) draftFavIds - rest.id else draftFavIds + rest.id
                        }
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                MinimalPrimaryPillButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        onQuickUpdateFavorites(allRestaurants.filter { it.id in draftFavIds })
                        showQuickFavoritesSheet = false
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteAccountConfirmed()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.delete_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
