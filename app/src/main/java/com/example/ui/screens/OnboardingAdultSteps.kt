package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Female
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Male
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DataProvenance
import com.example.data.model.PlanSource
import com.example.nutrition.NutritionCalculator
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.MinimalChoiceCard
import com.example.ui.components.MinimalRulerWeightPicker
import com.example.ui.components.MinimalWheelPicker
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.tabaqlyOutlinedTextFieldColors

@Composable
fun OnboardingStepHeader(
    title: String,
    subtitle: String? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
fun BirthDateAndGuardianStep(
    birthDay: Int,
    birthMonth: Int,
    birthYear: Int,
    currentYear: Int,
    isArabic: Boolean,
    isUnder18: Boolean,
    guardianChecked: Boolean,
    onBirthDaySelected: (Int) -> Unit,
    onBirthMonthSelected: (Int) -> Unit,
    onBirthYearSelected: (Int) -> Unit,
    onGuardianCheckedChange: (Boolean) -> Unit
) {
    val maxDay = NutritionCalculator.daysInMonth(birthYear, birthMonth)
    val days = remember(maxDay) { (1..maxDay).toList() }
    val safeDay = birthDay.coerceIn(1, maxDay)
    val months = remember { (1..12).toList() }
    val years = remember(currentYear) { (1935..currentYear).toList() }
    val monthLabels = remember(isArabic) {
        if (isArabic) {
            listOf(
                "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
                "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
            )
        } else {
            listOf(
                "Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.birth_year_title),
            subtitle = stringResource(R.string.birth_year_subtitle)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(0.75f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.dob_day_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MinimalWheelPicker(
                    items = days,
                    selectedItem = safeDay,
                    onItemSelected = onBirthDaySelected,
                    itemLabel = { it.toString() },
                    compact = true,
                    modifier = Modifier.testTag("birth_day_picker")
                )
            }

            Column(
                modifier = Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.dob_month_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MinimalWheelPicker(
                    items = months,
                    selectedItem = birthMonth.coerceIn(1, 12),
                    onItemSelected = onBirthMonthSelected,
                    itemLabel = { m -> monthLabels[(m - 1).coerceIn(0, 11)] },
                    compact = true,
                    modifier = Modifier.testTag("birth_month_picker")
                )
            }

            Column(
                modifier = Modifier.weight(1.05f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.dob_year_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MinimalWheelPicker(
                    items = years,
                    selectedItem = birthYear,
                    onItemSelected = onBirthYearSelected,
                    itemLabel = { it.toString() },
                    compact = true,
                    modifier = Modifier.testTag("birth_year_picker")
                )
            }
        }

        Text(
            text = stringResource(R.string.birth_year_under18_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (isUnder18) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onGuardianCheckedChange(!guardianChecked) }
                    ) {
                        Checkbox(
                            checked = guardianChecked,
                            onCheckedChange = onGuardianCheckedChange,
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.tertiary,
                                checkmarkColor = MaterialTheme.colorScheme.onTertiary
                            ),
                            modifier = Modifier.testTag("guardian_permission_checkbox")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.guardian_checkbox_label),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = stringResource(R.string.guardian_clarity_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun Under18FinalStep(
    planSource: PlanSource,
    proCaloriesText: String,
    proProteinText: String,
    proCarbsText: String,
    proFatText: String,
    onCaloriesChange: (String) -> Unit,
    onProteinChange: (String) -> Unit,
    onCarbsChange: (String) -> Unit,
    onFatChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.under18_ready_title),
            subtitle = stringResource(R.string.under18_nutrition_notice)
        )

        if (planSource == PlanSource.PROFESSIONAL_PLAN) {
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
                        text = stringResource(R.string.under18_pro_plan_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.under18_pro_plan_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ProvenanceBadge(provenance = DataProvenance.USER_ENTERED)
                    PlanTargetInputFields(
                        calories = proCaloriesText,
                        onCaloriesChange = onCaloriesChange,
                        protein = proProteinText,
                        onProteinChange = onProteinChange,
                        carbs = proCarbsText,
                        onCarbsChange = onCarbsChange,
                        fat = proFatText,
                        onFatChange = onFatChange
                    )
                }
            }
        }
    }
}

@Composable
fun AdultModeChoiceStep(
    selectedMode: String,
    onModeSelected: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_setup_title),
            subtitle = stringResource(R.string.adult_setup_subtitle)
        )
        Spacer(modifier = Modifier.height(6.dp))
        MinimalChoiceCard(
            title = stringResource(R.string.adult_mode_estimate),
            subtitle = stringResource(R.string.adult_mode_estimate_sub),
            icon = Icons.Outlined.AutoGraph,
            selected = selectedMode == "estimate",
            onClick = { onModeSelected("estimate") }
        )
        MinimalChoiceCard(
            title = stringResource(R.string.adult_mode_professional),
            subtitle = stringResource(R.string.adult_mode_professional_sub),
            icon = Icons.Outlined.EditNote,
            selected = selectedMode == "professional",
            onClick = { onModeSelected("professional") }
        )
        MinimalChoiceCard(
            title = stringResource(R.string.adult_mode_skip),
            subtitle = stringResource(R.string.adult_mode_skip_sub),
            icon = Icons.Outlined.Explore,
            selected = selectedMode == "skip",
            onClick = { onModeSelected("skip") }
        )
    }
}

