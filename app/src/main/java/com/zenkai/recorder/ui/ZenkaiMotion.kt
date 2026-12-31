package com.zenkai.recorder.ui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Unified Material 3 Emphasized Motion specification for Zenkai.
 * Compose animations automatically honor Android's system AnimatorDurationScale.
 */
object ZenkaiMotion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val PushEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    const val PAGE_ENTER_MS = 360
    const val PAGE_EXIT_MS = 320
    const val PARALLAX_FACTOR = 0.25f
    const val PAGE_SCRIM_ALPHA = 0.35f

    const val DIALOG_ENTER_MS = 250
    const val DIALOG_EXIT_MS = 180
    const val DIALOG_INITIAL_SCALE = 0.93f
    const val DIALOG_EXIT_SCALE = 0.95f

    const val SHEET_ENTER_MS = 270
    const val SHEET_EXIT_MS = 195

    const val VIEWER_ENTER_MS = 220
    const val VIEWER_EXIT_MS = 170
    const val VIEWER_INITIAL_SCALE = 0.94f

    const val DIALOG_SCRIM_ALPHA = 0.60f
    val MODAL_BLUR_RADIUS: Dp = 14.dp

    val TabSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 420f,
    )

    val MicroSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun pageSlideSpec(durationMillis: Int = PAGE_ENTER_MS): TweenSpec<IntOffset> =
        tween(durationMillis = durationMillis, easing = PushEasing)

    fun dialogEnter(): EnterTransition =
        scaleIn(
            initialScale = DIALOG_INITIAL_SCALE,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(DIALOG_ENTER_MS, easing = EmphasizedDecelerate),
        ) + fadeIn(tween(DIALOG_ENTER_MS, easing = EmphasizedDecelerate))

    fun dialogExit(): ExitTransition =
        scaleOut(
            targetScale = DIALOG_EXIT_SCALE,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(DIALOG_EXIT_MS, easing = EmphasizedAccelerate),
        ) + fadeOut(tween(DIALOG_EXIT_MS, easing = EmphasizedAccelerate))

    /** Full-width opaque push enter (alpha = 1f, zero fadeIn); mirrors automatically in RTL. */
    fun nestedEnter(isRtl: Boolean): EnterTransition =
        slideInHorizontally(pageSlideSpec(PAGE_ENTER_MS)) { fullWidth ->
            if (isRtl) -fullWidth else fullWidth
        }

    /** Parallax shift (-25%) of the underlying root screen when pushing a nested screen (alpha = 1f). */
    fun parentParallaxExit(isRtl: Boolean): ExitTransition =
        slideOutHorizontally(pageSlideSpec(PAGE_ENTER_MS)) { fullWidth ->
            val shift = (fullWidth * PARALLAX_FACTOR).roundToInt()
            if (isRtl) shift else -shift
        }

    /** Mirror return (-25% -> 0%) of the underlying root screen when popping a nested screen (alpha = 1f). */
    fun parentParallaxPopEnter(isRtl: Boolean): EnterTransition =
        slideInHorizontally(pageSlideSpec(PAGE_EXIT_MS)) { fullWidth ->
            val shift = (fullWidth * PARALLAX_FACTOR).roundToInt()
            if (isRtl) shift else -shift
        }

    /** Full-width opaque pop exit (alpha = 1f, zero fadeOut); mirrors automatically in RTL. */
    fun nestedPopExit(isRtl: Boolean): ExitTransition =
        slideOutHorizontally(pageSlideSpec(PAGE_EXIT_MS)) { fullWidth ->
            if (isRtl) -fullWidth else fullWidth
        }
}

/**
 * Applies API 31+ RenderEffect blur inside graphicsLayer using Density-converted physical pixels
 * from a single normalized progress value (`0f..1f`). Sets `renderEffect = null` at zero.
 */
fun Modifier.zenkaiRootBlur(
    progress: Float,
    maxRadius: Dp = ZenkaiMotion.MODAL_BLUR_RADIUS,
): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@composed this
    val clamped = progress.coerceIn(0f, 1f)
    val radiusPx = with(LocalDensity.current) { (maxRadius * clamped).toPx() }
    graphicsLayer {
        renderEffect = if (radiusPx > 0.5f) {
            RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP).asComposeRenderEffect()
        } else {
            null
        }
    }
}
