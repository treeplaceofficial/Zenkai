package com.zenkai.recorder.ui.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.zenkai.recorder.ui.ExoPlayerHolder
import com.zenkai.recorder.ui.ViewerRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Lightweight registry of thumbnail bounds (in root window coordinates) for smooth
 * gallery-style shared-bounds open/close transitions from VideosScreen and ShotsScreen.
 */
object ViewerBoundsRegistry {
    data class Anchor(val rect: Rect, val cornerRadiusDp: Float)

    private val anchors = ConcurrentHashMap<String, Anchor>()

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
    stiffness = 400f,
)

/**
 * Full-screen gallery-style overlay host for [Viewer]:
 * - Expands smoothly from the tapped card's exact [Rect] and corner radius to full screen.
 * - Keeps the underlying library alive so interactive swipe-down and Predictive Back reveal the list.
 * - Captures a static frame before reverse animation so no video surface ever lingers over the UI.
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
    var predictiveBackProgress by remember(request.item.uri) { mutableFloatStateOf(0f) }
    var closingAnchor by remember(request.item.uri) {
        mutableStateOf(ViewerBoundsRegistry.get(request.item.uri))
    }
    var captureFrameCallback by remember(request.item.uri) { mutableStateOf<(() -> Bitmap?)?>(null) }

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
        scope.launch {
            predictiveBackProgress = 0f
            openAnim.animateTo(0f, animationSpec = GalleryCloseSpring) {
                if (fromDrag) {
                    dismissState.dragOffsetX = startDragX * value
                    dismissState.dragOffsetY = startDragY * value
                }
            }
            dismissState.resetDrag()
            onDismissComplete(request.item.uri)
        }
    }

    // Predictive Back gesture on Android 14+: smoothly scales down and previews the list behind.
    PredictiveBackHandler(enabled = !dismissState.isClosing) { backEvents ->
        try {
            backEvents.collect { event ->
                predictiveBackProgress = event.progress.coerceIn(0f, 1f)
            }
            triggerClose(fromDrag = false)
        } catch (_: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val rootW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val rootH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val p = openAnim.value.coerceIn(0f, 1f)

        val dragFrac = dismissState.dragProgress(rootH)
        val backFrac = predictiveBackProgress
        val combinedDismiss = maxOf(dragFrac, backFrac)

        // Backdrop fades smoothly with open progress and lightens during interactive swipe/back.
        val backdropAlpha = (p * (1f - combinedDismiss * 0.78f)).coerceIn(0f, 1f)
        // Controls appear on the final phase of opening and vanish immediately during drag/close.
        val controlsAlpha = if (dismissState.isClosing || dismissState.isDragging || backFrac > 0.02f) {
            0f
        } else {
            ((p - 0.68f) / 0.32f).coerceIn(0f, 1f)
        }

        // Opaque backdrop fades over the live Videos/Shots screen beneath.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha)),
        )

        val anchor = closingAnchor?.takeIf {
            // Only fly to anchor if it is on screen (e.g. not scrolled away or rotated out of bounds).
            it.rect.width > 1f && it.rect.height > 1f &&
                it.rect.right > 0f && it.rect.left < rootW &&
                it.rect.bottom > 0f && it.rect.top < rootH
        }

        val containerModifier = if (anchor != null) {
            val left = lerp(anchor.rect.left, 0f, p)
            val top = lerp(anchor.rect.top, 0f, p)
            val widthPx = lerp(anchor.rect.width, rootW, p).coerceAtLeast(1f)
            val heightPx = lerp(anchor.rect.height, rootH, p).coerceAtLeast(1f)
            val cornerDp = lerp(anchor.cornerRadiusDp, 0f, p).coerceAtLeast(0f).dp
            val dragScale = (1f - combinedDismiss * 0.38f).coerceIn(0.58f, 1f)
            val dragCorner = if (combinedDismiss > 0.01f) (18f * combinedDismiss).dp else cornerDp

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
                    alpha = if (p < 0.12f) (p / 0.12f).coerceIn(0f, 1f) else 1f
                }
                .clip(RoundedCornerShape(dragCorner))
        } else {
            val baseScale = lerp(0.86f, 1f, p) * (1f - combinedDismiss * 0.35f).coerceIn(0.6f, 1f)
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

        Box(modifier = containerModifier) {
            Viewer(
                item = request.item,
                trim = request.trim,
                outside = request.outside,
                playerHolder = playerHolder,
                controlsAlpha = controlsAlpha,
                isClosing = dismissState.isClosing,
                closingSnapshot = dismissState.closingSnapshot,
                dismissState = dismissState,
                onRegisterFrameCapture = { captureFrameCallback = it },
                onInteractiveDismiss = { triggerClose(fromDrag = true) },
                onClose = { triggerClose(fromDrag = false) },
            )
        }
    }
}