@Composable
fun AdultGenderStep(
    selectedSex: NutritionCalculator.BiologicalSexOption,
    onSexSelected: (NutritionCalculator.BiologicalSexOption) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_gender_title),
            subtitle = stringResource(R.string.field_gender_why)
        )
        Spacer(modifier = Modifier.height(8.dp))
        MinimalChoiceCard(
            title = stringResource(R.string.gender_male),
            icon = Icons.Outlined.Male,
            selected = selectedSex == NutritionCalculator.BiologicalSexOption.MALE,
            onClick = { onSexSelected(NutritionCalculator.BiologicalSexOption.MALE) }
        )
        MinimalChoiceCard(
            title = stringResource(R.string.gender_female),
            icon = Icons.Outlined.Female,
            selected = selectedSex == NutritionCalculator.BiologicalSexOption.FEMALE,
            onClick = { onSexSelected(NutritionCalculator.BiologicalSexOption.FEMALE) }
        )
        MinimalChoiceCard(
            title = stringResource(R.string.gender_prefer_not),
            icon = Icons.Outlined.PersonOutline,
            selected = selectedSex == NutritionCalculator.BiologicalSexOption.PREFER_NOT_TO_SAY,
            onClick = { onSexSelected(NutritionCalculator.BiologicalSexOption.PREFER_NOT_TO_SAY) }
        )
    }
}

@Composable
fun AdultHeightStep(
    heightCm: Int,
    onHeightSelected: (Int) -> Unit
) {
    val heights = remember { (120..220).toList() }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_height_title),
            subtitle = stringResource(R.string.field_height_why)
        )
        MinimalWheelPicker(
            items = heights,
            selectedItem = heightCm,
            onItemSelected = onHeightSelected,
            itemLabel = { cm -> "$cm cm" }
        )
    }
}

@Composable
fun AdultCurrentWeightStep(
    weightKg: Double,
    onWeightChange: (Double) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_current_weight_title),
            subtitle = stringResource(R.string.field_current_weight_why)
        )
        Spacer(modifier = Modifier.height(10.dp))
        MinimalRulerWeightPicker(
            valueKg = weightKg,
            onValueChange = onWeightChange,
            minKg = 40.0,
            maxKg = 180.0
        )
    }
}

@Composable
fun AdultGoalWeightStep(
    currentWeightKg: Double,
    goalWeightKg: Double,
    onGoalWeightChange: (Double) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_goal_weight_title),
            subtitle = stringResource(R.string.field_goal_weight_why)
        )
        Spacer(modifier = Modifier.height(10.dp))
        MinimalRulerWeightPicker(
            valueKg = goalWeightKg,
            onValueChange = onGoalWeightChange,
            minKg = 40.0,
            maxKg = 180.0,
            deltaKg = goalWeightKg - currentWeightKg
        )
    }
}

@Composable
fun AdultTimelineStep(
    selectedWeeks: Int,
    onWeeksSelected: (Int) -> Unit
) {
    val options = listOf(
        4 to stringResource(R.string.timeline_4_weeks),
        8 to stringResource(R.string.timeline_8_weeks),
        12 to stringResource(R.string.timeline_12_weeks),
        16 to stringResource(R.string.timeline_16_weeks),
        24 to stringResource(R.string.timeline_24_weeks),
        52 to stringResource(R.string.timeline_maintain)
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_timeline_title),
            subtitle = stringResource(R.string.field_timeline_why)
        )
        Spacer(modifier = Modifier.height(6.dp))
        options.forEach { (weeks, label) ->
            MinimalChoiceCard(
                title = label,
                icon = Icons.Outlined.CalendarToday,
                selected = selectedWeeks == weeks,
                onClick = { onWeeksSelected(weeks) }
            )
        }
    }
}

