@file:Suppress("LocalContextGetResourceValueCall", "LocalContextResourcesRead", "AutoboxingStateCreation", "UseKtx")

package com.zenkai.recorder.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.SettingsVoice
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.foundation.clickable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BrandingWatermark
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.CameraFront
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicExternalOn
import androidx.compose.material.icons.outlined.MobileOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.SpeakerGroup
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.VideoSettings
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.core.Settings as Store
import com.zenkai.recorder.media.Storage
import com.zenkai.recorder.rec.Watermark
import com.zenkai.recorder.overlay.Overlay
import com.zenkai.recorder.rec.BubbleService
import com.zenkai.recorder.rec.engine.Quality
import com.zenkai.recorder.rec.engine.Rates
import com.zenkai.recorder.rec.engine.Verified
import com.zenkai.recorder.rec.Rec
import com.zenkai.recorder.rec.engine.AudioCapture
import com.zenkai.recorder.rec.engine.Encoders
import com.zenkai.recorder.ui.ChoiceRow
import com.zenkai.recorder.ui.ColorDialog
import com.zenkai.recorder.ui.Chrome
import com.zenkai.recorder.ui.Group
import com.zenkai.recorder.ui.Header
import com.zenkai.recorder.ui.ItemRow
import com.zenkai.recorder.ui.Lib
import com.zenkai.recorder.ui.MenuRow
import com.zenkai.recorder.ui.Note
import com.zenkai.recorder.ui.Viewfinder
import com.zenkai.recorder.ui.rowColor
import com.zenkai.recorder.ui.SliderRow
import com.zenkai.recorder.ui.SwitchRow
import com.zenkai.recorder.ui.TextDialog
import com.zenkai.recorder.ui.TopBar
import com.zenkai.recorder.ui.openIntent
import com.zenkai.recorder.ui.openOverlaySettings
import com.zenkai.recorder.ui.plan
import com.zenkai.recorder.ui.fmtSize
import com.zenkai.recorder.ui.prefs
import com.zenkai.recorder.ui.save
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


/** The camera's window over the screen. */
@Composable
internal fun Camera() {
    val ctx = LocalContext.current
    val p = prefs()
    val over = Overlay.possible(ctx)
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    Group {
        SwitchRow(Icons.Outlined.Videocam, stringResource(R.string.cam_on), stringResource(if (over) R.string.cam_hint else R.string.no_overlays_sub), p.cam && over, enabled = over) { v ->
            save { it.copy(cam = v) }
            if (v && ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) perms.launch(arrayOf(Manifest.permission.CAMERA))
            if (v && !Overlay.can(ctx)) openOverlaySettings(ctx)
        }
        ChoiceRow(Icons.Outlined.CameraFront, stringResource(R.string.cam_which), listOf(ctx.getString(R.string.cam_front), ctx.getString(R.string.cam_back)), if (p.camFront) 0 else 1, hint = stringResource(R.string.h2_cam_which)) { i -> save { it.copy(camFront = i == 0) } }
        ChoiceRow(Icons.Outlined.CropSquare, stringResource(R.string.cam_shape), listOf(ctx.getString(R.string.cam_circle), ctx.getString(R.string.cam_rounded), ctx.getString(R.string.cam_square)), p.camShape.coerceIn(0, 2), hint = stringResource(R.string.h2_cam_shape)) { i -> save { it.copy(camShape = i) } }
        SliderRow(Icons.Outlined.PhotoSizeSelectLarge, stringResource(R.string.cam_size), p.camPct.toFloat(), 10f..70f, 11, { "${it.toInt()}%" }, hint = stringResource(R.string.h2_cam_size)) { v -> save { it.copy(camPct = v.toInt()) } }
        SliderRow(Icons.Outlined.Opacity, stringResource(R.string.cam_alpha), p.camAlpha, 0.3f..1f, 6, { "${(it * 100).toInt()}%" }, hint = stringResource(R.string.h2_cam_alpha)) { v -> save { it.copy(camAlpha = v) } }

    }
}

private fun screenShort(ctx: Context): Int = com.zenkai.recorder.ui.screenSize(ctx).let { minOf(it.w, it.h) }

private fun keepLogo(ctx: Context, uri: Uri): Boolean = runCatching {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var s = 1
    while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 512) s *= 2
    val b = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return false
    val k = 512f / maxOf(b.width, b.height)
    val out = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true) else b
    val f: File = Watermark.logoFile(ctx)
    f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    true
}.getOrDefault(false)

