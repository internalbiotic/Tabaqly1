package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.EgyptArea
import com.example.data.model.OpenStatus
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.restaurants.DiscoveryLoadResult
import com.example.data.restaurants.DiscoverySourceMode
import com.example.data.restaurants.LocationResolutionIssue
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.sample.EgyptSampleData
import com.example.ui.DiscoveryFilters
import com.example.ui.LocationStatus
import com.example.ui.UiState
import com.example.ui.components.ErrorStateView
import com.example.ui.components.InfoBannerCard
import com.example.ui.components.LoadingStateView
import com.example.ui.components.MinimalChipPill
import com.example.ui.components.MinimalPrimaryPillButton
import com.example.ui.components.OsmMapPin
import com.example.ui.components.ProvenanceBadge
import com.example.ui.components.TabaqlyOsmMap
import com.example.ui.components.tabaqlyOutlinedTextFieldColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiscoveryScreen(
    discoveryState: UiState<DiscoveryLoadResult>,
    filteredRestaurants: List<Restaurant>,
    favoriteIds: Set<String>,
    filters: DiscoveryFilters,
    locationStatus: LocationStatus,
    isArabic: Boolean,
    onLocationPermissionResult: (Boolean) -> Unit,
    onUseMyLocation: () -> Unit,
    onAreaSearchSubmit: (String) -> Unit,
    onRadiusChange: (Double) -> Unit,
    onSetUseDemoCatalog: (Boolean) -> Unit,
    onToggleMapView: (Boolean) -> Unit,
    onUpdateFilters: ((DiscoveryFilters) -> DiscoveryFilters) -> Unit,
    onToggleFavorite: (Restaurant, Boolean) -> Unit,
    onRestaurantClick: (Restaurant) -> Unit,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var searchText by remember(filters.areaQuery) { mutableStateOf(filters.areaQuery) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var promptedOnEntry by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { permissions ->
            val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
            onLocationPermissionResult(granted)
        }
    )

    val launchLocationRequest = {
        val hasFine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine || (hasCoarse && !locationStatus.locationImprecise)) {
            onUseMyLocation()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Request device location once on opening Discover if permission hasn't been granted or denied yet
    LaunchedEffect(Unit) {
        if (!promptedOnEntry && !locationStatus.permissionGranted && !locationStatus.permissionDenied && filters.areaQuery.isBlank()) {
            promptedOnEntry = true
            val hasFine = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (hasFine || hasCoarse) {
                onLocationPermissionResult(true)
            } else {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        // Clean pill search bar & minimal filter button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                placeholder = {
                    Text(
                        stringResource(R.string.search_area_hint),
                        maxLines = 1,
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    if (searchText.isNotBlank()) {
                        IconButton(onClick = {
                            searchText = ""
                            onAreaSearchSubmit("")
                        }) {
                            Icon(
                                Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_clear_filters)
                            )
                        }
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focusManager.clearFocus()
                    onAreaSearchSubmit(searchText)
                }),
                shape = CircleShape,
                colors = tabaqlyOutlinedTextFieldColors(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("area_search_input")
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                IconButton(
                    onClick = { showFilterSheet = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_filters_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = stringResource(R.string.filter_cuisine),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick location + Egypt area pills (including Obour)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val usingActualDeviceLocation = locationStatus.permissionGranted &&
                locationStatus.coordinates != null &&
                filters.areaQuery.isBlank()
            Surface(
                onClick = launchLocationRequest,
                shape = CircleShape,
                color = if (usingActualDeviceLocation) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    width = if (usingActualDeviceLocation) 1.5.dp else 1.dp,
                    color = if (usingActualDeviceLocation) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                ),
                modifier = Modifier.testTag("use_location_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = null,
                        tint = if (usingActualDeviceLocation) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.use_my_location),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (usingActualDeviceLocation) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (usingActualDeviceLocation) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }

            Surface(
                onClick = launchLocationRequest,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
                modifier = Modifier.testTag("refresh_location_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.action_refresh_location),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            EgyptSampleData.egyptAreas.take(6).forEach { area ->
                val areaLabel = area.localizedName(isArabic)
                val selected = filters.areaQuery.equals(area.nameEn, ignoreCase = true) ||
                    filters.areaQuery == area.nameAr ||
                    filters.areaQuery.equals(area.id, ignoreCase = true)
                MinimalChipPill(
                    label = areaLabel,
                    selected = selected,
                    onClick = {
                        val next = if (selected) "" else area.nameEn
                        searchText = next
                        onAreaSearchSubmit(next)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Map vs List segmented toggle + Favorites / Open Now pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SingleChoiceSegmentedButtonRow {
                val segColors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
                    activeBorderColor = MaterialTheme.colorScheme.tertiary,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline
                )
                SegmentedButton(
                    selected = !filters.mapView,
                    onClick = { onToggleMapView(false) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    colors = segColors,
                    icon = { Icon(Icons.Outlined.ViewList, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("list_view_toggle")
                ) {
                    Text(stringResource(R.string.view_list), style = MaterialTheme.typography.labelMedium)
                }
                SegmentedButton(
                    selected = filters.mapView,
                    onClick = { onToggleMapView(true) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    colors = segColors,
                    icon = { Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("map_view_toggle")
                ) {
                    Text(stringResource(R.string.view_map), style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MinimalChipPill(
                    label = stringResource(R.string.filter_favorites_only),
                    selected = filters.favoritesOnly,
                    onClick = { onUpdateFilters { it.copy(favoritesOnly = !it.favoritesOnly) } }
                )
                MinimalChipPill(
                    label = stringResource(R.string.filter_open_now),
                    selected = filters.openOnly,
                    onClick = { onUpdateFilters { it.copy(openOnly = !it.openOnly) } }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (discoveryState) {
            is UiState.Loading -> LoadingStateView(
                message = stringResource(
                    if (locationStatus.isFetching) {
                        R.string.loading_obtaining_location
                    } else {
                        R.string.loading_nearby_places
                    }
                )
            )
            is UiState.Error -> ErrorStateView(message = discoveryState.message, onRetry = onRetry)
            is UiState.Success -> {
                val data = discoveryState.data
                val resolvedAreaOrCoords = if (data.hasResolvedCenter) {
                    data.areaLabel ?: String.format(
                        java.util.Locale.US,
                        "%.4f, %.4f",
                        data.centerLat!!,
                        data.centerLng!!
                    )
                } else {
                    ""
                }

                if (data.hasResolvedCenter && !data.noMatchesInEgypt) {
                    // "Searching near [area or coordinates]" or "Showing matches in Egypt for [query]" + refresh + radius chips
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("searching_near_label")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LocationOn,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = if (!data.textQuery.isNullOrBlank()) {
                                            stringResource(R.string.searching_query_in_egypt, data.textQuery)
                                        } else if (!data.areaLabel.isNullOrBlank()) {
                                            stringResource(R.string.searching_near_area, data.areaLabel)
                                        } else {
                                            stringResource(
                                                R.string.searching_near_coordinates,
                                                data.centerLat!!,
                                                data.centerLng!!
                                            )
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (data.reverseGeocodeFailed) {
                                        Text(
                                            text = stringResource(R.string.reverse_geocode_unavailable),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = launchLocationRequest,
                                modifier = Modifier.testTag("refresh_location_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.action_refresh_location),
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RestaurantDiscoveryRepository.EXPANDABLE_RADII_KM.forEach { radiusOpt ->
                                val selected = filters.maxDistanceKm.roundToInt() == radiusOpt.roundToInt()
                                MinimalChipPill(
                                    label = stringResource(R.string.radius_km_pill, radiusOpt.roundToInt()),
                                    selected = selected,
                                    onClick = { onRadiusChange(radiusOpt) },
                                    modifier = Modifier.testTag("radius_pill_${radiusOpt.roundToInt()}")
                                )
                            }
                        }
                    }
                }

                if (data.noMatchesInEgypt ||
                    (data.textQuery != null &&
                        filteredRestaurants.isEmpty() &&
                        data.providerIssue == null &&
                        data.locationIssue == LocationResolutionIssue.NONE)
                ) {
                    NoMatchingRestaurantsInEgyptCard(
                        query = data.textQuery ?: data.areaLabel.orEmpty(),
                        isArabic = isArabic,
                        hasActiveSecondaryFilters = filters.favoritesOnly ||
                            filters.openOnly ||
                            filters.priceTier != null ||
                            filters.dietaryFilter != null ||
                            filters.foodCategoryFilter != null ||
                            filters.cravingFilter != null,
                        onClearSearch = {
                            searchText = ""
                            onAreaSearchSubmit("")
                        },
                        onSelectArea = { area ->
                            searchText = area.nameEn
                            onAreaSearchSubmit(area.nameEn)
                        },
                        onClearSecondaryFilters = {
                            onUpdateFilters {
                                DiscoveryFilters(
                                    areaQuery = it.areaQuery,
                                    mapView = it.mapView,
                                    maxDistanceKm = it.maxDistanceKm,
                                    useDemoCatalog = it.useDemoCatalog
                                )
                            }
                        }
                    )
                } else if (!data.hasResolvedCenter || data.locationIssue != LocationResolutionIssue.NONE) {
                    ChooseAreaPromptCard(
                        locationIssue = data.locationIssue,
                        locationAccuracyMeters = data.locationAccuracyMeters,
                        searchedAreaText = data.areaLabel,
                        isArabic = isArabic,
                        onUseMyLocation = launchLocationRequest,
                        onSelectArea = { area ->
                            searchText = area.nameEn
                            onAreaSearchSubmit(area.nameEn)
                        }
                    )
                } else if (data.providerIssue != null) {
                    ProviderIssueCard(
                        message = data.errorMessage ?: stringResource(R.string.empty_restaurants_title),
                        onRetry = onRetry,
                        onBrowseDemoAreas = { onSetUseDemoCatalog(true) },
                        onChooseArea = {
                            searchText = ""
                            onAreaSearchSubmit("")
                        }
                    )
                } else {
                    if (data.isUsingDemoData && !filters.mapView) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.demo_data_banner,
                                        filters.maxDistanceKm.roundToInt(),
                                        resolvedAreaOrCoords
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = { onSetUseDemoCatalog(false) },
                                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(
                                        stringResource(R.string.switch_to_live_search_btn),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    } else if (!data.attributionText.isNullOrBlank() && !filters.mapView) {
                        InfoBannerCard(
                            text = data.attributionText,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }

                    if (filters.mapView) {
                        EgyptMapSection(
                            restaurants = filteredRestaurants.filter { it.hasValidCoordinates() },
                            centerLat = data.centerLat!!,
                            centerLng = data.centerLng!!,
                            radiusKm = filters.maxDistanceKm,
                            areaLabel = resolvedAreaOrCoords,
                            isDemoMode = data.isUsingDemoData,
                            usesGeoapifyAttribution = data.sourceMode == DiscoverySourceMode.LIVE_GEOAPIFY,
                            isArabic = isArabic,
                            onExpandRadius = onRadiusChange,
                            onChooseAnotherArea = {
                                searchText = ""
                                onAreaSearchSubmit("")
                            },
                            onRestaurantClick = onRestaurantClick
                        )
                    } else if (filteredRestaurants.isEmpty()) {
                        NoNearbyPlacesCard(
                            areaLabel = resolvedAreaOrCoords,
                            currentRadiusKm = filters.maxDistanceKm,
                            hasActiveSecondaryFilters = filters.favoritesOnly ||
                                filters.openOnly ||
                                filters.priceTier != null ||
                                filters.dietaryFilter != null ||
                                filters.foodCategoryFilter != null ||
                                filters.cravingFilter != null,
                            onExpandRadius = onRadiusChange,
                            onChooseAnotherArea = {
                                searchText = ""
                                onAreaSearchSubmit("")
                            },
                            onClearSecondaryFilters = {
                                onUpdateFilters {
                                    DiscoveryFilters(
                                        areaQuery = it.areaQuery,
                                        mapView = it.mapView,
                                        maxDistanceKm = it.maxDistanceKm,
                                        useDemoCatalog = it.useDemoCatalog
                                    )
                                }
                            }
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(filteredRestaurants, key = { it.id }) { restaurant ->
                                RestaurantCard(
                                    restaurant = restaurant,
                                    isFavorite = restaurant.id in favoriteIds,
                                    isArabic = isArabic,
                                    onToggleFavorite = { onToggleFavorite(restaurant, restaurant.id in favoriteIds) },
                                    onClick = { onRestaurantClick(restaurant) }
                                )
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
                Text(
                    text = stringResource(R.string.filter_distance) + ": ${filters.maxDistanceKm.roundToInt()} km",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RestaurantDiscoveryRepository.EXPANDABLE_RADII_KM.forEach { radiusOpt ->
                        MinimalChipPill(
                            label = stringResource(R.string.radius_km_pill, radiusOpt.roundToInt()),
                            selected = filters.maxDistanceKm.roundToInt() == radiusOpt.roundToInt(),
                            onClick = { onRadiusChange(radiusOpt) }
                        )
                    }
                }
                Slider(
                    value = filters.maxDistanceKm.toFloat(),
                    onValueChange = { next -> onRadiusChange(next.roundToInt().toDouble()) },
                    valueRange = 2f..50f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.tertiary,
                        inactiveTrackColor = MaterialTheme.colorScheme.outline
                    )
                )

                Text(stringResource(R.string.filter_price), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PriceTier.entries.forEach { tier ->
                        MinimalChipPill(
                            label = "${tier.minEgp}–${tier.maxEgp}",
                            selected = filters.priceTier == tier,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(priceTier = if (it.priceTier == tier) null else tier)
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.filter_food_category), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    foodCategoryOptions().forEach { (cat, resId) ->
                        MinimalChipPill(
                            label = stringResource(resId),
                            selected = filters.foodCategoryFilter == cat,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(foodCategoryFilter = if (it.foodCategoryFilter == cat) null else cat)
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
                            selected = filters.cravingFilter == craving,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(cravingFilter = if (it.cravingFilter == craving) null else craving)
                                }
                            }
                        )
                    }
                }

                Text(stringResource(R.string.onb_q6_title), style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    eatingStyleOptions().filter { it.first != EatingStyle.NO_SPECIFIC }.take(6).forEach { (style, resId) ->
                        MinimalChipPill(
                            label = stringResource(resId),
                            selected = filters.dietaryFilter == style,
                            onClick = {
                                onUpdateFilters {
                                    it.copy(dietaryFilter = if (it.dietaryFilter == style) null else style)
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
                        onClick = {
                            onUpdateFilters {
                                DiscoveryFilters(
                                    mapView = it.mapView,
                                    areaQuery = it.areaQuery,
                                    maxDistanceKm = RestaurantDiscoveryRepository.DEFAULT_RADIUS_KM,
                                    useDemoCatalog = it.useDemoCatalog
                                )
                            }
                        },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChooseAreaPromptCard(
    locationIssue: LocationResolutionIssue,
    locationAccuracyMeters: Float?,
    searchedAreaText: String?,
    isArabic: Boolean,
    onUseMyLocation: () -> Unit,
    onSelectArea: (EgyptArea) -> Unit
) {
    val accuracyLabel = locationAccuracyMeters?.let { meters ->
        if (meters >= 1000f) {
            String.format(java.util.Locale.US, "~%.1f km", meters / 1000f)
        } else {
            "~${meters.roundToInt()} m"
        }
    } ?: "low"

    val bannerText = when (locationIssue) {
        LocationResolutionIssue.PERMISSION_DENIED -> stringResource(R.string.location_denied_banner)
        LocationResolutionIssue.LOCATION_UNAVAILABLE -> stringResource(R.string.location_unavailable_banner)
        LocationResolutionIssue.LOCATION_IMPRECISE -> stringResource(
            R.string.location_imprecise_banner,
            accuracyLabel
        )
        LocationResolutionIssue.OUTSIDE_EGYPT -> stringResource(R.string.location_outside_egypt_banner)
        LocationResolutionIssue.AREA_NOT_FOUND -> stringResource(
            R.string.area_not_found_banner,
            searchedAreaText.orEmpty()
        )
        LocationResolutionIssue.PERMISSION_NEEDED,
        LocationResolutionIssue.NONE -> stringResource(R.string.location_permission_banner)
    }

    val primaryButtonText = when (locationIssue) {
        LocationResolutionIssue.PERMISSION_DENIED,
        LocationResolutionIssue.LOCATION_UNAVAILABLE,
        LocationResolutionIssue.LOCATION_IMPRECISE,
        LocationResolutionIssue.OUTSIDE_EGYPT -> stringResource(R.string.action_refresh_location)
        else -> stringResource(R.string.use_my_location)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("location_area_prompt_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.location_prompt_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = bannerText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            MinimalPrimaryPillButton(
                text = primaryButtonText,
                onClick = onUseMyLocation,
                modifier = Modifier.testTag("prompt_refresh_location_btn")
            )
            Text(
                text = stringResource(R.string.location_prompt_choose_area),
                style = MaterialTheme.typography.labelLarge
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EgyptSampleData.egyptAreas.forEach { area ->
                    MinimalChipPill(
                        label = area.localizedName(isArabic),
                        selected = false,
                        onClick = { onSelectArea(area) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderIssueCard(
    message: String,
    onRetry: () -> Unit,
    onBrowseDemoAreas: () -> Unit,
    onChooseArea: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("provider_error_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onRetry,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(stringResource(R.string.action_retry))
                }
                OutlinedButton(
                    onClick = onChooseArea,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(stringResource(R.string.choose_another_area_btn))
                }
            }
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
                    .testTag("browse_demo_areas_button")
            ) {
                Text(stringResource(R.string.browse_demo_areas_btn))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoNearbyPlacesCard(
    areaLabel: String,
    currentRadiusKm: Double,
    hasActiveSecondaryFilters: Boolean,
    onExpandRadius: (Double) -> Unit,
    onChooseAnotherArea: () -> Unit,
    onClearSecondaryFilters: () -> Unit
) {
    val nextRadii = RestaurantDiscoveryRepository.EXPANDABLE_RADII_KM
        .filter { it > currentRadiusKm + 0.5 }
        .take(2)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("no_nearby_places_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.RestaurantMenu,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = stringResource(R.string.empty_restaurants_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(
                    R.string.empty_restaurants_body,
                    currentRadiusKm.roundToInt(),
                    areaLabel
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                nextRadii.forEach { targetRadius ->
                    Button(
                        onClick = { onExpandRadius(targetRadius) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("expand_radius_${targetRadius.roundToInt()}")
                    ) {
                        Text(stringResource(R.string.expand_radius_btn, targetRadius.roundToInt()))
                    }
                }
                OutlinedButton(
                    onClick = onChooseAnotherArea,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(stringResource(R.string.choose_another_area_btn))
                }
                if (hasActiveSecondaryFilters) {
                    OutlinedButton(
                        onClick = onClearSecondaryFilters,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoMatchingRestaurantsInEgyptCard(
    query: String,
    isArabic: Boolean,
    hasActiveSecondaryFilters: Boolean,
    onClearSearch: () -> Unit,
    onSelectArea: (EgyptArea) -> Unit,
    onClearSecondaryFilters: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .testTag("no_matching_restaurants_egypt_card"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.RestaurantMenu,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = stringResource(R.string.no_matching_restaurants_egypt),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = stringResource(R.string.no_matching_restaurants_egypt_body, query),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onClearSearch,
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(stringResource(R.string.choose_another_area_btn))
                }
                if (hasActiveSecondaryFilters) {
                    OutlinedButton(
                        onClick = onClearSecondaryFilters,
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
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EgyptSampleData.egyptAreas.take(6).forEach { area ->
                    MinimalChipPill(
                        label = area.localizedName(isArabic),
                        selected = false,
                        onClick = { onSelectArea(area) }
                    )
                }
            }
        }
    }
}

@Composable
fun EgyptMapSection(
    restaurants: List<Restaurant>,
    centerLat: Double,
    centerLng: Double,
    radiusKm: Double,
    areaLabel: String,
    isDemoMode: Boolean,
    usesGeoapifyAttribution: Boolean,
    isArabic: Boolean,
    onExpandRadius: (Double) -> Unit,
    onChooseAnotherArea: () -> Unit,
    onRestaurantClick: (Restaurant) -> Unit
) {
    val validRestaurants = remember(restaurants) {
        restaurants.filter { it.hasValidCoordinates() }
    }
    var selectedRestaurantId by remember(validRestaurants) {
        mutableStateOf(validRestaurants.firstOrNull()?.id)
    }
    val selectedRestaurant = remember(validRestaurants, selectedRestaurantId) {
        validRestaurants.firstOrNull { it.id == selectedRestaurantId } ?: validRestaurants.firstOrNull()
    }

    val mapPins = remember(validRestaurants, isArabic) {
        validRestaurants.map { restaurant ->
            OsmMapPin(
                id = restaurant.id,
                label = restaurant.localizedName(isArabic),
                subtitle = restaurant.localizedNeighborhood(isArabic),
                latitude = restaurant.latitude!!,
                longitude = restaurant.longitude!!,
                isDemoPin = restaurant.provenance == DataProvenance.DEMO_DATASET
            )
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        InfoBannerCard(
            text = stringResource(R.string.osm_prototype_usage_notice)
        )

        TabaqlyOsmMap(
            pins = mapPins,
            selectedPinId = selectedRestaurant?.id,
            centerLat = centerLat,
            centerLng = centerLng,
            radiusKm = radiusKm,
            isDemoMode = isDemoMode,
            usesGeoapifyAttribution = usesGeoapifyAttribution,
            isArabic = isArabic,
            onSelectPin = { pinId -> selectedRestaurantId = pinId },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        if (selectedRestaurant != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRestaurantClick(selectedRestaurant) }
                    .testTag("map_selected_restaurant_card"),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = selectedRestaurant.localizedName(isArabic),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            ProvenanceBadge(provenance = selectedRestaurant.provenance)
                        }
                        val distPart = selectedRestaurant.distanceKm?.let { dist ->
                            " • ${stringResource(R.string.distance_km, dist)}"
                        }.orEmpty()
                        Text(
                            text = "${selectedRestaurant.localizedCuisine(isArabic)} • ${selectedRestaurant.localizedNeighborhood(isArabic)}$distPart",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onRestaurantClick(selectedRestaurant) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(stringResource(R.string.menu_section_title), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        } else {
            NoNearbyPlacesCard(
                areaLabel = areaLabel,
                currentRadiusKm = radiusKm,
                hasActiveSecondaryFilters = false,
                onExpandRadius = onExpandRadius,
                onChooseAnotherArea = onChooseAnotherArea,
                onClearSecondaryFilters = {}
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun RestaurantCard(
    restaurant: Restaurant,
    isFavorite: Boolean,
    isArabic: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("restaurant_card_${restaurant.id}"),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
            ) {
                Image(
                    painter = painterResource(id = restaurant.heroImageRes ?: R.drawable.img_hero_egypt_table),
                    contentDescription = restaurant.localizedName(isArabic),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                restaurant.distanceKm?.let { dist ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = stringResource(R.string.distance_km, dist),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), CircleShape)
                        .testTag("favorite_button_${restaurant.id}")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.filter_favorites_only),
                        tint = if (isFavorite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = restaurant.localizedName(isArabic),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    restaurant.rating?.let { rating ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = String.format("%.1f", rating),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                val locationSubtitle = listOf(
                    restaurant.localizedNeighborhood(isArabic),
                    restaurant.localizedCity(isArabic)
                ).filter { it.isNotBlank() }.distinct().joinToString(", ")
                val cuisineAndLocation = listOf(
                    restaurant.localizedCuisine(isArabic),
                    locationSubtitle
                ).filter { it.isNotBlank() }.joinToString(" • ")

                Text(
                    text = cuisineAndLocation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val priceText = if (restaurant.typicalMealMinEgp != null && restaurant.typicalMealMaxEgp != null) {
                        stringResource(R.string.price_range_egp, restaurant.typicalMealMinEgp, restaurant.typicalMealMaxEgp)
                    } else {
                        restaurant.priceTier.symbol
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = priceText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    val (statusTextRes, statusColor) = when (restaurant.openStatus) {
                        OpenStatus.OPEN -> R.string.status_open to MaterialTheme.colorScheme.onSurface
                        OpenStatus.CLOSED -> R.string.status_closed to MaterialTheme.colorScheme.error
                        OpenStatus.UNKNOWN -> R.string.status_hours_unknown to MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = stringResource(statusTextRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )

                    Spacer(modifier = Modifier.weight(1f))
                    ProvenanceBadge(provenance = restaurant.provenance)
                }
            }
        }
    }
}
