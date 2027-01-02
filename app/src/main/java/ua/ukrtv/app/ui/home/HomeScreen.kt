package ua.ukrtv.app.ui.home

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ua.ukrtv.app.domain.model.Movie
import ua.ukrtv.app.domain.model.Top200Movie
import ua.ukrtv.app.ui.home.components.*
import ua.ukrtv.app.ui.theme.*
import ua.ukrtv.app.util.DeviceClass
import ua.ukrtv.app.util.maxPostersPerRow

private const val FOCUS_RESTORE_WINDOW_MS = 1200L

@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedContentScope: AnimatedContentScope? = null,
    onMovieClick: (Movie) -> Unit,
    onContinueWatchingClick: (Movie) -> Unit = onMovieClick,
    onSearchClick: () -> Unit,
    onSearchQueryClick: (String) -> Unit,
    onTop200Click: () -> Unit,
    onTop200ItemClick: (Top200Movie) -> Unit,
    onSeeAllTrendsClick: () -> Unit,
    onSeeAllCategoryClick: (String, String?) -> Unit,
    onSettingsClick: () -> Unit,
    onUpdateClick: () -> Unit = onSettingsClick,
    onHomeContentReady: () -> Unit = {}
) {
    val formFactor = LocalFormFactor.current
    if (formFactor == FormFactor.PHONE) {
        PhoneHomeScreen(viewModel, sharedTransitionScope, animatedContentScope, onMovieClick, onContinueWatchingClick, onSearchClick, onSearchQueryClick, onTop200Click, onSettingsClick, onSeeAllTrendsClick, onSeeAllCategoryClick, onHomeContentReady, onUpdateClick)
    } else {
        TvHomeScreen(viewModel, sharedTransitionScope, animatedContentScope, onMovieClick, onContinueWatchingClick, onSearchClick, onSearchQueryClick, onTop200Click, onTop200ItemClick, onSeeAllTrendsClick, onSeeAllCategoryClick, onSettingsClick, onHomeContentReady, onUpdateClick)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvHomeScreen(
    viewModel: HomeViewModel,
    sharedTransitionScope: SharedTransitionScope?,
    animatedContentScope: AnimatedContentScope?,
    onMovieClick: (Movie) -> Unit,
    onContinueWatchingClick: (Movie) -> Unit,
    onSearchClick: () -> Unit,
    onSearchQueryClick: (String) -> Unit,
    onTop200Click: () -> Unit,
    onTop200ItemClick: (Top200Movie) -> Unit,
    onSeeAllTrendsClick: () -> Unit,
    onSeeAllCategoryClick: (String, String?) -> Unit,
    onSettingsClick: () -> Unit,
    onHomeContentReady: () -> Unit,
    onUpdateClick: () -> Unit
) {
    val mainState by viewModel.mainContentState.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val heroState by viewModel.heroState.collectAsStateWithLifecycle()
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val focusColor by viewModel.focusColor.collectAsStateWithLifecycle()
    val focusedMovie by viewModel.focusedMovie.collectAsStateWithLifecycle()
    val newUpdate by viewModel.newUpdate.collectAsStateWithLifecycle()

    val deviceClass = LocalDeviceClass.current
    val maxItems = deviceClass.maxPostersPerRow()

    var readyNotified by remember { mutableStateOf(false) }
    val mainReady = !mainState.isLoading || mainState.gridError != null
    LaunchedEffect(mainReady, categoriesState.isLoading) {
        if (mainReady && !categoriesState.isLoading && !readyNotified) {
            readyNotified = true
            onHomeContentReady()
        }
    }

    val providerColor = remember(configState.brandColor) { Color(configState.brandColor) }
    val context = LocalContext.current

    var activeBannerMovie by remember { mutableStateOf<Top200Movie?>(null) }
    LaunchedEffect(heroState.top200Banners.firstOrNull()) {
        if (heroState.top200Banners.isNotEmpty() && activeBannerMovie == null) {
            activeBannerMovie = heroState.top200Banners.first()
        }
    }

    // YouTV-style home: fixed hero on top, a single section row below that swaps content on ↑/↓.
    val sections = remember(mainState, categoriesState, configState, maxItems) {
        buildList {
            val showContinueWatching = mainState.continueWatching.isNotEmpty() || configState.homeLayout.showContinueWatching
            if (showContinueWatching && (mainState.continueWatching.isNotEmpty() || mainState.isLoading)) {
                add(
                    HomeSectionUi(
                        id = "continue_watching",
                        title = "Продовжити перегляд",
                        items = mainState.continueWatching.take(maxItems),
                        isLoading = mainState.isLoading && mainState.continueWatching.isEmpty(),
                        dismissable = true
                    )
                )
            }
            if (configState.homeLayout.showWatchlist && (mainState.watchlist.isNotEmpty() || mainState.isLoading)) {
                add(
                    HomeSectionUi(
                        id = "watchlist",
                        title = "Мій список",
                        items = mainState.watchlist.take(maxItems),
                        isLoading = mainState.isLoading
                    )
                )
            }

            // Add categories for both providers (Dopizna & UAFLIX)
            categoriesState.providerCategoriesList.forEach { pc ->
                if (configState.homeLayout.showMovies && (pc.movies.isNotEmpty() || categoriesState.isLoading)) {
                    add(
                        HomeSectionUi(
                            id = "movies_${pc.providerName}",
                            title = "Фільми (${pc.providerName})",
                            items = pc.movies.take(maxItems),
                            isLoading = categoriesState.isLoading,
                            categoryKey = "movies",
                            providerName = pc.providerName
                        )
                    )
                }
                if (configState.homeLayout.showSeries && (pc.series.isNotEmpty() || categoriesState.isLoading)) {
                    add(
                        HomeSectionUi(
                            id = "series_${pc.providerName}",
                            title = "Серіали (${pc.providerName})",
                            items = pc.series.take(maxItems),
                            isLoading = categoriesState.isLoading,
                            categoryKey = "series",
                            providerName = pc.providerName
                        )
                    )
                }
                if (configState.homeLayout.showAnime && (pc.anime.isNotEmpty() || categoriesState.isLoading)) {
                    add(
                        HomeSectionUi(
                            id = "anime_${pc.providerName}",
                            title = "Аніме (${pc.providerName})",
                            items = pc.anime.take(maxItems),
                            isLoading = categoriesState.isLoading,
                            categoryKey = "anime",
                            providerName = pc.providerName
                        )
                    )
                }
                if (configState.homeLayout.showCartoons && (pc.cartoons.isNotEmpty() || categoriesState.isLoading)) {
                    add(
                        HomeSectionUi(
                            id = "cartoons_${pc.providerName}",
                            title = "Мультфільми (${pc.providerName})",
                            items = pc.cartoons.take(maxItems),
                            isLoading = categoriesState.isLoading,
                            categoryKey = "cartoons",
                            providerName = pc.providerName
                        )
                    )
                }
            }
        }
    }

    val restoreTarget = remember { focusedMovie }
    var restoreWindowOpen by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(FOCUS_RESTORE_WINDOW_MS)
        restoreWindowOpen = false
    }

    var activeIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(sections) {
        if (sections.isEmpty()) return@LaunchedEffect
        if (activeIndex < 0 || activeIndex > sections.lastIndex) {
            val target = restoreTarget?.let { t ->
                sections.indexOfFirst { s -> s.items.any { m -> m.pageUrl == t.pageUrl } }
            } ?: -1
            activeIndex = if (target >= 0) target else 0
        }
    }

    var rowHasFocus by remember { mutableStateOf(false) }
    var debouncedFocusedMovie by remember { mutableStateOf<Movie?>(null) }
    var debouncedFocusColor by remember { mutableStateOf(Color.Unspecified) }
    LaunchedEffect(rowHasFocus, focusedMovie, focusColor) {
        if (rowHasFocus && focusedMovie != null) {
            delay(50)
            debouncedFocusedMovie = focusedMovie
            debouncedFocusColor = focusColor
        } else {
            delay(50)
            debouncedFocusedMovie = null
            debouncedFocusColor = Color.Unspecified
        }
    }

    val heroAlpha by animateFloatAsState(
        targetValue = if (rowHasFocus) 0f else 1f,
        animationSpec = tween(200),
        label = "heroFade"
    )
    val infoAlpha by animateFloatAsState(
        targetValue = if (rowHasFocus && debouncedFocusedMovie != null) 1f else 0f,
        animationSpec = tween(200),
        label = "infoFade"
    )
    val heroBackdropColor = activeBannerMovie?.accentColor?.let {
        try { Color(android.graphics.Color.parseColor(it)) } catch (_: Exception) { Color.Unspecified }
    } ?: Color.Unspecified

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        HomeBackground(
            focusedColor = if (rowHasFocus) debouncedFocusColor else focusColor,
            brandColor = providerColor,
            backdropColor = if (rowHasFocus) debouncedFocusColor else heroBackdropColor,
            backdropUrl = if (rowHasFocus) debouncedFocusedMovie?.poster else activeBannerMovie?.backdropUrl,
            backdropBlur = if (rowHasFocus) (if (deviceClass == DeviceClass.HIGH) 32.dp else 12.dp) else 0.dp,
            immersive = !rowHasFocus,
            scrollFraction = { 0f }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopBar(
                    currentProviderId = configState.currentProviderId,
                    brandColor = providerColor,
                    onSearchClick = onSearchClick,
                    onTop200Click = onTop200Click,
                    onSettingsClick = onSettingsClick
                )

                if (!configState.isOnline) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = GridDefaults.horizontalPadding, vertical = 16.dp)
                            .background(Color(0xFFE53935).copy(alpha = 0.8f), Shapes.card)
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⚠ Немає підключення до інтернету", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clipToBounds()
                ) {
                    if (heroAlpha > 0f) {
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = heroAlpha }) {
                            if (heroState.top200Banners.isNotEmpty()) {
                                YouTvTop200Hero(
                                    items = heroState.top200Banners,
                                    brandColor = providerColor,
                                    onItemClick = { m -> onTop200ItemClick(m) },
                                    onActiveMovieChange = { activeBannerMovie = it }
                                )
                            } else {
                                YouTvMovieHero(
                                    items = heroState.bannerMovies,
                                    brandColor = providerColor,
                                    onWatchClick = { m -> onContinueWatchingClick(m) },
                                    onActiveColorChange = null
                                )
                            }
                        }
                    }

                    val focused = debouncedFocusedMovie
                    if (infoAlpha > 0f && focused != null) {
                        Box(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = infoAlpha }) {
                            YouTvFocusInfoPanel(
                                movie = focused,
                                brandColor = providerColor
                            )
                        }
                    }
                }

                if (sections.isNotEmpty() && activeIndex >= 0) {
                    MainSectionRow(
                        sections = sections,
                        activeIndex = activeIndex,
                        onSectionChange = { activeIndex = it },
                        brandColor = providerColor,
                        providerHint = configState.currentProviderId,
                        onMovieClick = { movie ->
                            if (movie.watchProgress != null) onContinueWatchingClick(movie) else onMovieClick(movie)
                        },
                        onItemDismiss = { viewModel.dismissContinueWatching(it) },
                        onItemFocused = { viewModel.onMovieFocused(it, context) },
                        onSeeAllClick = { section ->
                            when {
                                section.id == "watchlist" -> onSeeAllCategoryClick("watchlist", null)
                                section.categoryKey != null -> onSeeAllCategoryClick(section.categoryKey, section.providerName)
                            }
                        },
                        restoreMovie = restoreTarget,
                        restoreWindowOpen = { restoreWindowOpen },
                        onRestoreHandled = { restoreWindowOpen = false },
                        onRowFocusChange = { rowHasFocus = it },
                        sharedTransitionScope = sharedTransitionScope,
                        animatedContentScope = animatedContentScope
                    )
                }
            }
        }

        newUpdate?.let { info ->
            AlertDialog(
                onDismissRequest = { viewModel.skipUpdate(info.versionCode) },
                title = { Text("Доступна нова версія ${info.versionName}") },
                text = { Text(info.changelog) },
                confirmButton = {
                    Button(
                        onClick = { onUpdateClick() },
                        colors = ButtonDefaults.buttonColors(containerColor = providerColor)
                    ) {
                        Text("Оновити")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.skipUpdate(info.versionCode) }) {
                        Text("Пропустити")
                    }
                },
                containerColor = Background,
                titleContentColor = Color.White,
                textContentColor = Color.White.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun PhoneHomeScreen(
    viewModel: HomeViewModel,
    sharedTransitionScope: SharedTransitionScope?,
    animatedContentScope: AnimatedContentScope?,
    onMovieClick: (Movie) -> Unit,
    onContinueWatchingClick: (Movie) -> Unit,
    onSearchClick: () -> Unit,
    onSearchQueryClick: (String) -> Unit,
    onTop200Click: () -> Unit,
    onSettingsClick: () -> Unit,
    onSeeAllTrendsClick: () -> Unit,
    onSeeAllCategoryClick: (String, String?) -> Unit,
    onHomeContentReady: () -> Unit,
    onUpdateClick: () -> Unit
) {
    val gridState = rememberLazyListState()
    val density = LocalDensity.current
    val mainState by viewModel.mainContentState.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val heroState by viewModel.heroState.collectAsStateWithLifecycle()
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val newUpdate by viewModel.newUpdate.collectAsStateWithLifecycle()

    var readyNotified by remember { mutableStateOf(false) }
    val mainReady = !mainState.isLoading || mainState.gridError != null
    LaunchedEffect(mainReady, categoriesState.isLoading) {
        if (mainReady && !categoriesState.isLoading && !readyNotified) {
            readyNotified = true
            onHomeContentReady()
        }
    }

    val providerColor = remember(configState.brandColor) { Color(configState.brandColor) }
    var activeTop200Movie by remember { mutableStateOf<Top200Movie?>(null) }

    val deviceClass = LocalDeviceClass.current
    val maxItems = deviceClass.maxPostersPerRow()
    val continueWatching = remember(mainState.continueWatching, maxItems) { mainState.continueWatching.take(maxItems) }
    val watchlist = remember(mainState.watchlist, maxItems) { mainState.watchlist.take(maxItems) }
    val scope = rememberCoroutineScope()

    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp

    val scrollFraction by remember {
        val hPx = with(density) { (50 * screenHeightDp / 100).dp.toPx() }
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) 1f
            else (gridState.firstVisibleItemScrollOffset / hPx).coerceIn(0f, 1f)
        }
    }

    Scaffold(
        bottomBar = {
            BottomNavBar(
                currentRoute = "home",
                brandColor = providerColor,
                onHomeClick = {
                    scope.launch { gridState.animateScrollToItem(0) }
                },
                onSearchClick = onSearchClick,
                onMyListClick = { onSeeAllCategoryClick("watchlist", null) },
                onSettingsClick = onSettingsClick
            )
        },
        containerColor = Background
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = padding.calculateBottomPadding())
                    .background(Background)
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Background)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LogoLockup(brandColor = providerColor, fontSize = 18.dp)
                        Spacer(Modifier.width(10.dp))
                        ProviderChip(
                            providerName = configState.currentProviderId,
                            brandColor = providerColor,
                            fontSize = 11.dp,
                            compact = true
                        )
                        Spacer(Modifier.weight(1f))
                        SearchAction(
                            brandColor = providerColor,
                            onClick = onSearchClick,
                            compact = true
                        )
                    }
                }

                val pullRefreshState = rememberPullToRefreshState()
                PullToRefreshBox(
                    state = pullRefreshState,
                    isRefreshing = mainState.isLoading,
                    onRefresh = { viewModel.retryGrid() },
                    modifier = Modifier.weight(1f)
                ) {
                    LazyColumn(
                        state = gridState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "hero", contentType = "hero") {
                            if (heroState.top200Banners.isNotEmpty()) {
                                PhoneHeroSection(
                                    items = heroState.top200Banners,
                                    brandColor = providerColor,
                                    onItemClick = { movie -> onSearchQueryClick(movie.title) },
                                    onActiveMovieChange = { activeTop200Movie = it },
                                    scrollFraction = { scrollFraction },
                                    screenHeightDp = screenHeightDp.toFloat()
                                )
                            }
                        }

                        if (!configState.isOnline) {
                            item(key = "offline", contentType = "banner") {
                                Box(
                                    modifier = Modifier.fillMaxWidth().background(Color(0xFFE53935)).padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("⚠ Немає підключення", color = Color.White, fontSize = 13.sp)
                                }
                            }
                        }

                        if (configState.homeLayout.showContinueWatching && (continueWatching.isNotEmpty() || mainState.isLoading)) {
                            item(key = "continue", contentType = "content_row") {
                                ContentRow("Продовжити перегляд", continueWatching, providerColor, onContinueWatchingClick, isLoading = mainState.isLoading, sharedTransitionScope = sharedTransitionScope, animatedContentScope = animatedContentScope, providerHint = configState.currentProviderId)
                            }
                        }

                        if (configState.homeLayout.showWatchlist && (watchlist.isNotEmpty() || mainState.isLoading)) {
                            item(key = "watchlist", contentType = "content_row") {
                                ContentRow("Мій список", watchlist, providerColor, onMovieClick, isLoading = mainState.isLoading, sharedTransitionScope = sharedTransitionScope, animatedContentScope = animatedContentScope, providerHint = configState.currentProviderId)
                            }
                        }

                        // Render categories for both providers (Dopizna & UAFLIX)
                        categoriesState.providerCategoriesList.forEach { pc ->
                            val movies = pc.movies.take(maxItems)
                            val series = pc.series.take(maxItems)
                            val anime = pc.anime.take(maxItems)
                            val cartoons = pc.cartoons.take(maxItems)

                            if (configState.homeLayout.showMovies && (movies.isNotEmpty() || categoriesState.isLoading)) {
                                item(key = "movies_${pc.providerName}", contentType = "content_row") {
                                    val posterStyle = PosterStyle.forProvider(pc.providerName)
                                    val phoneDims = ProviderSizes.phoneCard(posterStyle)
                                    ContentRow(
                                        "Фільми (${pc.providerName})", movies, providerColor, onMovieClick,
                                        isLoading = categoriesState.isLoading,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedContentScope = animatedContentScope,
                                        providerHint = pc.providerName,
                                        trailingContent = {
                                            Box(
                                                modifier = Modifier
                                                    .width(phoneDims.width)
                                                    .height(phoneDims.height)
                                                    .clip(Shapes.card)
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .clickable { onSeeAllCategoryClick("movies", pc.providerName) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Усі фільми", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(28.dp))
                                            }
                                        }
                                    )
                                }
                            }

                            if (configState.homeLayout.showSeries && (series.isNotEmpty() || categoriesState.isLoading)) {
                                item(key = "series_${pc.providerName}", contentType = "content_row") {
                                    val posterStyle = PosterStyle.forProvider(pc.providerName)
                                    val phoneDims = ProviderSizes.phoneCard(posterStyle)
                                    ContentRow(
                                        "Серіали (${pc.providerName})", series, providerColor, onMovieClick,
                                        isLoading = categoriesState.isLoading,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedContentScope = animatedContentScope,
                                        providerHint = pc.providerName,
                                        trailingContent = {
                                            Box(
                                                modifier = Modifier
                                                    .width(phoneDims.width)
                                                    .height(phoneDims.height)
                                                    .clip(Shapes.card)
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .clickable { onSeeAllCategoryClick("series", pc.providerName) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Усі серіали", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(28.dp))
                                            }
                                        }
                                    )
                                }
                            }

                            if (configState.homeLayout.showAnime && (anime.isNotEmpty() || categoriesState.isLoading)) {
                                item(key = "anime_${pc.providerName}", contentType = "content_row") {
                                    val posterStyle = PosterStyle.forProvider(pc.providerName)
                                    val phoneDims = ProviderSizes.phoneCard(posterStyle)
                                    ContentRow(
                                        "Аніме (${pc.providerName})", anime, providerColor, onMovieClick,
                                        isLoading = categoriesState.isLoading,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedContentScope = animatedContentScope,
                                        providerHint = pc.providerName,
                                        trailingContent = {
                                            Box(
                                                modifier = Modifier
                                                    .width(phoneDims.width)
                                                    .height(phoneDims.height)
                                                    .clip(Shapes.card)
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .clickable { onSeeAllCategoryClick("anime", pc.providerName) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Усе аніме", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(28.dp))
                                            }
                                        }
                                    )
                                }
                            }

                            if (configState.homeLayout.showCartoons && (cartoons.isNotEmpty() || categoriesState.isLoading)) {
                                item(key = "cartoons_${pc.providerName}", contentType = "content_row") {
                                    val posterStyle = PosterStyle.forProvider(pc.providerName)
                                    val phoneDims = ProviderSizes.phoneCard(posterStyle)
                                    ContentRow(
                                        "Мультфільми (${pc.providerName})", cartoons, providerColor, onMovieClick,
                                        isLoading = categoriesState.isLoading,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedContentScope = animatedContentScope,
                                        providerHint = pc.providerName,
                                        trailingContent = {
                                            Box(
                                                modifier = Modifier
                                                    .width(phoneDims.width)
                                                    .height(phoneDims.height)
                                                    .clip(Shapes.card)
                                                    .background(Color.White.copy(alpha = 0.08f))
                                                    .clickable { onSeeAllCategoryClick("cartoons", pc.providerName) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Усі мультфільми", tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(28.dp))
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (!mainState.isLoading && mainState.gridError != null) {
                            item(key = "grid_error", contentType = "error") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.BrokenImage,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.3f),
                                        modifier = Modifier.size(80.dp)
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Text(
                                        text = "Помилка завантаження:\n${mainState.gridError}",
                                        color = Color.White.copy(alpha = 0.6f),
                                        textAlign = TextAlign.Center,
                                        fontSize = 15.sp
                                    )
                                    Spacer(modifier = Modifier.height(32.dp))
                                    Button(
                                        onClick = { viewModel.retryGrid() },
                                        colors = ButtonDefaults.buttonColors(containerColor = providerColor)
                                    ) {
                                        Text("Спробувати знову", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (!mainState.isLoading && mainState.gridError == null && continueWatching.isEmpty() && watchlist.isEmpty()) {
                            item(contentType = "empty") {
                                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = Icons.Outlined.BrokenImage,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.3f),
                                            modifier = Modifier.size(64.dp)
                                )
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Text(
                                            text = "Нічого не знайдено",
                                            color = Color.White.copy(alpha = 0.5f),
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            newUpdate?.let { info ->
                AlertDialog(
                    onDismissRequest = { viewModel.skipUpdate(info.versionCode) },
                    title = { Text("Оновлення ${info.versionName}") },
                    text = { Text(info.changelog) },
                    confirmButton = {
                        Button(
                            onClick = { onUpdateClick() },
                            colors = ButtonDefaults.buttonColors(containerColor = providerColor)
                        ) {
                            Text("Оновити")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.skipUpdate(info.versionCode) }) {
                            Text("Пропустити")
                        }
                    },
                    containerColor = Background,
                    titleContentColor = Color.White,
                    textContentColor = Color.White.copy(alpha = 0.8f)
                )
            }
        }
    }
}
