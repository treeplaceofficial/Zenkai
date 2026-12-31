package com.zenkai.recorder.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.ui.fmtDur
import kotlin.math.roundToInt

private val TimelinePillShape = RoundedCornerShape(22.dp)
private val ScrubChipShape = RoundedCornerShape(12.dp)
private val MarkDotColor = Color(0xFFFFC857)

/**
 * Clean, OEM-neutral system-style video timeline scrubber.
 *
 * Replaces Material 3's bulky tall-handle Slider with a thin continuous rounded capsule track,
 * a subtle circular thumb that expands smoothly while dragging, optional moment-mark dots,
 * and a floating frosted time preview chip above the finger during scrubbing.
 */
@Composable
internal fun VideoTimelineBar(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    marks: List<Long>,
    onScrubStart: () -> Unit,
    onScrub: (Long) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = durationMs.coerceAtLeast(0L)
    val safePos = positionMs.coerceIn(0L, safeDuration.coerceAtLeast(1L))
    val externalFrac = if (safeDuration > 0L) (safePos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f) else 0f

    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(externalFrac) }
    var trackWidthPx by remember { mutableIntStateOf(0) }

    val activeFrac = if (dragging) dragFrac else externalFrac
    val shownPosMs = if (dragging) (dragFrac * safeDuration).toLong() else safePos

    val latestDuration by rememberUpdatedState(safeDuration)
    val latestOnStart by rememberUpdatedState(onScrubStart)
    val latestOnScrub by rememberUpdatedState(onScrub)
    val latestOnEnd by rememberUpdatedState(onScrubEnd)

    val trackHeight by animateDpAsState(
        targetValue = if (dragging) 7.dp else 4.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "timelineTrackHeight",
    )
    val thumbDiameter by animateDpAsState(
        targetValue = if (dragging) 15.dp else 11.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "timelineThumbSize",
    )

    val textShadow = remember {
        Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, 1f), blurRadius = 3f)
    }

    // Timeline strictly LTR across all locales (including RTL ar/ur/fa).
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier = modifier.fillMaxWidth()) {
            // Floating time preview chip while dragging so the finger never obscures the timestamp.
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            ) {
                val maxW = with(LocalDensity.current) { maxWidth.toPx() }
                val chipWidthPx = with(LocalDensity.current) { 74.dp.toPx() }
                val rawX = (activeFrac * maxW - chipWidthPx / 2f).coerceIn(0f, (maxW - chipWidthPx).coerceAtLeast(0f))
                androidx.compose.animation.AnimatedVisibility(
                    visible = dragging && safeDuration > 0L,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.offset { IntOffset(rawX.roundToInt(), 0) },
                ) {
                    Box(
                        modifier = Modifier
                            .clip(ScrubChipShape)
                            .background(Color.Black.copy(alpha = 0.76f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.18f), ScrubChipShape)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = fmtDur(shownPosMs),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            // Frosted neutral capsule bar (matches system players while staying OEM-neutral).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TimelinePillShape)
                    .background(Color.Black.copy(alpha = 0.46f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.14f), TimelinePillShape)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (!isPlaying && !dragging) fmtDurMs(shownPosMs) else fmtDur(shownPosMs),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        shadow = textShadow,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp)
                        .height(36.dp)
                        .onSizeChanged { trackWidthPx = it.width }
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(activeFrac, 0f..1f)
                        }
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val w = trackWidthPx.toFloat().coerceAtLeast(1f)
                                val f = (offset.x / w).coerceIn(0f, 1f)
                                latestOnStart()
                                latestOnScrub((f * latestDuration).toLong())
                                latestOnEnd()
                            }
                        }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    dragging = true
                                    val w = trackWidthPx.toFloat().coerceAtLeast(1f)
                                    val f = (offset.x / w).coerceIn(0f, 1f)
                                    dragFrac = f
                                    latestOnStart()
                                    latestOnScrub((f * latestDuration).toLong())
                                },
                                onDragEnd = {
                                    dragging = false
                                    latestOnEnd()
                                },
                                onDragCancel = {
                                    dragging = false
                                    latestOnEnd()
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val w = trackWidthPx.toFloat().coerceAtLeast(1f)
                                    val f = (change.position.x / w).coerceIn(0f, 1f)
                                    dragFrac = f
                                    latestOnScrub((f * latestDuration).toLong())
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val cy = size.height / 2f
                        val th = trackHeight.toPx()
                        val corner = CornerRadius(th / 2f, th / 2f)
                        val r = thumbDiameter.toPx() / 2f
                        val usableStart = r
                        val usableEnd = (size.width - r).coerceAtLeast(usableStart)
                        val usableW = (usableEnd - usableStart).coerceAtLeast(1f)
                        val thumbX = usableStart + activeFrac * usableW

                        // Continuous inactive capsule track
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.26f),
                            topLeft = Offset(usableStart, cy - th / 2f),
                            size = Size(usableW, th),
                            cornerRadius = corner,
                        )

                        // Continuous active fill (pure crisp white, OEM-neutral)
                        val fillW = (thumbX - usableStart).coerceAtLeast(0f)
                        if (fillW > 0f) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.96f),
                                topLeft = Offset(usableStart, cy - th / 2f),
                                size = Size(fillW, th),
                                cornerRadius = corner,
                            )
                        }

                        // Subtle moment-mark ticks inside the track
                        if (safeDuration > 0L && marks.isNotEmpty()) {
                            val dotR = (th * 0.34f).coerceIn(1.5.dp.toPx(), 2.8.dp.toPx())
                            for (m in marks) {
                                val mf = (m.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                                val mx = usableStart + mf * usableW
                                drawCircle(
                                    color = MarkDotColor,
                                    radius = dotR,
                                    center = Offset(mx, cy),
                                )
                            }
                        }

                        // Soft dark contrast halo under the thumb so it stays crisp over light video
                        drawCircle(
                            color = Color.Black.copy(alpha = if (dragging) 0.42f else 0.30f),
                            radius = r + 1.5.dp.toPx(),
                            center = Offset(thumbX, cy),
                        )
                        if (dragging) {
                            drawCircle(
                                color = Color.White.copy(alpha = 0.24f),
                                radius = r + 5.dp.toPx(),
                                center = Offset(thumbX, cy),
                            )
                        }
                        // Clean circular white thumb
                        drawCircle(
                            color = Color.White,
                            radius = r,
                            center = Offset(thumbX, cy),
                        )
                    }
                }

                Text(
                    text = fmtDur(safeDuration),
                    color = Color.White.copy(alpha = 0.80f),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                        shadow = textShadow,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
