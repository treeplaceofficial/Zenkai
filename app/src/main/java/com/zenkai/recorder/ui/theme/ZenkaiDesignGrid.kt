package com.zenkai.recorder.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Unified Zenkai design grid & layout tokens (4dp / 8dp grid).
 * Shared across tabs, settings, dialogs, bottom sheets, and media viewers.
 */
object ZenkaiDesignGrid {
    val Grid4: Dp = 4.dp
    val Grid8: Dp = 8.dp

    val ScreenPadding: Dp = 16.dp
    val CardPadding: Dp = 16.dp
    val CardGap: Dp = 12.dp
    val SectionGap: Dp = 20.dp

    val DialogRadius: Dp = 28.dp
    val SheetRadius: Dp = 28.dp
    val CardRadius: Dp = 20.dp
    val ChoiceRowRadius: Dp = 14.dp

    val DialogShape = RoundedCornerShape(DialogRadius)
    val SheetShape = RoundedCornerShape(topStart = SheetRadius, topEnd = SheetRadius)
    val CardShape = RoundedCornerShape(CardRadius)
    val ChoiceRowShape = RoundedCornerShape(ChoiceRowRadius)
    val PillShape = RoundedCornerShape(50)

    val BorderThin: Dp = 0.75.dp
    val BorderRegular: Dp = 1.dp

    val IconSize: Dp = 24.dp
    val MinTouchTarget: Dp = 48.dp

    val SettingsMaxWidth: Dp = 680.dp
    val DialogMaxWidth: Dp = 460.dp
    val TableDialogMaxWidth: Dp = 520.dp
    val SheetMaxWidth: Dp = 520.dp

    val SheetDragHandleWidth: Dp = 36.dp
    val SheetDragHandleHeight: Dp = 4.dp
    val SheetBottomMargin: Dp = 18.dp
}

/**
 * Symmetrically balances horizontal display cutout insets in landscape
 * using `maxOf(safeStart, safeEnd)` so centered content never shifts off-axis.
 */
fun Modifier.balancedCutoutHorizontalPadding(): Modifier = composed {
    val dir = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val safeStart = cutout.calculateStartPadding(dir)
    val safeEnd = cutout.calculateEndPadding(dir)
    val symmetric = maxOf(safeStart, safeEnd)
    if (symmetric > 0.dp) padding(horizontal = symmetric) else this
}
