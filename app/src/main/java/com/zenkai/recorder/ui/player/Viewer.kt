package com.zenkai.recorder.ui.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.zenkai.recorder.App
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.media.FrameGrab
import com.zenkai.recorder.media.Gif
import com.zenkai.recorder.media.Item
import com.zenkai.recorder.media.Trimmer
import com.zenkai.recorder.media.VfrFrameStepper
import com.zenkai.recorder.ui.ExoPlayerHolder
import com.zenkai.recorder.ui.Lib
import com.zenkai.recorder.ui.ZenkaiGlassDropdownMenu
import com.zenkai.recorder.ui.ZenkaiLinearProgressBar
import com.zenkai.recorder.ui.fmtDur
import com.zenkai.recorder.ui.library.Actions
import com.zenkai.recorder.ui.library.DeleteDialog
import com.zenkai.recorder.ui.library.InfoDialog
import com.zenkai.recorder.ui.library.RenameDialog
import com.zenkai.recorder.ui.library.rememberDeleter
import com.zenkai.recorder.ui.theme.ZenkaiDesignGrid
import com.zenkai.recorder.ui.theme.balancedCutoutHorizontalPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val HUD_AUTO_HIDE_MS = 3_500L
private val PLAYBACK_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

private fun fmtDurMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val base = fmtDur(safe)
    val rem = safe % 1000L
    return String.format(Locale.US, "%s.%03d", base, rem)
}

private fun formatSpeed(speed: Float): String = when (speed) {
    1f -> "1x"
    2f -> "2x"
    0.5f -> "0.5x"
    1.5f -> "1.5x"
    else -> String.format(Locale.US, "%.2fx", speed).replace(".00x", "x")
}

/** Synchronizes Android transient system bars with HUD visibility. */
@Composable
private fun SyncSystemBars(hudVisible: Boolean) {
    val view = LocalView.current
    val activity = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(hudVisible, activity) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hudVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** Restores user's configured UI rotation policy when leaving the media viewer. */
@Composable
private fun RestoreOrientationOnDispose() {
    val activity = androidx.activity.compose.LocalActivity.current
    DisposableEffect(activity) {
        onDispose {
            val act = activity ?: return@onDispose
            val rot = runCatching { App.app.settings.now().uiRotation }.getOrDefault(Prefs.UI_ROTATION_SYSTEM)
            act.requestedOrientation = when (rot) {
                Prefs.UI_ROTATION_FREE -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                Prefs.UI_ROTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
        }
    }
}

/**
 * Unified full-screen media viewer for recordings (Media3 HDR-safe player + HUD)
 * and screenshots (1x–5x zoomable viewer with auto-hide HUD).
 */
@Composable
fun Viewer(
    item: Item,
    trim: Boolean = false,
    outside: Boolean = false,
    playerHolder: ExoPlayerHolder? = null,
    transitionProgress: Float = 1f,
    controlsAlpha: Float = 1f,
    isClosing: Boolean = false,
    closingSnapshot: Bitmap? = null,
    dismissState: ViewerDismissState? = null,
    mediaClipModifier: Modifier = Modifier.fillMaxSize(),
    onRegisterFrameCapture: ((() -> Bitmap?)?) -> Unit = {},
    onInteractiveDismiss: () -> Unit = {},
    onClose: () -> Unit,
) {
    val delete = rememberDeleter(onClose)
    var renaming by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }

    RestoreOrientationOnDispose()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (dismissState == null) Color.Black else Color.Transparent),
    ) {
        if (item.video) {
            VideoPlayerContent(
                item = item,
                startTrim = trim,
                outside = outside,
                playerHolder = playerHolder,
                transitionProgress = transitionProgress,
                controlsAlpha = controlsAlpha,
                isClosing = isClosing,
                closingSnapshot = closingSnapshot,
                dismissState = dismissState,
                mediaClipModifier = mediaClipModifier,
                onRegisterFrameCapture = onRegisterFrameCapture,
                onInteractiveDismiss = onInteractiveDismiss,
                onClose = onClose,
                onInfo = { info = true },
                onRename = { renaming = true },
                onDelete = { asking = true },
            )
        } else {
            PhotoViewerContent(
                item = item,
                outside = outside,
                transitionProgress = transitionProgress,
                controlsAlpha = controlsAlpha,
                dismissState = dismissState,
                mediaClipModifier = mediaClipModifier,
                onInteractiveDismiss = onInteractiveDismiss,
                onClose = onClose,
                onInfo = { info = true },
                onRename = { renaming = true },
                onDelete = { asking = true },
            )
        }
    }
    if (renaming) RenameDialog(item) { renaming = false }
    if (info) InfoDialog(item) { info = false }
    if (asking) DeleteDialog(1, isVideo = item.video, onDismiss = { asking = false }) { delete(listOf(item)) }
}

