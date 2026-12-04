package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firestore.UserProfileRepository
import com.example.data.model.AvoidedFood
import com.example.data.model.CravingOccasion
import com.example.data.model.DataProvenance
import com.example.data.model.EatingStyle
import com.example.data.model.FavoriteRestaurant
import com.example.data.model.FoodCategory
import com.example.data.model.MenuItem
import com.example.data.model.OpenStatus
import com.example.data.model.PlanLabel
import com.example.data.model.PriceTier
import com.example.data.model.Restaurant
import com.example.data.model.SavedMeal
import com.example.data.model.UserProfile
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.location.DeviceLocationResult
import com.example.data.restaurants.DetectedMenuDish
import com.example.data.restaurants.DiscoveryLoadResult
import com.example.data.restaurants.EgyptGeoFilter
import com.example.data.restaurants.MenuScannerRepository
import com.example.data.restaurants.NearbyDistanceFilter
import com.example.data.restaurants.ParsedApifyRestaurant
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.restaurants.RestaurantMenuMatcher
import com.example.data.restaurants.RestaurantMenusAssetRepository
import com.example.data.restaurants.RestaurantSearchRanker
import com.example.data.restaurants.ReviewedMenuItemMatch
import com.example.data.sample.EgyptSampleData
import com.example.data.nutrition.MenuNutritionRepository
import com.example.nutrition.MealRecommendationEngine
import com.example.nutrition.MenuNutritionEngine
import com.example.nutrition.MenuNutritionLookupResult
import com.example.nutrition.NutritionCalculator
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface MenuScanUiState {
    data object Idle : MenuScanUiState
    data object Analyzing : MenuScanUiState
    data class ReviewRequired(
        val restaurantNameGuess: String?,
        val dishes: List<DetectedMenuDish>
    ) : MenuScanUiState
    data class Confirmed(val items: List<ReviewedMenuItemMatch>) : MenuScanUiState
    data class Error(val message: String) : MenuScanUiState
}

data class DiscoveryFilters(
    val areaQuery: String = "",
    val mapView: Boolean = false,
    val favoritesOnly: Boolean = false,
    val openOnly: Boolean = false,
    val maxDistanceKm: Double = RestaurantDiscoveryRepository.DEFAULT_RADIUS_KM,
    val priceTier: PriceTier? = null,
    val cuisineFilter: String? = null,
    val dietaryFilter: EatingStyle? = null,
    val foodCategoryFilter: FoodCategory? = null,
    val cravingFilter: CravingOccasion? = null,
    val useDemoCatalog: Boolean = false
)

data class LocationStatus(
    val permissionGranted: Boolean = false,
    val fineLocationGranted: Boolean = false,
    val permissionDenied: Boolean = false,
    val locationUnavailable: Boolean = false,
    val locationImprecise: Boolean = false,
    val accuracyMeters: Float? = null,
    val isFetching: Boolean = false,
    val coordinates: Pair<Double, Double>? = null
)

