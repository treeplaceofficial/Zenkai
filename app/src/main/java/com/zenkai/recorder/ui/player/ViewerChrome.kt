@file:Suppress("LocalContextGetResourceValueCall", "LocalContextResourcesRead", "AutoboxingStateCreation", "UseKtx")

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


internal fun fmtDurMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val base = fmtDur(safe)
    val rem = safe % 1000L
    return String.format(Locale.US, "%s.%03d", base, rem)
}

internal fun formatSpeed(speed: Float): String = when (speed) {
    1f -> "1x"
    2f -> "2x"
    0.5f -> "0.5x"
    1.5f -> "1.5x"
    else -> String.format(Locale.US, "%.2fx", speed).replace(".00x", "x")
}

/** Compact top overlay bar with back, filename, short badge, and at most 3 right actions (Share, Details, More). */
@Composable
internal fun ViewerTopBar(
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


@Composable
internal fun TransportCircleButton(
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
internal fun HudToolButton(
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

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrimOverlayPanel(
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
                    startThumb = {
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    },
                    endThumb = {
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    },
                    track = { state ->
                        SliderDefaults.Track(
                            rangeSliderState = state,
                            drawStopIndicator = null,
                            thumbTrackGapSize = 0.dp,
                            modifier = Modifier.height(5.dp),
                        )
                    },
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

private val VIEWER_PLAYBACK_SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

/** Center transport row: -1f (paused) · -5s · Play/Pause (64dp) · +5s · +1f (paused). */
@Composable
internal fun ViewerCenterTransport(
    isPlaying: Boolean,
    onStepFrame: (Int) -> Unit,
    onSeekDelta: (Long) -> Unit,
    onTogglePlay: () -> Unit,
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
                onClick = { onStepFrame(-1) },
            )
        }
        TransportCircleButton(
            icon = Icons.Rounded.Replay5,
            desc = "-5s",
            size = ZenkaiDesignGrid.MinTouchTarget,
            onClick = { onSeekDelta(-5_000L) },
        )
        Surface(
            onClick = onTogglePlay,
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
            onClick = { onSeekDelta(5_000L) },
        )
        if (!isPlaying) {
            TransportCircleButton(
                icon = Icons.Rounded.SkipNext,
                desc = stringResource(R.string.player_next_frame),
                size = ZenkaiDesignGrid.MinTouchTarget,
                onClick = { onStepFrame(1) },
            )
        }
    }
}

/** Bottom player HUD: moment marks, OEM-neutral VideoTimelineBar scrubber, and scrollable tool strip. */
@Composable
internal fun ViewerBottomHud(
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    busy: Boolean,
    speed: Float,
    speedMenuOpen: Boolean,
    muted: Boolean,
    repeatOne: Boolean,
    cropMode: Boolean,
    marks: List<Long>,
    audioGroups: List<Tracks.Group>,
    trackMenuOpen: Boolean,
    onMarkSeek: (Long) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    onLock: () -> Unit,
    onSpeedMenuToggle: (Boolean) -> Unit,
    onSpeedSelect: (Float) -> Unit,
    onGrabFrame: () -> Unit,
    onStartTrim: () -> Unit,
    onToggleMute: () -> Unit,
    onTrackMenuToggle: (Boolean) -> Unit,
    onSelectAudioTrack: (Tracks.Group) -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleCrop: () -> Unit,
    onToggleRotate: () -> Unit,
) {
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
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                items(marks.size) { idx ->
                    val m = marks[idx]
                    FilterChip(
                        selected = false,
                        onClick = { onMarkSeek(m.coerceAtLeast(0L)) },
                        label = { Text(fmtDur(m)) },
                        leadingIcon = { Icon(Icons.Outlined.Flag, null, Modifier.size(16.dp)) },
                    )
                }
            }
        }

        VideoTimelineBar(
            positionMs = position,
            durationMs = duration,
            isPlaying = isPlaying,
            marks = marks,
            onScrubStart = onScrubStart,
            onScrub = onScrub,
            onScrubEnd = onScrubEnd,
            modifier = Modifier.padding(bottom = 10.dp),
        )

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
                onClick = onLock,
            )
            Box {
                HudToolButton(
                    icon = Icons.Rounded.Speed,
                    label = formatSpeed(speed),
                    active = speed != 1f,
                    onClick = { onSpeedMenuToggle(true) },
                )
                ZenkaiGlassDropdownMenu(expanded = speedMenuOpen, onDismissRequest = { onSpeedMenuToggle(false) }) {
                    VIEWER_PLAYBACK_SPEEDS.forEach { sp ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    formatSpeed(sp),
                                    fontWeight = if (sp == speed) FontWeight.Bold else FontWeight.Normal,
                                )
                            },
                            onClick = { onSpeedSelect(sp) },
                        )
                    }
                }
            }
            HudToolButton(
                icon = Icons.Rounded.PhotoCamera,
                label = stringResource(R.string.player_frame),
                enabled = !busy && duration > 0L,
                onClick = onGrabFrame,
            )
            HudToolButton(
                icon = Icons.Rounded.ContentCut,
                label = stringResource(R.string.trim),
                enabled = !busy && duration > 0L,
                onClick = onStartTrim,
            )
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
                        onClick = { if (hasMultiple) onTrackMenuToggle(true) else onToggleMute() },
                    )
                    if (hasMultiple) {
                        ZenkaiGlassDropdownMenu(expanded = trackMenuOpen, onDismissRequest = { onTrackMenuToggle(false) }) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(if (muted) R.string.player_sound else R.string.player_muted),
                                        fontWeight = if (muted) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    onToggleMute()
                                    onTrackMenuToggle(false)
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
                                        onSelectAudioTrack(group)
                                        onTrackMenuToggle(false)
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
                onClick = onToggleRepeat,
            )
            HudToolButton(
                icon = Icons.Rounded.AspectRatio,
                label = stringResource(if (cropMode) R.string.player_crop else R.string.player_fit),
                active = cropMode,
                onClick = onToggleCrop,
            )
            HudToolButton(
                icon = Icons.Rounded.ScreenRotation,
                label = stringResource(R.string.player_rotate),
                onClick = onToggleRotate,
            )
        }
    }
}

