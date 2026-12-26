package com.zenkai.recorder.ui

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Support
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Support
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.rec.CaptureService
import com.zenkai.recorder.rec.Phase
import com.zenkai.recorder.rec.ProjectionActivity
import com.zenkai.recorder.rec.RecState
import com.zenkai.recorder.ui.settings.SettingsScreen
import com.zenkai.recorder.ui.shots.ShotsScreen
import com.zenkai.recorder.ui.support.SupportScreen
import com.zenkai.recorder.ui.theme.Blue
import com.zenkai.recorder.ui.theme.RecRed
import com.zenkai.recorder.ui.trim.TrimScreen
import com.zenkai.recorder.ui.videos.VideosScreen
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.zenkai.recorder.App
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Crash
import com.zenkai.recorder.media.Item
import com.zenkai.recorder.rec.BubbleService
import com.zenkai.recorder.rec.Rec
import com.zenkai.recorder.ui.player.Viewer
import com.zenkai.recorder.ui.theme.ZenkaiTheme
import com.zenkai.recorder.ui.theme.isDark
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.zenkai.recorder.core.LocaleHelper.wrap(newBase))
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !com.zenkai.recorder.rec.Rec.state.value.busy) {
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
        handle(intent)
        lifecycle.addObserver(androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) App.visible = true else if (e == Lifecycle.Event.ON_PAUSE) App.visible = false
        })
        setContent {
            val p = prefs()
            val dark = isDark(p)
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                )
            }
            ZenkaiTheme(p) { Root(opening.value) { opening.value = null } }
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

/** What the viewer shows: a file, whether trimming opens at once, whether it came from outside the app. */
private data class Open(val item: Item, val trim: Boolean = false, val outside: Boolean = false)