class TabaqlyViewModel(
    private val userId: String?,
    private val userDisplayName: String?,
    private val profileRepository: UserProfileRepository,
    private val restaurantRepository: RestaurantDiscoveryRepository,
    private val preferencesRepository: AppPreferencesRepository,
    private val menuScannerRepository: MenuScannerRepository = MenuScannerRepository(),
    private val assetMenuRepository: RestaurantMenusAssetRepository? = null,
    private val nutritionRepository: MenuNutritionRepository? = null
) : ViewModel() {

    private val nowCal: Calendar = Calendar.getInstance()
    val currentYear: Int = nowCal.get(Calendar.YEAR).coerceAtLeast(2025)
    val currentMonth: Int = (nowCal.get(Calendar.MONTH) + 1).coerceIn(1, 12)
    val currentDay: Int = nowCal.get(Calendar.DAY_OF_MONTH).coerceIn(1, 31)

    // In-memory profile for Guest Preview mode (and initial draft before saving to Firestore)
    private val _guestProfile = MutableStateFlow(
        UserProfile(
            userId = userId ?: "",
            displayName = userDisplayName ?: "",
            birthYear = 1998,
            birthMonth = 6,
            birthDay = 15,
            underEighteen = false,
            guardianPermissionGranted = false,
            onboardingCompleted = false
        )
    )

    private val _guestFavorites = MutableStateFlow<List<FavoriteRestaurant>>(emptyList())
    private val _guestSavedMeals = MutableStateFlow<List<SavedMeal>>(emptyList())

    val localSettings = preferencesRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = com.example.data.preferences.LocalAppSettings()
        )

    val profileState: StateFlow<UiState<UserProfile?>> = if (userId.isNullOrBlank()) {
        _guestProfile
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(_guestProfile.value))
    } else {
        profileRepository.observeUserProfile(userId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing profile", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load profile"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val favoritesState: StateFlow<UiState<List<FavoriteRestaurant>>> = if (userId.isNullOrBlank()) {
        _guestFavorites
            .map<List<FavoriteRestaurant>, UiState<List<FavoriteRestaurant>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
        profileRepository.observeFavorites(userId)
            .map<List<FavoriteRestaurant>, UiState<List<FavoriteRestaurant>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing favorites", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to observe favorites"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    val savedMealsState: StateFlow<UiState<List<SavedMeal>>> = if (userId.isNullOrBlank()) {
        _guestSavedMeals
            .map<List<SavedMeal>, UiState<List<SavedMeal>>> { UiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))
    } else {
        profileRepository.observeSavedMeals(userId)
            .map<List<SavedMeal>, UiState<List<SavedMeal>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing saved meals", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to observe saved meals"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)
    }

    private val _discoveryState = MutableStateFlow<UiState<DiscoveryLoadResult>>(UiState.Loading)
    val discoveryState: StateFlow<UiState<DiscoveryLoadResult>> = _discoveryState.asStateFlow()

    private val _assetCatalog = MutableStateFlow<List<ParsedApifyRestaurant>>(emptyList())
    val assetCatalog: StateFlow<List<ParsedApifyRestaurant>> = _assetCatalog.asStateFlow()

    private val _filters = MutableStateFlow(DiscoveryFilters())
    val filters: StateFlow<DiscoveryFilters> = _filters.asStateFlow()

    private val _locationStatus = MutableStateFlow(LocationStatus())
    val locationStatus: StateFlow<LocationStatus> = _locationStatus.asStateFlow()

    private val _forYouFilters = MutableStateFlow(
        MealRecommendationEngine.ForYouFilters(
            maxDistanceKm = RestaurantDiscoveryRepository.DEFAULT_RADIUS_KM
        )
    )
    val forYouFilters: StateFlow<MealRecommendationEngine.ForYouFilters> = _forYouFilters.asStateFlow()

    val recommendationCategoryFilter: StateFlow<FoodCategory?> = _forYouFilters
        .map { it.category }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _manualSearchQuery = MutableStateFlow("")
    val manualSearchQuery: StateFlow<String> = _manualSearchQuery.asStateFlow()

    private val _selectedMenuBitmap = MutableStateFlow<Bitmap?>(null)
    val selectedMenuBitmap: StateFlow<Bitmap?> = _selectedMenuBitmap.asStateFlow()

    private val _menuScanState = MutableStateFlow<MenuScanUiState>(MenuScanUiState.Idle)
    val menuScanState: StateFlow<MenuScanUiState> = _menuScanState.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _requireAccountPrompt = MutableStateFlow(false)
    val requireAccountPrompt: StateFlow<Boolean> = _requireAccountPrompt.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _liveNutritionStates = MutableStateFlow<Map<String, MenuNutritionLookupResult>>(emptyMap())
    private val inFlightNutritionKeys = mutableSetOf<String>()

    val nutritionStates: StateFlow<Map<String, MenuNutritionLookupResult>> = combine(
        nutritionRepository?.observeCachedByItemIdentity() ?: flowOf(emptyMap()),
        _liveNutritionStates
    ) { cached, live ->
        if (live.isEmpty()) cached else cached + live
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    private var locationFetchJob: Job? = null
    private var discoveryLoadJob: Job? = null
    private var lastEgyptianCenter: Pair<Double, Double>? = null

    private val enrichedDiscoveryRestaurants: StateFlow<List<Restaurant>> = combine(
        discoveryState,
        assetCatalog,
        filters
    ) { disc, catalog, f ->
        val discData = (disc as? UiState.Success)?.data ?: return@combine emptyList()
        val enrichedPrimary = RestaurantMenuMatcher.enrichRestaurants(discData.restaurants, catalog)
            .filter { EgyptGeoFilter.isRestaurantInEgypt(it) }
        if (discData.textQuery != null) {
            enrichedPrimary
        } else if (catalog.isNotEmpty() &&
            discData.hasResolvedCenter &&
            discData.providerIssue == null &&
            !discData.isUsingDemoData
        ) {
            val nearbyAsset = NearbyDistanceFilter.filterAndSort(
                restaurants = catalog.map { it.restaurant },
                centerLat = discData.centerLat!!,
                centerLng = discData.centerLng!!,
                radiusKm = f.maxDistanceKm
            )
            val matchedAssetIds = enrichedPrimary
                .mapNotNull { RestaurantMenuMatcher.findMatch(it, catalog)?.restaurant?.id }
                .toSet()
            (enrichedPrimary + nearbyAsset.filter { it.id !in matchedAssetIds })
                .distinctBy { it.id }
                .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        } else {
            enrichedPrimary
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val filteredRestaurants: StateFlow<List<Restaurant>> = combine(
        enrichedDiscoveryRestaurants,
        discoveryState,
        filters,
        favoritesState
    ) { raw, disc, f, favs ->
        val favIds = ((favs as? UiState.Success)?.data ?: emptyList()).map { it.restaurantId }.toSet()
        val isTextSearch = (disc as? UiState.Success)?.data?.textQuery != null
        raw.filter { r ->
            if (!EgyptGeoFilter.isRestaurantInEgypt(r)) return@filter false
            if (f.favoritesOnly && r.id !in favIds) return@filter false
            if (f.openOnly && r.openStatus != OpenStatus.OPEN) return@filter false
            if (!isTextSearch) {
                val dist = r.distanceKm
                if (dist != null && dist > f.maxDistanceKm) return@filter false
            }
            if (f.priceTier != null && r.priceTier != f.priceTier) return@filter false
            if (!f.cuisineFilter.isNullOrBlank() &&
                !r.cuisineEn.contains(f.cuisineFilter, ignoreCase = true) &&
                !r.cuisineAr.contains(f.cuisineFilter)
            ) return@filter false
            if (f.dietaryFilter != null && f.dietaryFilter != EatingStyle.NO_SPECIFIC &&
                f.dietaryFilter !in r.dietarySupport
            ) return@filter false
            if (f.foodCategoryFilter != null &&
                r.menuItems.none { it.category == f.foodCategoryFilter }
            ) return@filter false
            if (f.cravingFilter != null &&
                r.menuItems.none { f.cravingFilter in it.resolvedCravingTags() }
            ) return@filter false
            true
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val recommendations: StateFlow<List<MealRecommendationEngine.RecommendedMeal>> = combine(
        enrichedDiscoveryRestaurants,
        profileState,
        favoritesState,
        forYouFilters
    ) { restaurants, profState, favState, fyFilters ->
        val profile = (profState as? UiState.Success)?.data ?: _guestProfile.value
        val favIds = ((favState as? UiState.Success)?.data ?: emptyList()).map { it.restaurantId }.toSet()
        val styles = profile.eatingStyles.map { EatingStyle.fromRaw(it) }.toSet()
        val loved = profile.lovedCategories.map { FoodCategory.fromRaw(it) }.toSet()
        val lovedFoods = profile.lovedFoods.toSet()
        val avoided = profile.avoidedFoods.mapNotNull { AvoidedFood.fromRaw(it) }.toSet()
        val savedTargets = if (profile.targetCalories != null && profile.resolvedPlanLabel() != PlanLabel.NONE) {
            NutritionCalculator.NutritionTargets(
                dailyCaloriesKcal = profile.targetCalories.toInt(),
                proteinG = (profile.targetProteinG ?: 0L).toInt(),
                carbsG = (profile.targetCarbsG ?: 0L).toInt(),
                fatG = (profile.targetFatG ?: 0L).toInt(),
                label = profile.resolvedPlanLabel()
            )
        } else null

        MealRecommendationEngine.recommendMeals(
            restaurants = restaurants,
            eatingStyles = styles,
            lovedCategories = loved,
            lovedFoods = lovedFoods,
            avoidedFoods = avoided,
            underEighteen = profile.underEighteen,
            savedTargets = savedTargets,
            categoryFilter = fyFilters.category,
            forYouFilters = fyFilters,
            favoriteRestaurantIds = favIds,
            usefulMealIds = profile.usefulMealIds.toSet(),
            dislikedMealIds = profile.dislikedMealIds.toSet()
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val manualLookupResults: StateFlow<List<Pair<Restaurant, MenuItem>>> = combine(
        enrichedDiscoveryRestaurants,
        assetCatalog,
        manualSearchQuery,
        discoveryState,
        filters
    ) { nearbyRestaurants, catalog, query, disc, f ->
        val enrichedDemo = RestaurantMenuMatcher.enrichRestaurants(EgyptSampleData.restaurants, catalog)
        val restaurants = RestaurantMenuMatcher.combineWithUnmatchedAssetRestaurants(
            (nearbyRestaurants + enrichedDemo).distinctBy { it.id },
            catalog
        ).filter { EgyptGeoFilter.isRestaurantInEgypt(it) }

        val discData = (disc as? UiState.Success)?.data
        val refCenter = discData?.takeIf {
            it.hasResolvedCenter &&
                EgyptGeoFilter.isWithinEgyptBounds(it.centerLat, it.centerLng)
        }?.let { it.centerLat!! to it.centerLng!! }
            ?: _locationStatus.value.coordinates?.takeIf {
                EgyptGeoFilter.isWithinEgyptBounds(it.first, it.second)
            }

        RestaurantSearchRanker.rankMenuLookup(
            query = query,
            candidates = restaurants,
            referenceCenter = refCenter,
            radiusKm = f.maxDistanceKm
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        assetMenuRepository?.let { repo ->
            viewModelScope.launch {
                _assetCatalog.value = repo.loadParsedRestaurants()
                val currentDisc = (_discoveryState.value as? UiState.Success)?.data
                if (_filters.value.areaQuery.isNotBlank() &&
                    (currentDisc == null || currentDisc.noMatchesInEgypt)
                ) {
                    refreshRestaurants()
                }
            }
        }
        if (restaurantRepository.hasLocationPermission()) {
            onLocationPermissionResult(granted = true)
        } else {
            refreshRestaurants()
        }
    }

    fun refreshRestaurants(forceRefresh: Boolean = false) {
        discoveryLoadJob?.cancel()
        discoveryLoadJob = viewModelScope.launch {
            _discoveryState.value = UiState.Loading
            val lang = localSettings.value.languageCode
            val currentFilters = _filters.value
            val locStatus = _locationStatus.value
            val result = restaurantRepository.loadRestaurants(
                areaQuery = currentFilters.areaQuery.ifBlank { null },
                userCoordinates = locStatus.coordinates,
                languageCode = lang,
                radiusKm = currentFilters.maxDistanceKm,
                permissionDenied = locStatus.permissionDenied,
                locationUnavailable = locStatus.locationUnavailable,
                locationImprecise = locStatus.locationImprecise,
                locationAccuracyMeters = locStatus.accuracyMeters,
                useDemoCatalog = currentFilters.useDemoCatalog,
                forceRefresh = forceRefresh,
                localRestaurants = _assetCatalog.value.map { it.restaurant },
                referenceEgyptianCoordinates = lastEgyptianCenter
            )
            if (result.textQuery == null &&
                result.hasResolvedCenter &&
                EgyptGeoFilter.isWithinEgyptBounds(result.centerLat, result.centerLng)
            ) {
                lastEgyptianCenter = result.centerLat!! to result.centerLng!!
            }
            _discoveryState.value = UiState.Success(result)
        }
    }

    fun refreshLocation() {
        onLocationPermissionResult(granted = true, clearAreaSearch = true)
    }

    fun onLocationPermissionResult(granted: Boolean, clearAreaSearch: Boolean = false) {
        locationFetchJob?.cancel()
        discoveryLoadJob?.cancel()
        locationFetchJob = viewModelScope.launch {
            if (granted) {
                if (clearAreaSearch) {
                    _filters.update { it.copy(areaQuery = "", useDemoCatalog = false) }
                }
                // Clear stale coordinates and show loading immediately until fresh GPS fix is obtained
                _discoveryState.value = UiState.Loading
                _locationStatus.value = LocationStatus(
                    permissionGranted = true,
                    fineLocationGranted = false,
                    permissionDenied = false,
                    locationUnavailable = false,
                    locationImprecise = false,
                    accuracyMeters = null,
                    isFetching = true,
                    coordinates = null
                )

                when (val locRes = restaurantRepository.getActualDeviceLocation(forceFresh = true)) {
                    is DeviceLocationResult.Success -> {
                        _locationStatus.value = LocationStatus(
                            permissionGranted = true,
                            fineLocationGranted = !locRes.isApproximate,
                            permissionDenied = false,
                            locationUnavailable = false,
                            locationImprecise = false,
                            accuracyMeters = locRes.accuracyMeters,
                            isFetching = false,
                            coordinates = locRes.latitude to locRes.longitude
                        )
                        refreshRestaurants(forceRefresh = true)
                    }
                    is DeviceLocationResult.Imprecise -> {
                        _locationStatus.value = LocationStatus(
                            permissionGranted = true,
                            fineLocationGranted = !locRes.isCoarseOnly,
                            permissionDenied = false,
                            locationUnavailable = false,
                            locationImprecise = true,
                            accuracyMeters = locRes.accuracyMeters,
                            isFetching = false,
                            coordinates = null
                        )
                        refreshRestaurants(forceRefresh = false)
                    }
                    is DeviceLocationResult.Unavailable -> {
                        _locationStatus.value = LocationStatus(
                            permissionGranted = true,
                            fineLocationGranted = false,
                            permissionDenied = false,
                            locationUnavailable = true,
                            locationImprecise = false,
                            accuracyMeters = null,
                            isFetching = false,
                            coordinates = null
                        )
                        refreshRestaurants(forceRefresh = false)
                    }
                    is DeviceLocationResult.PermissionDenied -> {
                        _locationStatus.value = LocationStatus(
                            permissionGranted = false,
                            fineLocationGranted = false,
                            permissionDenied = true,
                            locationUnavailable = false,
                            locationImprecise = false,
                            accuracyMeters = null,
                            isFetching = false,
                            coordinates = null
                        )
                        refreshRestaurants(forceRefresh = false)
                    }
                }
            } else {
                _locationStatus.value = LocationStatus(
                    permissionGranted = false,
                    fineLocationGranted = false,
                    permissionDenied = true,
                    locationUnavailable = false,
                    locationImprecise = false,
                    accuracyMeters = null,
                    isFetching = false,
                    coordinates = null
                )
                refreshRestaurants(forceRefresh = false)
            }
        }
    }

    fun updateAreaQuery(query: String) {
        _filters.update { it.copy(areaQuery = query) }
        refreshRestaurants()
    }

    fun updateRadiusKm(radiusKm: Double) {
        val clamped = radiusKm.coerceIn(2.0, 50.0)
        _filters.update { it.copy(maxDistanceKm = clamped) }
        _forYouFilters.update { it.copy(maxDistanceKm = clamped) }
        refreshRestaurants()
    }

    fun setUseDemoCatalog(enabled: Boolean) {
        _filters.update { it.copy(useDemoCatalog = enabled) }
        refreshRestaurants()
    }

    fun toggleMapView(mapView: Boolean) {
        _filters.update { it.copy(mapView = mapView) }
    }

    fun updateFilters(transform: (DiscoveryFilters) -> DiscoveryFilters) {
        val prevRadius = _filters.value.maxDistanceKm
        _filters.update(transform)
        val nextRadius = _filters.value.maxDistanceKm
        if (nextRadius != prevRadius) {
            _forYouFilters.update { it.copy(maxDistanceKm = nextRadius) }
            refreshRestaurants()
        }
    }

    fun setRecommendationCategory(category: FoodCategory?) {
        _forYouFilters.update { it.copy(category = category) }
    }

    fun updateForYouFilters(
        transform: (MealRecommendationEngine.ForYouFilters) -> MealRecommendationEngine.ForYouFilters
    ) {
        val prevRadius = _forYouFilters.value.maxDistanceKm
        _forYouFilters.update(transform)
        val nextRadius = _forYouFilters.value.maxDistanceKm
        if (nextRadius != prevRadius) {
            _filters.update { it.copy(maxDistanceKm = nextRadius) }
            refreshRestaurants()
        }
    }

    fun clearForYouFilters() {
        _forYouFilters.value = MealRecommendationEngine.ForYouFilters(
            maxDistanceKm = _filters.value.maxDistanceKm
        )
    }

    fun updateManualSearchQuery(query: String) {
        _manualSearchQuery.value = query
    }

    fun onMenuPhotoSelected(context: Context, uri: Uri) {
        viewModelScope.launch {
            val bitmap = menuScannerRepository.decodeAndResizeMenuBitmap(context, uri)
            if (bitmap != null) {
                _selectedMenuBitmap.value = bitmap
                _menuScanState.value = MenuScanUiState.Idle
            } else {
                _menuScanState.value = MenuScanUiState.Error("Could not read selected image.")
            }
        }
    }

    fun analyzeSelectedMenuPhoto() {
        val bitmap = _selectedMenuBitmap.value ?: return
        viewModelScope.launch {
            _menuScanState.value = MenuScanUiState.Analyzing
            val result = menuScannerRepository.extractVisibleDishesFromPhoto(bitmap)
            result.onSuccess { scan ->
                _menuScanState.value = MenuScanUiState.ReviewRequired(
                    restaurantNameGuess = scan.restaurantNameGuess,
                    dishes = scan.detectedDishes
                )
            }.onFailure { err ->
                _menuScanState.value = MenuScanUiState.Error(
                    err.localizedMessage ?: "Menu photo scan unavailable"
                )
            }
        }
    }

    fun updateDetectedDishName(id: String, name: String) {
        val current = _menuScanState.value as? MenuScanUiState.ReviewRequired ?: return
        _menuScanState.value = current.copy(
            dishes = current.dishes.map { dish ->
                if (dish.id == id) dish.copy(visibleName = name) else dish
            }
        )
    }

    fun toggleDetectedDishSelected(id: String) {
        val current = _menuScanState.value as? MenuScanUiState.ReviewRequired ?: return
        _menuScanState.value = current.copy(
            dishes = current.dishes.map { dish ->
                if (dish.id == id) dish.copy(selected = !dish.selected) else dish
            }
        )
    }

    fun applyReviewedMenuDishes(preferredRestaurantId: String?) {
        val current = _menuScanState.value as? MenuScanUiState.ReviewRequired ?: return
        val restaurants = currentLookupRestaurants()
        val matches = MenuScannerRepository.matchReviewedDishesToRestaurants(
            reviewedDishes = current.dishes,
            availableRestaurants = restaurants,
            preferredRestaurantId = preferredRestaurantId
        )
        _menuScanState.value = MenuScanUiState.Confirmed(matches)
    }

    fun addManualDishLookup(name: String, preferredRestaurantId: String?) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val restaurants = currentLookupRestaurants()
        val dish = DetectedMenuDish(
            id = UUID.randomUUID().toString(),
            visibleName = clean,
            category = FoodCategory.MAIN_DISHES,
            selected = true
        )
        val matches = MenuScannerRepository.matchReviewedDishesToRestaurants(
            reviewedDishes = listOf(dish),
            availableRestaurants = restaurants,
            preferredRestaurantId = preferredRestaurantId
        )
        _menuScanState.value = MenuScanUiState.Confirmed(matches)
    }

    private fun currentLookupRestaurants(): List<Restaurant> {
        val catalog = _assetCatalog.value
        val nearby = enrichedDiscoveryRestaurants.value
        val enrichedDemo = RestaurantMenuMatcher.enrichRestaurants(EgyptSampleData.restaurants, catalog)
        return RestaurantMenuMatcher.combineWithUnmatchedAssetRestaurants(
            (nearby + enrichedDemo).distinctBy { it.id },
            catalog
        )
    }

    fun clearMenuScan() {
        _selectedMenuBitmap.value = null
        _menuScanState.value = MenuScanUiState.Idle
    }

    fun setLanguage(languageCode: String) {
        viewModelScope.launch {
            preferencesRepository.setLanguageCode(languageCode)
            if (!userId.isNullOrBlank()) {
                profileRepository.updateLanguageAndHideNutrition(languageCode = languageCode)
            } else {
                _guestProfile.update { it.copy(languageCode = languageCode) }
            }
            refreshRestaurants()
        }
    }

    fun setHideNutritionDetails(hide: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHideNutritionDetails(hide)
            if (!userId.isNullOrBlank()) {
                profileRepository.updateLanguageAndHideNutrition(hideNutritionDetails = hide)
            } else {
                _guestProfile.update { it.copy(hideNutritionDetails = hide) }
            }
        }
    }

    fun completeOnboarding(
        draft: UserProfile,
        selectedFavoriteRestaurants: List<Restaurant>,
        onSaved: () -> Unit
    ) {
        val currentLang = localSettings.value.languageCode
        val finalProfile = draft.copy(
            userId = userId ?: "",
            displayName = draft.displayName.ifBlank { userDisplayName.orEmpty() },
            languageCode = currentLang,
            hideNutritionDetails = localSettings.value.hideNutritionDetails,
            onboardingCompleted = true
        )

        if (userId.isNullOrBlank()) {
            _guestProfile.value = finalProfile
            _guestFavorites.value = selectedFavoriteRestaurants.map { it.toFavoriteModel() }
            onSaved()
            return
        }

        viewModelScope.launch {
            _isSaving.value = true
            val result = profileRepository.saveUserProfile(finalProfile)
            if (result.isSuccess) {
                for (rest in selectedFavoriteRestaurants) {
                    profileRepository.addFavorite(rest.toFavoriteModel())
                }
                _isSaving.value = false
                onSaved()
            } else {
                _isSaving.value = false
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to save profile"
            }
        }
    }

    fun updateProfile(updated: UserProfile, onComplete: () -> Unit = {}) {
        if (userId.isNullOrBlank()) {
            _requireAccountPrompt.value = true
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = profileRepository.saveUserProfile(updated)
            _isSaving.value = false
            if (result.isSuccess) {
                onComplete()
            } else {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to update profile"
            }
        }
    }

    fun quickUpdatePreferences(
        eatingStyles: Set<EatingStyle>,
        avoidedFoods: Set<AvoidedFood>,
        onComplete: () -> Unit = {}
    ) {
        val current = (profileState.value as? UiState.Success)?.data ?: _guestProfile.value
        val updated = current.copy(
            eatingStyles = eatingStyles.map { it.name },
            avoidedFoods = avoidedFoods.map { it.name }
        )
        if (userId.isNullOrBlank()) {
            _guestProfile.value = updated
            onComplete()
            return
        }
        updateProfile(updated, onComplete)
    }

    fun quickSetFavoriteRestaurants(
        selectedRestaurants: List<Restaurant>,
        onComplete: () -> Unit = {}
    ) {
        if (userId.isNullOrBlank()) {
            _requireAccountPrompt.value = true
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val currentFavIds = ((favoritesState.value as? UiState.Success)?.data ?: emptyList())
                .map { it.restaurantId }
                .toSet()
            val targetIds = selectedRestaurants.map { it.id }.toSet()

            for (removeId in currentFavIds - targetIds) {
                profileRepository.removeFavorite(removeId)
            }
            for (rest in selectedRestaurants) {
                if (rest.id !in currentFavIds) {
                    profileRepository.addFavorite(rest.toFavoriteModel())
                }
            }
            _isSaving.value = false
            onComplete()
        }
    }

    fun toggleFavorite(restaurant: Restaurant, currentlyFavorite: Boolean) {
        if (userId.isNullOrBlank()) {
            _requireAccountPrompt.value = true
            return
        }
        viewModelScope.launch {
            val result = if (currentlyFavorite) {
                profileRepository.removeFavorite(restaurant.id)
            } else {
                profileRepository.addFavorite(restaurant.toFavoriteModel())
            }
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to update favorite"
            }
        }
    }

    fun toggleSaveMeal(restaurant: Restaurant, item: MenuItem, currentlySaved: Boolean) {
        if (userId.isNullOrBlank()) {
            _requireAccountPrompt.value = true
            return
        }
        val mealKey = mealStorageKey(restaurant.id, item.id)
        viewModelScope.launch {
            val result = if (currentlySaved) {
                profileRepository.removeSavedMeal(mealKey)
            } else {
                profileRepository.saveMeal(
                    SavedMeal(
                        mealKey = mealKey,
                        mealId = item.id,
                        restaurantId = restaurant.id,
                        mealNameEn = item.nameEn,
                        mealNameAr = item.nameAr,
                        restaurantNameEn = restaurant.nameEn,
                        restaurantNameAr = restaurant.nameAr,
                        category = item.category.name,
                        priceEgp = item.priceEgp,
                        caloriesKcal = (effectiveNutritionResult(restaurant, item, nutritionStates.value) as? MenuNutritionLookupResult.Available)
                            ?.nutrition?.caloriesKcal ?: item.nutrition?.caloriesKcal,
                        demoData = item.provenance == DataProvenance.DEMO_DATASET
                    )
                )
            }
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to update saved meal"
            }
        }
    }

    fun resolveNutritionForItem(
        restaurant: Restaurant?,
        item: MenuItem,
        forceRefresh: Boolean = false
    ) {
        val repo = nutritionRepository ?: return
        val restaurantKey = restaurant?.id ?: item.restaurantId
        val itemKey = item.nameEn.ifBlank { item.id }
        val identityKey = MenuNutritionEngine.buildItemIdentityKey(restaurantKey, itemKey)
        if (!forceRefresh) {
            val current = nutritionStates.value[identityKey]
            if (current is MenuNutritionLookupResult.Loading ||
                (current is MenuNutritionLookupResult.Available && !current.isStale)
            ) {
                return
            }
            if (identityKey in inFlightNutritionKeys) return
        }

        inFlightNutritionKeys += identityKey
        _liveNutritionStates.update { it + (identityKey to MenuNutritionLookupResult.Loading) }
        viewModelScope.launch {
            try {
                val resolved = repo.resolveNutrition(
                    restaurant = restaurant,
                    item = item,
                    forceRefresh = forceRefresh
                )
                val finalResult = if (resolved is MenuNutritionLookupResult.Unavailable && item.nutrition != null) {
                    MenuNutritionLookupResult.Available(item.nutrition, isStale = false)
                } else {
                    resolved
                }
                _liveNutritionStates.update { it + (identityKey to finalResult) }
            } finally {
                inFlightNutritionKeys -= identityKey
            }
        }
    }

    fun resolveNutritionForRestaurantMenu(
        restaurant: Restaurant,
        maxAutoResolve: Int = 5
    ) {
        val repo = nutritionRepository ?: return
        val currentStates = nutritionStates.value
        val candidates = restaurant.menuItems.filter { item ->
            val identityKey = MenuNutritionEngine.buildItemIdentityKey(
                restaurant.id,
                item.nameEn.ifBlank { item.id }
            )
            val existing = currentStates[identityKey]
            val needsLookup = existing == null ||
                (existing is MenuNutritionLookupResult.Available && existing.isStale)
            needsLookup && identityKey !in inFlightNutritionKeys &&
                (item.nutrition == null || item.nutrition.provenance != DataProvenance.VERIFIED_RESTAURANT)
        }.take(maxAutoResolve)

        if (candidates.isEmpty()) return

        viewModelScope.launch {
            for (item in candidates) {
                val identityKey = MenuNutritionEngine.buildItemIdentityKey(
                    restaurant.id,
                    item.nameEn.ifBlank { item.id }
                )
                if (identityKey in inFlightNutritionKeys) continue
                inFlightNutritionKeys += identityKey
                _liveNutritionStates.update { it + (identityKey to MenuNutritionLookupResult.Loading) }
                try {
                    val resolved = repo.resolveNutrition(restaurant = restaurant, item = item, forceRefresh = false)
                    val finalResult = if (resolved is MenuNutritionLookupResult.Unavailable && item.nutrition != null) {
                        MenuNutritionLookupResult.Available(item.nutrition, isStale = false)
                    } else {
                        resolved
                    }
                    _liveNutritionStates.update { it + (identityKey to finalResult) }
                } finally {
                    inFlightNutritionKeys -= identityKey
                }
            }
        }
    }

    fun removeSavedMealByKey(mealKey: String) {
        if (userId.isNullOrBlank()) {
            _guestSavedMeals.update { list -> list.filterNot { it.mealKey == mealKey } }
            return
        }
        viewModelScope.launch {
            val result = profileRepository.removeSavedMeal(mealKey)
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to remove saved meal"
            }
        }
    }

    fun markMealUseful(mealId: String) {
        val current = (profileState.value as? UiState.Success)?.data ?: _guestProfile.value
        val nextUseful = if (mealId in current.usefulMealIds) {
            current.usefulMealIds - mealId
        } else {
            (current.usefulMealIds + mealId).distinct()
        }
        val nextDisliked = current.dislikedMealIds - mealId

        if (userId.isNullOrBlank()) {
            _guestProfile.update {
                it.copy(usefulMealIds = nextUseful, dislikedMealIds = nextDisliked)
            }
            return
        }
        viewModelScope.launch {
            val result = profileRepository.updateMealFeedback(nextUseful, nextDisliked)
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to save feedback"
            }
        }
    }

    fun markMealDisliked(mealId: String) {
        val current = (profileState.value as? UiState.Success)?.data ?: _guestProfile.value
        val nextDisliked = (current.dislikedMealIds + mealId).distinct()
        val nextUseful = current.usefulMealIds - mealId

        if (userId.isNullOrBlank()) {
            _guestProfile.update {
                it.copy(usefulMealIds = nextUseful, dislikedMealIds = nextDisliked)
            }
            return
        }
        viewModelScope.launch {
            val result = profileRepository.updateMealFeedback(nextUseful, nextDisliked)
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to save feedback"
            }
        }
    }

    fun resetMealFeedback() {
        if (userId.isNullOrBlank()) {
            _guestProfile.update { it.copy(usefulMealIds = emptyList(), dislikedMealIds = emptyList()) }
            return
        }
        viewModelScope.launch {
            val result = profileRepository.updateMealFeedback(emptyList(), emptyList())
            if (result.isFailure) {
                _actionMessage.value = result.exceptionOrNull()?.localizedMessage
                    ?: "Failed to reset feedback"
            }
        }
    }

    fun deleteUserFirestoreData(onDeleted: () -> Unit, onError: (String) -> Unit) {
        val uid = userId
        if (uid.isNullOrBlank()) {
            onDeleted()
            return
        }
        viewModelScope.launch {
            _isSaving.value = true
            val result = profileRepository.deleteAllUserData(uid)
            _isSaving.value = false
            if (result.isSuccess) {
                onDeleted()
            } else {
                onError(result.exceptionOrNull()?.localizedMessage ?: "Failed to delete cloud data")
            }
        }
    }

    fun dismissAccountPrompt() {
        _requireAccountPrompt.value = false
    }

    fun showAccountPrompt() {
        _requireAccountPrompt.value = true
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    private fun Restaurant.toFavoriteModel(): FavoriteRestaurant = FavoriteRestaurant(
        restaurantId = id,
        restaurantNameEn = nameEn,
        restaurantNameAr = nameAr,
        cuisineEn = cuisineEn,
        cuisineAr = cuisineAr,
        neighborhoodEn = neighborhoodEn,
        neighborhoodAr = neighborhoodAr,
        demoData = provenance == DataProvenance.DEMO_DATASET
    )

    companion object {
        private const val TAG = "TabaqlyVM"
        private const val STOP_TIMEOUT_MS = 5000L

        fun mealStorageKey(restaurantId: String, itemId: String): String =
            UserProfileRepository.sanitizeDocId("${restaurantId}__${itemId}")

        fun effectiveNutritionResult(
            restaurant: Restaurant?,
            item: MenuItem,
            nutritionStates: Map<String, MenuNutritionLookupResult>
        ): MenuNutritionLookupResult? {
            val restaurantKey = restaurant?.id ?: item.restaurantId
            val itemKey = item.nameEn.ifBlank { item.id }
            val identityKey = MenuNutritionEngine.buildItemIdentityKey(restaurantKey, itemKey)
            val fromState = nutritionStates[identityKey]
            val bundled = item.nutrition
            return when {
                fromState is MenuNutritionLookupResult.Loading -> fromState
                fromState is MenuNutritionLookupResult.Available -> fromState
                bundled != null -> MenuNutritionLookupResult.Available(nutrition = bundled, isStale = false)
                else -> fromState
            }
        }
    }
}
