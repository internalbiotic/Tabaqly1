package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.MenuItem
import com.example.data.model.Restaurant
import com.example.nutrition.MenuNutritionLookupResult
import com.example.ui.MenuScanUiState
import com.example.ui.TabaqlyViewModel
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.MenuNutritionCard
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.tabaqlyOutlinedTextFieldColors

@Composable
fun MenuLookupScreen(
    manualSearchQuery: String,
    manualResults: List<Pair<Restaurant, MenuItem>>,
    selectedBitmap: Bitmap?,
    scanState: MenuScanUiState,
    allRestaurants: List<Restaurant>,
    hideNutritionDetails: Boolean,
    isArabic: Boolean,
    nutritionStates: Map<String, MenuNutritionLookupResult> = emptyMap(),
    onResolveItemNutrition: (Restaurant?, MenuItem, Boolean) -> Unit = { _, _, _ -> },
    onSearchQueryChange: (String) -> Unit,
    onPhotoSelected: (Uri) -> Unit,
    onAnalyzePhoto: () -> Unit,
    onUpdateDetectedDishName: (String, String) -> Unit,
    onToggleDetectedDishSelected: (String) -> Unit,
    onApplyReviewedDishes: (String?) -> Unit,
    onAddManualDish: (String, String?) -> Unit,
    onClearScan: () -> Unit,
    onMealClick: (Restaurant?, MenuItem) -> Unit
) {
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPhotoSelected(uri)
        }
    }

    var linkedRestaurantId by remember { mutableStateOf<String?>(null) }
    var manualFallbackText by remember { mutableStateOf("") }

    LaunchedEffect(scanState, allRestaurants) {
        if (scanState is MenuScanUiState.ReviewRequired && !scanState.restaurantNameGuess.isNullOrBlank()) {
            val guess = scanState.restaurantNameGuess.trim()
            val best = allRestaurants.firstOrNull { r ->
                r.nameEn.contains(guess, ignoreCase = true) ||
                    guess.contains(r.nameEn, ignoreCase = true) ||
                    r.nameAr.contains(guess) ||
                    guess.contains(r.nameAr)
            }
            if (best != null) {
                linkedRestaurantId = best.id
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.menu_scan_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = stringResource(R.string.menu_scan_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Manual Search across restaurants & dishes
        item {
            OutlinedTextField(
                value = manualSearchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.menu_manual_search_hint),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (manualSearchQuery.isNotBlank()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_clear_filters)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                colors = tabaqlyOutlinedTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("menu_manual_search_input")
            )
        }

        // Photo Scan Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DocumentScanner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.menu_photo_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (selectedBitmap != null || scanState !is MenuScanUiState.Idle) {
                            TextButton(
                                onClick = onClearScan,
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary)
                            ) {
                                Text(stringResource(R.string.action_clear_filters))
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.menu_photo_section_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    selectedBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.menu_photo_section_title),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.tertiary
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_menu_photo_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (selectedBitmap == null) R.string.menu_pick_photo_btn
                                    else R.string.menu_change_photo_btn
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    if (selectedBitmap != null && scanState !is MenuScanUiState.Analyzing) {
                        MinimalPrimaryPillButton(
                            text = stringResource(R.string.menu_analyze_photo_btn),
                            onClick = onAnalyzePhoto,
                            modifier = Modifier.testTag("analyze_menu_photo_btn")
                        )
                    }

                    if (scanState is MenuScanUiState.Analyzing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.tertiary,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = stringResource(R.string.menu_analyzing_status),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (scanState is MenuScanUiState.Error) {
                        InfoBannerCard(
                            text = stringResource(R.string.menu_scan_error_prefix, scanState.message)
                        )
                    }
                }
            }
        }

        // Review extracted dishes before using
        if (scanState is MenuScanUiState.ReviewRequired) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.menu_review_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        InfoBannerCard(text = stringResource(R.string.menu_review_disclaimer))

                        scanState.restaurantNameGuess?.let { guess ->
                            Text(
                                text = stringResource(R.string.menu_review_restaurant_guess, guess),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (allRestaurants.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.menu_review_link_restaurant),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MinimalChipPill(
                                    label = stringResource(R.string.filter_all_restaurants),
                                    selected = linkedRestaurantId == null,
                                    onClick = { linkedRestaurantId = null }
                                )
                                allRestaurants.forEach { rest ->
                                    MinimalChipPill(
                                        label = rest.localizedName(isArabic),
                                        selected = linkedRestaurantId == rest.id,
                                        onClick = {
                                            linkedRestaurantId = if (linkedRestaurantId == rest.id) null else rest.id
                                        }
                                    )
                                }
                            }
                        }

                        if (scanState.dishes.isEmpty()) {
                            Text(
                                text = stringResource(R.string.menu_review_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            scanState.dishes.forEach { dish ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = dish.selected,
                                        onCheckedChange = { onToggleDetectedDishSelected(dish.id) },
                                        colors = androidx.compose.material3.CheckboxDefaults.colors(
                                            checkedColor = MaterialTheme.colorScheme.tertiary,
                                            checkmarkColor = MaterialTheme.colorScheme.onTertiary
                                        )
                                    )
                                    OutlinedTextField(
                                        value = dish.visibleName,
                                        onValueChange = { onUpdateDetectedDishName(dish.id, it) },
                                        singleLine = true,
                                        placeholder = { Text(stringResource(R.string.menu_review_dish_hint)) },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = tabaqlyOutlinedTextFieldColors(),
                                        modifier = Modifier.weight(1f)
                                    )
                                    dish.visiblePriceText?.let { p ->
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                        ) {
                                            Text(
                                                text = p,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            val selectedCount = scanState.dishes.count { it.selected && it.visibleName.isNotBlank() }
                            MinimalPrimaryPillButton(
                                text = stringResource(R.string.menu_review_use_btn, selectedCount),
                                enabled = selectedCount > 0,
                                onClick = { onApplyReviewedDishes(linkedRestaurantId) },
                                modifier = Modifier.testTag("apply_reviewed_dishes_btn")
                            )
                        }
                    }
                }
            }
        }

        // Confirmed reviewed items (either matched to known demo menus or transparently marked unverified)
        if (scanState is MenuScanUiState.Confirmed && scanState.items.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.menu_confirmed_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(scanState.items, key = { it.menuItem.id }) { match ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onMealClick(match.matchedRestaurant, match.menuItem) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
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
                                color = if (match.isMatchedToKnownMenu) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (match.isMatchedToKnownMenu) {
                                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    }
                                )
                            ) {
                                Text(
                                    text = stringResource(
                                        if (match.isMatchedToKnownMenu) R.string.menu_matched_badge
                                        else R.string.menu_unverified_badge
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (match.isMatchedToKnownMenu) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            ProvenanceBadge(provenance = match.menuItem.provenance)
                        }

                        Text(
                            text = match.menuItem.localizedName(isArabic),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        match.matchedRestaurant?.let { rest ->
                            Text(
                                text = "${rest.localizedName(isArabic)} • ${rest.localizedNeighborhood(isArabic)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        val effectiveNutrition = TabaqlyViewModel.effectiveNutritionResult(
                            restaurant = match.matchedRestaurant,
                            item = match.menuItem,
                            nutritionStates = nutritionStates
                        )
                        MenuNutritionCard(
                            itemTagId = match.menuItem.id,
                            result = effectiveNutrition,
                            hideNutritionDetails = hideNutritionDetails,
                            compact = true,
                            onCheckOrRefresh = {
                                val force = effectiveNutrition is MenuNutritionLookupResult.Available
                                onResolveItemNutrition(match.matchedRestaurant, match.menuItem, force)
                            }
                        )
                    }
                }
            }
        }

        // Manual dish check fallback (always works offline / without extra API keys)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.menu_manual_fallback_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = manualFallbackText,
                            onValueChange = { manualFallbackText = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    stringResource(R.string.menu_manual_fallback_hint),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            },
                            shape = CircleShape,
                            colors = tabaqlyOutlinedTextFieldColors(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("manual_dish_fallback_input")
                        )
                        OutlinedButton(
                            onClick = {
                                if (manualFallbackText.isNotBlank()) {
                                    onAddManualDish(manualFallbackText, linkedRestaurantId)
                                    manualFallbackText = ""
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.tertiary
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("manual_dish_fallback_btn")
                        ) {
                            Text(stringResource(R.string.menu_manual_fallback_btn))
                        }
                    }
                }
            }
        }

        // Matching dishes & menus from dataset
        if (manualResults.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.menu_manual_results_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(manualResults, key = { "${it.first.id}_${it.second.id}" }) { (restaurant, item) ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onMealClick(restaurant, item) },
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.localizedName(isArabic),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            item.priceEgp?.let { price ->
                                Text(
                                    text = stringResource(R.string.currency_egp, price),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        val distPart = restaurant.distanceKm?.let {
                            " • ${stringResource(R.string.distance_km, it)}"
                        }.orEmpty()
                        Text(
                            text = "${restaurant.localizedName(isArabic)} • ${restaurant.localizedNeighborhood(isArabic)}$distPart",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val effectiveNutrition = TabaqlyViewModel.effectiveNutritionResult(
                            restaurant = restaurant,
                            item = item,
                            nutritionStates = nutritionStates
                        )
                        MenuNutritionCard(
                            itemTagId = item.id,
                            result = effectiveNutrition,
                            hideNutritionDetails = hideNutritionDetails,
                            compact = true,
                            onCheckOrRefresh = {
                                val force = effectiveNutrition is MenuNutritionLookupResult.Available
                                onResolveItemNutrition(restaurant, item, force)
                            }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProvenanceBadge(provenance = item.provenance)
                        }
                    }
                }
            }
        } else if (manualSearchQuery.isNotBlank()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("menu_no_matches_egypt"),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.no_matching_restaurants_egypt),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.no_matching_restaurants_egypt_body, manualSearchQuery.trim()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
