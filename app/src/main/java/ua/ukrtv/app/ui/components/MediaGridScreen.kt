package ua.ukrtv.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import ua.ukrtv.app.domain.model.Movie
import ua.ukrtv.app.ui.home.components.HomeBackground
import ua.ukrtv.app.ui.theme.*
import ua.ukrtv.app.util.DeviceClass

private fun isWidePosterProvider(provider: String?, pageUrl: String? = null): Boolean {
    val p = provider?.uppercase()
    if (p != null && (p.contains("UAFLIX") || p.contains("UAFIX"))) return true
    val url = pageUrl?.lowercase() ?: return false
    return url.contains("uafix.net") || url.contains("uaflix")
}

private fun mediaGridSpan(index: Int, maxLineSpan: Int, wideCards: Boolean): GridItemSpan {
    val columns = maxLineSpan.coerceAtLeast(1)
    if (columns < 2) return GridItemSpan(1)
    if (wideCards) {
        // Wide posters (e.g. UAFLIX 16:9): featured item takes a full row, rest fill normally.
        return if (index % 7 == 0) GridItemSpan(columns) else GridItemSpan(1)
    }
    if (columns < 3) return GridItemSpan(1)
    // Portrait posters: featured spans 2 cols at a matching row height.
    return if (index % 7 == 0) GridItemSpan(2) else GridItemSpan(1)
}

private fun isFeaturedMediaIndex(index: Int, wideCards: Boolean): Boolean {
    // Must match mediaGridSpan's period. Column-count guards are handled at span time.
    return index % 7 == 0
}

