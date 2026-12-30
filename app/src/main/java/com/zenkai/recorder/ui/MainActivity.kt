package com.zenkai.recorder.ui

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Support
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Support
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zenkai.recorder.App
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Crash
import com.zenkai.recorder.core.Firmware
import com.zenkai.recorder.core.Phone
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.media.Item
import com.zenkai.recorder.rec.BubbleService
import com.zenkai.recorder.rec.CaptureService
import com.zenkai.recorder.rec.Phase
import com.zenkai.recorder.rec.ProjectionActivity
import com.zenkai.recorder.rec.Rec
import com.zenkai.recorder.ui.player.GalleryViewerOverlay
import com.zenkai.recorder.ui.settings.SettingsScreen
import com.zenkai.recorder.ui.shots.ShotsScreen
import com.zenkai.recorder.ui.support.SupportScreen
import com.zenkai.recorder.ui.theme.Blue
import com.zenkai.recorder.ui.theme.RecRed
import com.zenkai.recorder.ui.theme.ZenkaiAccentSubtle
import com.zenkai.recorder.ui.theme.ZenkaiDesignGrid
import com.zenkai.recorder.ui.theme.ZenkaiTheme
import com.zenkai.recorder.ui.theme.balancedCutoutHorizontalPadding
import com.zenkai.recorder.ui.theme.isDark
import com.zenkai.recorder.ui.trim.TrimScreen
import com.zenkai.recorder.ui.videos.VideosScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private object Routes {
    const val MAIN_TABS = "main_tabs"
    const val TRIM = "trim"
    const val VIEWER = "viewer"
}

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.zenkai.recorder.core.LocaleHelper.wrap(newBase))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !Rec.state.value.busy) {
            val wanted = runCatching { App.app.settings.now().icon }.getOrNull()
            if (wanted != null) AppIcon.applyIfChanged(applicationContext, wanted)
        }
    }

    companion object {
        const val ACTION_OPEN = "com.zenkai.recorder.OPEN"
        const val EXTRA_VIDEO = "video"
    }

    /** A file to open, from a notification. */
    private val opening = mutableStateOf<Item?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Clean crossfade rotation across all Android shells (prevents angled dual-layout doubling).
        window.attributes = window.attributes.apply {
            rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
        }
        handle(intent)
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) App.visible = true else if (e == Lifecycle.Event.ON_PAUSE) App.visible = false
        })
        setContent {
            val p = prefs()
            val dark = isDark(p)
            // 360° orientation policy (0°, 90°, 180°, 270° where supported by sensors & Android 16+ sw600dp policy).
            LaunchedEffect(p.uiRotation) {
                requestedOrientation = when (p.uiRotation) {
                    Prefs.UI_ROTATION_FREE -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                    Prefs.UI_ROTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                }
            }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                )
            }
            ZenkaiTheme(p) { Root(fromOutside = opening.value, consumed = { opening.value = null }) }
        }
        Crash.offer(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                Lib.refresh(this@MainActivity)
                // A rate saved on a faster display is clamped to what the current screen supports: notify once.
                launch {
                    val p = App.app.settings.now()
                    val hz = com.zenkai.recorder.rec.engine.Quality.displayHz(this@MainActivity, p)
                    if (p.fps > hz && !p.saidFps) {
                        android.widget.Toast.makeText(this@MainActivity, getString(R.string.fps_lowered, hz, p.fps), android.widget.Toast.LENGTH_LONG).show()
                        App.app.settings.update { it.copy(saidFps = true) }
                    }
                }
                // Once per phone and settings: measure what the encoder really holds, quietly, while nothing records.
                App.app.scope.launch { kotlinx.coroutines.delay(2500); runCatching { com.zenkai.recorder.rec.engine.DeviceTest.run(applicationContext, force = false) } }
                // Files changed elsewhere (a gallery, a file manager, the media store coming up) show here too.
                val again = Runnable { Lib.refresh(this@MainActivity) }
                val watcher = object : android.database.ContentObserver(android.os.Handler(mainLooper)) {
                    override fun onChange(selfChange: Boolean) {
                        window.decorView.removeCallbacks(again)
                        window.decorView.postDelayed(again, 800)
                    }
                }
                runCatching {
                    contentResolver.registerContentObserver(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, watcher)
                    contentResolver.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, watcher)
                }
                try {
                    // A new recording or screenshot appears in the library at once.
                    Rec.state.map { it.lastSaved to it.lastShot }.distinctUntilChanged().collect { Lib.refresh(this@MainActivity) }
                } finally {
                    runCatching { contentResolver.unregisterContentObserver(watcher) }
                    window.decorView.removeCallbacks(again)
                }
            }
        }
        lifecycleScope.launch {
            val p = App.app.settings.now()
            if (p.quickBubble) BubbleService.start(this@MainActivity)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action != ACTION_OPEN) return
        val uri: Uri = i.data ?: return
        val video = i.getBooleanExtra(EXTRA_VIDEO, true)
        val where = when {
            uri.scheme == "file" -> Item.Where.FILE
            android.provider.DocumentsContract.isDocumentUri(this, uri) -> Item.Where.TREE
            else -> Item.Where.STORE
        }
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: ""
        opening.value = Item(uri, name, video, 0, System.currentTimeMillis(), 0, 0, 0, where)
    }
}

