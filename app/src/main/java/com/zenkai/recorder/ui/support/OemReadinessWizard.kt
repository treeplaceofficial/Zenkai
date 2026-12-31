package com.zenkai.recorder.ui.support

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Firmware
import com.zenkai.recorder.core.Phone
import com.zenkai.recorder.overlay.Overlay
import com.zenkai.recorder.ui.ItemRow
import com.zenkai.recorder.ui.ZenkaiGlassDialog
import com.zenkai.recorder.ui.ZenkaiLinearProgressBar
import com.zenkai.recorder.ui.openIntent
import com.zenkai.recorder.ui.openOverlaySettings

/**
 * Interactive OEM readiness wizard for HyperOS, One UI, ColorOS/OxygenOS/realme UI, OriginOS,
 * MagicOS, and stock Android.
 *
 * Automatically inspects battery restrictions, Doze exemption, Battery Saver, overlay permission,
 * notification permission, and OEM-specific autostart/background controls with one-tap deep links
 * to the corresponding system screens. Re-evaluates automatically whenever the user returns.
 */
@Composable
internal fun OemReadinessWizardDialog(
    resumed: Int,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val restricted = remember(resumed) { Phone.restricted(ctx) }
    val freed = remember(resumed) { Phone.freed(ctx) }
    val powerSave = remember(resumed) { Phone.powerSave(ctx) }
    val overlayOk = remember(resumed) { Overlay.can(ctx) }
    val notifOk = remember(resumed) {
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val oemRows = remember(resumed) {
        Phone.found.entry.rows.map { row -> row to Phone.oemStatus(ctx, row.kind) }
    }

    // Aggregate all verifiable readiness checks into a live progress score.
    val checks = buildList {
        if (Build.VERSION.SDK_INT >= 28) add(!restricted)
        add(freed)
        add(!powerSave)
        add(overlayOk)
        if (Build.VERSION.SDK_INT >= 33) add(notifOk)
        oemRows.forEach { (_, st) -> if (st != null) add(st) }
    }
    val passed = checks.count { it }
    val total = checks.size.coerceAtLeast(1)
    val allOk = passed == total
    val progress = passed.toFloat() / total.toFloat()

    val yes = stringResource(R.string.granted)
    val no = stringResource(R.string.not_granted)

    ZenkaiGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.oem_wizard_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)),
            ) {
                // Live readiness summary card with detected shell and progress bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (allOk) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = Phone.found.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.oem_wizard_progress, passed, total),
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = if (allOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    ZenkaiLinearProgressBar(progress = { progress })
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(if (allOk) R.string.oem_wizard_all_ok else R.string.oem_wizard_fix_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Core Android checks with direct system deep links
                if (Build.VERSION.SDK_INT >= 28) {
                    ItemRow(
                        Icons.Outlined.RestartAlt,
                        stringResource(R.string.st_bg),
                        null,
                        onClick = { Phone.openApp(ctx) },
                        value = stringResource(if (restricted) R.string.st_bg_no else R.string.st_bg_ok),
                        bad = restricted,
                        good = !restricted,
                        chevron = restricted,
                    )
                }
                ItemRow(
                    Icons.Outlined.BatterySaver,
                    stringResource(R.string.st_doze),
                    null,
                    value = stringResource(if (freed) R.string.st_doze_ok else R.string.st_doze_no),
                    good = freed,
                    warn = !freed,
                    chevron = !freed,
                    onClick = {
                        if (!openIntent(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) Phone.openApp(ctx)
                    },
                )
                ItemRow(
                    Icons.Outlined.BatterySaver,
                    stringResource(R.string.st_save),
                    null,
                    value = stringResource(if (powerSave) R.string.st_save_on else R.string.st_save_off),
                    bad = powerSave,
                    good = !powerSave,
                    chevron = powerSave,
                    onClick = {
                        if (!openIntent(ctx, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))) Phone.openApp(ctx)
                    },
                )
                ItemRow(
                    Icons.Outlined.Layers,
                    stringResource(R.string.p_overlay),
                    if (overlayOk) null else stringResource(R.string.p_overlay_desc),
                    value = if (overlayOk) yes else no,
                    good = overlayOk,
                    warn = !overlayOk,
                    chevron = !overlayOk,
                    onClick = { openOverlaySettings(ctx) },
                )
                if (Build.VERSION.SDK_INT >= 33) {
                    ItemRow(
                        Icons.Outlined.Notifications,
                        stringResource(R.string.p_notif),
                        if (notifOk) null else stringResource(R.string.p_notif_desc),
                        value = if (notifOk) yes else no,
                        good = notifOk,
                        bad = !notifOk,
                        chevron = !notifOk,
                        onClick = { Phone.openNotifications(ctx) },
                    )
                }

                // OEM-specific checks (HyperOS, One UI, ColorOS/OxygenOS/realme UI, OriginOS, MagicOS, etc.)
                for ((r, status) in oemRows) {
                    val statusLabel = when (status) {
                        true -> stringResource(R.string.bg_state_on)
                        false -> stringResource(R.string.bg_state_off)
                        null -> if (r.kind == Firmware.Kind.RECENTS) stringResource(R.string.bg_state_tip) else stringResource(R.string.check_manually)
                    }
                    val subText = when (status) {
                        true -> null
                        false -> Phone.pathHint(ctx, r)
                        null -> Phone.where(ctx, r)
                    }
                    ItemRow(
                        icon = when (r.kind) {
                            Firmware.Kind.BATTERY -> Icons.Outlined.BatterySaver
                            Firmware.Kind.RECENTS -> Icons.Outlined.PushPin
                            Firmware.Kind.POPUP -> Icons.Outlined.Layers
                            else -> Icons.Outlined.RestartAlt
                        },
                        title = Phone.title(ctx, r.kind),
                        sub = subText,
                        value = statusLabel,
                        good = status == true,
                        warn = status == false,
                        chevron = r.kind != Firmware.Kind.RECENTS && status != true,
                        onClick = if (r.kind == Firmware.Kind.RECENTS) null else ({ Phone.open(ctx, r) }),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
    )
}
