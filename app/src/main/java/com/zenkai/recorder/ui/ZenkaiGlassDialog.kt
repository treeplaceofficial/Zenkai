package com.zenkai.recorder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.ui.theme.ZenkaiDesignGrid
import kotlinx.coroutines.launch
import java.util.UUID

/** Explicit lifecycle state machine for every modal overlay in [ZenkaiOverlayHost]. */
enum class OverlayLifecycle {
    ENTERING,
    VISIBLE,
    EXITING,
    REMOVED,
}

/** Shared MD3 + Glass tokens for floating surfaces (dialogs, sheets, menus). */
object ZenkaiGlassSurface {
    val DialogShape = ZenkaiDesignGrid.DialogShape
    val SheetShape = ZenkaiDesignGrid.SheetShape
    val MenuShape = RoundedCornerShape(18.dp)

    fun isLight(cs: ColorScheme): Boolean = cs.surface.luminance() > 0.5f

    /** Strictly 100% opaque modal surface (alpha = 1.0f) so underlying screen text never bleeds through. */
    fun modalBaseColor(cs: ColorScheme): Color = cs.surfaceContainerHigh

    /** Delicate top specular gloss layered over the opaque surface for MD3 + Glass depth. */
    fun modalTopGloss(cs: ColorScheme): Brush {
        val light = isLight(cs)
        return Brush.verticalGradient(
            colors = listOf(
                cs.onSurface.copy(alpha = if (light) 0.04f else 0.05f),
                Color.Transparent,
            ),
        )
    }

    fun modalBorder(cs: ColorScheme): Brush {
        val light = isLight(cs)
        return Brush.verticalGradient(
            colors = listOf(
                cs.onSurface.copy(alpha = if (light) 0.16f else 0.22f),
                cs.onSurface.copy(alpha = 0.05f),
            ),
        )
    }
}

internal sealed interface ModalOverlayEntry {
    val key: String
    var lifecycle: OverlayLifecycle
    var progress: Float
    var onDismissRequest: () -> Unit
    var dismissible: Boolean
}

/** Reactive dialog entry hosted in [ZenkaiOverlayHost] without any system WindowManager Dialog. */
internal class DialogOverlayEntry(
    override val key: String,
    onDismissRequest: () -> Unit,
    dismissible: Boolean,
    maxWidth: Dp,
    title: (@Composable () -> Unit)?,
    scrollable: Boolean,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    text: (@Composable ColumnScope.() -> Unit)?,
) : ModalOverlayEntry {
    override var lifecycle by mutableStateOf(OverlayLifecycle.ENTERING)
    override var progress by mutableFloatStateOf(0f)
    override var onDismissRequest by mutableStateOf(onDismissRequest)
    override var dismissible by mutableStateOf(dismissible)
    var maxWidth by mutableStateOf(maxWidth)
    var title by mutableStateOf(title)
    var scrollable by mutableStateOf(scrollable)
    var confirmButton by mutableStateOf(confirmButton)
    var dismissButton by mutableStateOf(dismissButton)
    var text by mutableStateOf(text)
}

/** Reactive bottom sheet entry hosted inside [ZenkaiOverlayHost] (replaces M3 ModalBottomSheet). */
internal class SheetOverlayEntry(
    override val key: String,
    onDismissRequest: () -> Unit,
    dismissible: Boolean,
    content: @Composable ColumnScope.() -> Unit,
) : ModalOverlayEntry {
    override var lifecycle by mutableStateOf(OverlayLifecycle.ENTERING)
    override var progress by mutableFloatStateOf(0f)
    override var onDismissRequest by mutableStateOf(onDismissRequest)
    override var dismissible by mutableStateOf(dismissible)
    var content by mutableStateOf(content)
}

/** Full-screen nested overlay entry (e.g. DiagnosticsScreen) hosted above the tabs without Dialog. */
internal class FullScreenOverlayEntry(
    val key: String,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var content by mutableStateOf(content)
}

