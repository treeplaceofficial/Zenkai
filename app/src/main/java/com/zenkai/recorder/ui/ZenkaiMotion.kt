package com.zenkai.recorder.ui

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
import androidx.compose.ui.graphics.TransformOrigin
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

    const val PAGE_ENTER_MS = 300
    const val PAGE_EXIT_MS = 260
    const val PARALLAX_FACTOR = 0.24f
    const val PAGE_SCRIM_ALPHA = 0.18f

    const val DIALOG_FADE_IN_MS = 150
    const val DIALOG_SCALE_OUT_MS = 120
    const val DIALOG_FADE_OUT_MS = 110
    const val DIALOG_SCRIM_ALPHA = 0.62f
    val MODAL_BLUR_RADIUS: Dp = 14.dp

    val TabSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.85f,
        stiffness = 420f,
    )

    val DialogEnterSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 480f,
    )

    val MicroSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun pageSlideSpec(durationMillis: Int = PAGE_ENTER_MS): TweenSpec<IntOffset> =
        tween(durationMillis = durationMillis, easing = EmphasizedDecelerate)

    fun dialogEnter(): EnterTransition =
        scaleIn(
            initialScale = 0.92f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = DialogEnterSpring,
        ) + fadeIn(tween(DIALOG_FADE_IN_MS, easing = StandardEasing))

    fun dialogExit(): ExitTransition =
        scaleOut(
            targetScale = 0.95f,
            transformOrigin = TransformOrigin.Center,
            animationSpec = tween(DIALOG_SCALE_OUT_MS, easing = EmphasizedAccelerate),
        ) + fadeOut(tween(DIALOG_FADE_OUT_MS))

    /** Opaque horizontal slide-in for nested screens; mirrors automatically in RTL. */
    fun nestedEnter(isRtl: Boolean): EnterTransition =
        slideInHorizontally(pageSlideSpec(PAGE_ENTER_MS)) { fullWidth ->
            if (isRtl) -fullWidth else fullWidth
        }

    /** Parallax shift of the underlying parent screen when pushing a nested screen. */
    fun parentParallaxExit(isRtl: Boolean): ExitTransition =
        slideOutHorizontally(pageSlideSpec(PAGE_ENTER_MS)) { fullWidth ->
            val shift = (fullWidth * PARALLAX_FACTOR).roundToInt()
            if (isRtl) shift else -shift
        }

    /** Underlying parent screen returns from parallax offset when popping a nested screen. */
    fun parentParallaxPopEnter(isRtl: Boolean): EnterTransition =
        slideInHorizontally(pageSlideSpec(PAGE_EXIT_MS)) { fullWidth ->
            val shift = (fullWidth * PARALLAX_FACTOR).roundToInt()
            if (isRtl) shift else -shift
        }

    /** Top nested screen slides out toward the end edge when popping back. */
    fun nestedPopExit(isRtl: Boolean): ExitTransition =
        slideOutHorizontally(pageSlideSpec(PAGE_EXIT_MS)) { fullWidth ->
            if (isRtl) -fullWidth else fullWidth
        }
}
