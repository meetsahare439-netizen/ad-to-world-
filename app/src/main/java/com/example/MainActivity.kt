package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.authStateFlow
import com.example.data.MarketplaceRepository
import com.example.data.ThemePreferences
import com.example.data.model.Listing
import com.example.data.model.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.components.FloatingBottomNav
import com.example.ui.components.MainTab
import com.example.ui.components.MeshBackground
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.ListingDetailScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.MyAdsScreen
import com.example.ui.screens.PostAdSheetContent
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.AdvertiseTheme
import com.example.ui.theme.ThemeMode
import com.example.ui.viewmodel.ListingDetailViewModel
import com.example.ui.viewmodel.MarketplaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private const val ROUTE_DETAIL = "listing/{listingId}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AdvertiseApp()
        }
    }
}

@Composable
fun AdvertiseApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePreferences = remember(context) { ThemePreferences(context.applicationContext) }
    val themeMode by themePreferences.themeModeFlow.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)

    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    val toggleTheme: () -> Unit = {
        val next = when (themeMode) {
            ThemeMode.DARK -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.SYSTEM -> ThemeMode.DARK
        }
        scope.launch { themePreferences.setThemeMode(next) }
    }

    AdvertiseTheme(themeMode = themeMode) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                themeMode = themeMode,
                onToggleTheme = toggleTheme,
                onAuthSuccess = {},
            )
        } else {
            key(user.uid) {
                AuthenticatedMarketplaceShell(
                    firebaseUser = user,
                    themeMode = themeMode,
                    onSelectThemeMode = { mode ->
                        scope.launch { themePreferences.setThemeMode(mode) }
                    },
                    onToggleTheme = toggleTheme,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedMarketplaceShell(
    firebaseUser: FirebaseUser,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleTheme: () -> Unit,
) {
    val currentUserId = firebaseUser.uid
    val marketplaceViewModel: MarketplaceViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                MarketplaceViewModel(MarketplaceRepository(db), currentUserId)
            }
        },
    )

    LaunchedEffect(currentUserId) {
        marketplaceViewModel.syncSignedInProfile(firebaseUser)
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val activeListingsState by marketplaceViewModel.activeListingsState.collectAsStateWithLifecycle()
    val filteredListingsState by marketplaceViewModel.filteredListingsState.collectAsStateWithLifecycle()
    val ownerListingsState by marketplaceViewModel.ownerListingsState.collectAsStateWithLifecycle()
    val bookmarkIds by marketplaceViewModel.bookmarkIds.collectAsStateWithLifecycle()
    val userProfile by marketplaceViewModel.userProfile.collectAsStateWithLifecycle()
    val selectedCategory by marketplaceViewModel.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by marketplaceViewModel.searchQuery.collectAsStateWithLifecycle()
    val sortMode by marketplaceViewModel.sortMode.collectAsStateWithLifecycle()
    val isSavingAd by marketplaceViewModel.isSavingAd.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    var showPostSheet by remember { mutableStateOf(false) }
    var editingListing by remember { mutableStateOf<Listing?>(null) }

    val selectedTab = remember(currentRoute) {
        MainTab.entries.firstOrNull { it.route == currentRoute } ?: MainTab.DISCOVER
    }
    val showPrimaryChrome = currentRoute in MainTab.entries.map { it.route }

    val navigateToTab: (MainTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(MainTab.DISCOVER.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 700.dp

        MeshBackground(themeMode = themeMode)

        Scaffold(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (showPrimaryChrome && !useNavigationRail) 96.dp else 16.dp),
                )
            },
            floatingActionButton = {
                if (showPrimaryChrome && (selectedTab == MainTab.DISCOVER || selectedTab == MainTab.MY_ADS)) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingListing = null
                            showPostSheet = true
                        },
                        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                        text = { Text(stringResource(R.string.post_free_ad)) },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .padding(bottom = if (useNavigationRail) 12.dp else 88.dp)
                            .testTag("post_ad_fab"),
                    )
                }
            },
        ) { innerPadding ->
            val _unused = innerPadding
            Box(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (showPrimaryChrome && useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding(),
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            MainTab.entries.forEach { tab ->
                                val selected = tab == selectedTab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label,
                                        )
                                    },
                                    label = { Text(tab.label) },
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = MainTab.DISCOVER.route,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        composable(MainTab.DISCOVER.route) {
                            DiscoverScreen(
                                listingsState = filteredListingsState,
                                bookmarkIds = bookmarkIds,
                                selectedCategory = selectedCategory,
                                searchQuery = searchQuery,
                                sortMode = sortMode,
                                themeMode = themeMode,
                                userCity = userProfile?.city,
                                onSelectCategory = marketplaceViewModel::selectCategory,
                                onSearchQueryChange = marketplaceViewModel::updateSearchQuery,
                                onToggleSortMode = marketplaceViewModel::toggleSortMode,
                                onToggleTheme = onToggleTheme,
                                onToggleBookmark = { id ->
                                    marketplaceViewModel.toggleBookmark(id, showMessage)
                                },
                                onOpenListing = { id -> navController.navigate("listing/$id") },
                                onOpenPostAd = {
                                    editingListing = null
                                    showPostSheet = true
                                },
                            )
                        }

                        composable(MainTab.MAP.route) {
                            MapScreen(
                                listingsState = filteredListingsState,
                                selectedCategory = selectedCategory,
                                onSelectCategory = marketplaceViewModel::selectCategory,
                                onOpenListing = { id -> navController.navigate("listing/$id") },
                                onShowMessage = showMessage,
                            )
                        }

                        composable(MainTab.MY_ADS.route) {
                            MyAdsScreen(
                                ownerListingsState = ownerListingsState,
                                activeListingsState = activeListingsState,
                                bookmarkIds = bookmarkIds,
                                onOpenListing = { id -> navController.navigate("listing/$id") },
                                onEditListing = { listing ->
                                    editingListing = listing
                                    showPostSheet = true
                                },
                                onToggleStatus = { listing ->
                                    marketplaceViewModel.toggleListingStatus(listing, showMessage)
                                },
                                onDeleteListing = { listing ->
                                    marketplaceViewModel.deleteListing(
                                        listingId = listing.id,
                                        onSuccess = { showMessage("Advertisement deleted.") },
                                        onError = showMessage,
                                    )
                                },
                                onToggleBookmark = { id ->
                                    marketplaceViewModel.toggleBookmark(id, showMessage)
                                },
                                onOpenPostAd = {
                                    editingListing = null
                                    showPostSheet = true
                                },
                            )
                        }

                        composable(MainTab.PROFILE.route) {
                            val myAdsCount = (ownerListingsState as? UiState.Success)?.data?.size ?: 0
                            ProfileScreen(
                                firebaseUser = firebaseUser,
                                userProfile = userProfile,
                                activeAdsCount = myAdsCount,
                                savedAdsCount = bookmarkIds.size,
                                themeMode = themeMode,
                                onSelectThemeMode = onSelectThemeMode,
                                onUpdateCity = { city ->
                                    marketplaceViewModel.updateCity(
                                        city = city,
                                        onSuccess = { showMessage("Area updated.") },
                                        onError = showMessage,
                                    )
                                },
                            )
                        }

                        composable(
                            route = ROUTE_DETAIL,
                            arguments = listOf(navArgument("listingId") { type = NavType.StringType }),
                        ) { entry ->
                            val listingId = entry.arguments?.getString("listingId").orEmpty()
                            val detailViewModel: ListingDetailViewModel = viewModel(
                                key = "$currentUserId:$listingId",
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                        ListingDetailViewModel(
                                            repository = MarketplaceRepository(db),
                                            appContext = app.applicationContext,
                                            listingId = listingId,
                                            currentUserId = currentUserId,
                                        )
                                    }
                                },
                            )
                            val listingState by detailViewModel.listingState.collectAsStateWithLifecycle()
                            val reviewsState by detailViewModel.reviewsState.collectAsStateWithLifecycle()
                            val videoFileState by detailViewModel.videoFileState.collectAsStateWithLifecycle()
                            val isSubmittingReview by detailViewModel.isSubmittingReview.collectAsStateWithLifecycle()
                            val authorName = userProfile?.displayName
                                ?: firebaseUser.displayName
                                ?: "Verified Neighbor"

                            ListingDetailScreen(
                                listingState = listingState,
                                reviewsState = reviewsState,
                                videoFileState = videoFileState,
                                currentUserId = currentUserId,
                                currentUserName = authorName,
                                isBookmarked = bookmarkIds.contains(listingId),
                                isSubmittingReview = isSubmittingReview,
                                onBack = { navController.popBackStack() },
                                onToggleBookmark = {
                                    marketplaceViewModel.toggleBookmark(listingId, showMessage)
                                },
                                onEditListing = { listing ->
                                    editingListing = listing
                                    showPostSheet = true
                                },
                                onRetryLoadVideo = detailViewModel::retryLoadVideo,
                                onSubmitReview = { rating, comment, done ->
                                    detailViewModel.submitReview(
                                        authorName = authorName,
                                        rating = rating,
                                        comment = comment,
                                        onSuccess = {
                                            done()
                                            showMessage("Review published!")
                                        },
                                        onError = showMessage,
                                    )
                                },
                                onDeleteReview = {
                                    detailViewModel.deleteMyReview(
                                        onSuccess = { showMessage("Review removed.") },
                                        onError = showMessage,
                                    )
                                },
                                onShowMessage = showMessage,
                            )
                        }
                    }
                }

                if (showPrimaryChrome && !useNavigationRail) {
                    FloatingBottomNav(
                        selectedTab = selectedTab,
                        onSelectTab = navigateToTab,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    if (showPostSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { if (!isSavingAd) showPostSheet = false },
            sheetState = sheetState,
        ) {
            val ownerName = userProfile?.displayName
                ?: firebaseUser.displayName
                ?: "Local Advertiser"

            PostAdSheetContent(
                editingListing = editingListing,
                isSaving = isSavingAd,
                onDismiss = { showPostSheet = false },
                onSubmit = { title, desc, cat, price, area, contact, lat, lng, imgBase64, videoChunks, videoDurationMs, removeExistingVideo ->
                    marketplaceViewModel.saveListing(
                        editingListingId = editingListing?.id,
                        ownerName = ownerName,
                        title = title,
                        description = desc,
                        category = cat,
                        priceLabel = price,
                        areaName = area,
                        contactInfo = contact,
                        latitude = lat,
                        longitude = lng,
                        imageBase64 = imgBase64,
                        videoChunks = videoChunks,
                        videoDurationMs = videoDurationMs,
                        removeExistingVideo = removeExistingVideo,
                        onSuccess = {
                            val wasEdit = editingListing != null
                            showPostSheet = false
                            editingListing = null
                            if (!wasEdit) {
                                marketplaceViewModel.resetDiscoveryFilters()
                                if (selectedTab != MainTab.DISCOVER && selectedTab != MainTab.MY_ADS) {
                                    navigateToTab(MainTab.DISCOVER)
                                }
                            }
                            showMessage(if (wasEdit) "Ad updated!" else "Ad posted and listed!")
                        },
                        onError = showMessage,
                    )
                },
            )
        }
    }
}
