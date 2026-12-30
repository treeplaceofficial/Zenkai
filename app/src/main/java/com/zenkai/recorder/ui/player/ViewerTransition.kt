package com.zenkai.recorder.ui.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.zenkai.recorder.media.Thumbs
import com.zenkai.recorder.ui.ExoPlayerHolder
import com.zenkai.recorder.ui.ViewerRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Lightweight registry of thumbnail bounds (in root window coordinates) plus the currently
 * transitioning/open media URI so the source card hides its thumbnail + duration badge
 * throughout the entire gallery transition (zero ghosting/doubling).
 */
object ViewerBoundsRegistry {
    data class Anchor(val rect: Rect, val cornerRadiusDp: Float)

    private val anchors = ConcurrentHashMap<String, Anchor>()

    /** URI currently owned by [GalleryViewerOverlay]; source card renders with alpha = 0f while matching. */
    var activeUri by mutableStateOf<Uri?>(null)

    fun register(uri: Uri, rect: Rect, cornerRadiusDp: Float) {
        if (rect.width > 1f && rect.height > 1f) {
            anchors[uri.toString()] = Anchor(rect, cornerRadiusDp)
        }
    }

    fun unregister(uri: Uri) {
        anchors.remove(uri.toString())
    }

    fun get(uri: Uri): Anchor? = anchors[uri.toString()]
}

/** Modifier helper that keeps a media card's thumbnail bounds registered for shared transitions. */
@Composable
fun Modifier.registerViewerAnchor(uri: Uri, cornerRadius: Dp): Modifier {
    val radiusDp = cornerRadius.value
    DisposableEffect(uri) {
        onDispose { ViewerBoundsRegistry.unregister(uri) }
    }
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            ViewerBoundsRegistry.register(uri, coords.boundsInRoot(), radiusDp)
        }
    }
}

/**
 * Smoothly interpolates image scaling between [ContentScale.Crop] (at [fitFraction] = 0f, matching
 * the 16:9 card thumbnail pixel-for-pixel) and [ContentScale.Fit] (at [fitFraction] = 1f, showing
 * the entire video/photo frame without cropping).
 */
class LerpCropToFitScale(private val fitFraction: Float) : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        if (srcSize.width <= 0f || srcSize.height <= 0f || dstSize.width <= 0f || dstSize.height <= 0f) {
            return ScaleFactor(1f, 1f)
        }
        val crop = maxOf(dstSize.width / srcSize.width, dstSize.height / srcSize.height)
        val fit = minOf(dstSize.width / srcSize.width, dstSize.height / srcSize.height)
        val s = lerp(crop, fit, fitFraction.coerceIn(0f, 1f))
        return ScaleFactor(s, s)
    }
}

/** Computes the exact centered Fit rectangle for media of aspect [aspectRatio] inside [rootW] x [rootH]. */
internal fun computeFitRect(rootW: Float, rootH: Float, aspectRatio: Float): Rect {
    if (aspectRatio <= 0.05f || rootW <= 1f || rootH <= 1f) {
        return Rect(0f, 0f, rootW, rootH)
    }
    val rootAspect = rootW / rootH
    val fitW: Float
    val fitH: Float
    if (aspectRatio > rootAspect) {
        fitW = rootW
        fitH = rootW / aspectRatio
    } else {
        fitH = rootH
        fitW = rootH * aspectRatio
    }
    val left = (rootW - fitW) / 2f
    val top = (rootH - fitH) / 2f
    return Rect(left, top, left + fitW, top + fitH)
}

/**
 * Interactive drag-to-dismiss state shared between [GalleryViewerOverlay] and [Viewer].
 */
@Stable
class ViewerDismissState {
    var dragOffsetX by mutableFloatStateOf(0f)
    var dragOffsetY by mutableFloatStateOf(0f)
    var isDragging by mutableStateOf(false)
    var isClosing by mutableStateOf(false)
    var closingSnapshot by mutableStateOf<Bitmap?>(null)

    fun dragProgress(containerHeightPx: Float): Float {
        val h = containerHeightPx.coerceAtLeast(1f)
        return (dragOffsetY.coerceAtLeast(0f) / (h * 0.45f)).coerceIn(0f, 1f)
    }

    fun resetDrag() {
        dragOffsetX = 0f
        dragOffsetY = 0f
        isDragging = false
    }
}

private val GalleryOpenSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 340f,
)