@Composable
fun MediaGridScreen(
    title: String,
    items: List<Movie>,
    isLoading: Boolean,
    error: String?,
    brandColor: Color,
    onMovieClick: (Movie) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    isLoadingMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null
) {
    val formFactor = LocalFormFactor.current
    if (formFactor == FormFactor.TV) {
        TvMediaGridScreen(title, items, isLoading, error, brandColor, onMovieClick, onBack, onRetry, isLoadingMore, onLoadMore)
    } else {
        PhoneMediaGridScreen(title, items, isLoading, error, brandColor, onMovieClick, onBack, onRetry)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvMediaGridScreen(
    title: String,
    items: List<Movie>,
    isLoading: Boolean,
    error: String?,
    brandColor: Color,
    onMovieClick: (Movie) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    isLoadingMore: Boolean,
    onLoadMore: (() -> Unit)?
) {
    val deviceClass = LocalDeviceClass.current
    val gridFocusRequester = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var focusedMovie by remember { mutableStateOf<Movie?>(null) }

    // Lazy pagination: fetch more when the focus/viewport approaches the end of loaded items.
    LaunchedEffect(items.size, onLoadMore) {
        if (onLoadMore == null) return@LaunchedEffect
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { lastVisible ->
                if (items.isNotEmpty() && lastVisible >= items.size - 12) onLoadMore()
            }
    }

    var entranceTrigger by remember { mutableStateOf(0L) }
    LaunchedEffect(isLoading) {
        if (!isLoading) {
            entranceTrigger = System.currentTimeMillis()
            withFrameNanos { }
            gridFocusRequester.restoreFocus(maxAttempts = 15, initialDelayFrames = 3)
        }
    }

    val scrollFraction by remember {
        derivedStateOf {
            if (gridState.firstVisibleItemIndex > 0) 1f
            else (gridState.firstVisibleItemScrollOffset / 200f).coerceIn(0f, 1f)
        }
    }

    HomeBackground(
        brandColor = brandColor,
        focusedColor = brandColor,
        scrollFraction = { scrollFraction },
        modifier = Modifier.fillMaxSize()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onBack,
                    shape = ClickableSurfaceDefaults.shape(if (deviceClass == DeviceClass.HIGH) CircleShape else RoundedCornerShape(8.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.05f),
                        focusedContainerColor = Color.White,
                        contentColor = Color.White,
                        focusedContentColor = Color.Black
                    ),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = if (deviceClass == DeviceClass.HIGH) 26.sp else 24.sp,
                    fontWeight = FontWeight.Bold
                )
                if (!isLoading) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "(${items.size})",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 16.sp
                    )
                }
            }

            // YouTV-style info line: shows the currently focused grid item.
            GridFocusInfoPanel(movie = focusedMovie, brandColor = brandColor)

            val wideCards = items.firstOrNull()?.let { isWidePosterProvider(it.provider, it.pageUrl) } == true
            LazyVerticalGrid(
                state = gridState,
                columns = if (wideCards) GridCells.Adaptive(240.dp) else GridCells.Adaptive(180.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 48.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(gridFocusRequester)
            ) {
                if (!isLoading && error != null && items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 80.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = error, color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
                            Spacer(modifier = Modifier.height(16.dp))
                            androidx.tv.material3.Button(onClick = onRetry) { Text("Повторити") }
                        }
                    }
                }
                itemsIndexed(
                    items,
                    key = { _, movie -> movie.id },
                    span = { index, _ -> mediaGridSpan(index, this.maxLineSpan, wideCards) },
                    contentType = { _, _ -> "movie" }
                ) { index, movie ->
                    val featured = isFeaturedMediaIndex(index, wideCards)
                    CompactMediaCard(
                        movie,
                        { onMovieClick(movie) },
                        index,
                        entranceTrigger,
                        deviceClass,
                        gridState,
                        featured = featured,
                        onFocused = { focusedMovie = it }
                    )
                }
                if (isLoadingMore) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "loading_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = brandColor, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CompactMediaCard(
    movie: Movie,
    onClick: () -> Unit,
    entranceIndex: Int,
    entranceTrigger: Long,
    deviceClass: DeviceClass,
    gridState: LazyGridState,
    featured: Boolean = false,
    onFocused: ((Movie) -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val isMediatek = LocalIsMediatek.current

    LaunchedEffect(isFocused) {
        if (isFocused) onFocused?.invoke(movie)
    }

    var itemVisible by remember(entranceTrigger, entranceIndex) { mutableStateOf(deviceClass == DeviceClass.LOW) }
    LaunchedEffect(entranceTrigger, entranceIndex) {
        if (deviceClass != DeviceClass.LOW) {
            val isInitialVisible = entranceIndex <= gridState.layoutInfo.visibleItemsInfo.size
            if (!isInitialVisible) { itemVisible = true; return@LaunchedEffect }
            itemVisible = true
        }
    }
    
    val entranceAlpha by animateFloatAsState(if (itemVisible) 1f else 0f, tween(200))
    val entranceScale by animateFloatAsState(if (itemVisible) 1f else 0.95f, spring(0.7f, 300f))
    val focusScale = if (isFocused) 1.05f else 1f

    val wideCard = isWidePosterProvider(movie.provider, movie.pageUrl)
    val (gridW, gridH) = when {
        wideCard && featured && deviceClass == DeviceClass.HIGH -> 1280 to 720
        wideCard && featured -> 720 to 405
        wideCard && deviceClass == DeviceClass.HIGH -> 640 to 360
        wideCard -> 320 to 180
        featured && deviceClass == DeviceClass.HIGH -> 720 to 540
        featured -> 360 to 270
        deviceClass == DeviceClass.HIGH -> 360 to 540
        else -> 180 to 270
    }
    // UAFLIX posters are wide (16:9). Portrait providers keep 2:3, with a larger 4:3 featured tile.
    val aspect = when {
        wideCard -> 16f / 9f
        featured -> 4f / 3f
        else -> 2f / 3f
    }
    val titleLines = if (featured) 1 else 2
    val titleSize = if (featured) 15.sp else 12.sp
    
    Column(modifier = Modifier.graphicsLayer {
        val s = entranceScale * focusScale
        scaleX = s; scaleY = s; alpha = entranceAlpha
    }) {
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(if (featured) 10.dp else 8.dp)),
            modifier = Modifier.aspectRatio(aspect).fillMaxWidth()
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(movie.poster).size(gridW, gridH).deviceImage(deviceClass, isMediatek).build(),
                    contentDescription = movie.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(if (featured) 10.dp else 8.dp)),
                    placeholder = PlaceholderDark
                )
                if (featured) {
                    // Soft bottom scrim so the featured title reads over bright posters.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .align(Alignment.BottomStart)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                                )
                            )
                    )
                    val meta = buildList {
                        movie.year?.let { add(it.toString()) }
                        movie.rating?.let { add("★ $it") }
                    }.joinToString("  •  ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                        )
                    }
                }
                movie.provider?.let { p ->
                    val pColor = when (p) {
                        "Dopizna" -> Color(0xFF7C4DFF)
                        else -> Color(0xFF4ECDC4)
                    }
                    Box(modifier = Modifier.align(Alignment.TopEnd).padding(if (featured) 8.dp else 4.dp).background(pColor.copy(0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp)) {
                        Text(p.uppercase(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text(
            movie.title,
            color = Color.White.copy(0.88f),
            fontSize = titleSize,
            fontWeight = if (featured) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun GridFocusInfoPanel(movie: Movie?, brandColor: Color) {
    // Fixed height so the grid does not jump when focus info appears/disappears.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        if (movie != null) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = movie.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val meta = buildList {
                        movie.year?.let { add(it.toString()) }
                        movie.contentType?.let { add(it) }
                        movie.rating?.let { add("★ $it") }
                    }.joinToString("  •  ")
                    if (meta.isNotEmpty()) {
                        Spacer(Modifier.width(10.dp))
                        Text(text = meta, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp, maxLines = 1)
                    }
                }
                movie.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = desc,
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneMediaGridScreen(
    title: String,
    items: List<Movie>,
    isLoading: Boolean,
    error: String?,
    brandColor: Color,
    onMovieClick: (Movie) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(Background)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF0A0A0A)).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = Color.White) }
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (!isLoading) Text(" (${items.size})", color = Color.White.copy(0.5f), fontSize = 14.sp)
        }
        if (isLoading) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = brandColor) }
        } else if (error != null && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error, color = Color.White.copy(0.6f))
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.Button(onClick = onRetry) { Text("Повторити") }
                }
            }
        } else {
            val wideCards = items.firstOrNull()?.let { isWidePosterProvider(it.provider, it.pageUrl) } == true
            LazyVerticalGrid(
                columns = if (wideCards) GridCells.Adaptive(160.dp) else GridCells.Fixed(PhoneGridDefaults.columns),
                horizontalArrangement = Arrangement.spacedBy(PhoneGridDefaults.columnSpacing),
                verticalArrangement = Arrangement.spacedBy(PhoneGridDefaults.rowSpacing),
                contentPadding = PaddingValues(12.dp)
            ) {
                itemsIndexed(
                    items,
                    key = { _, movie -> movie.id },
                    span = { index, _ -> mediaGridSpan(index, this.maxLineSpan, wideCards) }
                ) { index, movie ->
                    val featured = isFeaturedMediaIndex(index, wideCards)
                    val wideCard = isWidePosterProvider(movie.provider, movie.pageUrl)
                    Column(Modifier.fillMaxWidth().clickable { onMovieClick(movie) }) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(
                                    when {
                                        wideCard -> 16f / 9f
                                        featured -> 4f / 3f
                                        else -> 2f / 3f
                                    }
                                )
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF141414))
                        ) {
                            AsyncImage(
                                model = movie.poster,
                                contentDescription = movie.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (featured) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(56.dp)
                                        .align(Alignment.BottomStart)
                                        .background(
                                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))
                                            )
                                        )
                                )
                            }
                        }
                        Text(
                            movie.title,
                            color = Color.White.copy(0.88f),
                            fontSize = if (featured) 14.sp else 12.sp,
                            fontWeight = if (featured) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 2,
                            minLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
