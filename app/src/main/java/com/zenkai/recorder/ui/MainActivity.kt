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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
import com.zenkai.recorder.ui.settings.SettingsSubScreen
import com.zenkai.recorder.ui.shots.ShotsScreen
import com.zenkai.recorder.ui.support.DiagnosticsScreen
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private object Routes {
    const val MAIN_TABS = "main_tabs"
    const val TRIM = "trim"
    const val DIAGNOSTICS = "diagnostics"
    const val SETTINGS_SUB = "settings/{page}"
    fun settingsSub(page: Int) = "settings/$page"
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
        // Jumpcut rotation waits for the new orientation frame and swaps in 1 vsync with zero ghosting/doubling.
        window.attributes = window.attributes.apply {
            rotationAnimation = android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_JUMPCUT
        }
        handle(intent)
        lifecycle.addObserver(LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) App.visible = true else if (e == Lifecycle.Event.ON_PAUSE) App.visible = false
        })
        setContent {
            val p = prefs()
            val dark = isDark(p)
            // Two-state Auto-rotate policy: ON follows device sensor; OFF keeps current orientation (system rotation button stays available).
            LaunchedEffect(p.uiAutoRotate) {
                requestedOrientation = if (p.uiAutoRotate) {
                    ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_LOCKED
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
        com.zenkai.recorder.update.UpdateManager.hydrateLocalState(ctx)
    }
    var pendingCrash by remember { mutableStateOf(Crash.consumePending(ctx)) }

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
    val subScreenOpen = currentRoute != Routes.MAIN_TABS
    val mainScrimAlpha by animateFloatAsState(
        targetValue = if (subScreenOpen) ZenkaiMotion.PAGE_SCRIM_ALPHA else 0f,
        animationSpec = tween(
            durationMillis = if (subScreenOpen) ZenkaiMotion.PAGE_ENTER_MS else ZenkaiMotion.PAGE_EXIT_MS,
            easing = ZenkaiMotion.PushEasing,
        ),
        label = "mainScrim",
    )

    fun pushFromMain(route: String) {
        if (navController.currentBackStackEntry?.destination?.route == Routes.MAIN_TABS) {
            navController.navigate(route) { launchSingleTop = true }
        }
    }

    fun popSubScreen(expectedRoute: String) {
        if (navController.currentBackStackEntry?.destination?.route == expectedRoute) {
            navController.popBackStack()
        }
    }

    BackHandler(
        enabled = currentRoute == Routes.MAIN_TABS &&
            !viewerOpen &&
            !overlayHost.hasDialog &&
            !overlayHost.hasFullScreen &&
            pagerState.currentPage != 0,
    ) {
        scope.launch { pagerState.animateScrollToPage(0, animationSpec = ZenkaiMotion.TabSpring) }
    }

    CompositionLocalProvider(LocalZenkaiOverlayHost provides overlayHost) {
        pendingCrash?.let { crashText ->
            ZenkaiGlassDialog(
                onDismissRequest = { pendingCrash = null },
                key = "crash_offer",
                title = { Text(stringResource(R.string.crash_title)) },
                text = { Text(stringResource(R.string.crash_text)) },
                confirmButton = {
                    TextButton(onClick = {
                        pendingCrash = null
                        openIntent(
                            ctx,
                            Intent.createChooser(
                                Intent(Intent.ACTION_SEND)
                                    .setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "Zenkai crash")
                                    .putExtra(Intent.EXTRA_TEXT, crashText),
                                null,
                            ),
                        )
                    }) { Text(stringResource(R.string.crash_send)) }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCrash = null }) { Text(stringResource(R.string.close)) }
                },
            )
        }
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
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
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
                        enterTransition = { ZenkaiMotion.nestedEnter(isRtl) },
                        exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                        popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                        popExitTransition = { ZenkaiMotion.nestedPopExit(isRtl) },
                    ) {
                        composable(
                            route = Routes.MAIN_TABS,
                            enterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                            exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                            popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                            popExitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                        ) {
                            // Synchronous width check from LocalConfiguration: switches NavigationBar <-> NavigationRail
                            // in the exact same composition pass as onConfigurationChanged (zero dual-layout frame).
                            val wide = LocalConfiguration.current.screenWidthDp >= 600
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .drawWithContent {
                                        drawContent()
                                        if (mainScrimAlpha > 0.001f) {
                                            drawRect(Color.Black.copy(alpha = mainScrimAlpha))
                                        }
                                    },
                            ) {
                                Row(Modifier.fillMaxSize()) {
                                    if (wide) {
                                        NavigationRail(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            windowInsets = WindowInsets.safeDrawing.only(
                                                WindowInsetsSides.Vertical + WindowInsetsSides.Start,
                                            ),
                                            modifier = Modifier.fillMaxHeight(),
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
                                                    .then(if (!wide) Modifier.balancedCutoutHorizontalPadding() else Modifier),
                                                contentAlignment = Alignment.TopCenter,
                                            ) {
                                                Box(
                                                    Modifier
                                                        .widthIn(max = if (page == 0 || page == 1) 1400.dp else ZenkaiDesignGrid.SettingsMaxWidth)
                                                        .fillMaxSize(),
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
                                                            onTrimTool = { pushFromMain(Routes.TRIM) },
                                                            fab = {},
                                                            wide = wide,
                                                        )
                                                        1 -> ShotsScreen(onOpen = { openViewerRoute(it) }, wide = wide)
                                                        2 -> SettingsScreen(
                                                            onOpenSection = { section -> pushFromMain(Routes.settingsSub(section)) },
                                                            wide = wide,
                                                        )
                                                        else -> SupportScreen(
                                                            onOpenDiagnostics = { pushFromMain(Routes.DIAGNOSTICS) },
                                                            wide = wide,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        // One shared HorizontalPager across portrait and landscape (beyondViewportPageCount = 3)
                                        // preserves all 4 tabs and scroll states across rotation with zero duplicate nav state.
                                        HorizontalPager(
                                            state = pagerState,
                                            beyondViewportPageCount = 3,
                                            userScrollEnabled = currentRoute == Routes.MAIN_TABS && !viewerOpen,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (wide) {
                                                        Modifier.windowInsetsPadding(
                                                            WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom),
                                                        )
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                        ) { page ->
                                            renderTabPage(page)
                                        }
                                        // Independent smooth scale+fade FAB on Videos tab (never clips against NavigationRail or 3-button nav bar).
                                        val fabNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = currentTab == 0 && !viewerOpen,
                                            enter = fadeIn(tween(180, easing = ZenkaiMotion.EmphasizedDecelerate)) +
                                                scaleIn(tween(200, easing = ZenkaiMotion.EmphasizedDecelerate), initialScale = 0.80f),
                                            exit = fadeOut(tween(130, easing = ZenkaiMotion.EmphasizedAccelerate)) +
                                                scaleOut(tween(140, easing = ZenkaiMotion.EmphasizedAccelerate), targetScale = 0.80f),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .then(
                                                    if (wide) {
                                                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom))
                                                    } else {
                                                        Modifier.balancedCutoutHorizontalPadding()
                                                    },
                                                )
                                                .padding(end = if (wide) 20.dp else 16.dp, bottom = if (wide) 20.dp else fabNavBottom + 94.dp),
                                        ) {
                                            RecordFab(onRecord = record)
                                        }
                                        // FloatingGlassNavBar stays permanently mounted inside MAIN_TABS in portrait:
                                        // never snaps away when opening nested sub-screens or the gallery viewer; instead it
                                        // slides -25% left and darkens under the scrim as one unified piece with the tab.
                                        if (!wide) {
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
                            NestedSubScreenSurface {
                                TrimScreen(
                                    onTrim = { item, outside -> openViewerRoute(item, trim = true, outside = outside) },
                                    onBack = { popSubScreen(Routes.TRIM) },
                                )
                            }
                        }

                        composable(
                            route = Routes.DIAGNOSTICS,
                            enterTransition = { ZenkaiMotion.nestedEnter(isRtl) },
                            exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                            popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                            popExitTransition = { ZenkaiMotion.nestedPopExit(isRtl) },
                        ) {
                            NestedSubScreenSurface {
                                DiagnosticsScreen(
                                    onClose = { popSubScreen(Routes.DIAGNOSTICS) },
                                )
                            }
                        }

                        composable(
                            route = Routes.SETTINGS_SUB,
                            arguments = listOf(navArgument("page") { type = NavType.IntType }),
                            enterTransition = { ZenkaiMotion.nestedEnter(isRtl) },
                            exitTransition = { ZenkaiMotion.parentParallaxExit(isRtl) },
                            popEnterTransition = { ZenkaiMotion.parentParallaxPopEnter(isRtl) },
                            popExitTransition = { ZenkaiMotion.nestedPopExit(isRtl) },
                        ) { entry ->
                            val page = entry.arguments?.getInt("page") ?: 0
                            NestedSubScreenSurface {
                                SettingsSubScreen(
                                    page = page,
                                    onBack = { popSubScreen(Routes.SETTINGS_SUB) },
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

/**
 * 100% opaque edge-to-edge container for all nested NavHost sub-screens (Diagnostics, Trim, Settings sub-pages).
 * Guarantees alpha = 1f, elevated leading edge shadow, and safe horizontal insets (cutout + 3-button nav bar).
 */
@Composable
private fun NestedSubScreenSurface(
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize().zIndex(10f),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        shadowElevation = 12.dp,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            content()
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
