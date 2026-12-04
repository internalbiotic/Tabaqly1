package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.material.icons.outlined.Balance
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AppGoal
import com.example.data.model.AvoidedFood
import com.example.data.model.DiningFrequency
import com.example.data.model.EatingStyle
import com.example.data.model.FoodCategory
import com.example.data.model.HardestPart
import com.example.data.model.LovedFoodCatalog
import com.example.data.model.OrderingHabit
import com.example.data.model.PlanLabel
import com.example.data.model.PlanSource
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.data.sample.EgyptSampleData
import com.example.nutrition.NutritionCalculator
import com.example.ui.components.AllergenNoticeCard
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalChoiceCard
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.tabaqlyOutlinedTextFieldColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    initialProfile: UserProfile,
    currentYear: Int,
    currentMonth: Int,
    currentDay: Int,
    isArabic: Boolean,
    isSaving: Boolean,
    onCancelToBack: (() -> Unit)? = null,
    onComplete: (UserProfile, List<Restaurant>) -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) }

    var selectedGoals by remember {
        mutableStateOf(
            initialProfile.helpGoals.map { AppGoal.fromRaw(it) }.toSet()
                .ifEmpty { setOf(AppGoal.FIND_PLAN_MEALS) }
        )
    }
    var customGoalNote by remember { mutableStateOf("") }
    var diningFrequency by remember { mutableStateOf(DiningFrequency.fromRaw(initialProfile.diningFrequency)) }
    var hardestPart by remember { mutableStateOf(HardestPart.fromRaw(initialProfile.hardestPart)) }
    var orderingHabit by remember { mutableStateOf(OrderingHabit.fromRaw(initialProfile.orderingHabit)) }
    var planSource by remember { mutableStateOf(PlanSource.fromRaw(initialProfile.planSource)) }
    var eatingStyles by remember {
        mutableStateOf(
            initialProfile.eatingStyles.map { EatingStyle.fromRaw(it) }.toSet()
                .ifEmpty { setOf(EatingStyle.NO_SPECIFIC) }
        )
    }
    var selectedRestaurants by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedLovedFoods by remember { mutableStateOf(initialProfile.lovedFoods.toSet()) }
    var expandedCategories by remember { mutableStateOf<Set<FoodCategory>>(emptySet()) }
    var avoidedFoods by remember {
        mutableStateOf(initialProfile.avoidedFoods.mapNotNull { AvoidedFood.fromRaw(it) }.toSet())
    }

    var birthYear by remember { mutableIntStateOf(initialProfile.birthYear.coerceIn(1935, currentYear)) }
    var birthMonth by remember { mutableIntStateOf(initialProfile.birthMonth.coerceIn(1, 12)) }
    var birthDay by remember {
        val initYear = initialProfile.birthYear.coerceIn(1935, currentYear)
        val initMonth = initialProfile.birthMonth.coerceIn(1, 12)
        val maxD = NutritionCalculator.daysInMonth(initYear, initMonth)
        mutableIntStateOf(initialProfile.birthDay.coerceIn(1, maxD))
    }
    var guardianChecked by remember { mutableStateOf(initialProfile.guardianPermissionGranted) }
    var stepError by remember { mutableStateOf<String?>(null) }

    val isUnder18 = NutritionCalculator.isUnder18(
        birthYear = birthYear,
        birthMonth = birthMonth,
        birthDay = birthDay,
        currentYear = currentYear,
        currentMonth = currentMonth,
        currentDay = currentDay
    )

    // Adult-only nutrition inputs (never collected or calculated when isUnder18 == true)
    var adultMode by remember {
        mutableStateOf(
            when (planSource) {
                PlanSource.PROFESSIONAL_PLAN -> "professional"
                PlanSource.PREFER_NOT_TO_SAY -> "skip"
                else -> "estimate"
            }
        )
    }
    var sexOption by remember { mutableStateOf(NutritionCalculator.BiologicalSexOption.PREFER_NOT_TO_SAY) }
    var heightCm by remember { mutableIntStateOf(170) }
    var currentWeightKg by remember { mutableDoubleStateOf(74.0) }
    var goalWeightKg by remember { mutableDoubleStateOf(70.0) }
    var timelineWeeks by remember { mutableIntStateOf(12) }
    var activityLevel by remember { mutableStateOf(NutritionCalculator.ActivityLevel.MODERATE) }

    var proCaloriesText by remember { mutableStateOf(initialProfile.targetCalories?.toString() ?: "") }
    var proProteinText by remember { mutableStateOf(initialProfile.targetProteinG?.toString() ?: "") }
    var proCarbsText by remember { mutableStateOf(initialProfile.targetCarbsG?.toString() ?: "") }
    var proFatText by remember { mutableStateOf(initialProfile.targetFatG?.toString() ?: "") }
    var adultCalcResult by remember { mutableStateOf<NutritionCalculator.CalculationResult?>(null) }

    // Dynamic total steps matching age & chosen adult nutrition mode
    val totalSteps = when {
        isUnder18 -> 11 // 0..8 preferences, 9 birth year + guardian, 10 under-18 finish/optional pro filter
        adultMode == "skip" -> 11 // 0..9 + 10 adult mode selection -> Finish
        adultMode == "professional" -> 12 // 0..9 + 10 mode + 11 enter pro targets
        else -> 18 // 0..9 + 10 mode + 11 gender + 12 height + 13 current wt + 14 goal wt + 15 timeline + 16 activity + 17 estimate review
    }

    LaunchedEffect(stepIndex, isUnder18, adultMode, birthYear, birthMonth, birthDay, heightCm, currentWeightKg, goalWeightKg, timelineWeeks, activityLevel, sexOption) {
        if (!isUnder18 && adultMode == "estimate" && stepIndex == 17) {
            val res = NutritionCalculator.calculateAdultTargets(
                NutritionCalculator.AdultNutritionInput(
                    birthYear = birthYear,
                    birthMonth = birthMonth,
                    birthDay = birthDay,
                    currentYear = currentYear,
                    currentMonth = currentMonth,
                    currentDay = currentDay,
                    heightCm = heightCm.toDouble(),
                    currentWeightKg = currentWeightKg,
                    goalWeightKg = goalWeightKg,
                    timelineWeeks = timelineWeeks,
                    activityLevel = activityLevel,
                    sexOption = sexOption
                )
            )
            adultCalcResult = res
            if (res is NutritionCalculator.CalculationResult.Success) {
                proCaloriesText = res.targets.dailyCaloriesKcal.toString()
                proProteinText = res.targets.proteinG.toString()
                proCarbsText = res.targets.carbsG.toString()
                proFatText = res.targets.fatG.toString()
            }
        }
    }

    val guardianErrorText = stringResource(R.string.guardian_required_error)
    val calErrorText = stringResource(R.string.validation_calories_error)

    BackHandler(enabled = stepIndex > 0 || onCancelToBack != null) {
        if (stepIndex > 0) {
            stepError = null
            stepIndex -= 1
        } else {
            onCancelToBack?.invoke()
        }
    }

    fun finishOnboardingWithTargets(
        calories: Long?,
        protein: Long?,
        carbs: Long?,
        fat: Long?,
        label: PlanLabel
    ) {
        val safeLabel = if (isUnder18 && label == PlanLabel.ESTIMATED) PlanLabel.NONE else label
        val derivedCategories = selectedLovedFoods
            .mapNotNull { LovedFoodCatalog.findById(it)?.category?.name }
            .distinct()
        val profile = initialProfile.copy(
            birthYear = birthYear,
            birthMonth = birthMonth,
            birthDay = birthDay,
            underEighteen = isUnder18,
            guardianPermissionGranted = if (isUnder18) guardianChecked else false,
            onboardingCompleted = true,
            helpGoals = selectedGoals.map { it.name },
            diningFrequency = diningFrequency.name,
            hardestPart = hardestPart.name,
            orderingHabit = orderingHabit.name,
            planSource = planSource.name,
            eatingStyles = eatingStyles.map { it.name },
            lovedCategories = derivedCategories,
            lovedFoods = selectedLovedFoods.toList(),
            avoidedFoods = avoidedFoods.map { it.name },
            targetCalories = if (safeLabel == PlanLabel.NONE) null else calories,
            targetProteinG = if (safeLabel == PlanLabel.NONE) null else protein,
            targetCarbsG = if (safeLabel == PlanLabel.NONE) null else carbs,
            targetFatG = if (safeLabel == PlanLabel.NONE) null else fat,
            planLabel = safeLabel.name
        )
        val pickedRestaurants = EgyptSampleData.restaurants.filter { it.id in selectedRestaurants }
        onComplete(profile, pickedRestaurants)
    }

    val isLastStep = stepIndex >= totalSteps - 1

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                // Minimal header: subtle back icon button + thin continuous progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (stepIndex > 0 || onCancelToBack != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            IconButton(
                                onClick = {
                                    stepError = null
                                    if (stepIndex > 0) stepIndex -= 1 else onCancelToBack?.invoke()
                                },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("onboarding_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.size(40.dp))
                    }

                    LinearProgressIndicator(
                        progress = { ((stepIndex + 1).toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.tertiary,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                    )

                    Text(
                        text = "${stepIndex + 1}/$totalSteps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Focused single-task body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(top = 28.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (stepIndex) {
                        0 -> {
                            OnboardingStepHeader(
                                title = stringResource(R.string.onb_q1_title),
                                subtitle = stringResource(R.string.onb_q1_subtitle)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            listOf(
                                Triple(AppGoal.FIND_PLAN_MEALS, R.string.goal_find_plan, Icons.Outlined.RestaurantMenu),
                                Triple(AppGoal.COMPARE_CHOICES, R.string.goal_compare_choices, Icons.Outlined.CompareArrows),
                                Triple(AppGoal.DISCOVER_NEARBY, R.string.goal_discover_nearby, Icons.Outlined.LocationOn),
                                Triple(AppGoal.OTHER, R.string.goal_other, Icons.Outlined.MoreHoriz)
                            ).forEach { (goal, resId, icon) ->
                                MinimalChoiceCard(
                                    title = stringResource(resId),
                                    icon = icon,
                                    selected = goal in selectedGoals,
                                    onClick = {
                                        selectedGoals = if (goal in selectedGoals && selectedGoals.size > 1) {
                                            selectedGoals - goal
                                        } else {
                                            selectedGoals + goal
                                        }
                                    }
                                )
                            }
                            if (AppGoal.OTHER in selectedGoals) {
                                OutlinedTextField(
                                    value = customGoalNote,
                                    onValueChange = { customGoalNote = it },
                                    label = { Text(stringResource(R.string.goal_other_hint)) },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = tabaqlyOutlinedTextFieldColors(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        1 -> {
                            OnboardingStepHeader(title = stringResource(R.string.onb_q2_title))
                            Spacer(modifier = Modifier.height(8.dp))
                            listOf(
                                Triple(DiningFrequency.RARELY, R.string.freq_rarely, Icons.Outlined.CalendarMonth),
                                Triple(DiningFrequency.ONE_TO_TWO, R.string.freq_one_two, Icons.Outlined.Schedule),
                                Triple(DiningFrequency.THREE_TO_FIVE, R.string.freq_three_five, Icons.Outlined.Restaurant),
                                Triple(DiningFrequency.MOST_DAYS, R.string.freq_most_days, Icons.Outlined.Explore)
                            ).forEach { (item, resId, icon) ->
                                MinimalChoiceCard(
                                    title = stringResource(resId),
                                    icon = icon,
                                    selected = diningFrequency == item,
                                    onClick = { diningFrequency = item }
                                )
                            }
                        }

                        2 -> {
                            OnboardingStepHeader(title = stringResource(R.string.onb_q3_title))
                            Spacer(modifier = Modifier.height(8.dp))
                            listOf(
                                Triple(HardestPart.MATCHING_PLAN, R.string.hard_matching_plan, Icons.Outlined.Balance),
                                Triple(HardestPart.INGREDIENTS_AND_SAUCES, R.string.hard_ingredients, Icons.Outlined.Info),
                                Triple(HardestPart.SOCIAL_DINING, R.string.hard_social, Icons.Outlined.Group),
                                Triple(HardestPart.BUDGET_AND_DISTANCE, R.string.hard_budget_distance, Icons.Outlined.AttachMoney)
                            ).forEach { (item, resId, icon) ->
                                MinimalChoiceCard(
                                    title = stringResource(resId),
                                    icon = icon,
                                    selected = hardestPart == item,
                                    onClick = { hardestPart = item }
                                )
                            }
                        }

                        3 -> {
                            OnboardingStepHeader(title = stringResource(R.string.onb_q4_title))
                            Spacer(modifier = Modifier.height(8.dp))
                            listOf(
                                Triple(OrderingHabit.CRAVINGS, R.string.order_cravings, Icons.Outlined.FavoriteBorder),
                                Triple(OrderingHabit.FAMILIAR_FAVORITES, R.string.order_favorites, Icons.Outlined.BookmarkBorder),
                                Triple(OrderingHabit.PRICE_AND_PORTION, R.string.order_price_portion, Icons.Outlined.AttachMoney),
                                Triple(OrderingHabit.NUTRITION_AND_INGREDIENTS, R.string.order_nutrition, Icons.Outlined.CheckCircleOutline)
                            ).forEach { (item, resId, icon) ->
                                MinimalChoiceCard(
                                    title = stringResource(resId),
                                    icon = icon,
                                    selected = orderingHabit == item,
                                    onClick = { orderingHabit = item }
                                )
                            }
                        }

                        4 -> {
                            OnboardingStepHeader(title = stringResource(R.string.onb_q5_title))
                            Spacer(modifier = Modifier.height(8.dp))
                            listOf(
                                Triple(PlanSource.PROFESSIONAL_PLAN, R.string.plan_professional, Icons.Outlined.MedicalServices),
                                Triple(PlanSource.EXPLORING, R.string.plan_exploring, Icons.Outlined.Explore),
                                Triple(PlanSource.BALANCED_EATING, R.string.plan_balanced, Icons.Outlined.Balance),
                                Triple(PlanSource.PREFER_NOT_TO_SAY, R.string.plan_prefer_not, Icons.Outlined.MoreHoriz)
                            ).forEach { (item, resId, icon) ->
                                MinimalChoiceCard(
                                    title = stringResource(resId),
                                    icon = icon,
                                    selected = planSource == item,
                                    onClick = {
                                        planSource = item
                                        adultMode = when (item) {
                                            PlanSource.PROFESSIONAL_PLAN -> "professional"
                                            PlanSource.PREFER_NOT_TO_SAY -> "skip"
                                            else -> "estimate"
                                        }
                                    }
                                )
                            }
                        }

                        5 -> {
                            OnboardingStepHeader(title = stringResource(R.string.onb_q6_title))
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                eatingStyleOptions().forEach { (style, labelRes) ->
                                    val selected = style in eatingStyles
                                    MinimalChipPill(
                                        label = stringResource(labelRes),
                                        selected = selected,
                                        onClick = {
                                            eatingStyles = if (style == EatingStyle.NO_SPECIFIC) {
                                                setOf(EatingStyle.NO_SPECIFIC)
                                            } else {
                                                val base = eatingStyles - EatingStyle.NO_SPECIFIC
                                                if (selected) base - style else base + style
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        6 -> {
                            OnboardingStepHeader(
                                title = stringResource(R.string.onb_q7_title),
                                subtitle = stringResource(R.string.onb_q7_subtitle)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            EgyptSampleData.favoriteOnboardingRestaurants.forEach { restaurant ->
                                val picked = restaurant.id in selectedRestaurants
                                MinimalChoiceCard(
                                    title = restaurant.localizedName(isArabic),
                                    subtitle = restaurant.localizedCuisine(isArabic),
                                    icon = Icons.Outlined.Restaurant,
                                    selected = picked,
                                    onClick = {
                                        selectedRestaurants = if (picked) {
                                            selectedRestaurants - restaurant.id
                                        } else {
                                            selectedRestaurants + restaurant.id
                                        }
                                    }
                                )
                            }
                        }

                        7 -> {
                            OnboardingStepHeader(
                                title = stringResource(R.string.onb_q8_title),
                                subtitle = stringResource(R.string.onb_q8_subtitle)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            foodCategoryOptions().forEach { (cat, labelRes) ->
                                val options = LovedFoodCatalog.optionsFor(cat)
                                val selectedInCatCount = options.count { it.id in selectedLovedFoods }
                                val isExpanded = cat in expandedCategories
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("food_category_${cat.name.lowercase()}"),
                                    shape = RoundedCornerShape(22.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (isExpanded || selectedInCatCount > 0) 1.5.dp else 1.dp,
                                        color = if (isExpanded || selectedInCatCount > 0) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        }
                                    )
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    expandedCategories = if (isExpanded) {
                                                        expandedCategories - cat
                                                    } else {
                                                        expandedCategories + cat
                                                    }
                                                }
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(labelRes),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                if (selectedInCatCount > 0) {
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = MaterialTheme.colorScheme.tertiaryContainer
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.food_cat_selected_count, selectedInCatCount),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = stringResource(R.string.food_cat_optional_hint),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = if (isExpanded) {
                                                    Icons.Filled.KeyboardArrowUp
                                                } else {
                                                    Icons.Filled.KeyboardArrowDown
                                                },
                                                contentDescription = null,
                                                tint = if (isExpanded) {
                                                    MaterialTheme.colorScheme.tertiary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }

                                        AnimatedVisibility(visible = isExpanded) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                FlowRow(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    options.forEach { foodOption ->
                                                        val picked = foodOption.id in selectedLovedFoods
                                                        MinimalChipPill(
                                                            label = foodOption.localizedLabel(isArabic),
                                                            selected = picked,
                                                            onClick = {
                                                                selectedLovedFoods = if (picked) {
                                                                    selectedLovedFoods - foodOption.id
                                                                } else {
                                                                    selectedLovedFoods + foodOption.id
                                                                }
                                                            },
                                                            modifier = Modifier.testTag("loved_food_${foodOption.id}")
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        8 -> {
                            OnboardingStepHeader(
                                title = stringResource(R.string.onb_q9_title),
                                subtitle = stringResource(R.string.onb_q9_subtitle)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                avoidedFoodOptions().forEach { (food, labelRes) ->
                                    val selected = food in avoidedFoods
                                    MinimalChipPill(
                                        label = stringResource(labelRes),
                                        selected = selected,
                                        onClick = {
                                            avoidedFoods = if (selected) avoidedFoods - food else avoidedFoods + food
                                        }
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            AllergenNoticeCard()
                        }

                        9 -> {
                            BirthDateAndGuardianStep(
                                birthDay = birthDay,
                                birthMonth = birthMonth,
                                birthYear = birthYear,
                                currentYear = currentYear,
                                isArabic = isArabic,
                                isUnder18 = isUnder18,
                                guardianChecked = guardianChecked,
                                onBirthDaySelected = { day ->
                                    val maxD = NutritionCalculator.daysInMonth(birthYear, birthMonth)
                                    val clampedDay = day.coerceIn(1, maxD)
                                    birthDay = clampedDay
                                    stepError = null
                                    if (!NutritionCalculator.isUnder18(birthYear, birthMonth, clampedDay, currentYear, currentMonth, currentDay)) {
                                        guardianChecked = false
                                    }
                                },
                                onBirthMonthSelected = { month ->
                                    val safeMonth = month.coerceIn(1, 12)
                                    val clampedDay = birthDay.coerceIn(1, NutritionCalculator.daysInMonth(birthYear, safeMonth))
                                    birthMonth = safeMonth
                                    birthDay = clampedDay
                                    stepError = null
                                    if (!NutritionCalculator.isUnder18(birthYear, safeMonth, clampedDay, currentYear, currentMonth, currentDay)) {
                                        guardianChecked = false
                                    }
                                },
                                onBirthYearSelected = { yr ->
                                    val clampedDay = birthDay.coerceIn(1, NutritionCalculator.daysInMonth(yr, birthMonth))
                                    birthYear = yr
                                    birthDay = clampedDay
                                    stepError = null
                                    if (!NutritionCalculator.isUnder18(yr, birthMonth, clampedDay, currentYear, currentMonth, currentDay)) {
                                        guardianChecked = false
                                    }
                                },
                                onGuardianCheckedChange = { checked ->
                                    guardianChecked = checked
                                    stepError = null
                                }
                            )
                        }

                        10 -> {
                            if (isUnder18) {
                                // Under-18 path: strictly never asks weight, goal weight, timeline, height, gender, or activity
                                Under18FinalStep(
                                    planSource = planSource,
                                    proCaloriesText = proCaloriesText,
                                    proProteinText = proProteinText,
                                    proCarbsText = proCarbsText,
                                    proFatText = proFatText,
                                    onCaloriesChange = { proCaloriesText = it },
                                    onProteinChange = { proProteinText = it },
                                    onCarbsChange = { proCarbsText = it },
                                    onFatChange = { proFatText = it }
                                )
                            } else {
                                AdultModeChoiceStep(
                                    selectedMode = adultMode,
                                    onModeSelected = { mode ->
                                        adultMode = mode
                                        stepError = null
                                    }
                                )
                            }
                        }

                        11 -> {
                            if (adultMode == "professional") {
                                AdultProfessionalPlanStep(
                                    proCaloriesText = proCaloriesText,
                                    proProteinText = proProteinText,
                                    proCarbsText = proCarbsText,
                                    proFatText = proFatText,
                                    onCaloriesChange = { proCaloriesText = it; stepError = null },
                                    onProteinChange = { proProteinText = it },
                                    onCarbsChange = { proCarbsText = it },
                                    onFatChange = { proFatText = it }
                                )
                            } else {
                                AdultGenderStep(
                                    selectedSex = sexOption,
                                    onSexSelected = { sexOption = it }
                                )
                            }
                        }

                        12 -> AdultHeightStep(
                            heightCm = heightCm,
                            onHeightSelected = { heightCm = it }
                        )

                        13 -> AdultCurrentWeightStep(
                            weightKg = currentWeightKg,
                            onWeightChange = { currentWeightKg = it }
                        )

                        14 -> AdultGoalWeightStep(
                            currentWeightKg = currentWeightKg,
                            goalWeightKg = goalWeightKg,
                            onGoalWeightChange = { goalWeightKg = it }
                        )

                        15 -> AdultTimelineStep(
                            selectedWeeks = timelineWeeks,
                            onWeeksSelected = { timelineWeeks = it }
                        )

                        16 -> AdultActivityStep(
                            selectedLevel = activityLevel,
                            onLevelSelected = { activityLevel = it }
                        )

                        17 -> AdultEstimateReviewStep(
                            calcResult = adultCalcResult,
                            proCaloriesText = proCaloriesText,
                            proProteinText = proProteinText,
                            proCarbsText = proCarbsText,
                            proFatText = proFatText,
                            onCaloriesChange = { proCaloriesText = it; stepError = null },
                            onProteinChange = { proProteinText = it },
                            onCarbsChange = { proCarbsText = it },
                            onFatChange = { proFatText = it }
                        )
                    }

                    stepError?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Full-width black pill Continue / Finish button pinned near bottom
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 6.dp)
                ) {
                    MinimalPrimaryPillButton(
                        text = if (isLastStep) {
                            stringResource(R.string.action_finish)
                        } else {
                            stringResource(R.string.action_continue)
                        },
                        isLoading = isSaving,
                        onClick = {
                            if (stepIndex == 9 && isUnder18 && !guardianChecked) {
                                stepError = guardianErrorText
                                return@MinimalPrimaryPillButton
                            }
                            if (!isLastStep) {
                                stepError = null
                                stepIndex += 1
                            } else {
                                if (isUnder18) {
                                    val cal = proCaloriesText.toLongOrNull()
                                    if (planSource == PlanSource.PROFESSIONAL_PLAN && cal != null) {
                                        if (cal !in 1000L..6000L) {
                                            stepError = calErrorText
                                            return@MinimalPrimaryPillButton
                                        }
                                        finishOnboardingWithTargets(
                                            calories = cal,
                                            protein = proProteinText.toLongOrNull(),
                                            carbs = proCarbsText.toLongOrNull(),
                                            fat = proFatText.toLongOrNull(),
                                            label = PlanLabel.USER_ENTERED
                                        )
                                    } else {
                                        finishOnboardingWithTargets(null, null, null, null, PlanLabel.NONE)
                                    }
                                } else {
                                    when (adultMode) {
                                        "skip" -> finishOnboardingWithTargets(null, null, null, null, PlanLabel.NONE)
                                        "professional" -> {
                                            val cal = proCaloriesText.toLongOrNull()
                                            if (cal == null || cal !in 1000L..6000L) {
                                                stepError = calErrorText
                                                return@MinimalPrimaryPillButton
                                            }
                                            finishOnboardingWithTargets(
                                                calories = cal,
                                                protein = proProteinText.toLongOrNull(),
                                                carbs = proCarbsText.toLongOrNull(),
                                                fat = proFatText.toLongOrNull(),
                                                label = PlanLabel.USER_ENTERED
                                            )
                                        }
                                        else -> {
                                            val cal = proCaloriesText.toLongOrNull()
                                            if (cal != null && cal in 1000L..6000L &&
                                                adultCalcResult is NutritionCalculator.CalculationResult.Success
                                            ) {
                                                finishOnboardingWithTargets(
                                                    calories = cal,
                                                    protein = proProteinText.toLongOrNull(),
                                                    carbs = proCarbsText.toLongOrNull(),
                                                    fat = proFatText.toLongOrNull(),
                                                    label = PlanLabel.ESTIMATED
                                                )
                                            } else {
                                                finishOnboardingWithTargets(null, null, null, null, PlanLabel.NONE)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.testTag("onboarding_continue_button")
                    )
                }
            }
        }
    }
}

fun eatingStyleOptions(): List<Pair<EatingStyle, Int>> = listOf(
    EatingStyle.NO_SPECIFIC to R.string.style_no_specific,
    EatingStyle.VEGETARIAN to R.string.style_vegetarian,
    EatingStyle.VEGAN to R.string.style_vegan,
    EatingStyle.PESCATARIAN to R.string.style_pescatarian,
    EatingStyle.HIGH_PROTEIN to R.string.style_high_protein,
    EatingStyle.LOWER_CARB to R.string.style_lower_carb,
    EatingStyle.MEDITERRANEAN to R.string.style_mediterranean,
    EatingStyle.GLUTEN_CONSCIOUS to R.string.style_gluten_conscious,
    EatingStyle.DAIRY_CONSCIOUS to R.string.style_dairy_conscious
)

fun foodCategoryOptions(): List<Pair<FoodCategory, Int>> = listOf(
    FoodCategory.MAIN_DISHES to R.string.cat_main_dishes,
    FoodCategory.PROTEINS to R.string.cat_proteins,
    FoodCategory.BREAKFAST to R.string.cat_breakfast,
    FoodCategory.SIDES to R.string.cat_sides,
    FoodCategory.DRINKS to R.string.cat_drinks,
    FoodCategory.DESSERT to R.string.cat_dessert
)

fun avoidedFoodOptions(): List<Pair<AvoidedFood, Int>> = listOf(
    AvoidedFood.PEANUTS to R.string.avoid_peanuts,
    AvoidedFood.TREE_NUTS to R.string.avoid_tree_nuts,
    AvoidedFood.SESAME_TAHINI to R.string.avoid_sesame,
    AvoidedFood.DAIRY to R.string.avoid_dairy,
    AvoidedFood.EGGS to R.string.avoid_eggs,
    AvoidedFood.GLUTEN to R.string.avoid_gluten,
    AvoidedFood.SOY to R.string.avoid_soy,
    AvoidedFood.SHELLFISH to R.string.avoid_shellfish,
    AvoidedFood.FISH to R.string.avoid_fish,
    AvoidedFood.VERY_SPICY to R.string.avoid_spicy,
    AvoidedFood.RED_MEAT to R.string.avoid_red_meat
)