@Composable
private fun Root(
    fromOutside: Item?,
    consumed: () -> Unit,
    vm: MainUiViewModel = viewModel(),
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val overlayHost = vm.overlayHost
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.MAIN_TABS
    val pagerState = rememberPagerState(initialPage = vm.initialTab, pageCount = { 4 })
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(pagerState.currentPage) {
        vm.onTabSelected(pagerState.currentPage)
    }

    fun openViewerRoute(item: Item, trim: Boolean = false, outside: Boolean = false) {
        vm.openViewer(ViewerRequest(item, trim, outside))
    }

    LaunchedEffect(fromOutside) {
        if (fromOutside != null) {
            openViewerRoute(fromOutside)
            consumed()
        }
    }

    val p = prefs()
    // Permissions are asked when they are needed: notifications and the microphone at the first recording.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        save { it.copy(welcomed = true) }
        ProjectionActivity.start(ctx, CaptureService.MODE_RECORD)
    }
    var xiaomiTip by remember { mutableStateOf(false) }
    val go = {
        val need = buildList {
            if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED && !p.welcomed) add(Manifest.permission.POST_NOTIFICATIONS)
            if (p.hasAudio && p.needsMic && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED && !p.welcomed) add(Manifest.permission.RECORD_AUDIO)
            if (p.cam && ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED && !p.welcomed) add(Manifest.permission.CAMERA)
        }
        if (need.isNotEmpty()) ask.launch(need.toTypedArray()) else ProjectionActivity.start(ctx, CaptureService.MODE_RECORD)
    }
    // Before the first recording on a phone whose shell stops long work in the background: how to prevent it.
    val phone = Phone
    val record: () -> Unit = { if (phone.found.entry.hard && !p.tipXiaomi) { xiaomiTip = true } else go() }

    LaunchedEffect(Unit) {
        com.zenkai.recorder.update.UpdateManager.checkAutoIfNeeded(ctx)
    }

    val updateState by com.zenkai.recorder.update.UpdateManager.state.collectAsState()
    val hasUpdateBadge = updateState is com.zenkai.recorder.update.UpdateState.UpdateAvailable ||
        updateState is com.zenkai.recorder.update.UpdateState.ReadyToInstall
    val badgedTabs = remember(hasUpdateBadge) { if (hasUpdateBadge) setOf(3) else emptySet() }

    val tabs = remember {
        listOf(
            NavTab(R.string.videos, Icons.Rounded.Videocam, Icons.Outlined.Videocam),
            NavTab(R.string.screenshots, Icons.Rounded.Image, Icons.Outlined.Image),
            NavTab(R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
            NavTab(R.string.support, Icons.Rounded.Support, Icons.Outlined.Support),
        )
    }
    val currentTab = pagerState.currentPage
    val pageProgress = pagerState.currentPage + pagerState.currentPageOffsetFraction
    val viewerOpen = vm.activeViewer != null
    // Do NOT toggle showDock on viewerOpen: GalleryViewerOverlay renders above the entire root UI
    // (including NavigationBar / NavigationRail) so the scrim softly fades nav bars without snapping.
    val showDock = currentRoute == Routes.MAIN_TABS && !(currentTab == 2 && vm.settingsSubOpen) && !overlayHost.hasFullScreen

    BackHandler(
        enabled = currentRoute == Routes.MAIN_TABS &&
            !viewerOpen &&
            !vm.settingsSubOpen &&
            !overlayHost.hasDialog &&
            !overlayHost.hasFullScreen &&
            pagerState.currentPage != 0,
    ) {
        scope.launch { pagerState.animateScrollToPage(0, animationSpec = ZenkaiMotion.TabSpring) }
    }

    CompositionLocalProvider(LocalZenkaiOverlayHost provides overlayHost) {
        if (xiaomiTip) ZenkaiGlassDialog(
            onDismissRequest = { xiaomiTip = false; save { it.copy(tipXiaomi = true) } },
            key = "xiaomi_tip",
            title = { Text(stringResource(R.string.hard_title, phone.found.name)) },
            text = {
                Text(stringResource(R.string.hard_text))
                for (r in phone.found.entry.rows) if (r.kind != Firmware.Kind.POPUP) {
                    if (r.kind == Firmware.Kind.RECENTS) Text(phone.where(ctx, r), style = MaterialTheme.typography.bodySmall)
                    else {
                        TextButton(onClick = { phone.open(ctx, r) }) { Text(phone.title(ctx, r.kind)) }
                        Text(phone.where(ctx, r), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { xiaomiTip = false; save { it.copy(tipXiaomi = true) }; go() }) { Text(stringResource(R.string.xiaomi_go)) } },
        )
        // The last recording was cut off: one piece of advice, for the reason Android gives.
        if (p.killed != 0) {
            val tip = remember(p.killed) { phone.tip(ctx, p.killed - 100) }
            if (tip == null) LaunchedEffect(p.killed) { save { it.copy(killed = 0) } }
            else ZenkaiGlassDialog(
                onDismissRequest = { save { it.copy(killed = 0) } },
                key = "killed_tip_${p.killed}",
                title = { Text(stringResource(R.string.cut_title)) },
                text = { Text(tip) },
                confirmButton = { TextButton(onClick = { save { it.copy(killed = 0) } }) { Text(stringResource(R.string.close)) } },
            )
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(Modifier.fillMaxSize()) {
                // Main app content layer — receives single-source RenderEffect blur (dp->px) synced with Scrim on API 31+.
                Box(
                    Modifier
                        .fillMaxSize()
                        .zenkaiRootBlur(overlayHost.effectiveOverlayProgress),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.MAIN_TABS,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        composable(
                            route = Routes.MAIN_TABS,
                            exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                            popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                        ) {
                            // Single stable Row scaffold + synchronous BoxWithConstraints: HorizontalPager never
                            // changes parent container across portrait <-> landscape switches (zero layout doubling).
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val wide = maxWidth >= 600.dp
                                Row(Modifier.fillMaxSize()) {
                                    if (wide) {
                                        NavigationRail(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier.fillMaxHeight().systemBarsPadding(),
                                        ) {
                                            tabs.forEachIndexed { i, navTab ->
                                                val selected = currentTab == i
                                                NavigationRailItem(
                                                    selected = selected,
                                                    onClick = {
                                                        if (currentTab != i) {
                                                            scope.launch { pagerState.scrollToPage(i) }
                                                        }
                                                    },
                                                    icon = {
                                                        Box {
                                                            Icon(if (selected) navTab.selectedIcon else navTab.unselectedIcon, stringResource(navTab.labelRes), Modifier.size(ZenkaiDesignGrid.IconSize))
                                                            if (i in badgedTabs) {
                                                                Box(
                                                                    Modifier
                                                                        .align(Alignment.TopEnd)
                                                                        .size(7.dp)
                                                                        .background(MaterialTheme.colorScheme.error, CircleShape),
                                                                )
                                                            }
                                                        }
                                                    },
                                                    label = { Text(stringResource(navTab.labelRes), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                                                    alwaysShowLabel = true,
                                                    colors = NavigationRailItemDefaults.colors(
                                                        indicatorColor = ZenkaiAccentSubtle,
                                                        selectedIconColor = MaterialTheme.colorScheme.tertiary,
                                                        selectedTextColor = MaterialTheme.colorScheme.tertiary,
                                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                    Box(Modifier.weight(1f).fillMaxHeight()) {
                                        val renderTabPage: @Composable (Int) -> Unit = { page ->
                                            Box(
                                                Modifier
                                                    .fillMaxSize()
                                                    .balancedCutoutHorizontalPadding(),
                                                contentAlignment = Alignment.TopCenter,
                                            ) {
                                                Box(
                                                    Modifier
                                                        .fillMaxSize()
                                                        .widthIn(max = if (page == 0 || page == 1) 1400.dp else ZenkaiDesignGrid.SettingsMaxWidth),
                                                ) {
                                                    when (page) {
                                                        0 -> VideosScreen(
                                                            onOpen = { item, trim -> openViewerRoute(item, trim) },
                                                            onSettings = {
                                                                scope.launch {
                                                                    if (wide) pagerState.scrollToPage(2)
                                                                    else pagerState.animateScrollToPage(2, animationSpec = ZenkaiMotion.TabSpring)
                                                                }
                                                            },
                                                            onTrimTool = { navController.navigate(Routes.TRIM) { launchSingleTop = true } },
                                                            fab = {},
                                                            wide = wide,
                                                        )
                                                        1 -> ShotsScreen(onOpen = { openViewerRoute(it) }, wide = wide)
                                                        2 -> SettingsScreen(onSubPageChange = { vm.onSettingsSubChanged(it) }, wide = wide)
                                                        else -> SupportScreen(wide = wide)
                                                    }
                                                }
                                            }
                                        }
                                        if (wide) {
                                            // Landscape: smooth FadeThrough (no horizontal slide clipping against NavigationRail).
                                            androidx.compose.animation.AnimatedContent(
                                                targetState = currentTab,
                                                transitionSpec = {
                                                    (fadeIn(tween(210, easing = ZenkaiMotion.EmphasizedDecelerate)) +
                                                        scaleIn(tween(210, easing = ZenkaiMotion.EmphasizedDecelerate), initialScale = 0.985f)) togetherWith
                                                        fadeOut(tween(140, easing = ZenkaiMotion.EmphasizedAccelerate))
                                                },
                                                label = "wideTabFadeThrough",
                                                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                                            ) { page ->
                                                renderTabPage(page)
                                            }
                                        } else {
                                            HorizontalPager(
                                                state = pagerState,
                                                beyondViewportPageCount = 1,
                                                userScrollEnabled = !vm.settingsSubOpen && currentRoute == Routes.MAIN_TABS && !viewerOpen,
                                                modifier = Modifier.fillMaxSize(),
                                            ) { page ->
                                                renderTabPage(page)
                                            }
                                        }
                                        // Independent smooth scale+fade FAB on Videos tab (never clips against NavigationRail).
                                        val fabNavBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = currentTab == 0 && !viewerOpen,
                                            enter = fadeIn(tween(180, easing = ZenkaiMotion.EmphasizedDecelerate)) +
                                                scaleIn(tween(200, easing = ZenkaiMotion.EmphasizedDecelerate), initialScale = 0.80f),
                                            exit = fadeOut(tween(130, easing = ZenkaiMotion.EmphasizedAccelerate)) +
                                                scaleOut(tween(140, easing = ZenkaiMotion.EmphasizedAccelerate), targetScale = 0.80f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .balancedCutoutHorizontalPadding()
                                                .padding(end = if (wide) 20.dp else 16.dp, bottom = if (wide) 20.dp else fabNavBottom + 94.dp),
                                        ) {
                                            RecordFab(onRecord = record)
                                        }
                                        if (!wide && showDock) {
                                            FloatingGlassNavBar(
                                                tabs = tabs,
                                                selectedTab = currentTab,
                                                pageProgress = pageProgress,
                                                onTapTab = { next ->
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(next, animationSpec = ZenkaiMotion.TabSpring)
                                                    }
                                                },
                                                onScrubProgress = { target ->
                                                    val nearest = kotlin.math.round(target).toInt().coerceIn(0, tabs.lastIndex)
                                                    val frac = (target - nearest).coerceIn(-0.5f, 0.5f)
                                                    scope.launch { pagerState.scrollToPage(nearest, frac) }
                                                },
                                                onScrubEnd = { nearest ->
                                                    scope.launch {
                                                        pagerState.animateScrollToPage(nearest, animationSpec = ZenkaiMotion.TabSpring)
                                                    }
                                                },
                                                modifier = Modifier.align(Alignment.BottomCenter),
                                                badgedTabs = badgedTabs,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        composable(
                            route = Routes.TRIM,
                            enterTransition = { ZenkaiMotion.nestedEnter(isRtl) },
                            exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                            popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                            popExitTransition = { ZenkaiMotion.nestedPopExit(isRtl) },
                        ) {
                            var trimBackProgress by remember { mutableFloatStateOf(0f) }
                            PredictiveBackHandler(enabled = !overlayHost.hasDialog && !overlayHost.hasFullScreen && !viewerOpen) { progress ->
                                try {
                                    progress.collect { backEvent ->
                                        trimBackProgress = backEvent.progress.coerceIn(0f, 1f)
                                    }
                                    trimBackProgress = 0f
                                    navController.popBackStack(Routes.TRIM, inclusive = true)
                                } catch (_: CancellationException) {
                                    trimBackProgress = 0f
                                }
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val dir = if (isRtl) -1f else 1f
                                        translationX = size.width * 0.12f * trimBackProgress * dir
                                        val s = 1f - 0.03f * trimBackProgress
                                        scaleX = s
                                        scaleY = s
                                    }
                                    .background(MaterialTheme.colorScheme.background)
                                    .balancedCutoutHorizontalPadding(),
                            ) {
                                TrimScreen(
                                    onTrim = { item, outside -> openViewerRoute(item, trim = true, outside = outside) },
                                    onBack = { navController.popBackStack(Routes.TRIM, inclusive = true) },
                                )
                            }
                        }
                    }

                    // Gallery-style shared-bounds viewer overlay: keeps the library alive beneath
                    // for smooth card-to-fullscreen transitions, swipe-down dismiss, and Predictive Back.
                    vm.activeViewer?.let { req ->
                        GalleryViewerOverlay(
                            request = req,
                            playerHolder = vm.playerHolder,
                            onPausePlayback = { vm.pauseViewer() },
                            onDismissComplete = { uri -> vm.closeViewer(expectedUri = uri) },
                        )
                    }
                }

                // Root overlay host: all ZenkaiGlassDialogs, ZenkaiBottomSheets, and full-screen overlays.
                ZenkaiOverlayHost(overlayHost)
            }
        }
    }
}

/** Record button isolated inside VideosScreen; turns red with a stop square while recording. */
@Composable
private fun RecordFab(onRecord: () -> Unit) {
    val ctx = LocalContext.current
    val s by Rec.state.collectAsState()
    val live = s.recording || s.phase == Phase.COUNTDOWN || s.phase == Phase.STARTING
    val color by animateColorAsState(
        targetValue = if (live) RecRed else Blue,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fab",
    )
    val desc = stringResource(if (live) R.string.stop else R.string.record)
    FloatingActionButton(
        onClick = {
            when {
                live -> CaptureService.send(ctx, CaptureService.ACTION_STOP)
                !s.busy -> onRecord()
            }
        },
        shape = CircleShape,
        containerColor = color,
        contentColor = Color.White,
        modifier = Modifier.size(60.dp).semantics { contentDescription = desc },
    ) {
        when {
            s.phase == Phase.COUNTDOWN -> Text(s.countdown.toString(), style = MaterialTheme.typography.titleLarge)
            s.finalizing || s.phase == Phase.STARTING || s.phase == Phase.RECOVERING || s.phase == Phase.SHOOTING -> CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
            live -> Icon(Icons.Rounded.Stop, null, Modifier.size(30.dp))
            else -> Icon(Icons.Rounded.Videocam, null, Modifier.size(28.dp))
        }
    }
}
