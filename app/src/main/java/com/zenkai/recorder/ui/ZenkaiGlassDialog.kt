package com.zenkai.recorder.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shared MD3 + Glass tokens for floating surfaces (dialogs, sheets, menus). */
object ZenkaiGlassSurface {
    val DialogShape = RoundedCornerShape(26.dp)
    val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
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

/** Reactive dialog entry hosted in [ZenkaiOverlayHost] without any system WindowManager Dialog. */
internal class DialogOverlayEntry(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)?,
    scrollable: Boolean,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    text: (@Composable ColumnScope.() -> Unit)?,
) {
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var title by mutableStateOf(title)
    var scrollable by mutableStateOf(scrollable)
    var confirmButton by mutableStateOf(confirmButton)
    var dismissButton by mutableStateOf(dismissButton)
    var text by mutableStateOf(text)
}

/** Full-screen nested overlay entry (e.g. DiagnosticsScreen) hosted above the tabs without Dialog. */
internal class FullScreenOverlayEntry(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    var onDismissRequest by mutableStateOf(onDismissRequest)
    var content by mutableStateOf(content)
}

/**
 * Root overlay coordinator that renders all app dialogs and full-screen overlays inside
 * the main Compose tree (zero `androidx.compose.ui.window.Dialog`, zero vertical shift)
 * and coordinates synchronized root blur for both dialogs and `ModalBottomSheet`s.
 */
class ZenkaiOverlayHostState {
    internal val dialogs = mutableStateListOf<DialogOverlayEntry>()
    internal val fullScreens = mutableStateListOf<FullScreenOverlayEntry>()
    private var sheetBlurCount by mutableIntStateOf(0)

    val hasDialog: Boolean get() = dialogs.isNotEmpty()
    val hasFullScreen: Boolean get() = fullScreens.isNotEmpty()
    val shouldBlurRoot: Boolean get() = dialogs.isNotEmpty() || sheetBlurCount > 0

    internal fun addDialog(entry: DialogOverlayEntry) {
        if (entry !in dialogs) dialogs.add(entry)
    }

    internal fun removeDialog(entry: DialogOverlayEntry) {
        dialogs.remove(entry)
    }

    internal fun addFullScreen(entry: FullScreenOverlayEntry) {
        if (entry !in fullScreens) fullScreens.add(entry)
    }

    internal fun removeFullScreen(entry: FullScreenOverlayEntry) {
        fullScreens.remove(entry)
    }

    fun acquireSheetBlur() {
        sheetBlurCount++
    }

    fun releaseSheetBlur() {
        if (sheetBlurCount > 0) sheetBlurCount--
    }
}

val LocalZenkaiOverlayHost = staticCompositionLocalOf<ZenkaiOverlayHostState?> { null }

/** Registers a full-screen nested route (e.g. DiagnosticsScreen) in [ZenkaiOverlayHost]. */
@Composable
fun ZenkaiFullScreenOverlay(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val host = LocalZenkaiOverlayHost.current
    if (host == null) {
        content()
        return
    }
    val entry = remember { FullScreenOverlayEntry(onDismissRequest, content) }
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
 * - Zero `androidx.compose.ui.window.Dialog`: immune to OEM/HyperOS window animations and vertical drift (0 px Y shift)
 * - Smooth Material 3 Emphasized Motion entrance (`scaleIn 0.92 -> 1.0` spring + `fadeIn`) and exit (`scaleOut 0.95` + `fadeOut`)
 * - Synchronized root scrim (`0f <-> 0.62f`) and Android 12+ root blur (`0dp <-> 14dp`)
 * - Symmetrical compact geometry (18dp top visual inset == ~18dp bottom visual inset around action buttons)
 * - Automatic vertical scroll with matching opaque fade edges & zero-height-shift hairline divider
 */
@Composable
fun ZenkaiGlassDialog(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val host = LocalZenkaiOverlayHost.current
    if (host == null) {
        // Fallback for isolated previews without root host.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = ZenkaiMotion.DIALOG_SCRIM_ALPHA))
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            ZenkaiGlassDialogCard(title, scrollable, confirmButton, dismissButton, text)
        }
        return
    }
    val entry = remember {
        DialogOverlayEntry(onDismissRequest, title, scrollable, confirmButton, dismissButton, text)
    }
    SideEffect {
        entry.onDismissRequest = onDismissRequest
        entry.title = title
        entry.scrollable = scrollable
        entry.confirmButton = confirmButton
        entry.dismissButton = dismissButton
        entry.text = text
    }
    DisposableEffect(host, entry) {
        host.addDialog(entry)
        onDispose { host.removeDialog(entry) }
    }
}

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

    // Modal dialogs: keep last entry alive during exit animation so scaleOut + fadeOut finish cleanly.
    val activeDialog = host.dialogs.lastOrNull()
    var lastDialog by remember { mutableStateOf<DialogOverlayEntry?>(null) }
    if (activeDialog != null) lastDialog = activeDialog
    val dialogVisible = activeDialog != null

    BackHandler(enabled = dialogVisible) {
        activeDialog?.onDismissRequest?.invoke()
    }

    val scrimAlpha by animateFloatAsState(
        targetValue = if (dialogVisible) ZenkaiMotion.DIALOG_SCRIM_ALPHA else 0f,
        animationSpec = tween(
            durationMillis = if (dialogVisible) ZenkaiMotion.DIALOG_FADE_IN_MS else ZenkaiMotion.DIALOG_FADE_OUT_MS,
            easing = ZenkaiMotion.StandardEasing,
        ),
        label = "dialogScrim",
    )

    if (dialogVisible || scrimAlpha > 0.005f) {
        val outsideInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .then(
                    if (dialogVisible) {
                        Modifier.clickable(interactionSource = outsideInteraction, indication = null) {
                            activeDialog?.onDismissRequest?.invoke()
                        }
                    } else {
                        Modifier
                    },
                )
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(
                visible = dialogVisible,
                enter = ZenkaiMotion.dialogEnter(),
                exit = ZenkaiMotion.dialogExit(),
            ) {
                lastDialog?.let { entry ->
                    ZenkaiGlassDialogCard(
                        title = entry.title,
                        scrollable = entry.scrollable,
                        confirmButton = entry.confirmButton,
                        dismissButton = entry.dismissButton,
                        text = entry.text,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZenkaiGlassDialogCard(
    title: (@Composable () -> Unit)?,
    scrollable: Boolean,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)?,
    text: (@Composable ColumnScope.() -> Unit)?,
) {
    val cs = MaterialTheme.colorScheme
    val light = ZenkaiGlassSurface.isLight(cs)
    val baseColor = ZenkaiGlassSurface.modalBaseColor(cs)
    val dividerColor = cs.outlineVariant.copy(alpha = 0.55f)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp
    val cardInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 460.dp)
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
            .border(0.9.dp, ZenkaiGlassSurface.modalBorder(cs), ZenkaiGlassSurface.DialogShape)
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
                                    val stroke = 0.8.dp.toPx()
                                    val y = size.height - stroke / 2f
                                    drawLine(
                                        color = dividerColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = stroke,
                                    )
                                }
                            },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .padding(bottom = 6.dp),
                            content = text,
                        )
                        if (scrollState.canScrollBackward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(16.dp)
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
                                    .height(18.dp)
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
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = ZenkaiGlassSurface.MenuShape,
        containerColor = ZenkaiGlassSurface.modalBaseColor(cs),
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(0.9.dp, ZenkaiGlassSurface.modalBorder(cs)),
        content = content,
    )
}