/**
 * Root overlay coordinator that renders all app dialogs, bottom sheets, and full-screen overlays inside
 * the main Compose tree (zero `androidx.compose.ui.window.Dialog`, zero M3 `ModalBottomSheet`).
 *
 * Enforces:
 * - Explicit `ENTERING -> VISIBLE -> EXITING -> REMOVED` lifecycle with key deduplication
 * - Touch & Back ownership until `REMOVED` (underlying UI never receives clicks or Back during `EXITING`)
 * - Single unified `effectiveOverlayProgress` (`0f..1f`) driving both Scrim and API 31+ RenderEffect Blur
 */
class ZenkaiOverlayHostState {
    internal val modals = mutableStateListOf<ModalOverlayEntry>()
    internal val fullScreens = mutableStateListOf<FullScreenOverlayEntry>()

    val hasDialog: Boolean
        get() = modals.any { it.lifecycle != OverlayLifecycle.REMOVED }

    val hasFullScreen: Boolean
        get() = fullScreens.isNotEmpty()

    /** Single source of truth for root Blur and Scrim alpha (`0f..1f`). */
    val effectiveOverlayProgress: Float
        get() {
            val active = modals.lastOrNull { it.lifecycle != OverlayLifecycle.REMOVED } ?: return 0f
            return active.progress.coerceIn(0f, 1f)
        }

    internal fun addModal(entry: ModalOverlayEntry) {
        val existingIdx = modals.indexOfFirst { it.key == entry.key }
        if (existingIdx >= 0) {
            val existing = modals[existingIdx]
            if (existing.lifecycle == OverlayLifecycle.EXITING || existing.lifecycle == OverlayLifecycle.REMOVED) {
                modals[existingIdx] = entry
            }
            return
        }
        modals.add(entry)
    }

    /** Transitions an active modal to EXITING; idempotent against parallel dismiss calls. */
    internal fun requestExit(entry: ModalOverlayEntry) {
        if (entry.lifecycle == OverlayLifecycle.EXITING || entry.lifecycle == OverlayLifecycle.REMOVED) return
        entry.lifecycle = OverlayLifecycle.EXITING
    }

    /** Invokes dismiss callback only if the modal is interactive (ENTERING or VISIBLE). */
    internal fun dispatchDismiss(entry: ModalOverlayEntry) {
        if (!entry.dismissible) return
        if (entry.lifecycle == OverlayLifecycle.ENTERING || entry.lifecycle == OverlayLifecycle.VISIBLE) {
            entry.onDismissRequest()
        }
    }

    /** Completes removal once exit animation finishes. */
    internal fun completeRemoval(entry: ModalOverlayEntry) {
        entry.lifecycle = OverlayLifecycle.REMOVED
        entry.progress = 0f
        modals.remove(entry)
    }

    internal fun addFullScreen(entry: FullScreenOverlayEntry) {
        if (fullScreens.none { it.key == entry.key }) fullScreens.add(entry)
    }

    internal fun removeFullScreen(entry: FullScreenOverlayEntry) {
        fullScreens.remove(entry)
    }
}

val LocalZenkaiOverlayHost = staticCompositionLocalOf<ZenkaiOverlayHostState?> { null }

/** Registers a full-screen nested route (e.g. DiagnosticsScreen) in [ZenkaiOverlayHost]. */
@Composable
fun ZenkaiFullScreenOverlay(
    onDismissRequest: () -> Unit,
    key: String = remember { UUID.randomUUID().toString() },
    content: @Composable () -> Unit,
) {
    val host = LocalZenkaiOverlayHost.current
    if (host == null) {
        content()
        return
    }
    val entry = remember(key) { FullScreenOverlayEntry(key, onDismissRequest, content) }
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.content = content
    }
    DisposableEffect(host, entry) {
        host.addFullScreen(entry)
        onDispose { host.removeFullScreen(entry) }
    }
}

