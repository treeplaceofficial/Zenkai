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

/**
 * Screenshot & GIF viewer:
 * - Opaque Color.Black surface, 360° orientation, auto-hide HUD synchronized with system bars
 * - Pinch zoom 1.0x–5.0x, double-tap 1x <-> 2.5x, bounded pan when zoomed, Back resets zoom then closes
 */
@Composable
internal fun PhotoViewerContent(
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
internal fun GifPart(item: Item) {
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