/** Compact top overlay bar with back, filename, short badge, and at most 3 right actions (Share, Details, More). */
@Composable
private fun ViewerTopBar(
    item: Item,
    badgeText: String?,
    outside: Boolean,
    onClose: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }

    fun afterMenuDismiss(action: () -> Unit) {
        menuOpen = false
        scope.launch {
            delay(130L)
            action()
        }
    }

    val textShadow = androidx.compose.ui.graphics.Shadow(
        color = Color.Black.copy(alpha = 0.70f),
        offset = androidx.compose.ui.geometry.Offset(0f, 1.5f),
        blurRadius = 5f,
    )
    val iconPillBg = Color.Black.copy(alpha = 0.30f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.86f),
                    0.62f to Color.Black.copy(alpha = 0.52f),
                    1.0f to Color.Transparent,
                ),
            )
            .statusBarsPadding()
            .balancedCutoutHorizontalPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { onInteraction(); onClose() },
            modifier = Modifier
                .size(ZenkaiDesignGrid.MinTouchTarget)
                .clip(CircleShape)
                .background(iconPillBg),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = Color.White, modifier = Modifier.size(ZenkaiDesignGrid.IconSize))
        }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                text = item.name,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium.copy(shadow = textShadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!badgeText.isNullOrBlank()) {
                Text(
                    text = badgeText,
                    color = Color.White.copy(alpha = 0.90f),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", shadow = textShadow),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!outside) {
            IconButton(
                onClick = { onInteraction(); Actions.share(ctx, item) },
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(ZenkaiDesignGrid.MinTouchTarget)
                    .clip(CircleShape)
                    .background(iconPillBg),
            ) {
                Icon(Icons.Rounded.Share, stringResource(R.string.share), tint = Color.White, modifier = Modifier.size(ZenkaiDesignGrid.IconSize))
            }
            IconButton(
                onClick = { onInteraction(); onInfo() },
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(ZenkaiDesignGrid.MinTouchTarget)
                    .clip(CircleShape)
                    .background(iconPillBg),
            ) {
                Icon(Icons.Outlined.Info, stringResource(R.string.info), tint = Color.White, modifier = Modifier.size(ZenkaiDesignGrid.IconSize))
            }
            Box {
                IconButton(
                    onClick = { onInteraction(); menuOpen = true },
                    modifier = Modifier
                        .size(ZenkaiDesignGrid.MinTouchTarget)
                        .clip(CircleShape)
                        .background(iconPillBg),
                ) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.more), tint = Color.White, modifier = Modifier.size(ZenkaiDesignGrid.IconSize))
                }
                ZenkaiGlassDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rename)) },
                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                        onClick = { afterMenuDismiss(onRename) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.open_with)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        onClick = { menuOpen = false; Actions.openWith(ctx, item) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { afterMenuDismiss(onDelete) },
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerContent(
    item: Item,
    startTrim: Boolean,
    outside: Boolean,
    playerHolder: ExoPlayerHolder?,
    transitionProgress: Float,
    controlsAlpha: Float,
    isClosing: Boolean,
    closingSnapshot: Bitmap?,
    dismissState: ViewerDismissState?,
    mediaClipModifier: Modifier,
    onRegisterFrameCapture: ((() -> Bitmap?)?) -> Unit,
    onInteractiveDismiss: () -> Unit,
    onClose: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val res = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()

    val localHolder = remember { if (playerHolder == null) ExoPlayerHolder() else null }
    val activeHolder = playerHolder ?: localHolder!!
    val player = remember(item.uri, activeHolder) { activeHolder.acquire(ctx, item.uri) }

    DisposableEffect(localHolder) {
        onDispose { localHolder?.release() }
    }

    // Auto-pause when activity goes to background (ON_STOP).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        player.pause()
    }

    // Initialize from playWhenReady so autoplay starts with Pause icon (no ▶ -> ❚❚ flicker).
    var isPlaying by remember(item.uri) { mutableStateOf(player.isPlaying || player.playWhenReady) }
    var firstFrameRendered by remember(item.uri) { mutableStateOf(false) }
    val cachedThumb = remember(item.uri) { com.zenkai.recorder.media.Thumbs.cached(item) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    DisposableEffect(item.uri, playerViewRef) {
        onRegisterFrameCapture {
            (playerViewRef?.videoSurfaceView as? android.view.TextureView)?.bitmap
        }
        onDispose { onRegisterFrameCapture(null) }
    }

    var duration by remember { mutableLongStateOf(item.duration.coerceAtLeast(player.duration.coerceAtLeast(0L))) }
    var position by remember { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var isHdr by remember { mutableStateOf(false) }
    var videoBadge by remember { mutableStateOf<String?>(null) }

    var hudVisible by remember { mutableStateOf(true) }
    var hudTick by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    var muted by remember { mutableStateOf(player.volume == 0f) }
    var repeatOne by remember { mutableStateOf(player.repeatMode == Player.REPEAT_MODE_ONE) }
    var cropMode by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var trackMenuOpen by remember { mutableStateOf(false) }
    var audioGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var gestureBanner by remember { mutableStateOf<String?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val edgeDeadZonePx = with(LocalDensity.current) { 32.dp.toPx() }
    val audioManager = remember(ctx) { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    // VFR-aware frame timestamp index loaded off the main thread.
    val frameTimestampsMs by produceState(LongArray(0), item.uri) {
        value = withContext(Dispatchers.IO) { VfrFrameStepper.indexVideoFramesMs(ctx, item.uri) }
    }

    // Trim state
    var trimming by remember { mutableStateOf(startTrim) }
    var trimMode by remember { mutableStateOf(Trimmer.Mode.REMUX) }
    var trimRange by remember { mutableStateOf(0f..1f) }
    var trimDragging by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var busyProgress by remember { mutableFloatStateOf(0f) }
    val marks = remember(item.name) { com.zenkai.recorder.core.Marks.get(ctx, item.name) }

    val overlayHost = com.zenkai.recorder.ui.LocalZenkaiOverlayHost.current
    val modalOpen = overlayHost?.hasDialog == true || overlayHost?.hasFullScreen == true
    val closingRef by androidx.compose.runtime.rememberUpdatedState(isClosing)

    // Intercept Back only when locked/trimming (or standalone without GalleryViewerOverlay PredictiveBackHandler),
    // and never while a modal dialog (InfoDialog/RenameDialog/DeleteDialog) is open.
    BackHandler(enabled = (locked || trimming || dismissState == null) && !modalOpen) {
        when {
            locked -> locked = false
            trimming && !busy -> trimming = false
            else -> onClose()
        }
    }

    // FLAG_KEEP_SCREEN_ON strictly while playing.
    DisposableEffect(isPlaying, activity) {
        val window = activity?.window
        if (isPlaying) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    SyncSystemBars(hudVisible = hudVisible && !locked)

    DisposableEffect(player) {
        fun refreshTracks(tracks: Tracks) {
            audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
        }
        refreshTracks(player.currentTracks)
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (closingRef) return
                isPlaying = playing || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
                if (!isPlaying) hudVisible = true
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (closingRef) return
                if (!playWhenReady) {
                    isPlaying = false
                    hudVisible = true
                } else if (player.playbackState != Player.STATE_ENDED) {
                    isPlaying = true
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTracks(tracks)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (closingRef) return
                if (state == Player.STATE_ENDED) {
                    isPlaying = false
                    hudVisible = true
                }
                if (state == Player.STATE_READY && player.duration > 0L) {
                    duration = player.duration
                }
                val vf = player.videoFormat
                if (vf != null) {
                    val hdr = vf.colorInfo?.let { ColorInfo.isTransferHdr(it) } == true
                    isHdr = hdr
                    val shortSide = minOf(vf.width, vf.height).takeIf { it > 0 }
                    val fps = vf.frameRate.takeIf { it > 1f }?.toInt()
                    videoBadge = listOfNotNull(
                        shortSide?.let { "${it}p" },
                        fps?.let { "$it FPS" },
                        if (hdr) "HDR" else null,
                    ).joinToString(" · ").ifEmpty { null }
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Position ticker (frozen during close fade-out so timer format never jumps to ms).
    LaunchedEffect(player, scrubbing) {
        while (true) {
            if (!scrubbing && !closingRef) {
                position = player.currentPosition.coerceAtLeast(0L)
                if (player.duration > 0L) duration = player.duration
            }
            delay(if (isPlaying) 120L else 250L)
        }
    }

    // Auto-hide HUD after 3.5 s while playing; stay visible on pause or during trim.
    LaunchedEffect(hudVisible, isPlaying, trimming, locked, scrubbing, speedMenuOpen, trackMenuOpen, hudTick) {
        if (hudVisible && isPlaying && !trimming && !locked && !scrubbing && !speedMenuOpen && !trackMenuOpen) {
            delay(HUD_AUTO_HIDE_MS)
            hudVisible = false
        }
    }

    // Loop inside selected trim piece while trimming.
    LaunchedEffect(trimming, trimRange, duration) {
        if (!trimming || duration <= 0L) return@LaunchedEffect
        while (true) {
            val start = (trimRange.start * duration).toLong()
            val end = (trimRange.endInclusive * duration).toLong()
            if (!trimDragging && (player.currentPosition >= end || player.currentPosition < start - 300L)) {
                player.seekTo(start)
            }
            delay(120L)
        }
    }

    fun showTransientBanner(text: String) {
        gestureBanner = text
        scope.launch {
            delay(900L)
            if (gestureBanner == text) gestureBanner = null
        }
    }

    fun stepFrame(direction: Int) {
        hudTick++
        player.pause()
        val fps = player.videoFormat?.frameRate?.takeIf { it in 5f..240f } ?: 30f
        val fallbackStepMs = (1000f / fps).toLong().coerceAtLeast(8L)
        val target = VfrFrameStepper.stepTimestampMs(
            timestampsMs = frameTimestampsMs,
            currentMs = player.currentPosition.coerceAtLeast(0L),
            direction = direction,
            fallbackStepMs = fallbackStepMs,
            durationMs = duration,
        )
        player.seekTo(target)
        position = target
    }

    fun seekDelta(deltaMs: Long) {
        hudTick++
        val target = (player.currentPosition + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        player.seekTo(target)
        position = target
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            // Tap, double-tap (±5s), and press-and-hold (temporary 2x) with 32dp edge dead-zone & lock priority.
            .pointerInput(locked, trimming, duration, speed, containerSize) {
                detectTapGestures(
                    onTap = {
                        hudVisible = !hudVisible
                        hudTick++
                    },
                    onDoubleTap = { offset ->
                        if (locked || trimming) return@detectTapGestures
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        if (offset.x < edgeDeadZonePx || offset.x > w - edgeDeadZonePx) return@detectTapGestures
                        if (offset.x < w / 2f) {
                            seekDelta(-5_000L)
                            showTransientBanner("−5s")
                        } else {
                            seekDelta(5_000L)
                            showTransientBanner("+5s")
                        }
                    },
                    onPress = { offset ->
                        if (locked || trimming) return@detectTapGestures
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        if (offset.x < edgeDeadZonePx || offset.x > w - edgeDeadZonePx) return@detectTapGestures
                        var boosted = false
                        val holdJob = scope.launch {
                            delay(420L)
                            if (player.isPlaying) {
                                boosted = true
                                player.setPlaybackSpeed(2f)
                                gestureBanner = "2x"
                            }
                        }
                        tryAwaitRelease()
                        holdJob.cancel()
                        if (boosted) {
                            player.setPlaybackSpeed(speed)
                            if (gestureBanner == "2x") gestureBanner = null
                        }
                    },
                )
            }
            // Horizontal seek, left brightness, right volume, and center swipe-down dismiss (32dp edge dead-zone).
            .pointerInput(locked, trimming, duration, containerSize, dismissState) {
                var mode = 0 // 0 undecided, 1 horizontal seek, 2 brightness, 3 volume, 4 swipe-down dismiss
                var startX = 0f
                var startPos = 0L
                var dragSeekMs = 0L
                var startBrightness = 0.5f
                var startVolume = 0
                var maxVolume = 15
                var accumY = 0f
                detectDragGestures(
                    onDragStart = { offset ->
                        mode = 0
                        accumY = 0f
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        if (locked || trimming || offset.x < edgeDeadZonePx || offset.x > w - edgeDeadZonePx) {
                            mode = -1
                            return@detectDragGestures
                        }
                        startX = offset.x
                        startPos = player.currentPosition.coerceAtLeast(0L)
                        dragSeekMs = startPos
                        val lp = activity?.window?.attributes
                        startBrightness = lp?.screenBrightness?.takeIf { it in 0f..1f } ?: 0.5f
                        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    },
                    onDrag = { change, dragAmount ->
                        if (mode == -1) return@detectDragGestures
                        val w = containerSize.width.toFloat().coerceAtLeast(1f)
                        val h = containerSize.height.toFloat().coerceAtLeast(1f)
                        if (mode == 0) {
                            if (kotlin.math.abs(dragAmount.x) > kotlin.math.abs(dragAmount.y) * 1.2f) {
                                mode = 1
                            } else if (kotlin.math.abs(dragAmount.y) > kotlin.math.abs(dragAmount.x) * 1.2f) {
                                mode = when {
                                    dismissState != null && startX in (w * 0.28f)..(w * 0.72f) && dragAmount.y > 0f -> 4
                                    startX < w / 2f -> 2
                                    else -> 3
                                }
                            } else {
                                return@detectDragGestures
                            }
                        }
                        change.consume()
                        when (mode) {
                            1 -> {
                                if (duration > 0L) {
                                    val deltaMs = (dragAmount.x / w * 60_000f).toLong()
                                    dragSeekMs = (dragSeekMs + deltaMs).coerceIn(0L, duration)
                                    position = dragSeekMs
                                    gestureBanner = fmtDur(dragSeekMs)
                                }
                            }
                            2 -> {
                                accumY -= dragAmount.y
                                val next = (startBrightness + accumY / (h * 0.65f)).coerceIn(0.02f, 1f)
                                activity?.window?.let { win ->
                                    val attrs = win.attributes
                                    attrs.screenBrightness = next
                                    win.attributes = attrs
                                }
                                gestureBanner = "${(next * 100).toInt()}%"
                            }
                            3 -> {
                                accumY -= dragAmount.y
                                val frac = (startVolume.toFloat() / maxVolume + accumY / (h * 0.65f)).coerceIn(0f, 1f)
                                val nextVol = (frac * maxVolume).toInt().coerceIn(0, maxVolume)
                                runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0) }
                                gestureBanner = "${(frac * 100).toInt()}%"
                            }
                            4 -> {
                                dismissState?.let { ds ->
                                    ds.isDragging = true
                                    ds.dragOffsetX += dragAmount.x * 0.85f
                                    ds.dragOffsetY = (ds.dragOffsetY + dragAmount.y).coerceAtLeast(0f)
                                }
                            }
                        }
                    },
                    onDragEnd = {
                        if (mode == 1 && duration > 0L) {
                            player.seekTo(dragSeekMs)
                        } else if (mode == 4) {
                            val h = containerSize.height.toFloat().coerceAtLeast(1f)
                            val ds = dismissState
                            if (ds != null && ds.dragOffsetY > h * 0.14f) {
                                onInteractiveDismiss()
                            } else {
                                ds?.resetDrag()
                            }
                        }
                        gestureBanner = null
                        mode = 0
                    },
                    onDragCancel = {
                        if (mode == 4) dismissState?.resetDrag()
                        gestureBanner = null
                        mode = 0
                    },
                )
            },
    ) {
        // Clipped media layer: clipRect morphs 16:9 card (14dp corners) <-> exact Fit video rect (0dp corners).
        // ContentScale.Crop inside this morphing clipRect fills 100% of the rounded corners on every frame
        // and mathematically equals ContentScale.Fit once clipRect reaches targetRect (p == 1f).
        Box(modifier = mediaClipModifier) {
            val morphing = isClosing || transitionProgress < 0.995f
            val staticFrame = if (isClosing) (closingSnapshot ?: cachedThumb) else cachedThumb
            if (staticFrame != null && (!firstFrameRendered || morphing)) {
                Image(
                    bitmap = staticFrame.asImageBitmap(),
                    contentDescription = item.name,
                    contentScale = if (morphing || cropMode) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // TextureView-backed PlayerView supports smooth scaling, corner clipping, and alpha fades
            // without SurfaceView punch-through artifacts over the list on close.
            AndroidView(
                factory = { c ->
                    val pv = android.view.LayoutInflater.from(c)
                        .inflate(R.layout.zenkai_texture_player_view, null, false) as PlayerView
                    pv.apply {
                        this.player = player
                        useController = false
                        setKeepContentOnPlayerReset(true)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        resizeMode = if (cropMode) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }.also { playerViewRef = it }
                },
                update = { pv ->
                    playerViewRef = pv
                    if (pv.player !== player) pv.player = player
                    pv.resizeMode = if (cropMode) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (firstFrameRendered && !morphing) 1f else 0f
                    },
            )
        }

        // Compact gesture feedback pill (2x, ±5s, seek time, brightness %, volume %).
        gestureBanner?.let { banner ->
            Surface(
                shape = ZenkaiDesignGrid.PillShape,
                color = Color.Black.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp),
            ) {
                Text(
                    text = banner,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }

        // Lock badge when player controls are locked.
        if (locked) {
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .balancedCutoutHorizontalPadding()
                    .padding(16.dp)
                    .graphicsLayer { alpha = controlsAlpha },
            ) {
                Surface(
                    onClick = { locked = false; hudVisible = true; hudTick++ },
                    shape = ZenkaiDesignGrid.PillShape,
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.defaultMinSize(minWidth = ZenkaiDesignGrid.MinTouchTarget, minHeight = ZenkaiDesignGrid.MinTouchTarget),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Lock, stringResource(R.string.player_unlock), tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(stringResource(R.string.player_unlock), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            return@Box
        }

        // Top HUD bar (smoothly driven by controlsAlpha: fades in from 60% open, fades out in 90ms on close)
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { alpha = controlsAlpha },
        ) {
            ViewerTopBar(
                item = item,
                badgeText = videoBadge ?: if (isHdr) "HDR" else null,
                outside = outside,
                onClose = onClose,
                onInfo = onInfo,
                onRename = onRename,
                onDelete = onDelete,
                onInteraction = { hudTick++ },
            )
        }

        // Center transport HUD: -1f (paused) · -5s · Play/Pause (64dp) · +5s · +1f (paused)
        AnimatedVisibility(
            visible = hudVisible && !trimming,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer { alpha = controlsAlpha },
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!isPlaying) {
                    TransportCircleButton(
                        icon = Icons.Rounded.SkipPrevious,
                        desc = stringResource(R.string.player_prev_frame),
                        size = ZenkaiDesignGrid.MinTouchTarget,
                        onClick = { stepFrame(-1) },
                    )
                }
                TransportCircleButton(
                    icon = Icons.Rounded.Replay5,
                    desc = "-5s",
                    size = ZenkaiDesignGrid.MinTouchTarget,
                    onClick = { seekDelta(-5_000L) },
                )
                Surface(
                    onClick = {
                        hudTick++
                        if (player.isPlaying) player.pause() else player.play()
                    },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.64f),
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(if (isPlaying) R.string.pause else R.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                TransportCircleButton(
                    icon = Icons.Rounded.Forward5,
                    desc = "+5s",
                    size = ZenkaiDesignGrid.MinTouchTarget,
                    onClick = { seekDelta(5_000L) },
                )
                if (!isPlaying) {
                    TransportCircleButton(
                        icon = Icons.Rounded.SkipNext,
                        desc = stringResource(R.string.player_next_frame),
                        size = ZenkaiDesignGrid.MinTouchTarget,
                        onClick = { stepFrame(1) },
                    )
                }
            }
        }

        // Bottom HUD (timeline + single horizontally scrollable toolbar, or compact trim panel)
        AnimatedVisibility(
            visible = hudVisible || trimming,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { alpha = controlsAlpha },
        ) {
            if (trimming) {
                TrimOverlayPanel(
                    duration = duration,
                    range = trimRange,
                    mode = trimMode,
                    busy = busy,
                    busyProgress = busyProgress,
                    onModeChange = { trimMode = it },
                    onRangeChange = { r ->
                        val moveEnd = r.endInclusive != trimRange.endInclusive
                        trimRange = r
                        trimDragging = true
                        if (duration > 0L) {
                            player.seekTo(((if (moveEnd) r.endInclusive else r.start) * duration).toLong())
                        }
                    },
                    onRangeFinish = {
                        trimDragging = false
                        if (duration > 0L) player.seekTo((trimRange.start * duration).toLong())
                    },
                    onCancel = { trimming = false },
                    onSaveTrim = {
                        busy = true; busyProgress = 0f
                        player.pause()
                        val from = (trimRange.start * duration).toLong()
                        val to = (trimRange.endInclusive * duration).toLong()
                        val selectedMode = trimMode
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching {
                                    Trimmer.cut(ctx, App.app.settings.now(), item, from, to, mode = selectedMode) { busyProgress = it }
                                }
                            }
                            busy = false
                            if (r.isSuccess) {
                                trimming = false
                                Toast.makeText(ctx, R.string.trim_saved, Toast.LENGTH_SHORT).show()
                                Lib.refresh(ctx)
                            } else {
                                Toast.makeText(ctx, res.getString(R.string.err_trim, r.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    onSaveGif = {
                        busy = true; busyProgress = 0f
                        player.pause()
                        val from = (trimRange.start * duration).toLong()
                        val to = (trimRange.endInclusive * duration).toLong()
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching { Gif.make(ctx, App.app.settings.now(), item, from, to) { busyProgress = it } }
                            }
                            busy = false
                            if (r.isSuccess) {
                                Toast.makeText(ctx, R.string.gif_saved, Toast.LENGTH_SHORT).show()
                                Lib.refresh(ctx)
                            } else {
                                Toast.makeText(ctx, res.getString(R.string.err_gif, r.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .balancedCutoutHorizontalPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    if (marks.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 6.dp),
                        ) {
                            items(marks.size) { idx ->
                                val m = marks[idx]
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        hudTick++
                                        player.seekTo(m.coerceAtLeast(0L))
                                        position = m.coerceAtLeast(0L)
                                    },
                                    label = { Text(fmtDur(m)) },
                                    leadingIcon = { Icon(Icons.Outlined.Flag, null, Modifier.size(16.dp)) },
                                )
                            }
                        }
                    }

                    // Timeline strictly LTR (including RTL locales ar/ur/fa).
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val frac = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (!isPlaying) fmtDurMs(position) else fmtDur(position),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            )
                            Slider(
                                value = frac,
                                onValueChange = { v ->
                                    hudTick++
                                    scrubbing = true
                                    val target = (v * duration).toLong()
                                    position = target
                                    player.seekTo(target)
                                },
                                onValueChangeFinished = {
                                    scrubbing = false
                                    hudTick++
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                                ),
                                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                            )
                            Text(
                                text = fmtDur(duration),
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    // Single horizontally scrollable tool strip (buttons >= 48x48dp, single-line labels).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HudToolButton(
                            icon = Icons.Rounded.LockOpen,
                            label = stringResource(R.string.player_lock),
                            onClick = { locked = true; hudVisible = true; hudTick++ },
                        )
                        Box {
                            HudToolButton(
                                icon = Icons.Rounded.Speed,
                                label = formatSpeed(speed),
                                active = speed != 1f,
                                onClick = { hudTick++; speedMenuOpen = true },
                            )
                            ZenkaiGlassDropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                                PLAYBACK_SPEEDS.forEach { sp ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                formatSpeed(sp),
                                                fontWeight = if (sp == speed) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            speed = sp
                                            player.setPlaybackSpeed(sp)
                                            speedMenuOpen = false
                                            hudTick++
                                        },
                                    )
                                }
                            }
                        }
                        HudToolButton(
                            icon = Icons.Rounded.PhotoCamera,
                            label = stringResource(R.string.player_frame),
                            enabled = !busy && duration > 0L,
                            onClick = {
                                hudTick++
                                busy = true
                                player.pause()
                                val pos = player.currentPosition
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) {
                                        runCatching { FrameGrab.save(ctx, App.app.settings.now(), item, pos) }
                                    }
                                    busy = false
                                    if (r.isSuccess) {
                                        Toast.makeText(ctx, R.string.grab_saved, Toast.LENGTH_SHORT).show()
                                        Lib.refresh(ctx)
                                    } else {
                                        Toast.makeText(ctx, res.getString(R.string.err_grab, r.exceptionOrNull()?.message ?: ""), Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        )
                        HudToolButton(
                            icon = Icons.Rounded.ContentCut,
                            label = stringResource(R.string.trim),
                            enabled = !busy && duration > 0L,
                            onClick = { hudTick++; trimming = true; trimRange = 0f..1f },
                        )
                        // Audio tracks / Mute: only shown when the video actually contains audio track(s).
                        if (audioGroups.isNotEmpty()) {
                            Box {
                                val hasMultiple = audioGroups.size > 1
                                HudToolButton(
                                    icon = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                    label = if (muted) {
                                        stringResource(R.string.player_muted)
                                    } else if (hasMultiple) {
                                        "${stringResource(R.string.player_sound)} (${audioGroups.size})"
                                    } else {
                                        stringResource(R.string.player_sound)
                                    },
                                    active = muted,
                                    onClick = {
                                        hudTick++
                                        if (hasMultiple) {
                                            trackMenuOpen = true
                                        } else {
                                            muted = !muted
                                            player.volume = if (muted) 0f else 1f
                                        }
                                    },
                                )
                                if (hasMultiple) {
                                    ZenkaiGlassDropdownMenu(expanded = trackMenuOpen, onDismissRequest = { trackMenuOpen = false }) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(if (muted) R.string.player_sound else R.string.player_muted),
                                                    fontWeight = if (muted) FontWeight.Bold else FontWeight.Normal,
                                                )
                                            },
                                            onClick = {
                                                muted = !muted
                                                player.volume = if (muted) 0f else 1f
                                                trackMenuOpen = false
                                                hudTick++
                                            },
                                        )
                                        audioGroups.forEachIndexed { idx, group ->
                                            val fmt = group.getTrackFormat(0)
                                            val label = fmt.label?.takeIf { it.isNotBlank() }
                                                ?: fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                                                ?: "${stringResource(R.string.player_sound)} #${idx + 1}"
                                            val selected = group.isSelected && !muted
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        label,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                    )
                                                },
                                                onClick = {
                                                    muted = false
                                                    player.volume = 1f
                                                    player.trackSelectionParameters = player.trackSelectionParameters
                                                        .buildUpon()
                                                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                                        .build()
                                                    trackMenuOpen = false
                                                    hudTick++
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HudToolButton(
                            icon = if (repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            label = stringResource(R.string.player_repeat),
                            active = repeatOne,
                            onClick = {
                                hudTick++
                                repeatOne = !repeatOne
                                player.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                            },
                        )
                        HudToolButton(
                            icon = Icons.Rounded.AspectRatio,
                            label = stringResource(if (cropMode) R.string.player_crop else R.string.player_fit),
                            active = cropMode,
                            onClick = { hudTick++; cropMode = !cropMode },
                        )
                        HudToolButton(
                            icon = Icons.Rounded.ScreenRotation,
                            label = stringResource(R.string.player_rotate),
                            onClick = {
                                hudTick++
                                val act = activity ?: return@HudToolButton
                                val isLand = act.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                act.requestedOrientation = if (isLand) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportCircleButton(
    icon: ImageVector,
    desc: String,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.54f),
        modifier = Modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, desc, tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun HudToolButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val bg = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f)
    val fg = when {
        !enabled -> Color.White.copy(alpha = 0.38f)
        active -> MaterialTheme.colorScheme.primary
        else -> Color.White
    }
    Row(
        modifier = Modifier
            .defaultMinSize(minWidth = ZenkaiDesignGrid.MinTouchTarget, minHeight = ZenkaiDesignGrid.MinTouchTarget)
            .clip(ZenkaiDesignGrid.PillShape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrimOverlayPanel(
    duration: Long,
    range: ClosedFloatingPointRange<Float>,
    mode: Trimmer.Mode,
    busy: Boolean,
    busyProgress: Float,
    onModeChange: (Trimmer.Mode) -> Unit,
    onRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onRangeFinish: () -> Unit,
    onCancel: () -> Unit,
    onSaveTrim: () -> Unit,
    onSaveGif: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = ZenkaiDesignGrid.SheetRadius, topEnd = ZenkaiDesignGrid.SheetRadius),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .balancedCutoutHorizontalPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mode == Trimmer.Mode.REMUX,
                    onClick = { if (!busy) onModeChange(Trimmer.Mode.REMUX) },
                    label = { Text(stringResource(R.string.trim_mode_remux)) },
                )
                FilterChip(
                    selected = mode == Trimmer.Mode.TRANSCODE,
                    onClick = { if (!busy) onModeChange(Trimmer.Mode.TRANSCODE) },
                    label = { Text(stringResource(R.string.trim_mode_exact)) },
                )
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtDur((range.start * duration).toLong()), style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.piece, fmtDur(((range.endInclusive - range.start) * duration).toLong())),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(fmtDur((range.endInclusive * duration).toLong()), style = MaterialTheme.typography.labelLarge)
                }
                RangeSlider(
                    value = range,
                    onValueChange = onRangeChange,
                    onValueChangeFinished = onRangeFinish,
                    enabled = !busy,
                )
            }
            if (busy) ZenkaiLinearProgressBar(progress = { busyProgress }, modifier = Modifier.padding(vertical = 6.dp))
            Text(
                stringResource(if (mode == Trimmer.Mode.REMUX) R.string.trim_hint else R.string.trim_exact_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(onClick = onCancel, enabled = !busy, shape = ZenkaiDesignGrid.PillShape) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = onSaveTrim,
                    enabled = !busy && duration > 0L && range.endInclusive - range.start > 0.002f,
                    shape = ZenkaiDesignGrid.PillShape,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.save_piece))
                }
                val gifOk = duration > 0L && ((range.endInclusive - range.start) * duration).toLong() in 300..Gif.MAX_MS
                OutlinedButton(onClick = onSaveGif, enabled = !busy && gifOk, shape = ZenkaiDesignGrid.PillShape) {
                    Text("GIF")
                }
            }
        }
    }
}

/**
 * Screenshot & GIF viewer:
 * - Opaque Color.Black surface, 360° orientation, auto-hide HUD synchronized with system bars
 * - Pinch zoom 1.0x–5.0x, double-tap 1x <-> 2.5x, bounded pan when zoomed, Back resets zoom then closes
 */
@Composable
private fun PhotoViewerContent(
    item: Item,
    outside: Boolean,
    transitionProgress: Float,
    controlsAlpha: Float,
    dismissState: ViewerDismissState?,
    mediaClipModifier: Modifier,
    onInteractiveDismiss: () -> Unit,
    onClose: () -> Unit,
    onInfo: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var hudVisible by remember { mutableStateOf(true) }
    var scale by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val cachedThumb = remember(item.uri) { com.zenkai.recorder.media.Thumbs.cached(item) }

    SyncSystemBars(hudVisible = hudVisible)

    val overlayHost = com.zenkai.recorder.ui.LocalZenkaiOverlayHost.current
    val modalOpen = overlayHost?.hasDialog == true || overlayHost?.hasFullScreen == true

    BackHandler(enabled = (scale > 1.01f || dismissState == null) && !modalOpen) {
        if (scale > 1.01f) {
            scale = 1f; ox = 0f; oy = 0f
        } else {
            onClose()
        }
    }

    val isGif = item.name.endsWith(".gif", true) && android.os.Build.VERSION.SDK_INT >= 28
    val bmp by produceState<Bitmap?>(null, item.uri, isGif) {
        if (isGif) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1
                val max = ctx.resources.displayMetrics.widthPixels * 2
                while (o.outWidth / (s * 2) >= max) s *= 2
                ctx.contentResolver.openInputStream(item.uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
                }
            }.getOrNull()
        }
    }

    val badge = remember(item.width, item.height, bmp) {
        val w = bmp?.width ?: item.width
        val h = bmp?.height ?: item.height
        if (w > 0 && h > 0) "${w}×${h}" else null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(dismissState, containerSize) {
                detectDragGestures(
                    onDrag = { change, dragAmount ->
                        if (scale <= 1.01f && dismissState != null && (dismissState.isDragging || (dragAmount.y > 0f && kotlin.math.abs(dragAmount.y) > kotlin.math.abs(dragAmount.x) * 1.15f))) {
                            change.consume()
                            dismissState.isDragging = true
                            dismissState.dragOffsetX += dragAmount.x * 0.85f
                            dismissState.dragOffsetY = (dismissState.dragOffsetY + dragAmount.y).coerceAtLeast(0f)
                        }
                    },
                    onDragEnd = {
                        val ds = dismissState
                        if (ds != null && ds.isDragging) {
                            val h = containerSize.height.toFloat().coerceAtLeast(1f)
                            if (ds.dragOffsetY > h * 0.14f) onInteractiveDismiss() else ds.resetDrag()
                        }
                    },
                    onDragCancel = {
                        dismissState?.resetDrag()
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    if (nextScale <= 1.01f) {
                        ox = 0f; oy = 0f
                    } else {
                        val maxX = (containerSize.width * (nextScale - 1f)) / 2f
                        val maxY = (containerSize.height * (nextScale - 1f)) / 2f
                        ox = (ox + pan.x).coerceIn(-maxX, maxX)
                        oy = (oy + pan.y).coerceIn(-maxY, maxY)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { hudVisible = !hudVisible },
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f; ox = 0f; oy = 0f
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            },
    ) {
        Box(modifier = mediaClipModifier, contentAlignment = Alignment.Center) {
            if (isGif && android.os.Build.VERSION.SDK_INT >= 28 && transitionProgress >= 0.995f) {
                GifPart(item)
            } else {
                val displayBmp = bmp ?: cachedThumb
                displayBmp?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = if (transitionProgress < 0.995f) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = ox
                                translationY = oy
                            },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .graphicsLayer { alpha = controlsAlpha },
        ) {
            ViewerTopBar(
                item = item,
                badgeText = badge,
                outside = outside,
                onClose = onClose,
                onInfo = onInfo,
                onRename = onRename,
                onDelete = onDelete,
                onInteraction = {},
            )
        }
    }
}

/** An animated GIF made from a recording, played in a loop (Android 9 and newer). */
@androidx.annotation.RequiresApi(28)
@Composable
private fun GifPart(item: Item) {
    val ctx = LocalContext.current
    val drawable by produceState<android.graphics.drawable.Drawable?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                android.graphics.ImageDecoder.decodeDrawable(
                    android.graphics.ImageDecoder.createSource(ctx.contentResolver, item.uri),
                )
            }.getOrNull()
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        drawable?.let { d ->
            AndroidView(
                factory = { c -> android.widget.ImageView(c).apply { scaleType = android.widget.ImageView.ScaleType.FIT_CENTER } },
                update = { v -> v.setImageDrawable(d); (d as? android.graphics.drawable.AnimatedImageDrawable)?.start() },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