/**
 * Unified 100% opaque MD3 + Glass modal dialog rendered in the root [ZenkaiOverlayHost]:
 * - Zero `androidx.compose.ui.window.Dialog`: immune to OEM/HyperOS window animations and vertical drift (translationY = 0f)
 * - Scale 0.93 -> 1.0 (250 ms, EmphasizedDecelerate) on enter; 1.0 -> 0.95 (180 ms, EmphasizedAccelerate) on exit
 * - Synchronized root Scrim (`0.60f * progress`) and API 31+ RenderEffect Blur (`14.dp * progress`)
 * - Blocks underlying touches and Back until `REMOVED`
 */
@Composable
fun ZenkaiGlassDialog(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    maxWidth: Dp = ZenkaiDesignGrid.DialogMaxWidth,
    dismissible: Boolean = true,
    key: String = remember { UUID.randomUUID().toString() },
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val host = LocalZenkaiOverlayHost.current
    if (host == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = ZenkaiMotion.DIALOG_SCRIM_ALPHA))
                .imePadding()
                .padding(horizontal = ZenkaiDesignGrid.ScreenPadding, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            ZenkaiGlassDialogCard(title, scrollable, maxWidth, confirmButton, dismissButton, text)
        }
        return
    }
    val entry = remember(key) {
        DialogOverlayEntry(key, onDismissRequest, dismissible, maxWidth, title, scrollable, confirmButton, dismissButton, text)
    }
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.dismissible = dismissible
        entry.maxWidth = maxWidth
        entry.title = title
        entry.scrollable = scrollable
        entry.confirmButton = confirmButton
        entry.dismissButton = dismissButton
        entry.text = text
    }
    DisposableEffect(host, entry) {
        host.addModal(entry)
        onDispose { host.requestExit(entry) }
    }
}

/**
 * Unified 100% opaque bottom sheet rendered inside [ZenkaiOverlayHost] (replaces M3 ModalBottomSheet):
 * - Monolithic surface (`alpha = 1.0f`), `28.dp` top corners, `max = 520.dp` centered, `36x4.dp` drag handle
 * - Enter 270 ms (EmphasizedDecelerate), exit 195 ms (EmphasizedAccelerate)
 * - Dragging down synchronously modulates root Blur and Scrim
 */
@Composable
fun ZenkaiBottomSheet(
    onDismissRequest: () -> Unit,
    dismissible: Boolean = true,
    key: String = remember { UUID.randomUUID().toString() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalZenkaiOverlayHost.current
    if (host == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = ZenkaiMotion.DIALOG_SCRIM_ALPHA)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            ZenkaiSheetSurface(content = content)
        }
        return
    }
    val entry = remember(key) {
        SheetOverlayEntry(key, onDismissRequest, dismissible, content)
    }
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.dismissible = dismissible
        entry.content = content
    }
    DisposableEffect(host, entry) {
        host.addModal(entry)
        onDispose { host.requestExit(entry) }
    }
}

/** Semantic alias for [ZenkaiBottomSheet] hosted inside root [ZenkaiOverlayHost]. */
@Composable
fun ZenkaiModalSheet(
    onDismissRequest: () -> Unit,
    dismissible: Boolean = true,
    key: String = remember { UUID.randomUUID().toString() },
    content: @Composable ColumnScope.() -> Unit,
) = ZenkaiBottomSheet(onDismissRequest = onDismissRequest, dismissible = dismissible, key = key, content = content)

