package com.example

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Recommend
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Recommend
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.AuthManager
import com.example.auth.DeleteAccountResult
import com.example.auth.configureAppCheck
import com.example.data.firestore.UserProfileRepository
import com.example.data.model.MenuItem
import com.example.data.model.PlanLabel
import com.example.data.model.Restaurant
import com.example.data.model.UserProfile
import com.example.data.location.AndroidDeviceLocationService
import com.example.data.nutrition.MenuNutritionRepository
import com.example.data.nutrition.NutritionCacheDatabase
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.restaurants.GeoapifyRestaurantSearchProvider
import com.example.data.restaurants.NearbyDistanceFilter
import com.example.data.restaurants.RestaurantDiscoveryRepository
import com.example.data.restaurants.RestaurantMenuMatcher
import com.example.data.restaurants.RestaurantMenusAssetRepository
import com.example.data.sample.EgyptSampleData
import com.example.ui.TabaqlyViewModel
import com.example.ui.UiState
import com.example.ui.components.ErrorStateView
import com.example.ui.components.GuestAccountRequiredDialog
import com.example.ui.components.LoadingStateView
import com.example.ui.screens.DiscoveryScreen
import com.example.ui.screens.MealDetailScreen
import com.example.ui.screens.MenuLookupScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.RecommendationsScreen
import com.example.ui.screens.RestaurantDetailScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.screens.WelcomeAuthScreen
import com.example.ui.theme.TabaqlyTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.util.Locale

private enum class MainTab(val routeTag: String, val labelRes: Int) {
    FOR_YOU("tab_for_you", R.string.nav_for_you),
    DISCOVER("tab_discover", R.string.nav_discover),
    MENU_SCAN("tab_menu_scan", R.string.nav_menu_scan),
    SAVED("tab_saved", R.string.nav_saved),
    PROFILE("tab_profile", R.string.nav_profile)
}

private data class SelectedMealOverlay(
    val restaurant: Restaurant?,
    val item: MenuItem,
    val reasonText: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        window.decorView.setBackgroundColor(android.graphics.Color.WHITE)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.WHITE,
                android.graphics.Color.WHITE
            )
        )
        setContent {
            TabaqlyRootApp()
        }
    }
}

