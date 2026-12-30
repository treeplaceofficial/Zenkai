package com.zenkai.recorder.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Unified Zenkai linear progress bar replacing all direct Material3 LinearProgressIndicator calls:
 * - Zero stop indicator dot (`drawStopIndicator = {}`)
 * - Zero gap between active bar and track (`gapSize = 0.dp`)
 * - 6.dp height, 50% pill rounding (`CircleShape`), balanced contrast in Light, Dark, and AMOLED.
 */
@Composable
fun ZenkaiLinearProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val cs = MaterialTheme.colorScheme
    val isLight = cs.surface.luminance() > 0.5f
    val trackColor = if (isLight) {
        cs.surfaceContainerHighest
    } else {
        cs.outlineVariant.copy(alpha = 0.65f)
    }
    LinearProgressIndicator(
        progress = { progress().coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** Indeterminate variant of [ZenkaiLinearProgressBar] for unmeasurable stages. */
@Composable
fun ZenkaiLinearProgressBar(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val cs = MaterialTheme.colorScheme
    val isLight = cs.surface.luminance() > 0.5f
    val trackColor = if (isLight) {
        cs.surfaceContainerHighest
    } else {
        cs.outlineVariant.copy(alpha = 0.65f)
    }
    LinearProgressIndicator(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape),
        color = color,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
    )
}