@Composable
fun AdultActivityStep(
    selectedLevel: NutritionCalculator.ActivityLevel,
    onLevelSelected: (NutritionCalculator.ActivityLevel) -> Unit
) {
    val options = listOf(
        Triple(NutritionCalculator.ActivityLevel.SEDENTARY, R.string.activity_sedentary, Icons.Outlined.Weekend),
        Triple(NutritionCalculator.ActivityLevel.LIGHT, R.string.activity_light, Icons.Outlined.DirectionsWalk),
        Triple(NutritionCalculator.ActivityLevel.MODERATE, R.string.activity_moderate, Icons.Outlined.DirectionsRun),
        Triple(NutritionCalculator.ActivityLevel.ACTIVE, R.string.activity_active, Icons.Outlined.FitnessCenter),
        Triple(NutritionCalculator.ActivityLevel.VERY_ACTIVE, R.string.activity_very_active, Icons.Outlined.AutoGraph)
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_activity_title)
        )
        Spacer(modifier = Modifier.height(6.dp))
        options.forEach { (lvl, resId, icon) ->
            MinimalChoiceCard(
                title = stringResource(resId),
                icon = icon,
                selected = selectedLevel == lvl,
                onClick = { onLevelSelected(lvl) }
            )
        }
    }
}

@Composable
fun AdultEstimateReviewStep(
    calcResult: NutritionCalculator.CalculationResult?,
    proCaloriesText: String,
    proProteinText: String,
    proCarbsText: String,
    proFatText: String,
    onCaloriesChange: (String) -> Unit,
    onProteinChange: (String) -> Unit,
    onCarbsChange: (String) -> Unit,
    onFatChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_estimate_review_title),
            subtitle = stringResource(R.string.estimate_disclaimer)
        )

        when (calcResult) {
            is NutritionCalculator.CalculationResult.UnsafeGoal -> {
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
                            text = stringResource(R.string.unsafe_goal_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.unsafe_goal_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            is NutritionCalculator.CalculationResult.Success -> {
                ProvenanceBadge(provenance = DataProvenance.ESTIMATED)
                PlanTargetInputFields(
                    calories = proCaloriesText,
                    onCaloriesChange = onCaloriesChange,
                    protein = proProteinText,
                    onProteinChange = onProteinChange,
                    carbs = proCarbsText,
                    onCarbsChange = onCarbsChange,
                    fat = proFatText,
                    onFatChange = onFatChange
                )
            }

            else -> InfoBannerCard(text = stringResource(R.string.estimate_disclaimer))
        }
    }
}

@Composable
fun AdultProfessionalPlanStep(
    proCaloriesText: String,
    proProteinText: String,
    proCarbsText: String,
    proFatText: String,
    onCaloriesChange: (String) -> Unit,
    onProteinChange: (String) -> Unit,
    onCarbsChange: (String) -> Unit,
    onFatChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OnboardingStepHeader(
            title = stringResource(R.string.adult_mode_professional),
            subtitle = stringResource(R.string.adult_mode_professional_sub)
        )
        ProvenanceBadge(provenance = DataProvenance.USER_ENTERED)
        PlanTargetInputFields(
            calories = proCaloriesText,
            onCaloriesChange = onCaloriesChange,
            protein = proProteinText,
            onProteinChange = onProteinChange,
            carbs = proCarbsText,
            onCarbsChange = onCarbsChange,
            fat = proFatText,
            onFatChange = onFatChange
        )
    }
}

@Composable
fun PlanTargetInputFields(
    calories: String,
    onCaloriesChange: (String) -> Unit,
    protein: String,
    onProteinChange: (String) -> Unit,
    carbs: String,
    onCarbsChange: (String) -> Unit,
    fat: String,
    onFatChange: (String) -> Unit
) {
    val fieldColors = tabaqlyOutlinedTextFieldColors()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = calories,
            onValueChange = onCaloriesChange,
            label = { Text(stringResource(R.string.field_calories)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(16.dp),
            colors = fieldColors,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = protein,
                onValueChange = onProteinChange,
                label = { Text(stringResource(R.string.field_protein)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = carbs,
                onValueChange = onCarbsChange,
                label = { Text(stringResource(R.string.field_carbs)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = fat,
                onValueChange = onFatChange,
                label = { Text(stringResource(R.string.field_fat)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