@Composable
private fun Root(fromOutside: Item?, consumed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val overlayHost = remember { ZenkaiOverlayHostState() }
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(initialPage = 0, pageCount = { 4 })
    var open by remember { mutableStateOf<Open?>(null) }
    var trimOpen by rememberSaveable { mutableStateOf(false) }
    var settingsSubOpen by rememberSaveable { mutableStateOf(false) }
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl

    LaunchedEffect(fromOutside) { if (fromOutside != null) { open = Open(fromOutside); consumed() } }
    BackHandler(open == null && !trimOpen && !settingsSubOpen && !overlayHost.hasDialog && !overlayHost.hasFullScreen && pagerState.currentPage != 0) {
        scope.launch { pagerState.animateScrollToPage(0, animationSpec = ZenkaiMotion.TabSpring) }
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
    val phone = com.zenkai.recorder.core.Phone
    val record: () -> Unit = { if (phone.found.entry.hard && !p.tipXiaomi) { xiaomiTip = true } else go() }

    val wide = LocalConfiguration.current.screenWidthDp >= 600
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
    val showDock = !trimOpen && !(currentTab == 2 && settingsSubOpen) && !overlayHost.hasFullScreen

    // Predictive back progress for TrimScreen nested route
    var trimBackProgress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.activity.compose.PredictiveBackHandler(enabled = open == null && trimOpen && !overlayHost.hasDialog && !overlayHost.hasFullScreen) { progress ->
        try {
            progress.collect { backEvent ->
                trimBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            trimBackProgress = 0f
            trimOpen = false
        } catch (_: kotlinx.coroutines.CancellationException) {
            trimBackProgress = 0f
        }
    }

    val rootBlur by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (overlayHost.shouldBlurRoot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ZenkaiMotion.MODAL_BLUR_RADIUS else 0.dp,
        animationSpec = tween(
            durationMillis = if (overlayHost.shouldBlurRoot) ZenkaiMotion.DIALOG_FADE_IN_MS else ZenkaiMotion.DIALOG_FADE_OUT_MS,
            easing = ZenkaiMotion.StandardEasing,
        ),
        label = "rootBlur",
    )

    androidx.compose.runtime.CompositionLocalProvider(LocalZenkaiOverlayHost provides overlayHost) {
        if (xiaomiTip) ZenkaiGlassDialog(
            onDismissRequest = { xiaomiTip = false; save { it.copy(tipXiaomi = true) } },
            title = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.hard_title, phone.found.name)) },
            text = {
                androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.hard_text))
                for (r in phone.found.entry.rows) if (r.kind != com.zenkai.recorder.core.Firmware.Kind.POPUP) {
                    if (r.kind == com.zenkai.recorder.core.Firmware.Kind.RECENTS) androidx.compose.material3.Text(phone.where(ctx, r), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    else {
                        androidx.compose.material3.TextButton(onClick = { phone.open(ctx, r) }) { androidx.compose.material3.Text(phone.title(ctx, r.kind)) }
                        androidx.compose.material3.Text(phone.where(ctx, r), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { xiaomiTip = false; save { it.copy(tipXiaomi = true) }; go() }) { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.xiaomi_go)) } },
        )
        // The last recording was cut off: one piece of advice, for the reason Android gives.
        if (p.killed != 0) {
            val tip = remember(p.killed) { phone.tip(ctx, p.killed - 100) }
            if (tip == null) androidx.compose.runtime.LaunchedEffect(p.killed) { save { it.copy(killed = 0) } }
            else ZenkaiGlassDialog(
                onDismissRequest = { save { it.copy(killed = 0) } },
                title = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.cut_title)) },
                text = { androidx.compose.material3.Text(tip) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { save { it.copy(killed = 0) } }) { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.close)) } },
            )
        }

        val pagerContent: @Composable (Modifier) -> Unit = { m ->
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 3,
                userScrollEnabled = !settingsSubOpen && !trimOpen,
                modifier = m.fillMaxSize(),
            ) { page ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.fillMaxSize().widthIn(max = if (page == 0 || page == 1) 1400.dp else 860.dp)) {
                        when (page) {
                            0 -> VideosScreen(
                                onOpen = { item, trim -> open = Open(item, trim) },
                                onSettings = {
                                    scope.launch {
                                        pagerState.animateScrollToPage(2, animationSpec = ZenkaiMotion.TabSpring)
                                    }
                                },
                                onTrimTool = { trimOpen = true },
                                fab = { RecordFab(onRecord = record) },
                            )
                            1 -> ShotsScreen(onOpen = { open = Open(it) })
                            2 -> SettingsScreen(onSubPageChange = { settingsSubOpen = it })
                            else -> SupportScreen()
                        }
                    }
                }
            }
        }

        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Box(Modifier.fillMaxSize()) {
                // Main app content layer — receives smooth synchronized blur when a dialog or sheet is open on Android 12+.
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (rootBlur > 0.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                Modifier.blur(
                                    rootBlur,
                                    BlurredEdgeTreatment.Unbounded,
                                )
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxHeight().systemBarsPadding(),
                            ) {
                                tabs.forEachIndexed { i, navTab ->
                                    val selected = !trimOpen && currentTab == i
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = {
                                            if (trimOpen) trimOpen = false
                                            if (currentTab != i) {
                                                scope.launch { pagerState.animateScrollToPage(i, animationSpec = ZenkaiMotion.TabSpring) }
                                            }
                                        },
                                        icon = { Icon(if (selected) navTab.selectedIcon else navTab.unselectedIcon, stringResource(navTab.labelRes)) },
                                        label = { Text(stringResource(navTab.labelRes), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall) },
                                        alwaysShowLabel = false,
                                        colors = NavigationRailItemDefaults.colors(
                                            indicatorColor = com.zenkai.recorder.ui.theme.ZenkaiAccentSubtle,
                                            selectedIconColor = MaterialTheme.colorScheme.tertiary,
                                            selectedTextColor = MaterialTheme.colorScheme.tertiary,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        ),
                                    )
                                }
                            }
                            pagerContent(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding())
                        }
                    } else {
                        Box(Modifier.fillMaxSize()) {
                            pagerContent(Modifier.fillMaxSize())
                            if (showDock) {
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
                                )
                            }
                        }
                    }

                    // Nested TrimScreen route with opaque parallax slide + Predictive Back
                    androidx.compose.animation.AnimatedVisibility(
                        visible = trimOpen,
                        enter = ZenkaiMotion.nestedEnter(isRtl),
                        exit = ZenkaiMotion.nestedPopExit(isRtl),
                        modifier = Modifier.fillMaxSize(),
                    ) {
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
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            TrimScreen(
                                onTrim = { item, outside -> open = Open(item, trim = true, outside = outside) },
                                onBack = { trimOpen = false },
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = open,
                        transitionSpec = {
                            (fadeIn(tween(180, easing = ZenkaiMotion.StandardEasing)) +
                                scaleIn(ZenkaiMotion.DialogEnterSpring, initialScale = 0.95f)) togetherWith
                                (fadeOut(tween(140, easing = ZenkaiMotion.EmphasizedAccelerate)) +
                                    scaleOut(tween(140, easing = ZenkaiMotion.EmphasizedAccelerate), targetScale = 0.97f))
                        },
                        label = "viewer",
                    ) { o ->
                        if (o != null) Viewer(o.item, trim = o.trim, outside = o.outside, onClose = { open = null })
                    }
                }

                // Root overlay host: all ZenkaiGlassDialogs + full-screen nested overlays (zero system Dialog).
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
