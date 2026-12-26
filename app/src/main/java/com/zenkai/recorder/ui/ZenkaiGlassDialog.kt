package com.zenkai.recorder.ui

import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.zenkai.recorder.R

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

/**
 * Unified 100% opaque MD3 + Glass modal dialog with:
 * - Zero vertical slide: overrides OEM dialog window animation with center-only [R.style.ZenkaiDialogWindowAnimation] + [Gravity.CENTER]
 * - Opaque [ZenkaiGlassSurface.modalBaseColor] (alpha = 1.0f), dimAmount = 0.65f, and native API 31+ backdrop blur behind window
 * - Compact geometry (22dp horizontal margins, 20dp padding, max 72% screen height within system bars)
 * - Automatic vertical scroll with matching opaque fade edges & subtle divider
 * - Adaptive [FlowRow] action buttons for long translations across all 20 built-in languages
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZenkaiGlassDialog(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    scrollable: Boolean = true,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    text: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val light = ZenkaiGlassSurface.isLight(cs)
    val baseColor = ZenkaiGlassSurface.modalBaseColor(cs)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.apply {
                setGravity(Gravity.CENTER)
                setWindowAnimations(R.style.ZenkaiDialogWindowAnimation)
                setDimAmount(0.65f)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val wm = context.getSystemService(WindowManager::class.java)
                    if (wm != null && wm.isCrossWindowBlurEnabled) {
                        addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        attributes = attributes.apply { blurBehindRadius = 24 }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 22.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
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
                    .padding(20.dp),
            ) {
                CompositionLocalProvider(LocalContentColor provides cs.onSurface) {
                    if (title != null) {
                        ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                            title()
                        }
                        if (text != null) Spacer(Modifier.height(12.dp))
                    }

                    if (text != null) {
                        if (scrollable) {
                            val scrollState = rememberScrollState()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(scrollState)
                                        .padding(bottom = 12.dp),
                                    content = text,
                                )
                                if (scrollState.canScrollBackward) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .fillMaxWidth()
                                            .height(18.dp)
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
                                            .height(20.dp)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, baseColor),
                                                ),
                                            ),
                                    )
                                }
                            }
                            if (scrollState.canScrollForward || scrollState.canScrollBackward) {
                                HorizontalDivider(
                                    color = cs.outlineVariant.copy(alpha = 0.55f),
                                    thickness = 0.8.dp,
                                )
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

                    Spacer(Modifier.height(14.dp))
                    DialogActionsRow {
                        if (dismissButton != null) dismissButton()
                        confirmButton()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogActionsRow(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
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