/** How the watermark sits on the video: drawn the same way the recording draws it. */
@Composable
private fun Preview(p: Prefs) {
    val ctx = LocalContext.current
    val plan = remember(p.aspect, p.resolution, p.orientation, p.customW, p.customH) { plan(ctx, p) }
    val dark = com.zenkai.recorder.ui.theme.isDark(p)
    val ratio = plan.w.toFloat() / plan.h
    // Small, but the sizes are shares of the picture, so the look is the same as in the file.
    val pw = if (ratio < 1f) 360 else 560
    val ph = (pw / ratio).toInt().coerceIn(120, 900)
    val bmp = remember(p, pw, ph, dark) { Watermark.preview(ctx, p, pw, ph, dark).asImageBitmap() }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
        androidx.compose.foundation.Image(
            bmp, stringResource(R.string.wm_preview),
            modifier = Modifier.height(if (ratio < 1f) 300.dp else 190.dp).aspectRatio(ratio).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),
        )
    }
    Text(stringResource(R.string.wm_preview_sub, plan.w, plan.h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

private val ANCHORS = listOf(R.string.a_tl, R.string.a_t, R.string.a_tr, R.string.a_l, R.string.a_c, R.string.a_r, R.string.a_bl, R.string.a_b, R.string.a_br)

@Composable
internal fun Logo() {
    val ctx = LocalContext.current
    val p = prefs()
    var has by remember { mutableStateOf(Watermark.logoFile(ctx).exists()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            if (keepLogo(ctx, uri)) { has = true; save { it.copy(logoOn = true, logoAlpha = it.logoAlpha + 0f) } } else Toast.makeText(ctx, R.string.err_logo, Toast.LENGTH_SHORT).show()
        }
    }
    Preview(p)
    Group {
        SwitchRow(Icons.AutoMirrored.Outlined.BrandingWatermark, stringResource(R.string.logo_show), stringResource(if (has) R.string.wm_only_video else R.string.logo_need), p.logoOn && has) { v ->
            if (v && !has) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)); return@SwitchRow }
            save { it.copy(logoOn = v) }
        }
        ItemRow(Icons.Outlined.Image, stringResource(R.string.logo_pick), stringResource(if (has) R.string.logo_change else R.string.logo_none), onClick = {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        })
        ChoiceRow(Icons.Outlined.Place, stringResource(R.string.position), ANCHORS.map { ctx.getString(it) }, p.logoAnchor.coerceIn(0, 8), hint = stringResource(R.string.h2_position)) { i -> save { it.copy(logoAnchor = i) } }
        SliderRow(Icons.Outlined.PhotoSizeSelectLarge, stringResource(R.string.size), p.logoPct.toFloat(), 3f..60f, 56, { "${it.toInt()}%" }, hint = stringResource(R.string.h2_size)) { v -> save { it.copy(logoPct = v.toInt()) } }
        SliderRow(Icons.Outlined.Opacity, stringResource(R.string.cam_alpha), p.logoAlpha, 0.1f..1f, 8, { "${(it * 100).toInt()}%" }, hint = stringResource(R.string.h2_cam_alpha)) { v -> save { it.copy(logoAlpha = v) } }
    }
}

@Composable
internal fun Banner() {
    val ctx = LocalContext.current
    val p = prefs()
    var editing by remember { mutableStateOf(false) }
    var color by remember { mutableIntStateOf(-1) }
    Preview(p)
    Group {
        SwitchRow(Icons.Outlined.Title, stringResource(R.string.banner_show), stringResource(R.string.wm_only_video), p.textOn) { v ->
            if (v && p.text.isBlank()) { editing = true; return@SwitchRow }
            save { it.copy(textOn = v) }
        }
        ItemRow(Icons.Outlined.TextFields, stringResource(R.string.banner_text), stringResource(R.string.banner_text_sub), value = p.text.ifBlank { stringResource(R.string.banner_empty) }, onClick = { editing = true })
        ChoiceRow(Icons.Outlined.Place, stringResource(R.string.position), ANCHORS.map { ctx.getString(it) }, p.textAnchor.coerceIn(0, 8), hint = stringResource(R.string.h2_position)) { i -> save { it.copy(textAnchor = i) } }
        SliderRow(Icons.Outlined.FormatSize, stringResource(R.string.text_size), p.textPct.toFloat(), 10f..150f, 27, { String.format(Locale.US, "%.1f%%", it / 10f) }, hint = stringResource(R.string.h2_text_size)) { v -> save { it.copy(textPct = v.toInt()) } }
        SwitchRow(Icons.Outlined.FormatBold, stringResource(R.string.text_bold), stringResource(R.string.text_bold_sub), p.textBold) { v -> save { it.copy(textBold = v) } }
        ItemRow(Icons.Outlined.Palette, stringResource(R.string.text_color), stringResource(R.string.text_color_sub), onClick = { color = 0 }) { Swatch(p.textColor) }
        ItemRow(Icons.Outlined.FormatColorFill, stringResource(R.string.text_bg), stringResource(R.string.text_bg_sub), onClick = { color = 1 }) { Swatch(p.textBg) }
    }

    if (editing) TextDialog(stringResource(R.string.banner_text), p.text, onDismiss = { editing = false }) { v ->
        editing = false
        save { it.copy(text = v.take(120), textOn = v.isNotBlank()) }
    }
    if (color >= 0) ColorDialog(stringResource(if (color == 0) R.string.text_color else R.string.text_bg), if (color == 0) p.textColor else p.textBg, onDismiss = { color = -1 }) { c ->
        val which = color
        color = -1
        save { if (which == 0) it.copy(textColor = c) else it.copy(textBg = c) }
    }
}

