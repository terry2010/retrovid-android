package com.terry2010.retrovid.ui

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.SubtitleSource
import kotlinx.coroutines.launch

@Composable
private fun SystemBarsAppearance(themeSetting: String) {
    val dark =
        when (themeSetting) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
    val view = LocalView.current
    SideEffect {
        val activity =
            generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
                .filterIsInstance<Activity>()
                .firstOrNull() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainTopBar(
    container: AppContainer,
    lang: String,
    tab: String,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val settings by container.settingsRepo.state.collectAsState()
    val barColors =
        TopAppBarDefaults.topAppBarColors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onBackground,
            actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    when (tab) {
        "home" -> {
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = barColors,
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier =
                                Modifier
                                    .size(30.dp)
                                    .shadow(
                                        elevation = 5.dp,
                                        shape = RoundedCornerShape(9.dp),
                                        clip = false,
                                        ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                        spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                    ).clip(RoundedCornerShape(9.dp))
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(
                                                androidx.compose.ui.graphics.lerp(
                                                    MaterialTheme.colorScheme.primary,
                                                    androidx.compose.ui.graphics.Color.White,
                                                    0.28f,
                                                ),
                                                MaterialTheme.colorScheme.primary,
                                            ),
                                        ),
                                    ).border(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.36f), RoundedCornerShape(9.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "RetroVid",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                },
                actions = {
                    Box(modifier = Modifier.widthIn(max = 200.dp).padding(end = 12.dp)) {
                        DropdownSelect(
                            label = tr("settings_default_output"),
                            selectedKey = settings.defaultPreset,
                            options = container.presets.list().map { it.id to (it.meta.name.ifEmpty { it.id }) },
                            compact = true,
                            onSelect = { id ->
                                container.scope.launch {
                                    container.settingsRepo.update { it.copy(defaultPreset = id) }
                                }
                            },
                        )
                    }
                },
            )
        }
        "stream" ->
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = barColors,
                title = { Text(tr("nav_stream"), style = MaterialTheme.typography.titleLarge) },
            )
        else ->
            TopAppBar(
                windowInsets = WindowInsets(0, 0, 0, 0),
                colors = barColors,
                title = { Text(tr("nav_settings"), style = MaterialTheme.typography.titleLarge) },
            )
    }
}

