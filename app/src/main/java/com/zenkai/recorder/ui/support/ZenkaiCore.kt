package com.zenkai.recorder.ui.support

import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenkai.recorder.BuildConfig
import com.zenkai.recorder.R
import com.zenkai.recorder.ui.AppIcon
import com.zenkai.recorder.ui.ZenkaiFullScreenOverlay
import com.zenkai.recorder.ui.prefs
import com.zenkai.recorder.ui.save
import com.zenkai.recorder.update.ApkVerifier
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * Interactive 120 FPS collector card & energy-pulse overlay hidden behind the Support icon.
 * - Long-press opens the 3D-tiltable collector card; 7 taps activates full overdrive & unlocks the Gold app icon.
 */
@Composable
internal fun ZenkaiCoreOverlay(
    initialOverdrive: Boolean,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val p = prefs()
    val versionCode = remember { ApkVerifier.installedVersionCode(ctx) }
    val displayHz = remember {
        runCatching {
            val dm = ctx.getSystemService(DisplayManager::class.java)
            val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
            d.supportedModes.maxOfOrNull { it.refreshRate.toInt() } ?: d.refreshRate.toInt()
        }.getOrDefault(60)
    }

    var overdrive by remember(initialOverdrive, p.coreUnlocked) { mutableStateOf(initialOverdrive || p.coreUnlocked) }
    var cardTaps by remember { mutableIntStateOf(0) }
    var lastCardTapMs by remember { mutableLongStateOf(0L) }
    var phase by remember { mutableFloatStateOf(0f) }
    var liveFps by remember { mutableIntStateOf(displayHz) }

    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val pulseBoost = remember { Animatable(if (initialOverdrive) 1f else 0.35f) }

    // VSync-driven 120 FPS animation clock + live frame-rate sampler.
    LaunchedEffect(Unit) {
        var lastNs = 0L
        var frames = 0
        var windowStartNs = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNs != 0L) {
                    val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    phase = (phase + dt * (if (overdrive) 1.55f else 0.9f)) % (2f * PI.toFloat() * 100f)
                }
                lastNs = now
                if (windowStartNs == 0L) windowStartNs = now
                frames++
                val elapsed = now - windowStartNs
                if (elapsed >= 500_000_000L) {
                    liveFps = ((frames * 1_000_000_000L) / elapsed).toInt().coerceIn(24, 240)
                    frames = 0
                    windowStartNs = now
                }
            }
        }
    }

    val goldColor = Color(0xFFFFC845)
    val crimsonColor = Color(0xFFE53935)
    val accent = if (overdrive) goldColor else crimsonColor
    val iconId = if (overdrive) AppIcon.GOLD_ID else AppIcon.normalize(p.icon)
    val iconBitmap = remember(iconId) { AppIcon.bitmap(ctx, iconId, 256)?.asImageBitmap() }
    val goldActive = AppIcon.normalize(p.icon) == AppIcon.GOLD_ID

    fun triggerPulse(heavy: Boolean = false) {
        val code = if (heavy) {
            HapticFeedbackConstants.LONG_PRESS
        } else if (Build.VERSION.SDK_INT >= 34) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(code)
        scope.launch {
            pulseBoost.snapTo(1.2f)
            pulseBoost.animateTo(if (overdrive) 0.7f else 0.35f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessLow))
        }
    }

    ZenkaiFullScreenOverlay(onDismissRequest = onClose, key = "zenkai_core_overlay") {
        BackHandler(enabled = true) { onClose() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050507))
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            // Live 120 FPS concentric reactor waves & orbital sparks.
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val maxR = size.minDimension * 0.62f
                val boost = pulseBoost.value

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = (0.24f * boost).coerceIn(0.08f, 0.34f)),
                            accent.copy(alpha = 0.05f),
                            Color.Transparent,
                        ),
                        center = Offset(cx, cy),
                        radius = maxR * 1.15f,
                    ),
                    radius = maxR * 1.15f,
                    center = Offset(cx, cy),
                )

                for (ring in 0 until 4) {
                    val progress = ((phase * 0.35f + ring * 0.25f) % 1f)
                    val radius = maxR * (0.22f + progress * 0.85f)
                    val alpha = (1f - progress) * (if (overdrive) 0.34f else 0.22f)
                    drawCircle(
                        color = accent.copy(alpha = alpha),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = (1.6f + (1f - progress) * 2.2f).dp.toPx()),
                    )
                }

                val sparkCount = if (overdrive) 16 else 10
                for (i in 0 until sparkCount) {
                    val angle = phase * (if (i % 2 == 0) 0.55f else -0.4f) + (i * (2f * PI.toFloat() / sparkCount))
                    val orbit = maxR * (0.42f + 0.36f * sin(phase * 0.7f + i))
                    val px = cx + cos(angle) * orbit
                    val py = cy + sin(angle) * orbit
                    val dotR = (if (i % 3 == 0) 3.0f else 1.8f).dp.toPx()
                    drawCircle(
                        color = (if (overdrive && i % 3 == 0) Color(0xFFFFF1B8) else accent).copy(alpha = 0.55f),
                        radius = dotR,
                        center = Offset(px, py),
                    )
                }
            }

            // Centered interactive 3D collector card (scrollable on compact landscape screens)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                val sheenOffsetX = 0.5f + (tiltY.value / 36f)
                val sheenOffsetY = 0.5f - (tiltX.value / 36f)

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF101014),
                    border = BorderStroke(
                        width = 1.25.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                accent.copy(alpha = 0.75f),
                                Color.White.copy(alpha = 0.18f),
                                accent.copy(alpha = 0.35f),
                            ),
                        ),
                    ),
                    shadowElevation = 24.dp,
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            rotationX = tiltX.value
                            rotationY = tiltY.value
                            cameraDistance = 12f * density
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = {
                                    scope.launch { tiltX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)) }
                                    scope.launch { tiltY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)) }
                                },
                                onDragCancel = {
                                    scope.launch { tiltX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)) }
                                    scope.launch { tiltY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)) }
                                },
                                onDrag = { change, drag ->
                                    change.consume()
                                    val nextY = (tiltY.value + drag.x * 0.14f).coerceIn(-18f, 18f)
                                    val nextX = (tiltX.value - drag.y * 0.14f).coerceIn(-18f, 18f)
                                    scope.launch {
                                        tiltY.snapTo(nextY)
                                        tiltX.snapTo(nextX)
                                    }
                                },
                            )
                        },
                ) {
                    Box {
                        // Moving metallic sheen synced with 3D card tilt
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.11f),
                                            accent.copy(alpha = 0.06f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(sheenOffsetX * 900f, sheenOffsetY * 900f),
                                        radius = 620f,
                                    ),
                                ),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 26.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Live refresh-rate telemetry pill
                            Surface(
                                shape = CircleShape,
                                color = accent.copy(alpha = 0.16f),
                                border = BorderStroke(0.8.dp, accent.copy(alpha = 0.45f)),
                            ) {
                                Text(
                                    text = "$liveFps Hz · #${versionCode}",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum",
                                        letterSpacing = 0.6.sp,
                                    ),
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }

                            Spacer(Modifier.height(20.dp))

                            // Interactive emblem (tapping 7 times on card also activates full overdrive)
                            Box(
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable {
                                        val now = System.currentTimeMillis()
                                        cardTaps = if (now - lastCardTapMs <= 2200L) cardTaps + 1 else 1
                                        lastCardTapMs = now
                                        if (!overdrive && cardTaps >= 7) {
                                            overdrive = true
                                            save { it.copy(coreUnlocked = true) }
                                            triggerPulse(heavy = true)
                                        } else {
                                            triggerPulse(heavy = false)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                iconBitmap?.let {
                                    Image(
                                        bitmap = it,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)),
                                    )
                                }
                            }

                            Spacer(Modifier.height(18.dp))

                            Text(
                                text = "ZENKAI ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.4.sp,
                                ),
                                color = Color.White,
                                textAlign = TextAlign.Center,
                            )

                            Spacer(Modifier.height(6.dp))

                            Text(
                                text = if (overdrive) "ZENKAI CORE · Raitorinkus" else "Raitorinkus · 2027",
                                style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.5.sp),
                                color = Color.White.copy(alpha = 0.62f),
                                textAlign = TextAlign.Center,
                            )

                            if (overdrive) {
                                Spacer(Modifier.height(22.dp))
                                Button(
                                    onClick = {
                                        if (!goldActive) {
                                            save { it.copy(coreUnlocked = true, icon = AppIcon.GOLD_ID) }
                                            triggerPulse(heavy = true)
                                            Toast.makeText(ctx, R.string.icon_changed, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (goldActive) Color(0xFF262116) else goldColor,
                                        contentColor = if (goldActive) goldColor else Color(0xFF141008),
                                    ),
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (goldActive) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(if (goldActive) R.string.core_icon_active else R.string.core_apply_icon),
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Close button top-end (rendered after card so it stays above in Z-order on compact screens)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