/** Root overlay host placed at the top of MainActivity's root Box. */
@Composable
fun ZenkaiOverlayHost(host: ZenkaiOverlayHostState) {
    // Full-screen nested overlays (e.g. DiagnosticsScreen)
    val activeFull = host.fullScreens.lastOrNull()
    var lastFull by remember { mutableStateOf<FullScreenOverlayEntry?>(null) }
    if (activeFull != null) lastFull = activeFull
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl

    AnimatedVisibility(
        visible = activeFull != null,
        enter = ZenkaiMotion.nestedEnter(isRtl),
        exit = ZenkaiMotion.nestedPopExit(isRtl),
        modifier = Modifier.fillMaxSize(),
    ) {
        lastFull?.let { entry ->
            entry.content()
        }
    }

    val topModal = host.modals.lastOrNull { it.lifecycle != OverlayLifecycle.REMOVED }

    // Top modal owns Back until REMOVED. During EXITING, Back is consumed as a no-op so it never leaks below.
    BackHandler(enabled = topModal != null) {
        topModal?.let { host.dispatchDismiss(it) }
    }

    if (host.modals.isNotEmpty()) {
        val scrimAlpha = (ZenkaiMotion.DIALOG_SCRIM_ALPHA * host.effectiveOverlayProgress).coerceIn(0f, 1f)
        val outsideInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                // Full-screen touch barrier active from ENTERING until REMOVED; underlying UI never receives events early.
                .pointerInput(topModal?.key, topModal?.lifecycle) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            // Allow click gesture below for scrim tap when visible, block everything during EXITING.
                            if (topModal?.lifecycle == OverlayLifecycle.EXITING) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .clickable(
                    interactionSource = outsideInteraction,
                    indication = null,
                    enabled = topModal != null && (topModal.lifecycle == OverlayLifecycle.ENTERING || topModal.lifecycle == OverlayLifecycle.VISIBLE),
                ) {
                    topModal?.let { host.dispatchDismiss(it) }
                },
        ) {
            host.modals.toList().forEach { entry ->
                when (entry) {
                    is DialogOverlayEntry -> HostedDialog(host, entry)
                    is SheetOverlayEntry -> HostedSheet(host, entry)
                }
            }
        }
    }
}

