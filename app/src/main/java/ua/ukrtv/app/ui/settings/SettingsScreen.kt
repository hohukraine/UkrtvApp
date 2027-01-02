package ua.ukrtv.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import ua.ukrtv.app.ui.theme.Background
import ua.ukrtv.app.ui.theme.FormFactor
import ua.ukrtv.app.ui.theme.LocalFormFactor

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: () -> Unit,
    autoCheckUpdate: Boolean = false
) {
    val formFactor = LocalFormFactor.current
    when (formFactor) {
        FormFactor.TV -> TvSettingsScreen(viewModel, onBack, autoCheckUpdate)
        FormFactor.PHONE, FormFactor.TABLET -> PhoneSettingsScreen(viewModel, onBack, autoCheckUpdate)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: () -> Unit,
    autoCheckUpdate: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(autoCheckUpdate) {
        if (autoCheckUpdate) viewModel.checkForUpdates(autoDownload = true)
    }

    val providers = remember { listOf("Dopizna" to "Dopizna", "UAFLIX" to "UAFLIX", "Both" to "Обидва") }
    val homeSections = remember(uiState.homeLayout) {
        listOf(
            "Продовжити перегляд" to uiState.homeLayout.showContinueWatching,
            "Мій список" to uiState.homeLayout.showWatchlist
        )
    }
    val categorySections = remember(uiState.homeLayout) {
        listOf(
            "Фільми" to uiState.homeLayout.showMovies,
            "Серіали" to uiState.homeLayout.showSeries,
            "Аніме" to uiState.homeLayout.showAnime,
            "Мультфільми" to uiState.homeLayout.showCartoons
        )
    }

    val onUpdateClick = remember {
        {
            val state = uiState.updateState
            if (state is UpdateState.Idle || state is UpdateState.UpToDate || state is UpdateState.Error) {
                viewModel.checkForUpdates()
            } else if (state is UpdateState.NewVersionAvailable) {
                viewModel.downloadAndInstallUpdate(state.info)
            } else if (state is UpdateState.PermissionRequired) {
                viewModel.openInstallPermissionSettings()
            } else if (state is UpdateState.ReadyToInstall) {
                viewModel.installUpdate()
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 64.dp)
            .testTag("settings_list"),
        contentPadding = PaddingValues(vertical = 64.dp)
    ) {
        item {
            Text(
                text = "НАЛАШТУВАННЯ",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
                modifier = Modifier.padding(bottom = 24.dp)
            )
        }

        // Update Section
        item {
            Text(
                text = "Оновлення",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Surface(
                onClick = onUpdateClick,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color(0xFF1A1A1A),
                    focusedContainerColor = Color(0xFF3B82F6)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Версія додатка",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Поточна версія: ${ua.ukrtv.app.BuildConfig.VERSION_NAME} (${ua.ukrtv.app.BuildConfig.VERSION_CODE})",
                                color = Color.White.copy(alpha = 0.5f),
                                fontSize = 12.sp
                            )
                        }

                        when (val state = uiState.updateState) {
                            is UpdateState.Idle -> {
                                Text("Перевірити оновлення", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                            is UpdateState.Checking -> {
                                Text("Перевірка...", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                            is UpdateState.NewVersionAvailable -> {
                                Text("Доступна версія ${state.info.versionName} - Натисніть щоб оновити", color = Color(0xFF8AB4F8), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            is UpdateState.UpToDate -> {
                                Text("Оновлень немає", color = Color.Green.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                            is UpdateState.Downloading -> {
                                Text("Завантаження: ${(state.progress * 100).toInt()}%", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                            is UpdateState.ReadyToInstall -> {
                                Text("Готово до встановлення", color = Color(0xFF8AB4F8), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            is UpdateState.PermissionRequired -> {
                                Text("Дозвольте встановлення — натисніть щоб відкрити налаштування", color = Color(0xFFFFA726), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            is UpdateState.Error -> {
                                Text(state.message, color = Color.Red.copy(alpha = 0.7f), fontSize = 14.sp)
                            }
                        }
                    }

                    if (uiState.updateState is UpdateState.NewVersionAvailable) {
                        val info = (uiState.updateState as UpdateState.NewVersionAvailable).info
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Що нового:\n${info.changelog}",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(32.dp)) }

        item {
            Text(
                text = "ДОМАШНЯ СТОРІНКА",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 16.dp)
            )
            Text(
                text = "Провайдер за замовчуванням",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        items(providers.size) { index ->
            val (id, label) = providers[index]
            val isSelected = id == uiState.defaultProvider
            Surface(
                onClick = { viewModel.setDefaultProvider(id) },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) Color(0xFF1E3A5F) else Color(0xFF1A1A1A),
                    focusedContainerColor = Color(0xFF3B82F6),
                    contentColor = if (isSelected) Color(0xFF8AB4F8) else Color(0xFFE1E1E1),
                    focusedContentColor = Color.White
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = label, fontSize = 16.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                    if (isSelected) {
                        Text("✓", color = Color(0xFF8AB4F8), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Секції на головній",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        items(homeSections.size) { index ->
            val (label, enabled) = homeSections[index]
            Surface(
                onClick = {
                    viewModel.setHomeLayout(
                        when (label) {
                            "Продовжити перегляд" -> uiState.homeLayout.copy(showContinueWatching = !enabled)
                            "Мій список" -> uiState.homeLayout.copy(showWatchlist = !enabled)
                            else -> uiState.homeLayout
                        }
                    )
                },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (enabled) Color(0xFF1E3A5F) else Color(0xFF1A1A1A),
                    focusedContainerColor = Color(0xFF3B82F6),
                    contentColor = if (enabled) Color(0xFF8AB4F8) else Color(0xFFE1E1E1),
                    focusedContentColor = Color.White
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = label, fontSize = 16.sp, fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal)
                    Text(
                        text = if (enabled) "✓" else "✗",
                        color = if (enabled) Color(0xFF8AB4F8) else Color.White.copy(alpha = 0.3f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Категорії контенту",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        items(categorySections.size) { index ->
            val (label, enabled) = categorySections[index]
            Surface(
                onClick = {
                    viewModel.setHomeLayout(
                        when (label) {
                            "Фільми" -> uiState.homeLayout.copy(showMovies = !enabled)
                            "Серіали" -> uiState.homeLayout.copy(showSeries = !enabled)
                            "Аніме" -> uiState.homeLayout.copy(showAnime = !enabled)
                            "Мультфільми" -> uiState.homeLayout.copy(showCartoons = !enabled)
                            else -> uiState.homeLayout
                        }
                    )
                },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (enabled) Color(0xFF1E3A5F) else Color(0xFF1A1A1A),
                    focusedContainerColor = Color(0xFF3B82F6),
                    contentColor = if (enabled) Color(0xFF8AB4F8) else Color(0xFFE1E1E1),
                    focusedContentColor = Color.White
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(text = label, fontSize = 16.sp, fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal)
                    Text(
                        text = if (enabled) "✓" else "✗",
                        color = if (enabled) Color(0xFF8AB4F8) else Color.White.copy(alpha = 0.3f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(32.dp))
            Text(
                text = "ЗОВНІШНІЙ ПЛЕЄР",
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 14.sp,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        if (uiState.installedPlayers.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1A1A1A), RoundedCornerShape(12.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Не знайдено зовнішніх плеєрів. Встановіть VLC або Just Player.",
                        fontSize = 14.sp,
                        color = Color(0xFFE1E1E1)
                    )
                }
            }
        } else {
            items(uiState.installedPlayers.size) { index ->
                val player = uiState.installedPlayers[index]
                val isSelected = player.packageName == uiState.externalPlayerPackage
                Surface(
                    onClick = { viewModel.setExternalPlayerPackage(player.packageName) },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSelected) Color(0xFF1E3A5F) else Color(0xFF1A1A1A),
                        focusedContainerColor = Color(0xFF3B82F6),
                        contentColor = if (isSelected) Color(0xFF8AB4F8) else Color(0xFFE1E1E1),
                        focusedContentColor = Color.White
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(text = player.label, fontSize = 16.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                            val features = mutableListOf<String>()
                            if (player.supportsHeaders) features.add("headers")
                            if (player.supportsSubtitles) features.add("субтитли")
                            if (player.supportsResult) features.add("прогрес")
                            if (features.isNotEmpty()) {
                                Text(text = features.joinToString(" · "), fontSize = 11.sp, color = Color.White.copy(alpha = 0.4f))
                            }
                        }
                        if (isSelected) {
                            Text("✓", color = Color(0xFF8AB4F8), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

@Composable
private fun PhoneSettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: () -> Unit,
    autoCheckUpdate: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    LaunchedEffect(autoCheckUpdate) {
        if (autoCheckUpdate) viewModel.checkForUpdates(autoDownload = true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .verticalScroll(scrollState)
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0A0A))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Text("НАЛАШТУВАННЯ", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        }

        Column(modifier = Modifier.padding(16.dp)) {
            // Update Section
            Text("Оновлення", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 8.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val state = uiState.updateState
                        if (state is UpdateState.Idle || state is UpdateState.UpToDate || state is UpdateState.Error) {
                            viewModel.checkForUpdates()
                        } else if (state is UpdateState.NewVersionAvailable) {
                            viewModel.downloadAndInstallUpdate(state.info)
                        } else if (state is UpdateState.PermissionRequired) {
                            viewModel.openInstallPermissionSettings()
                        } else if (state is UpdateState.ReadyToInstall) {
                            viewModel.installUpdate()
                        }
                    }
                    .background(Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                    .padding(14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Версія додатка", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Поточна версія: ${ua.ukrtv.app.BuildConfig.VERSION_NAME} (${ua.ukrtv.app.BuildConfig.VERSION_CODE})", color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
                    }
                    when (val state = uiState.updateState) {
                        is UpdateState.Idle -> Text("Перевірити", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                        is UpdateState.Checking -> Text("Перевірка...", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                        is UpdateState.NewVersionAvailable -> Text("Доступна версія ${state.info.versionName}", color = Color(0xFF8AB4F8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        is UpdateState.UpToDate -> Text("Оновлень немає", color = Color(0xFF4CAF50), fontSize = 13.sp)
                        is UpdateState.Downloading -> Text("Завантаження: ${(state.progress * 100).toInt()}%", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                        is UpdateState.ReadyToInstall -> Text("Готово до встановлення", color = Color(0xFF8AB4F8), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        is UpdateState.PermissionRequired -> Text("Дозвольте встановлення", color = Color(0xFFFFA726), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        is UpdateState.Error -> Text(state.message, color = Color(0xFFE53935), fontSize = 13.sp)
                    }
                }
                if (uiState.updateState is UpdateState.NewVersionAvailable) {
                    val info = (uiState.updateState as UpdateState.NewVersionAvailable).info
                    Spacer(Modifier.height(6.dp))
                    Text("Що нового:\n${info.changelog}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, lineHeight = 14.sp)
                }
            }

            Spacer(Modifier.height(24.dp))

            // Home page layout
            Text("ДОМАШНЯ СТОРІНКА", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 8.dp))

            Text("Провайдер за замовчуванням", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Dopizna" to "Dopizna", "UAFLIX" to "UAFLIX", "Both" to "Обидва").forEach { (id, label) ->
                    val isSelected = id == uiState.defaultProvider
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setDefaultProvider(id) }
                            .background(if (isSelected) Color(0xFF1E3A5F) else Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                            if (isSelected) Text("✓", color = Color(0xFF8AB4F8), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text("Секції на головній", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    "Продовжити перегляд" to uiState.homeLayout.showContinueWatching,
                    "Мій список" to uiState.homeLayout.showWatchlist
                ).forEach { (label, enabled) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.setHomeLayout(
                                    when (label) {
                                        "Продовжити перегляд" -> uiState.homeLayout.copy(showContinueWatching = !enabled)
                                        "Мій список" -> uiState.homeLayout.copy(showWatchlist = !enabled)
                                        else -> uiState.homeLayout
                                    }
                                )
                            }
                            .background(if (enabled) Color(0xFF1E3A5F) else Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal)
                            Text(if (enabled) "✓" else "✗", color = if (enabled) Color(0xFF8AB4F8) else Color.White.copy(alpha = 0.3f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text("Категорії контенту", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, modifier = Modifier.padding(bottom = 6.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    "Фільми" to uiState.homeLayout.showMovies,
                    "Серіали" to uiState.homeLayout.showSeries,
                    "Аніме" to uiState.homeLayout.showAnime,
                    "Мультфільми" to uiState.homeLayout.showCartoons
                ).forEach { (label, enabled) ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.setHomeLayout(
                                    when (label) {
                                        "Фільми" -> uiState.homeLayout.copy(showMovies = !enabled)
                                        "Серіали" -> uiState.homeLayout.copy(showSeries = !enabled)
                                        "Аніме" -> uiState.homeLayout.copy(showAnime = !enabled)
                                        "Мультфільми" -> uiState.homeLayout.copy(showCartoons = !enabled)
                                        else -> uiState.homeLayout
                                    }
                                )
                            }
                            .background(if (enabled) Color(0xFF1E3A5F) else Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, color = Color.White, fontSize = 14.sp, fontWeight = if (enabled) FontWeight.Bold else FontWeight.Normal)
                            Text(if (enabled) "✓" else "✗", color = if (enabled) Color(0xFF8AB4F8) else Color.White.copy(alpha = 0.3f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Text("ЗОВНІШНІЙ ПЛЕЄР", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, letterSpacing = 1.sp, modifier = Modifier.padding(bottom = 8.dp))

            if (uiState.installedPlayers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Не знайдено зовнішніх плеєрів. Встановіть VLC або Just Player.",
                        fontSize = 13.sp,
                        color = Color.White.copy(alpha = 0.5f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    uiState.installedPlayers.forEach { player ->
                        val isSelected = player.packageName == uiState.externalPlayerPackage
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setExternalPlayerPackage(player.packageName) }
                                .background(if (isSelected) Color(0xFF1E3A5F) else Color(0xFF1A1A1D), RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(player.label, color = Color.White, fontSize = 14.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                    val features = mutableListOf<String>()
                                    if (player.supportsHeaders) features.add("headers")
                                    if (player.supportsSubtitles) features.add("субтитли")
                                    if (player.supportsResult) features.add("прогрес")
                                    if (features.isNotEmpty()) {
                                        Text(features.joinToString(" · "), color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp)
                                    }
                                }
                                if (isSelected) Text("✓", color = Color(0xFF8AB4F8), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}