@Composable
fun TabaqlyRootApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val preferencesRepository = remember(context) { AppPreferencesRepository(context.applicationContext) }
    val settings by preferencesRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = com.example.data.preferences.LocalAppSettings()
    )
    var pendingLanguageCode by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(settings.languageCode) {
        if (pendingLanguageCode == settings.languageCode) {
            pendingLanguageCode = null
        }
    }
    val effectiveLanguageCode = pendingLanguageCode ?: settings.languageCode

    val currentUser by AuthManager.authStateFlow(Firebase.auth)
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var guestSessionActive by rememberSaveable { mutableStateOf(false) }
    var guestOnboardingDone by rememberSaveable { mutableStateOf(false) }

    // Attempt silent auto sign-in once on launch
    LaunchedEffect(Unit) {
        if (Firebase.auth.currentUser == null) {
            AuthManager.attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val isArabic = effectiveLanguageCode == "ar"

    LocalizedAppWrapper(languageCode = effectiveLanguageCode) {
        TabaqlyTheme(isArabic = isArabic) {
            val signedInUid = currentUser?.uid

            if (signedInUid == null && !guestSessionActive) {
                WelcomeAuthScreen(
                    currentLanguageCode = effectiveLanguageCode,
                    onToggleLanguage = { code ->
                        pendingLanguageCode = code
                        scope.launch { preferencesRepository.setLanguageCode(code) }
                    },
                    onAuthSuccess = { guestSessionActive = false },
                    onContinueAsGuest = { guestSessionActive = true }
                )
            } else {
                val vmKey = signedInUid ?: "guest"
                key(vmKey) {
                    val viewModel: TabaqlyViewModel = viewModel(
                        key = vmKey,
                        factory = viewModelFactory {
                            initializer {
                                val app = checkNotNull(this[APPLICATION_KEY])
                                val databaseId = app.getString(R.string.firestore_database_id)
                                val db = FirebaseFirestore.getInstance(databaseId)
                                val profileRepo = UserProfileRepository(db, Firebase.auth)
                                val restaurantRepo = RestaurantDiscoveryRepository(
                                    deviceLocationService = AndroidDeviceLocationService(app),
                                    searchProvider = GeoapifyRestaurantSearchProvider()
                                )
                                val prefsRepo = AppPreferencesRepository(app)
                                val assetMenuRepo = RestaurantMenusAssetRepository(app)
                                val nutritionDao = NutritionCacheDatabase.getInstance(app).nutritionCacheDao()
                                val nutritionRepo = MenuNutritionRepository(cacheDao = nutritionDao)
                                TabaqlyViewModel(
                                    userId = signedInUid,
                                    userDisplayName = currentUser?.displayName,
                                    profileRepository = profileRepo,
                                    restaurantRepository = restaurantRepo,
                                    preferencesRepository = prefsRepo,
                                    assetMenuRepository = assetMenuRepo,
                                    nutritionRepository = nutritionRepo
                                )
                            }
                        }
                    )

                    TabaqlyAuthenticatedOrGuestShell(
                        viewModel = viewModel,
                        isGuest = signedInUid == null,
                        userEmail = currentUser?.email,
                        guestOnboardingDone = guestOnboardingDone,
                        onGuestOnboardingDone = { guestOnboardingDone = true },
                        onExitGuestToWelcome = {
                            guestSessionActive = false
                            guestOnboardingDone = false
                        },
                        onSignOut = {
                            AuthManager.signOut(credentialManager, scope) {
                                guestSessionActive = false
                                guestOnboardingDone = false
                            }
                        },
                        onDeleteAccount = { onError ->
                            val uid = signedInUid ?: return@TabaqlyAuthenticatedOrGuestShell
                            viewModel.deleteUserFirestoreData(
                                onDeleted = {
                                    scope.launch {
                                        when (val res = AuthManager.deleteCurrentFirebaseUser(credentialManager)) {
                                            is DeleteAccountResult.Success -> {
                                                guestSessionActive = false
                                                guestOnboardingDone = false
                                            }
                                            is DeleteAccountResult.ReauthRequired -> {
                                                onError(context.getString(R.string.delete_reauth_required))
                                            }
                                            is DeleteAccountResult.Failure -> {
                                                onError(res.message)
                                            }
                                        }
                                    }
                                },
                                onError = onError
                            )
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TabaqlyAuthenticatedOrGuestShell(
    viewModel: TabaqlyViewModel,
    isGuest: Boolean,
    userEmail: String?,
    guestOnboardingDone: Boolean,
    onGuestOnboardingDone: () -> Unit,
    onExitGuestToWelcome: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: ((String) -> Unit) -> Unit
) {
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val favoritesState by viewModel.favoritesState.collectAsStateWithLifecycle()
    val savedMealsState by viewModel.savedMealsState.collectAsStateWithLifecycle()
    val discoveryState by viewModel.discoveryState.collectAsStateWithLifecycle()
    val assetCatalog by viewModel.assetCatalog.collectAsStateWithLifecycle()
    val filteredRestaurants by viewModel.filteredRestaurants.collectAsStateWithLifecycle()
    val recommendations by viewModel.recommendations.collectAsStateWithLifecycle()
    val forYouFilters by viewModel.forYouFilters.collectAsStateWithLifecycle()
    val filters by viewModel.filters.collectAsStateWithLifecycle()
    val locationStatus by viewModel.locationStatus.collectAsStateWithLifecycle()
    val manualSearchQuery by viewModel.manualSearchQuery.collectAsStateWithLifecycle()
    val manualLookupResults by viewModel.manualLookupResults.collectAsStateWithLifecycle()
    val selectedMenuBitmap by viewModel.selectedMenuBitmap.collectAsStateWithLifecycle()
    val menuScanState by viewModel.menuScanState.collectAsStateWithLifecycle()
    val localSettings by viewModel.localSettings.collectAsStateWithLifecycle()
    val nutritionStates by viewModel.nutritionStates.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val requireAccountPrompt by viewModel.requireAccountPrompt.collectAsStateWithLifecycle()

    val isArabic = localSettings.languageCode == "ar"
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(actionMessage) {
        actionMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableStateOf(MainTab.FOR_YOU) }
    var selectedRestaurantId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedMealOverlay by remember { mutableStateOf<SelectedMealOverlay?>(null) }
    var editingPreferences by rememberSaveable { mutableStateOf(false) }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    LoadingStateView()
                }
            }
        }

        is UiState.Error -> {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    ErrorStateView(
                        message = pState.message,
                        onRetry = { viewModel.refreshRestaurants() }
                    )
                }
            }
        }

        is UiState.Success -> {
            val profile = pState.data ?: UserProfile()
            val needsOnboarding = if (isGuest) !guestOnboardingDone else (pState.data == null || !pState.data.onboardingCompleted)

            if (needsOnboarding || editingPreferences) {
                OnboardingScreen(
                    initialProfile = profile,
                    currentYear = viewModel.currentYear,
                    currentMonth = viewModel.currentMonth,
                    currentDay = viewModel.currentDay,
                    isArabic = isArabic,
                    isSaving = isSaving,
                    onCancelToBack = if (editingPreferences) {
                        { editingPreferences = false }
                    } else if (isGuest) {
                        onExitGuestToWelcome
                    } else null,
                    onComplete = { completedProfile, pickedRestaurants ->
                        viewModel.completeOnboarding(completedProfile, pickedRestaurants) {
                            if (isGuest) onGuestOnboardingDone()
                            editingPreferences = false
                        }
                    }
                )
            } else {
                val favorites = (favoritesState as? UiState.Success)?.data ?: emptyList()
                val favoriteIds = favorites.map { it.restaurantId }.toSet()
                val savedMeals = (savedMealsState as? UiState.Success)?.data ?: emptyList()
                val savedMealKeys = savedMeals.map { it.mealKey }.toSet()
                val usefulMealIds = profile.usefulMealIds.toSet()
                val discoveryData = (discoveryState as? UiState.Success)?.data
                val allRestaurants = remember(discoveryData, assetCatalog, filters.maxDistanceKm) {
                    val raw = discoveryData?.restaurants ?: emptyList()
                    val enriched = RestaurantMenuMatcher.enrichRestaurants(raw, assetCatalog)
                    if (assetCatalog.isNotEmpty() &&
                        discoveryData != null &&
                        discoveryData.textQuery == null &&
                        discoveryData.hasResolvedCenter &&
                        discoveryData.providerIssue == null &&
                        !discoveryData.isUsingDemoData
                    ) {
                        val nearbyAsset = NearbyDistanceFilter.filterAndSort(
                            restaurants = assetCatalog.map { it.restaurant },
                            centerLat = discoveryData.centerLat!!,
                            centerLng = discoveryData.centerLng!!,
                            radiusKm = filters.maxDistanceKm
                        )
                        val matchedAssetIds = enriched
                            .mapNotNull { RestaurantMenuMatcher.findMatch(it, assetCatalog)?.restaurant?.id }
                            .toSet()
                        (enriched + nearbyAsset.filter { it.id !in matchedAssetIds })
                            .distinctBy { it.id }
                            .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
                    } else {
                        enriched
                    }
                }
                val combinedLookupRestaurants = remember(allRestaurants, assetCatalog) {
                    val demoEnriched = RestaurantMenuMatcher.enrichRestaurants(
                        EgyptSampleData.restaurants.map { it.copy(distanceKm = null) },
                        assetCatalog
                    )
                    RestaurantMenuMatcher.combineWithUnmatchedAssetRestaurants(
                        (allRestaurants + demoEnriched).distinctBy { it.id },
                        assetCatalog
                    )
                }
                val detailRestaurant = remember(selectedRestaurantId, combinedLookupRestaurants, assetCatalog) {
                    selectedRestaurantId?.let { id ->
                        combinedLookupRestaurants.firstOrNull { it.id == id }
                            ?.let { RestaurantMenuMatcher.enrichSingleRestaurant(it, assetCatalog) }
                    }
                }

                val activeMeal = selectedMealOverlay
                if (activeMeal != null) {
                    BackHandler { selectedMealOverlay = null }
                    val mealRestaurant = activeMeal.restaurant
                    val mealKey = mealRestaurant?.let {
                        TabaqlyViewModel.mealStorageKey(it.id, activeMeal.item.id)
                    }
                    val activeNutrition = TabaqlyViewModel.effectiveNutritionResult(
                        restaurant = mealRestaurant,
                        item = activeMeal.item,
                        nutritionStates = nutritionStates
                    )
                    MealDetailScreen(
                        restaurant = mealRestaurant,
                        item = activeMeal.item,
                        reasonText = activeMeal.reasonText,
                        userProfile = profile,
                        isMealSaved = mealKey != null && mealKey in savedMealKeys,
                        isRestaurantFavorite = mealRestaurant != null && mealRestaurant.id in favoriteIds,
                        isMarkedUseful = activeMeal.item.id in usefulMealIds,
                        hideNutritionDetails = localSettings.hideNutritionDetails,
                        isArabic = isArabic,
                        nutritionResult = activeNutrition,
                        onResolveNutrition = { forceRefresh ->
                            viewModel.resolveNutritionForItem(
                                restaurant = mealRestaurant,
                                item = activeMeal.item,
                                forceRefresh = forceRefresh
                            )
                        },
                        onBack = { selectedMealOverlay = null },
                        onToggleSaveMeal = {
                            if (mealRestaurant != null && mealKey != null) {
                                viewModel.toggleSaveMeal(
                                    mealRestaurant,
                                    activeMeal.item,
                                    mealKey in savedMealKeys
                                )
                            }
                        },
                        onToggleFavoriteRestaurant = if (mealRestaurant != null) {
                            {
                                viewModel.toggleFavorite(
                                    mealRestaurant,
                                    mealRestaurant.id in favoriteIds
                                )
                            }
                        } else null,
                        onMarkUseful = { viewModel.markMealUseful(activeMeal.item.id) },
                        onMarkNotForMe = {
                            viewModel.markMealDisliked(activeMeal.item.id)
                            selectedMealOverlay = null
                        },
                        onOpenRestaurant = if (mealRestaurant != null) {
                            {
                                selectedRestaurantId = mealRestaurant.id
                                selectedMealOverlay = null
                            }
                        } else null
                    )
                } else if (detailRestaurant != null) {
                    BackHandler { selectedRestaurantId = null }
                    RestaurantDetailScreen(
                        restaurant = detailRestaurant,
                        userProfile = profile,
                        isFavorite = detailRestaurant.id in favoriteIds,
                        hideNutritionDetails = localSettings.hideNutritionDetails,
                        isArabic = isArabic,
                        nutritionStates = nutritionStates,
                        onResolveMenuNutrition = {
                            viewModel.resolveNutritionForRestaurantMenu(detailRestaurant)
                        },
                        onResolveItemNutrition = { menuItem, forceRefresh ->
                            viewModel.resolveNutritionForItem(
                                restaurant = detailRestaurant,
                                item = menuItem,
                                forceRefresh = forceRefresh
                            )
                        },
                        onBack = { selectedRestaurantId = null },
                        onToggleFavorite = {
                            viewModel.toggleFavorite(
                                detailRestaurant,
                                detailRestaurant.id in favoriteIds
                            )
                        },
                        onMealClick = { menuItem ->
                            selectedMealOverlay = SelectedMealOverlay(
                                restaurant = detailRestaurant,
                                item = menuItem
                            )
                        }
                    )
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            containerColor = MaterialTheme.colorScheme.background,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            topBar = {
                                Column {
                                    CenterAlignedTopAppBar(
                                        title = {
                                            Text(
                                                text = stringResource(R.string.app_name),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        },
                                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                            containerColor = MaterialTheme.colorScheme.background,
                                            titleContentColor = MaterialTheme.colorScheme.onBackground
                                        )
                                    )
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            },
                            bottomBar = {
                                if (!useRail) {
                                    val navColors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.tertiary,
                                        selectedTextColor = MaterialTheme.colorScheme.tertiary,
                                        indicatorColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Column {
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                        NavigationBar(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            tonalElevation = 0.dp
                                        ) {
                                            MainTab.entries.forEach { tab ->
                                                val selected = selectedTab == tab
                                                NavigationBarItem(
                                                    selected = selected,
                                                    onClick = { selectedTab = tab },
                                                    icon = { TabIcon(tab, selected) },
                                                    label = {
                                                        Text(
                                                            text = stringResource(tab.labelRes),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    colors = navColors,
                                                    modifier = Modifier.testTag(tab.routeTag)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (useRail) {
                                    val railColors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.tertiary,
                                        selectedTextColor = MaterialTheme.colorScheme.tertiary,
                                        indicatorColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    NavigationRail(
                                        modifier = Modifier.fillMaxHeight(),
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = selectedTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { selectedTab = tab },
                                                icon = { TabIcon(tab, selected) },
                                                label = {
                                                    Text(
                                                        text = stringResource(tab.labelRes),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                colors = railColors,
                                                modifier = Modifier.testTag(tab.routeTag)
                                            )
                                        }
                                    }
                                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }

                                Box(modifier = Modifier.weight(1f)) {
                                    when (selectedTab) {
                                        MainTab.FOR_YOU -> RecommendationsScreen(
                                            recommendations = recommendations,
                                            allRestaurants = allRestaurants,
                                            userProfile = profile,
                                            forYouFilters = forYouFilters,
                                            favoriteRestaurantIds = favoriteIds,
                                            savedMealKeys = savedMealKeys,
                                            usefulMealIds = usefulMealIds,
                                            hideNutritionDetails = localSettings.hideNutritionDetails,
                                            isArabic = isArabic,
                                            discoveryResult = discoveryData,
                                            nutritionStates = nutritionStates,
                                            onResolveItemNutrition = { rest, item, force ->
                                                viewModel.resolveNutritionForItem(rest, item, force)
                                            },
                                            onUpdateFilters = viewModel::updateForYouFilters,
                                            onClearFilters = viewModel::clearForYouFilters,
                                            onToggleHideNutrition = viewModel::setHideNutritionDetails,
                                            onToggleSaveMeal = viewModel::toggleSaveMeal,
                                            onToggleFavoriteRestaurant = viewModel::toggleFavorite,
                                            onMarkUseful = viewModel::markMealUseful,
                                            onMarkNotForMe = viewModel::markMealDisliked,
                                            onMealClick = { rec ->
                                                selectedMealOverlay = SelectedMealOverlay(
                                                    restaurant = rec.restaurant,
                                                    item = rec.item,
                                                    reasonText = rec.localizedReason(isArabic)
                                                )
                                            },
                                            onOpenMenuScan = { selectedTab = MainTab.MENU_SCAN },
                                            onBrowseDemoAreas = { viewModel.setUseDemoCatalog(true) },
                                            onRadiusChange = viewModel::updateRadiusKm,
                                            onSelectArea = { areaName -> viewModel.updateAreaQuery(areaName) }
                                        )

                                        MainTab.DISCOVER -> DiscoveryScreen(
                                            discoveryState = discoveryState,
                                            filteredRestaurants = filteredRestaurants,
                                            favoriteIds = favoriteIds,
                                            filters = filters,
                                            locationStatus = locationStatus,
                                            isArabic = isArabic,
                                            onLocationPermissionResult = { granted ->
                                                viewModel.onLocationPermissionResult(granted)
                                            },
                                            onUseMyLocation = {
                                                viewModel.onLocationPermissionResult(
                                                    granted = true,
                                                    clearAreaSearch = true
                                                )
                                            },
                                            onAreaSearchSubmit = viewModel::updateAreaQuery,
                                            onRadiusChange = viewModel::updateRadiusKm,
                                            onSetUseDemoCatalog = viewModel::setUseDemoCatalog,
                                            onToggleMapView = viewModel::toggleMapView,
                                            onUpdateFilters = viewModel::updateFilters,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onRestaurantClick = { selectedRestaurantId = it.id },
                                            onRetry = viewModel::refreshRestaurants
                                        )

                                        MainTab.MENU_SCAN -> MenuLookupScreen(
                                            manualSearchQuery = manualSearchQuery,
                                            manualResults = manualLookupResults,
                                            selectedBitmap = selectedMenuBitmap,
                                            scanState = menuScanState,
                                            allRestaurants = combinedLookupRestaurants,
                                            hideNutritionDetails = localSettings.hideNutritionDetails,
                                            isArabic = isArabic,
                                            nutritionStates = nutritionStates,
                                            onResolveItemNutrition = { rest, item, force ->
                                                viewModel.resolveNutritionForItem(rest, item, force)
                                            },
                                            onSearchQueryChange = viewModel::updateManualSearchQuery,
                                            onPhotoSelected = { uri -> viewModel.onMenuPhotoSelected(context, uri) },
                                            onAnalyzePhoto = viewModel::analyzeSelectedMenuPhoto,
                                            onUpdateDetectedDishName = viewModel::updateDetectedDishName,
                                            onToggleDetectedDishSelected = viewModel::toggleDetectedDishSelected,
                                            onApplyReviewedDishes = viewModel::applyReviewedMenuDishes,
                                            onAddManualDish = viewModel::addManualDishLookup,
                                            onClearScan = viewModel::clearMenuScan,
                                            onMealClick = { restaurant, item ->
                                                selectedMealOverlay = SelectedMealOverlay(
                                                    restaurant = restaurant,
                                                    item = item
                                                )
                                            }
                                        )

                                        MainTab.SAVED -> SavedScreen(
                                            savedMeals = savedMeals,
                                            favorites = favorites,
                                            allRestaurants = combinedLookupRestaurants,
                                            userProfile = profile,
                                            hideNutritionDetails = localSettings.hideNutritionDetails,
                                            isGuest = isGuest,
                                            isArabic = isArabic,
                                            onSignInRequested = viewModel::showAccountPrompt,
                                            onMealClick = { restaurant, item ->
                                                selectedMealOverlay = SelectedMealOverlay(
                                                    restaurant = restaurant,
                                                    item = item
                                                )
                                            },
                                            onRemoveSavedMeal = viewModel::removeSavedMealByKey,
                                            onRestaurantClick = { selectedRestaurantId = it.id },
                                            onRemoveFavorite = { viewModel.toggleFavorite(it, true) }
                                        )

                                        MainTab.PROFILE -> ProfileSettingsScreen(
                                            userProfile = profile,
                                            allRestaurants = allRestaurants,
                                            favoriteRestaurantIds = favoriteIds,
                                            userEmail = userEmail,
                                            isGuest = isGuest,
                                            isArabic = isArabic,
                                            languageCode = localSettings.languageCode,
                                            hideNutritionDetails = localSettings.hideNutritionDetails,
                                            onChangeLanguage = viewModel::setLanguage,
                                            onToggleHideNutrition = viewModel::setHideNutritionDetails,
                                            onQuickUpdatePreferences = { styles, avoided ->
                                                viewModel.quickUpdatePreferences(styles, avoided)
                                            },
                                            onQuickUpdateFavorites = { rests ->
                                                viewModel.quickSetFavoriteRestaurants(rests)
                                            },
                                            onResetFeedback = viewModel::resetMealFeedback,
                                            onEditPreferences = { editingPreferences = true },
                                            onUpdatePlanValues = { cal, pro, carb, fat, label ->
                                                val safeLabel = if (profile.underEighteen && label == PlanLabel.ESTIMATED) {
                                                    PlanLabel.NONE
                                                } else label
                                                viewModel.updateProfile(
                                                    profile.copy(
                                                        targetCalories = cal,
                                                        targetProteinG = pro,
                                                        targetCarbsG = carb,
                                                        targetFatG = fat,
                                                        planLabel = safeLabel.name
                                                    )
                                                )
                                            },
                                            onSignInClick = viewModel::showAccountPrompt,
                                            onSignOutClick = onSignOut,
                                            onDeleteAccountConfirmed = {
                                                onDeleteAccount { errMsg ->
                                                    scope.launch { snackbarHostState.showSnackbar(errMsg) }
                                                }
                                            }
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

    if (requireAccountPrompt) {
        GuestAccountRequiredDialog(
            onDismiss = viewModel::dismissAccountPrompt,
            onAuthSuccess = {
                viewModel.dismissAccountPrompt()
            }
        )
    }
}

@Composable
private fun TabIcon(tab: MainTab, selected: Boolean) {
    val icon = when (tab) {
        MainTab.FOR_YOU -> if (selected) Icons.Filled.Recommend else Icons.Outlined.Recommend
        MainTab.DISCOVER -> if (selected) Icons.Filled.Explore else Icons.Outlined.Explore
        MainTab.MENU_SCAN -> if (selected) Icons.Filled.DocumentScanner else Icons.Outlined.DocumentScanner
        MainTab.SAVED -> if (selected) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder
        MainTab.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
    }
    Icon(imageVector = icon, contentDescription = null)
}

@Composable
private fun LocalizedAppWrapper(
    languageCode: String,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current
    val locale = remember(languageCode) {
        Locale.forLanguageTag(if (languageCode == "ar") "ar" else "en")
    }

    val localizedContext = remember(baseContext, locale) {
        val config = Configuration(baseConfig).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        val configCtx = baseContext.createConfigurationContext(config)
        val localizedRes: Resources = configCtx.resources
        object : ContextWrapper(baseContext) {
            override fun getResources(): Resources = localizedRes
        }
    }

    val localizedConfig = remember(baseConfig, locale) {
        Configuration(baseConfig).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
    }

    val layoutDir = if (languageCode == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDir,
        content = content
    )
}