@Composable
fun MainUi(container: AppContainer) {
    val context = LocalContext.current
    val ready by container.ready.collectAsState()
    val settings by container.settingsRepo.state.collectAsState()
    val toast by container.toast.collectAsState()

    LaunchedEffect(toast) {
        val msg = toast ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        container.consumeToast()
    }

    if (!ready) {
        RetroVidTheme(settings.theme) {
            SystemBarsAppearance(settings.theme)
            Box(modifier = Modifier.fillMaxSize()) {
                AppBackdrop(modifier = Modifier.matchParentSize())
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(72.dp)
                                .glass(RoundedCornerShape(22.dp), elevation = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("RetroVid", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(18.dp))
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                }
            }
        }
        return
    }
    val lang =
        I18n.resolveLang(
            settings.language,
            java.util.Locale
                .getDefault()
                .language,
        )

    RetroVidTheme(settings.theme) {
        SystemBarsAppearance(settings.theme)
        var tab by rememberSaveable { mutableStateOf("home") }
        var detailJobId by remember { mutableStateOf<Long?>(null) }
        var testJobId by remember { mutableStateOf<Long?>(null) }
        var presetsOpen by remember { mutableStateOf(false) }
        var logsOpen by remember { mutableStateOf(false) }
        var presetTick by remember { mutableStateOf(0) }
        val pendingSharedUrl by container.pendingSharedUrl.collectAsState()
        LaunchedEffect(pendingSharedUrl) {
            if (pendingSharedUrl != null) {
                tab = "home"
                detailJobId = null
                testJobId = null
                presetsOpen = false
                logsOpen = false
            }
        }

        // One-shot permission prompts.
        val notifLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                container.scope.launch { container.settingsRepo.update { it.copy(notifPrompted = true) } }
            }
        var askedNotif by remember { mutableStateOf(false) }
        LaunchedEffect(ready, settings.notifPrompted) {
            if (!askedNotif && !settings.notifPrompted && Build.VERSION.SDK_INT >= 33) {
                askedNotif = true
                val granted =
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    container.scope.launch { container.settingsRepo.update { it.copy(notifPrompted = true) } }
                }
            }
        }
        val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(ready) {
            if (Build.VERSION.SDK_INT <= 28 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        val videoPicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty()) {
                    container.scope.launch { container.importUris(uris) }
                }
            }
        var subtitleForJob by remember { mutableStateOf<Long?>(null) }
        val subtitlePicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                val jobId = subtitleForJob
                if (uri != null && jobId != null) {
                    container.scope.launch {
                        val path = container.importSubtitleFile(uri)
                        if (path != null) {
                            container.queueController.updateJob(jobId) {
                                it.copy(subtitleSource = SubtitleSource.External(path).encode())
                            }
                        } else {
                            container.showToast(I18n.translate(container.currentLang(), "import_failed", "subtitle"))
                        }
                    }
                }
                subtitleForJob = null
            }
        val presetPicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    container.scope.launch {
                        container.importPresetFile(uri)
                        presetTick++
                    }
                }
            }

        // Pressing Back exits the app at the root tab; MainActivity.onDestroy then
        // stops the streaming server when the activity is finishing.
        BackHandler(enabled = true) {
            when {
                testJobId != null -> testJobId = null
                detailJobId != null -> detailJobId = null
                presetsOpen -> presetsOpen = false
                logsOpen -> logsOpen = false
                tab != "home" -> tab = "home"
                else -> (context as? android.app.Activity)?.finish()
            }
        }

        var rootSize by remember { mutableStateOf(Size.Zero) }
        Box(modifier = Modifier.fillMaxSize().onSizeChanged { rootSize = Size(it.width.toFloat(), it.height.toFloat()) }) {
            CompositionLocalProvider(LocalBackdropRoot provides rootSize) {
                AppBackdrop(modifier = Modifier.matchParentSize())
                Scaffold(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                ) { padding ->
                    Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                        val detail = detailJobId
                        val test = testJobId
                        when {
                            test != null -> {
                                TestConversionScreen(container, lang, test, onBack = { testJobId = null })
                            }
                            detail != null -> {
                                JobDetailScreen(
                                    container,
                                    lang,
                                    detail,
                                    onBack = { detailJobId = null },
                                    onOpenTest = { testJobId = it },
                                    onPickSubtitle = { jobId ->
                                        subtitleForJob = jobId
                                        subtitlePicker.launch(arrayOf("*/*"))
                                    },
                                    onManagePresets = { presetsOpen = true },
                                )
                            }
                            presetsOpen -> {
                                PresetManagerScreen(
                                    container,
                                    lang,
                                    onBack = { presetsOpen = false },
                                    onPickPresetFile = { presetPicker.launch(arrayOf("*/*")) },
                                )
                            }
                            logsOpen -> {
                                LogsScreen(container, lang, onBack = { logsOpen = false })
                            }
                            else -> {
                                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                    val wide = maxWidth >= 840.dp
                                    if (wide) {
                                        Row(modifier = Modifier.fillMaxSize()) {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
                                                        .fillMaxHeight()
                                                        .liquidGlass(RoundedCornerShape(24.dp), elevation = 20.dp),
                                            ) {
                                                NavigationRail(
                                                    modifier = Modifier.fillMaxHeight(),
                                                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                                ) {
                                                    val tabs = listOf("home" to "nav_home", "stream" to "nav_stream", "settings" to "nav_settings")
                                                    for ((id, labelKey) in tabs) {
                                                        val selected = tab == id
                                                        val iconScale by animateFloatAsState(
                                                            targetValue = if (selected) 1.14f else 1f,
                                                            animationSpec =
                                                                spring(
                                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                                    stiffness = Spring.StiffnessMediumLow,
                                                                ),
                                                            label = "rail_icon_scale",
                                                        )
                                                        NavigationRailItem(
                                                            selected = selected,
                                                            onClick = { tab = id },
                                                            colors =
                                                                NavigationRailItemDefaults.colors(
                                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                ),
                                                            icon = {
                                                                Icon(
                                                                    when (id) {
                                                                        "home" -> Icons.Outlined.VideoLibrary
                                                                        "stream" -> Icons.Outlined.WifiTethering
                                                                        else -> Icons.Outlined.Settings
                                                                    },
                                                                    contentDescription = null,
                                                                    modifier =
                                                                        Modifier.graphicsLayer {
                                                                            scaleX = iconScale
                                                                            scaleY = iconScale
                                                                        },
                                                                )
                                                            },
                                                            label = { Text(I18n.translate(lang, labelKey)) },
                                                        )
                                                    }
                                                }
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                if (tab != "home") MainTopBar(container, lang, tab)
                                                AnimatedTabContent(
                                                    container = container,
                                                    lang = lang,
                                                    tab = tab,
                                                    presetTick = presetTick,
                                                    onOpenDetail = { detailJobId = it },
                                                    onOpenTest = { testJobId = it },
                                                    onOpenPresets = { presetsOpen = true },
                                                    onOpenLogs = { logsOpen = true },
                                                    onPickFiles = { videoPicker.launch(arrayOf("*/*")) },
                                                    onPickPreset = { presetPicker.launch(arrayOf("*/*")) },
                                                )
                                            }
                                        }
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            Column(modifier = Modifier.fillMaxSize()) {
                                                if (tab != "home") MainTopBar(container, lang, tab)
                                                Box(modifier = Modifier.weight(1f)) {
                                                    AnimatedTabContent(
                                                        container = container,
                                                        lang = lang,
                                                        tab = tab,
                                                        presetTick = presetTick,
                                                        onOpenDetail = { detailJobId = it },
                                                        onOpenTest = { testJobId = it },
                                                        onOpenPresets = { presetsOpen = true },
                                                        onOpenLogs = { logsOpen = true },
                                                        onPickFiles = { videoPicker.launch(arrayOf("*/*")) },
                                                        onPickPreset = { presetPicker.launch(arrayOf("*/*")) },
                                                    )
                                                }
                                            }
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                                        .liquidGlass(RoundedCornerShape(30.dp), elevation = 26.dp),
                                            ) {
                                                NavigationBar(
                                                    windowInsets = WindowInsets(0, 0, 0, 0),
                                                    modifier = Modifier.fillMaxWidth().height(72.dp),
                                                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                                    tonalElevation = 0.dp,
                                                ) {
                                                    val tabs = listOf("home" to "nav_home", "stream" to "nav_stream", "settings" to "nav_settings")
                                                    for ((id, labelKey) in tabs) {
                                                        val selected = tab == id
                                                        val iconScale by animateFloatAsState(
                                                            targetValue = if (selected) 1.14f else 1f,
                                                            animationSpec =
                                                                spring(
                                                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                                                    stiffness = Spring.StiffnessMediumLow,
                                                                ),
                                                            label = "tab_icon_scale",
                                                        )
                                                        NavigationBarItem(
                                                            selected = selected,
                                                            onClick = { tab = id },
                                                            colors =
                                                                NavigationBarItemDefaults.colors(
                                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                ),
                                                            icon = {
                                                                Icon(
                                                                    when (id) {
                                                                        "home" -> Icons.Outlined.VideoLibrary
                                                                        "stream" -> Icons.Outlined.WifiTethering
                                                                        else -> Icons.Outlined.Settings
                                                                    },
                                                                    contentDescription = null,
                                                                    modifier =
                                                                        Modifier.graphicsLayer {
                                                                            scaleX = iconScale
                                                                            scaleY = iconScale
                                                                        },
                                                                )
                                                            },
                                                            label = { Text(I18n.translate(lang, labelKey)) },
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
                }
            }
        }
        UpdateDialog(container, lang)
    }
}

@Composable
private fun AnimatedTabContent(
    container: AppContainer,
    lang: String,
    tab: String,
    presetTick: Int,
    onOpenDetail: (Long) -> Unit,
    onOpenTest: (Long) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenLogs: () -> Unit,
    onPickFiles: () -> Unit,
    onPickPreset: () -> Unit,
) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = {
            (
                fadeIn(animationSpec = tween(220)) +
                    slideInHorizontally(animationSpec = tween(260)) { it / 14 }
            ).togetherWith(
                fadeOut(animationSpec = tween(140)) +
                    slideOutHorizontally(animationSpec = tween(200)) { -it / 14 },
            )
        },
        label = "main_tab_content",
    ) { current ->
        MainTabContent(
            container = container,
            lang = lang,
            tab = current,
            presetTick = presetTick,
            onOpenDetail = onOpenDetail,
            onOpenTest = onOpenTest,
            onOpenPresets = onOpenPresets,
            onOpenLogs = onOpenLogs,
            onPickFiles = onPickFiles,
            onPickPreset = onPickPreset,
        )
    }
}

@Composable
private fun MainTabContent(
    container: AppContainer,
    lang: String,
    tab: String,
    presetTick: Int,
    onOpenDetail: (Long) -> Unit,
    onOpenTest: (Long) -> Unit,
    onOpenPresets: () -> Unit,
    onOpenLogs: () -> Unit,
    onPickFiles: () -> Unit,
    onPickPreset: () -> Unit,
) {
    when (tab) {
        "home" ->
            HomeScreen(
                container,
                lang,
                onOpenDetail = onOpenDetail,
                onOpenTest = onOpenTest,
                onPickFiles = onPickFiles,
                topBar = { MainTopBar(container, lang, "home") },
            )
        "stream" -> StreamScreen(container, lang, onOpenLogs = onOpenLogs)
        else ->
            SettingsScreen(
                container,
                lang,
                onOpenLogs = onOpenLogs,
                onManagePresets = onOpenPresets,
                onPickPresetFile = onPickPreset,
            )
    }
}