private val GalleryCloseSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 390f,
)

/**
 * Full-screen gallery-style overlay host for [Viewer]:
 * - Renders above the entire root UI (including NavigationBar and NavigationRail) without removing them.
 * - Morphs clip bounds, cornerRadius (14dp/12dp -> 0dp), and Crop -> Fit scale seamlessly from the
 *   tapped card into the centered full-screen video rect and back.
 * - Keeps the source card thumbnail hidden until reverse animation finishes (zero doubling).
 * - Fades controls in from 60% of opening progress and fades them out in 90ms simultaneously with close.
 */
@Composable
fun GalleryViewerOverlay(
    request: ViewerRequest,
    playerHolder: ExoPlayerHolder,
    onPausePlayback: () -> Unit,
    onDismissComplete: (Uri) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissState = remember(request.item.uri) { ViewerDismissState() }
    val openAnim = remember(request.item.uri) { Animatable(0f) }
    val closeControlsFade = remember(request.item.uri) { Animatable(1f) }
    var predictiveBackProgress by remember(request.item.uri) { mutableFloatStateOf(0f) }
    var closingAnchor by remember(request.item.uri) {
        mutableStateOf(ViewerBoundsRegistry.get(request.item.uri))
    }
    var captureFrameCallback by remember(request.item.uri) { mutableStateOf<(() -> Bitmap?)?>(null) }

    // Hide the source card thumbnail immediately and restore it only when this overlay disposes.
    DisposableEffect(request.item.uri) {
        ViewerBoundsRegistry.activeUri = request.item.uri
        onDispose {
            if (ViewerBoundsRegistry.activeUri == request.item.uri) {
                ViewerBoundsRegistry.activeUri = null
            }
        }
    }

    LaunchedEffect(request.item.uri) {
        closingAnchor = ViewerBoundsRegistry.get(request.item.uri)
        openAnim.animateTo(1f, animationSpec = GalleryOpenSpring)
    }

    fun triggerClose(fromDrag: Boolean = false) {
        if (dismissState.isClosing) return
        dismissState.isClosing = true
        // Capture current video frame BEFORE pausing/hiding TextureView so close transition is seamless.
        dismissState.closingSnapshot = runCatching { captureFrameCallback?.invoke() }.getOrNull()
        onPausePlayback()
        closingAnchor = ViewerBoundsRegistry.get(request.item.uri)
        val startDragX = if (fromDrag) dismissState.dragOffsetX else 0f
        val startDragY = if (fromDrag) dismissState.dragOffsetY else 0f
        dismissState.isDragging = false
        // Fast 90ms controls fade-out starts SIMULTANEOUSLY with container collapse (no freeze before movement).
        scope.launch {
            closeControlsFade.animateTo(0f, animationSpec = tween(durationMillis = 90))
        }
        scope.launch {
            predictiveBackProgress = 0f
            openAnim.animateTo(0f, animationSpec = GalleryCloseSpring) {
                if (fromDrag) {
                    dismissState.dragOffsetX = startDragX * value
                    dismissState.dragOffsetY = startDragY * value
                }
            }
            dismissState.resetDrag()
            if (ViewerBoundsRegistry.activeUri == request.item.uri) {
                ViewerBoundsRegistry.activeUri = null
            }
            onDismissComplete(request.item.uri)
        }
    }

    val overlayHost = com.zenkai.recorder.ui.LocalZenkaiOverlayHost.current
    val modalOpen = overlayHost?.hasDialog == true || overlayHost?.hasFullScreen == true

    // Predictive Back gesture on Android 14+: smoothly scales down and previews the list behind.
    // Disabled while any modal dialog (e.g. InfoDialog, RenameDialog, DeleteDialog) is active so Back closes only the dialog.
    PredictiveBackHandler(enabled = !dismissState.isClosing && !modalOpen) { backEvents ->
        try {
            backEvents.collect { event ->
                predictiveBackProgress = event.progress.coerceIn(0f, 1f)
            }
            triggerClose(fromDrag = false)
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    // Determine real media aspect ratio for accurate Fit target rect.
    val cachedThumb = remember(request.item.uri) { Thumbs.cached(request.item) }
    val mediaAspectRatio = remember(request.item.width, request.item.height, cachedThumb, dismissState.closingSnapshot) {
        val snap = dismissState.closingSnapshot
        when {
            snap != null && snap.width > 0 && snap.height > 0 -> snap.width.toFloat() / snap.height.toFloat()
            request.item.width > 0 && request.item.height > 0 -> request.item.width.toFloat() / request.item.height.toFloat()
            cachedThumb != null && cachedThumb.width > 0 && cachedThumb.height > 0 -> cachedThumb.width.toFloat() / cachedThumb.height.toFloat()
            else -> 0f
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val rootW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val rootH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val p = openAnim.value.coerceIn(0f, 1f)

        val dragFrac = dismissState.dragProgress(rootH)
        val backFrac = predictiveBackProgress
        val combinedDismiss = maxOf(dragFrac, backFrac)

        // Smooth black scrim over the entire root UI (including NavigationBar / NavigationRail).
        val backdropAlpha = (p * (1f - combinedDismiss * 0.78f)).coerceIn(0f, 1f)

        // Controls fade in smoothly from 60% of opening progress; fade out in 90ms simultaneously with close
        // or proportionally with interactive swipe/back.
        val openControlsAlpha = ((p - 0.60f) / 0.40f).coerceIn(0f, 1f)
        val gestureControlsAlpha = (1f - combinedDismiss * 3.5f).coerceIn(0f, 1f)
        val controlsAlpha = (openControlsAlpha * closeControlsFade.value * gestureControlsAlpha).coerceIn(0f, 1f)

        // Full-screen black scrim beneath the morphing media container.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha)),
        )

        val anchor = closingAnchor?.takeIf {
            it.rect.width > 1f && it.rect.height > 1f &&
                it.rect.right > 0f && it.rect.left < rootW &&
                it.rect.bottom > 0f && it.rect.top < rootH
        }

        // Exact Fit rectangle on screen so clip bounds morph seamlessly from 16:9 card -> full media rect.
        val targetRect = computeFitRect(rootW, rootH, mediaAspectRatio)
        val isSettledFullScreen = p >= 0.995f && !dismissState.isClosing && !dismissState.isDragging && backFrac < 0.005f

        val mediaClipModifier = if (isSettledFullScreen) {
            Modifier.fillMaxSize()
        } else if (anchor != null) {
            val left = lerp(anchor.rect.left, targetRect.left, p)
            val top = lerp(anchor.rect.top, targetRect.top, p)
            val widthPx = lerp(anchor.rect.width, targetRect.width, p).coerceAtLeast(1f)
            val heightPx = lerp(anchor.rect.height, targetRect.height, p).coerceAtLeast(1f)
            val cornerDp = lerp(anchor.cornerRadiusDp, 0f, p).coerceAtLeast(0f).dp
            val dragScale = (1f - combinedDismiss * 0.36f).coerceIn(0.60f, 1f)
            val effectiveCorner = if (combinedDismiss > 0.01f) maxOf(cornerDp, (18f * combinedDismiss).dp) else cornerDp

            Modifier
                .offset {
                    IntOffset(
                        x = (left + dismissState.dragOffsetX).roundToInt(),
                        y = (top + dismissState.dragOffsetY).roundToInt(),
                    )
                }
                .size(
                    width = with(density) { widthPx.toDp() },
                    height = with(density) { heightPx.toDp() },
                )
                .graphicsLayer {
                    scaleX = dragScale
                    scaleY = dragScale
                }
                .clip(RoundedCornerShape(effectiveCorner))
        } else {
            val baseScale = lerp(0.86f, 1f, p) * (1f - combinedDismiss * 0.35f).coerceIn(0.60f, 1f)
            val corner = (18f * maxOf(1f - p, combinedDismiss)).dp
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = dismissState.dragOffsetX
                    translationY = dismissState.dragOffsetY
                    scaleX = baseScale
                    scaleY = baseScale
                    alpha = p
                }
                .clip(RoundedCornerShape(corner))
        }

        Viewer(
            item = request.item,
            trim = request.trim,
            outside = request.outside,
            playerHolder = playerHolder,
            transitionProgress = p,
            controlsAlpha = controlsAlpha,
            isClosing = dismissState.isClosing,
            closingSnapshot = dismissState.closingSnapshot,
            dismissState = dismissState,
            mediaClipModifier = mediaClipModifier,
            onRegisterFrameCapture = { captureFrameCallback = it },
            onInteractiveDismiss = { triggerClose(fromDrag = true) },
            onClose = { triggerClose(fromDrag = false) },
        )
    }
}
