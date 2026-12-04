package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CompareArrows
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DataProvenance
import com.example.data.model.FoodCategory
import com.example.data.model.MenuItem
import com.example.data.model.PlanLabel
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.nutrition.MenuNutritionLookupResult
import com.example.nutrition.NutritionCalculator
import com.example.ui.TabaqlyViewModel
import com.example.ui.components.AllergenNoticeCard
import com.example.ui.components.MenuNutritionBadge
import com.example.ui.components.MenuNutritionCard
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.PlanLabelBadge
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.Under18NutritionSafetyBanner
import com.example.ui.components.formatNutritionMacrosSummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestaurantDetailScreen(
    restaurant: Restaurant,
    userProfile: UserProfile,
    isFavorite: Boolean,
    hideNutritionDetails: Boolean,
    isArabic: Boolean,
    nutritionStates: Map<String, MenuNutritionLookupResult> = emptyMap(),
    onResolveMenuNutrition: () -> Unit = {},
    onResolveItemNutrition: (MenuItem, Boolean) -> Unit = { _, _ -> },
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMealClick: (MenuItem) -> Unit = {}
) {
    val context = LocalContext.current
    var selectedCategory by remember(restaurant.id) { mutableStateOf<FoodCategory?>(null) }
    var compareItem by remember(restaurant.id) { mutableStateOf<MenuItem?>(null) }

    LaunchedEffect(restaurant.id) {
        onResolveMenuNutrition()
    }

    val filteredMenu = remember(restaurant.menuItems, selectedCategory) {
        if (selectedCategory == null) restaurant.menuItems
        else restaurant.menuItems.filter { it.category == selectedCategory }
    }

    val savedTargets = remember(userProfile) {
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
                            text = restaurant.localizedName(isArabic),
                            maxLines = 1,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.filter_favorites_only),
                                tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                            )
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
                item {
                    Image(
                        painter = painterResource(id = restaurant.heroImageRes ?: R.drawable.img_hero_egypt_table),
                        contentDescription = restaurant.localizedName(isArabic),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(196.dp)
                            .clip(RoundedCornerShape(22.dp)),
                        contentScale = ContentScale.Crop
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = restaurant.localizedCuisine(isArabic),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            ProvenanceBadge(provenance = restaurant.provenance)
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = restaurant.localizedAddress(isArabic),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        restaurant.localizedHours(isArabic)?.let { hrs ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.AccessTime,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = hrs,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        restaurant.scrapedAt?.takeIf { it.isNotBlank() }?.let { updated ->
                            Text(
                                text = stringResource(R.string.menu_scraped_updated_label, updated),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val actionBtnColors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                            if (restaurant.hasValidCoordinates()) {
                                OutlinedButton(
                                    onClick = {
                                        val uri = Uri.parse(
                                            "geo:${restaurant.latitude!!},${restaurant.longitude!!}?q=${Uri.encode(restaurant.localizedName(isArabic))}"
                                        )
                                        val intent = Intent(Intent.ACTION_VIEW, uri)
                                        runCatching { context.startActivity(intent) }
                                    },
                                    shape = CircleShape,
                                    colors = actionBtnColors,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Icon(
                                        Icons.Outlined.Map,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.open_in_maps))
                                }
                            }

                            restaurant.phone?.let { phone ->
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                                        runCatching { context.startActivity(intent) }
                                    },
                                    shape = CircleShape,
                                    colors = actionBtnColors,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Icon(
                                        Icons.Outlined.Phone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.call_restaurant))
                                }
                            }

                            restaurant.websiteUrl?.let { url ->
                                OutlinedButton(
                                    onClick = {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                        runCatching { context.startActivity(intent) }
                                    },
                                    shape = CircleShape,
                                    colors = actionBtnColors,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Icon(
                                        Icons.Outlined.Language,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.visit_website))
                                }
                            }
                        }
                    }
                }

                item {
                    AllergenNoticeCard()
                }

                item {
                    Text(
                        text = stringResource(R.string.menu_section_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (restaurant.menuItems.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MinimalChipPill(
                                label = stringResource(R.string.menu_section_title),
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null }
                            )
                            foodCategoryOptions().forEach { (cat, labelRes) ->
                                if (restaurant.menuItems.any { it.category == cat }) {
                                    MinimalChipPill(
                                        label = stringResource(labelRes),
                                        selected = selectedCategory == cat,
                                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat }
                                    )
                                }
                            }
                        }
                    }
                }

                if (filteredMenu.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Outlined.Restaurant, contentDescription = null)
                                val emptyMenuRes = if (restaurant.provenance == DataProvenance.GEOAPIFY_OSM) {
                                    R.string.provenance_explain_geoapify
                                } else {
                                    R.string.nutrition_unavailable
                                }
                                Text(
                                    text = stringResource(emptyMenuRes),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredMenu, key = { it.id }) { item ->
                        val effectiveNutrition = TabaqlyViewModel.effectiveNutritionResult(
                            restaurant = restaurant,
                            item = item,
                            nutritionStates = nutritionStates
                        )
                        MenuItemDetailCard(
                            item = item,
                            nutritionResult = effectiveNutrition,
                            hideNutritionDetails = hideNutritionDetails,
                            isArabic = isArabic,
                            onCheckOrRefreshNutrition = {
                                val force = effectiveNutrition is MenuNutritionLookupResult.Available
                                onResolveItemNutrition(item, force)
                            },
                            onCompareClick = { compareItem = item },
                            onClick = { onMealClick(item) }
                        )
                    }
                }
            }
        }
    }

    compareItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { compareItem = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.compare_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = item.localizedName(isArabic),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val effectiveNutrition = TabaqlyViewModel.effectiveNutritionResult(
                    restaurant = restaurant,
                    item = item,
                    nutritionStates = nutritionStates
                )
                val nutrition = (effectiveNutrition as? MenuNutritionLookupResult.Available)?.nutrition
                if (userProfile.underEighteen) {
                    Under18NutritionSafetyBanner()
                }
                if (nutrition == null) {
                    Text(
                        text = stringResource(R.string.nutrition_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    MenuNutritionBadge(status = nutrition.verificationStatus)
                    Text(
                        text = formatNutritionMacrosSummary(nutrition),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (savedTargets == null) {
                        Text(
                            text = stringResource(R.string.compare_no_plan),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        PlanLabelBadge(planLabel = savedTargets.label)
                        val comparison = NutritionCalculator.compareNutritionToTargets(nutrition, savedTargets)
                        if (comparison != null) {
                            ComparisonBarRow(
                                label = stringResource(R.string.field_calories),
                                itemValue = "${nutrition.caloriesKcal} kcal",
                                targetValue = "${savedTargets.dailyCaloriesKcal} kcal",
                                percent = comparison.caloriesPercent
                            )
                            if (savedTargets.proteinG > 0) {
                                ComparisonBarRow(
                                    label = stringResource(R.string.field_protein),
                                    itemValue = "${nutrition.proteinG}g",
                                    targetValue = "${savedTargets.proteinG}g",
                                    percent = comparison.proteinPercent
                                )
                            }
                            if (savedTargets.carbsG > 0) {
                                ComparisonBarRow(
                                    label = stringResource(R.string.field_carbs),
                                    itemValue = "${nutrition.carbsG}g",
                                    targetValue = "${savedTargets.carbsG}g",
                                    percent = comparison.carbsPercent
                                )
                            }
                            if (savedTargets.fatG > 0) {
                                ComparisonBarRow(
                                    label = stringResource(R.string.field_fat),
                                    itemValue = "${nutrition.fatG}g",
                                    targetValue = "${savedTargets.fatG}g",
                                    percent = comparison.fatPercent
                                )
                            }
                        }
                    }
                }

                MinimalPrimaryPillButton(
                    text = stringResource(R.string.action_close),
                    onClick = { compareItem = null }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun MenuItemDetailCard(
    item: MenuItem,
    nutritionResult: MenuNutritionLookupResult? = item.nutrition?.let {
        MenuNutritionLookupResult.Available(it, isStale = false)
    },
    hideNutritionDetails: Boolean,
    isArabic: Boolean,
    onCheckOrRefreshNutrition: (() -> Unit)? = null,
    onCompareClick: () -> Unit,
    onClick: () -> Unit = {}
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("menu_item_${item.id}"),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.localizedName(isArabic),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    item.priceEgp?.let { price ->
                        Text(
                            text = stringResource(R.string.currency_egp, price),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ProvenanceBadge(provenance = item.provenance)
            }

            item.imageRes?.let { resId ->
                Image(
                    painter = painterResource(id = resId),
                    contentDescription = item.localizedName(isArabic),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(132.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop
                )
            }

            Text(
                text = item.localizedDescription(isArabic),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            item.localizedPortion(isArabic)?.let { portion ->
                Text(
                    text = stringResource(R.string.portion_label, portion),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val ingredients = item.localizedIngredients(isArabic)
            if (ingredients.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.ingredients_label, ingredients.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Nutrition summary — never invent numbers; respect hide toggle
            MenuNutritionCard(
                itemTagId = item.id,
                result = nutritionResult,
                hideNutritionDetails = hideNutritionDetails,
                compact = true,
                onCheckOrRefresh = onCheckOrRefreshNutrition
            )
            if (!hideNutritionDetails && nutritionResult is MenuNutritionLookupResult.Available) {
                OutlinedButton(
                    onClick = onCompareClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.tertiary
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
                ) {
                    Icon(
                        Icons.Outlined.CompareArrows,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.compare_with_plan),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            if (item.customizations.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.customization_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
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
    }
}

@Composable
private fun ComparisonBarRow(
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
