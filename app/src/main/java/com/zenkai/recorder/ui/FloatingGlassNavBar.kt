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
val FloatingDockBottomClearance = 144.dp

/** Extra bottom content padding for VideosScreen (floating dock + FAB above it). */
val FloatingDockFabBottomClearance = 196.dp

private val DockShape = RoundedCornerShape(32.dp)
private val PillShape = RoundedCornerShape(26.dp)

/**
 * Floating MD3 + Glass navigation dock with spring-animated sliding pill
 * and continuous horizontal finger scrubbing (tap or press-and-drag across tabs).
 *
 * All colors derive strictly from [MaterialTheme.colorScheme] so Light, Dark, and AMOLED
 * themes remain balanced across Android 10–17 without heavy third-party blur dependencies.
 */
@Composable
fun FloatingGlassNavBar(
    tabs: List<NavTab>,
    selectedTab: Int,
    pageProgress: Float,
    onTapTab: (Int) -> Unit,
    onScrubProgress: (Float) -> Unit,
    onScrubEnd: (Int) -> Unit,
    modifier: Modifier = Modifier,
    badgedTabs: Set<Int> = emptySet(),
) {
    if (tabs.isEmpty()) return

    val cs = MaterialTheme.colorScheme
    val isLight = cs.surface.luminance() > 0.5f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val view = LocalView.current

    val currentSelected by rememberUpdatedState(selectedTab)
    val currentOnTap by rememberUpdatedState(onTapTab)
    val currentOnScrub by rememberUpdatedState(onScrubProgress)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)
    val currentIsRtl by rememberUpdatedState(isRtl)

    var barWidthPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }

    val tabCount = tabs.size
    val maxIndexF = (tabCount - 1).coerceAtLeast(0).toFloat()
    val horizontalInsetPx = with(density) { 5.dp.toPx() }
    val innerWidthPx = (barWidthPx - horizontalInsetPx * 2f).coerceAtLeast(0f)
    val slotWidthPx = if (tabCount > 0) innerWidthPx / tabCount else 0f
    val maxPillOffsetPx = (innerWidthPx - slotWidthPx).coerceAtLeast(0f)

    // Single source of truth: pill X tracks HorizontalPager's continuous progress 1-to-1.
    val clampedProgress = pageProgress.coerceIn(0f, maxIndexF)
    val visualProgress = if (isRtl) (maxIndexF - clampedProgress) else clampedProgress
    val pillTranslationX = (visualProgress * slotWidthPx).coerceIn(0f, maxPillOffsetPx)

    // Subtle lift & brighter highlight while scrubbing.
    val pillScale by animateFloatAsState(
        targetValue = if (isDragging) 1.04f else 1f,
        animationSpec = ZenkaiMotion.MicroSpring,
        label = "pillScale",
    )

    // 100% opaque dock surface so scrolled card content never bleeds through tab icons/labels.
    val dockFill = cs.surfaceContainerHigh
    val dockTopGloss = Brush.verticalGradient(
        colors = listOf(
            cs.onSurface.copy(alpha = if (isLight) 0.05f else 0.08f),
            Color.Transparent,
        ),
    )
    val dockBorder = Brush.verticalGradient(
        colors = listOf(
            cs.onSurface.copy(alpha = if (isLight) 0.16f else 0.24f),
            cs.onSurface.copy(alpha = 0.06f),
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

    // Backdrop reaches 100% opaque background before the top edge of the dock so scrolled card text
    // never bleeds behind tab labels, under the dock gap, or behind 3-button system navigation bars.
    val bottomBackdrop = Brush.verticalGradient(
        0.00f to Color.Transparent,
        0.16f to cs.background.copy(alpha = 0.94f),
        0.28f to cs.background,
        1.00f to cs.background,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bottomBackdrop)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp, bottom = 10.dp),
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

                        fun progressAt(x: Float): Float {
                            val w = size.width.toFloat()
                            if (w <= 0f) return currentSelected.toFloat()
                            val inset = 5.dp.toPx()
                            val inner = (w - inset * 2f).coerceAtLeast(1f)
                            val slotW = inner / tabCount
                            val visual = ((x - inset - slotW / 2f) / slotW).coerceIn(0f, maxIndexF)
                            return if (currentIsRtl) (maxIndexF - visual) else visual
                        }

                        fun slotAt(x: Float): Int {
                            val w = size.width.toFloat()
                            if (w <= 0f) return currentSelected
                            val raw = ((x / w) * tabCount).toInt().coerceIn(0, tabCount - 1)
                            return if (currentIsRtl) (tabCount - 1 - raw) else raw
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
                                val targetProgress = progressAt(change.position.x)
                                currentOnScrub(targetProgress)
                                val nearest = kotlin.math.round(targetProgress).toInt().coerceIn(0, tabCount - 1)
                                if (nearest != lastTab) {
                                    lastTab = nearest
                                    performTickHaptic()
                                }
                            }
                        }

                        if (!scrubbing) {
                            val tapped = slotAt(downX)
                            if (tapped != currentSelected) {
                                performTickHaptic()
                                currentOnTap(tapped)
                            }
                        } else {
                            currentOnScrubEnd(lastTab)
                        }
                        isDragging = false
                    }
                },
        ) {
            // Sliding glass pill indicator synced 1-to-1 with HorizontalPager progress (LTR & RTL).
            if (barWidthPx > 0 && slotWidthPx > 0f) {
                val pillWidthDp = with(density) { slotWidthPx.toDp() }
                Box(
                    modifier = Modifier
                        .align(AbsoluteAlignment.CenterLeft)
                        .padding(horizontal = 5.dp, vertical = 5.dp)
                        .fillMaxHeight()
                        .width(pillWidthDp)
                        .graphicsLayer {
                            translationX = pillTranslationX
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
                        Box {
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
                            if (index in badgedTabs) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .clip(androidx.compose.foundation.shape.CircleShape)
                                        .background(cs.error),
                                )
                            }
                        }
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