@Composable
private fun HostedDialog(host: ZenkaiOverlayHostState, entry: DialogOverlayEntry) {
    val anim = remember(entry.key) { Animatable(0f) }

    LaunchedEffect(entry.key, entry.lifecycle) {
        when (entry.lifecycle) {
            OverlayLifecycle.ENTERING -> {
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(ZenkaiMotion.DIALOG_ENTER_MS, easing = ZenkaiMotion.EmphasizedDecelerate),
                ) {
                    entry.progress = value
                }
                if (entry.lifecycle == OverlayLifecycle.ENTERING) {
                    entry.lifecycle = OverlayLifecycle.VISIBLE
                    entry.progress = 1f
                }
            }
            OverlayLifecycle.EXITING -> {
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(ZenkaiMotion.DIALOG_EXIT_MS, easing = ZenkaiMotion.EmphasizedAccelerate),
                ) {
                    entry.progress = value
                }
                host.completeRemoval(entry)
            }
            else -> Unit
        }
    }

    val p = anim.value.coerceIn(0f, 1f)
    val scale = if (entry.lifecycle == OverlayLifecycle.EXITING) {
        ZenkaiMotion.DIALOG_EXIT_SCALE + (1f - ZenkaiMotion.DIALOG_EXIT_SCALE) * p
    } else {
        ZenkaiMotion.DIALOG_INITIAL_SCALE + (1f - ZenkaiMotion.DIALOG_INITIAL_SCALE) * p
    }
    val exiting = entry.lifecycle == OverlayLifecycle.EXITING

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = ZenkaiDesignGrid.ScreenPadding, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    alpha = p
                    translationY = 0f
                    transformOrigin = TransformOrigin.Center
                },
        ) {
            ZenkaiGlassDialogCard(
                title = entry.title,
                scrollable = entry.scrollable,
                maxWidth = entry.maxWidth,
                confirmButton = entry.confirmButton,
                dismissButton = entry.dismissButton,
                text = entry.text,
            )
            // Disable overlay interactivity during EXITING without releasing the touch barrier.
            if (exiting) {
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun HostedSheet(host: ZenkaiOverlayHostState, entry: SheetOverlayEntry) {
    val scope = rememberCoroutineScope()
    val anim = remember(entry.key) { Animatable(0f) }
    var sheetHeightPx by remember(entry.key) { mutableIntStateOf(0) }
    val dragOffsetPx = remember(entry.key) { Animatable(0f) }

    fun syncProgress() {
        val h = sheetHeightPx.coerceAtLeast(1).toFloat()
        val dragFactor = (1f - (dragOffsetPx.value / h)).coerceIn(0f, 1f)
        entry.progress = (anim.value * dragFactor).coerceIn(0f, 1f)
    }

    LaunchedEffect(entry.key, entry.lifecycle) {
        when (entry.lifecycle) {
            OverlayLifecycle.ENTERING -> {
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(ZenkaiMotion.SHEET_ENTER_MS, easing = ZenkaiMotion.EmphasizedDecelerate),
                ) {
                    syncProgress()
                }
                if (entry.lifecycle == OverlayLifecycle.ENTERING) {
                    entry.lifecycle = OverlayLifecycle.VISIBLE
                    syncProgress()
                }
            }
            OverlayLifecycle.EXITING -> {
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(ZenkaiMotion.SHEET_EXIT_MS, easing = ZenkaiMotion.EmphasizedAccelerate),
                ) {
                    syncProgress()
                }
                host.completeRemoval(entry)
            }
            else -> Unit
        }
    }

    val exiting = entry.lifecycle == OverlayLifecycle.EXITING
    val p = anim.value.coerceIn(0f, 1f)
    val baseTranslationY = if (sheetHeightPx > 0) (1f - p) * sheetHeightPx else 0f
    val totalTranslationY = (baseTranslationY + dragOffsetPx.value).coerceAtLeast(0f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .imePadding()
            .padding(top = 12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .onSizeChanged { if (!exiting && it.height > 0) sheetHeightPx = it.height }
                .graphicsLayer {
                    translationY = totalTranslationY
                    alpha = if (sheetHeightPx == 0) p else 1f
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    enabled = entry.dismissible && !exiting,
                    state = rememberDraggableState { delta ->
                        val next = (dragOffsetPx.value + delta).coerceAtLeast(0f)
                        scope.launch {
                            dragOffsetPx.snapTo(next)
                            syncProgress()
                        }
                    },
                    onDragStopped = { velocity ->
                        val h = sheetHeightPx.coerceAtLeast(1).toFloat()
                        if (dragOffsetPx.value > h * 0.28f || velocity > 1100f) {
                            host.dispatchDismiss(entry)
                        } else {
                            scope.launch {
                                dragOffsetPx.animateTo(0f, ZenkaiMotion.MicroSpring) { syncProgress() }
                            }
                        }
                    },
                ),
        ) {
            ZenkaiSheetSurface(content = entry.content)
            if (exiting) {
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun ZenkaiSheetSurface(content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val light = ZenkaiGlassSurface.isLight(cs)
    val baseColor = ZenkaiGlassSurface.modalBaseColor(cs)
    val sheetInteraction = remember { MutableInteractionSource() }
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = Modifier
            .widthIn(max = ZenkaiDesignGrid.SheetMaxWidth)
            .fillMaxWidth()
            .heightIn(max = maxSheetHeight)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .shadow(
                elevation = if (light) 16.dp else 24.dp,
                shape = ZenkaiDesignGrid.SheetShape,
                ambientColor = Color.Black.copy(alpha = if (light) 0.16f else 0.50f),
                spotColor = Color.Black.copy(alpha = if (light) 0.20f else 0.60f),
            )
            .clip(ZenkaiDesignGrid.SheetShape)
            .background(baseColor)
            .background(ZenkaiGlassSurface.modalTopGloss(cs))
            .border(ZenkaiDesignGrid.BorderRegular, ZenkaiGlassSurface.modalBorder(cs), ZenkaiDesignGrid.SheetShape)
            .clickable(interactionSource = sheetInteraction, indication = null) {}
            .padding(horizontal = 20.dp)
            .padding(top = 12.dp, bottom = navBottom + ZenkaiDesignGrid.SheetBottomMargin),
    ) {
        CompositionLocalProvider(LocalContentColor provides cs.onSurface) {
            // Unified 36x4dp drag handle inside the monolithic opaque surface.
            Box(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(width = ZenkaiDesignGrid.SheetDragHandleWidth, height = ZenkaiDesignGrid.SheetDragHandleHeight)
                        .clip(CircleShape)
                        .background(cs.outline.copy(alpha = 0.45f)),
                )
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZenkaiGlassDialogCard(
    title: (@Composable () -> Unit)?,
    scrollable: Boolean,
    maxWidth: Dp,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    text: (@Composable ColumnScope.() -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    val light = ZenkaiGlassSurface.isLight(cs)
    val baseColor = ZenkaiGlassSurface.modalBaseColor(cs)
    val dividerColor = cs.outlineVariant.copy(alpha = 0.55f)
    val scrollbarColor = cs.onSurfaceVariant.copy(alpha = 0.35f)
    val cfg = LocalConfiguration.current
    val maxHeight = (cfg.screenHeightDp * if (cfg.screenWidthDp >= 600) 0.88f else 0.84f).dp
    val cardInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .shadow(
                elevation = if (light) 14.dp else 20.dp,
                shape = ZenkaiGlassSurface.DialogShape,
                ambientColor = Color.Black.copy(alpha = if (light) 0.16f else 0.50f),
                spotColor = Color.Black.copy(alpha = if (light) 0.20f else 0.60f),
            )
            .clip(ZenkaiGlassSurface.DialogShape)
            .background(baseColor)
            .background(ZenkaiGlassSurface.modalTopGloss(cs))
            .border(ZenkaiDesignGrid.BorderRegular, ZenkaiGlassSurface.modalBorder(cs), ZenkaiGlassSurface.DialogShape)
            .clickable(interactionSource = cardInteraction, indication = null) {}
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides cs.onSurface) {
            if (title != null) {
                ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                    title()
                }
                if (text != null) Spacer(Modifier.height(10.dp))
            }

            if (text != null) {
                if (scrollable) {
                    val scrollState = rememberScrollState()
                    val showDivider = scrollState.canScrollForward || scrollState.canScrollBackward
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .drawBehind {
                                if (showDivider) {
                                    val stroke = ZenkaiDesignGrid.BorderThin.toPx()
                                    val y = size.height - stroke / 2f
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = stroke,
                                    )
                                }
                                // Subtle vertical scrollbar indicator whenever content overflows.
                                if (scrollState.maxValue > 0 && size.height > 24f) {
                                    val totalH = size.height + scrollState.maxValue
                                    val thumbH = ((size.height / totalH) * size.height).coerceIn(28f, size.height * 0.65f)
                                    val frac = scrollState.value.toFloat() / scrollState.maxValue.toFloat()
                                    val thumbY = frac * (size.height - thumbH)
                                    val barW = 3.dp.toPx()
                                    drawRoundRect(
                                        color = scrollbarColor,
                                        topLeft = Offset(size.width - barW, thumbY),
                                        size = androidx.compose.ui.geometry.Size(barW, thumbH),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
                                    )
                                }
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(end = if (scrollState.maxValue > 0) 8.dp else 0.dp, bottom = 6.dp),
                            content = text,
                        )
                        if (scrollState.canScrollBackward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(baseColor, Color.Transparent),
                                        ),
                                    ),
                            )
                        }
                        if (scrollState.canScrollForward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(16.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.Transparent, baseColor),
                                        ),
                                    ),
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        content = text,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            DialogActionsRow {
                if (dismissButton != null) dismissButton()
                confirmButton()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogActionsRow(content: @Composable FlowRowScope.() -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

/** Unified 100% opaque MD3 + Glass dropdown menu matching floating modal surfaces. */
@Composable
fun ZenkaiGlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val maxMenuHeight = (LocalConfiguration.current.screenHeightDp * 0.68f).dp
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier
            .widthIn(min = 216.dp, max = 300.dp)
            .heightIn(max = maxMenuHeight),
        shape = ZenkaiGlassSurface.MenuShape,
        containerColor = ZenkaiGlassSurface.modalBaseColor(cs),
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(ZenkaiDesignGrid.BorderRegular, ZenkaiGlassSurface.modalBorder(cs)),
        content = content,
    )
}
