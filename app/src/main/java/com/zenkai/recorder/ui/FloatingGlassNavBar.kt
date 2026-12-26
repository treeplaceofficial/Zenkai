package com.zenkai.recorder.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Visual descriptor for a bottom navigation tab. */
data class NavTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

/** Extra bottom content padding so lists scroll cleanly above the floating dock. */
val FloatingDockBottomClearance = 104.dp

/** Extra bottom content padding for VideosScreen (floating dock + FAB above it). */
val FloatingDockFabBottomClearance = 172.dp

private val DockShape = RoundedCornerShape(32.dp)
private val PillShape = RoundedCornerShape(26.dp)

/**
 * Floating MD3 + Glass navigation dock with spring-animated sliding pill
 * and continuous horizontal finger scrubbing (tap or press-and-drag across tabs).
 *
 * All colors derive strictly from [MaterialTheme.colorScheme] so Light, Dark, and AMOLED
 * themes remain balanced across Android 8–17 without heavy third-party blur dependencies.
 */
@Composable
fun FloatingGlassNavBar(
    tabs: List<NavTab>,
    selectedTab: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.isEmpty()) return

    val cs = MaterialTheme.colorScheme
    val isLight = cs.surface.luminance() > 0.5f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val currentSelected by rememberUpdatedState(selectedTab)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentIsRtl by rememberUpdatedState(isRtl)

    var barWidthPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }

    val pillX = remember { Animatable(0f) }
    var pillInitialized by remember { mutableStateOf(false) }

    val tabCount = tabs.size
    val horizontalInsetPx = with(density) { 5.dp.toPx() }
    val innerWidthPx = (barWidthPx - horizontalInsetPx * 2f).coerceAtLeast(0f)
    val slotWidthPx = if (tabCount > 0) innerWidthPx / tabCount else 0f
    val maxPillOffsetPx = (innerWidthPx - slotWidthPx).coerceAtLeast(0f)

    fun visualSlotOf(tabIndex: Int): Int =
        if (isRtl) (tabCount - 1 - tabIndex).coerceIn(0, tabCount - 1)
        else tabIndex.coerceIn(0, tabCount - 1)

    // Keep the sliding pill synced with selectedTab when not actively scrubbing.
    LaunchedEffect(selectedTab, barWidthPx, isDragging, isRtl) {
        if (barWidthPx <= 0) return@LaunchedEffect
        val target = (visualSlotOf(selectedTab) * slotWidthPx).coerceIn(0f, maxPillOffsetPx)
        if (!pillInitialized) {
            pillX.snapTo(target)
            pillInitialized = true
        } else if (!isDragging) {
            pillX.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    // Subtle lift & brighter highlight while scrubbing.
    val pillScale by animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "pillScale",
    )

    val dockFill = cs.surfaceContainerHigh.copy(alpha = if (isLight) 0.88f else 0.82f)
    val dockTopGloss = Brush.verticalGradient(
        colors = listOf(
            cs.onSurface.copy(alpha = if (isLight) 0.06f else 0.09f),
            Color.Transparent,
        ),
    )
    val dockBorder = Brush.verticalGradient(
        colors = listOf(
            cs.onSurface.copy(alpha = if (isLight) 0.16f else 0.22f),
            cs.onSurface.copy(alpha = 0.05f),
        ),
    )
    val pillFill = Brush.verticalGradient(
        colors = listOf(
            cs.primary.copy(alpha = if (isDragging) (if (isLight) 0.22f else 0.30f) else (if (isLight) 0.16f else 0.22f)),
            cs.secondaryContainer.copy(alpha = if (isLight) 0.65f else 0.55f),
        ),
    )
    val pillBorder = Brush.verticalGradient(
        colors = listOf(
            cs.onSurface.copy(alpha = if (isDragging) 0.28f else (if (isLight) 0.18f else 0.20f)),
            cs.primary.copy(alpha = if (isLight) 0.10f else 0.14f),
        ),
    )

    fun performTickHaptic() {
        val code = if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
    }

    // Gradient reaches 100% opaque background before the bottom edge of the dock so list text
    // never bleeds through the gap below the dock or behind 3-button system navigation bars.
    val bottomBackdrop = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.34f to cs.background.copy(alpha = if (isLight) 0.86f else 0.90f),
        0.52f to cs.background,
        1.00f to cs.background,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bottomBackdrop)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = if (isLight) 12.dp else 16.dp,
                    shape = DockShape,
                    ambientColor = Color.Black.copy(alpha = if (isLight) 0.14f else 0.45f),
                    spotColor = Color.Black.copy(alpha = if (isLight) 0.18f else 0.55f),
                )
                .clip(DockShape)
                .background(dockFill)
                .background(dockTopGloss)
                .border(0.9.dp, dockBorder, DockShape)
                .onSizeChanged { barWidthPx = it.width }
                .pointerInput(tabCount) {
                    val slop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val downX = down.position.x
                        var scrubbing = false
                        var lastTab = currentSelected

                        fun slotAt(x: Float): Int {
                            val w = size.width.toFloat()
                            if (w <= 0f) return currentSelected
                            val raw = ((x / w) * tabCount).toInt().coerceIn(0, tabCount - 1)
                            return if (currentIsRtl) (tabCount - 1 - raw) else raw
                        }

                        fun updatePillForX(x: Float) {
                            val w = size.width.toFloat()
                            if (w <= 0f) return
                            val inset = 5.dp.toPx()
                            val inner = (w - inset * 2f).coerceAtLeast(0f)
                            val slotW = inner / tabCount
                            val maxOff = (inner - slotW).coerceAtLeast(0f)
                            val target = (x - inset - slotW / 2f).coerceIn(0f, maxOff)
                            scope.launch { pillX.snapTo(target) }
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val dx = change.position.x - downX
                            if (!scrubbing && abs(dx) > slop) {
                                scrubbing = true
                                isDragging = true
                            }
                            if (scrubbing) {
                                change.consume()
                                updatePillForX(change.position.x)
                                val next = slotAt(change.position.x)
                                if (next != lastTab) {
                                    lastTab = next
                                    performTickHaptic()
                                    currentOnSelect(next)
                                }
                            }
                        }

                        if (!scrubbing) {
                            val tapped = slotAt(downX)
                            if (tapped != currentSelected) {
                                performTickHaptic()
                                currentOnSelect(tapped)
                            }
                        }
                        isDragging = false
                    }
                },
        ) {
            // Sliding glass pill indicator (physical left-anchored + GPU-layer translationX for LTR & RTL).
            if (barWidthPx > 0 && slotWidthPx > 0f) {
                val pillWidthDp = with(density) { slotWidthPx.toDp() }
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.CenterLeft)
                        .padding(horizontal = 5.dp, vertical = 5.dp)
                        .fillMaxHeight()
                        .width(pillWidthDp)
                        .graphicsLayer {
                            translationX = pillX.value
                            scaleX = pillScale
                            scaleY = pillScale
                        }
                        .clip(PillShape)
                        .background(pillFill)
                        .border(0.8.dp, pillBorder, PillShape),
                )
            }

            // Tab icons and labels — color/scale animations stay strictly inside the dock.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val active = selectedTab == index
                    val contentColor by animateColorAsState(
                        targetValue = if (active) cs.tertiary else cs.onSurfaceVariant,
                        animationSpec = tween(130),
                        label = "tabColor",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (active) 1.06f else 1f,
                        animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
                        label = "tabScale",
                    )
                    val label = stringResource(tab.labelRes)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics(mergeDescendants = true) {
                                selected = active
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (active) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = contentColor,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
