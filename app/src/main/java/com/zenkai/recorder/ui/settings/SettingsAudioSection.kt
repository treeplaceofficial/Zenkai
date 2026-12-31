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


private val RATES = listOf(22050, 32000, 44100, 48000)
private val ABR = listOf(64, 96, 128, 160, 192, 256, 320)
/** Sound: where it comes from, the microphone and loudness, the quality. */
@Composable
internal fun Sound() {
    val ctx = LocalContext.current
    val p = prefs()
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    Group {
        SwitchRow(Icons.Outlined.Mic, stringResource(R.string.record_audio), stringResource(R.string.record_audio_sub), p.hasAudio) { v ->
            save { it.copy(audio = if (v) Prefs.AUDIO_MIC else Prefs.AUDIO_NONE) }
            if (v && ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) perms.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        val src = listOf(R.string.audio_mic_long, R.string.audio_inner_long, R.string.audio_both_long).map { ctx.getString(it) }
        ChoiceRow(Icons.Outlined.SpeakerGroup, stringResource(R.string.source), src, (p.audio - 1).coerceAtLeast(0), enabled = p.hasAudio,
            disabled = if (Build.VERSION.SDK_INT < 29) setOf(1, 2) else emptySet(), headers = if (Build.VERSION.SDK_INT < 29) mapOf(1 to ctx.getString(R.string.rd_inner_no)) else emptyMap(),
            sub = if (p.needsInner) ctx.getString(R.string.inner_hint) else null, hint = stringResource(R.string.h2_source)) { i ->
            save { it.copy(audio = i + 1) }
            if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) perms.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
        }
        if (p.audio == Prefs.AUDIO_BOTH) {
            SwitchRow(Icons.AutoMirrored.Outlined.CallSplit, stringResource(R.string.split), stringResource(R.string.split_sub), p.split) { v -> save { it.copy(split = v) } }
            if (!p.split) {
                SwitchRow(Icons.Outlined.GraphicEq, stringResource(R.string.audio_ducking), stringResource(R.string.audio_ducking_sub), p.audioDucking) { v -> save { it.copy(audioDucking = v) } }
            }
        }
    }
    if (p.needsMic || p.needsInner) {
        Header(stringResource(R.string.a_level))
        Group {
            val raw = remember { AudioCapture.hasRaw(ctx) }
            if (p.needsMic) SwitchRow(Icons.Outlined.MicExternalOn, stringResource(R.string.raw), stringResource(if (raw) R.string.raw_sub else R.string.raw_no), p.micRaw && raw, enabled = raw) { v -> save { it.copy(micRaw = v) } }
            if (p.needsMic) {
                // Which microphone: the phone's choice, or one the person picks (built-in, wired, USB).
                val inputs = remember(p.audio) { AudioCapture.inputs(ctx) }
                if (inputs.isNotEmpty()) {
                    val names = listOf(ctx.getString(R.string.mic_auto)) + inputs.map { micName(ctx, it) }
                    val now = (inputs.indexOfFirst { it.key == p.micDevice } + 1).coerceAtLeast(0)
                    ChoiceRow(Icons.Outlined.SettingsVoice, stringResource(R.string.mic_device), names, now,
                        sub = if (p.micDevice.isNotEmpty() && now == 0) ctx.getString(R.string.mic_gone) else null, hint = stringResource(R.string.h2_mic_device)) { i ->
                        save { it.copy(micDevice = if (i == 0) "" else inputs[i - 1].key) }
                    }
                }
            }
            if (p.needsMic) SliderRow(Icons.Outlined.Equalizer, stringResource(R.string.mic_volume), p.micBoost.toFloat(), 25f..300f, 10, { "${it.toInt()}%" }, hint = stringResource(R.string.h2_mic_volume)) { v -> save { it.copy(micBoost = v.toInt()) } }
            if (p.needsInner && Build.VERSION.SDK_INT >= 29) SliderRow(Icons.Outlined.Equalizer, stringResource(R.string.inner_volume), p.innerVolume.toFloat(), 0f..200f, 7, { "${it.toInt()}%" }, hint = stringResource(R.string.h2_inner_volume)) { v -> save { it.copy(innerVolume = v.toInt()) } }
            if (p.needsMic) SwitchRow(Icons.Outlined.Shield, stringResource(R.string.mic_gate), stringResource(R.string.mic_gate_sub), p.micGate) { v -> save { it.copy(micGate = v) } }
            if (p.needsMic && remember { android.media.audiofx.NoiseSuppressor.isAvailable() }) SwitchRow(Icons.Outlined.Mic, stringResource(R.string.mic_clean), stringResource(R.string.mic_clean_sub), p.micClean) { v -> save { it.copy(micClean = v) } }
            if (p.needsMic) MicTestRow(p) {
                if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    perms.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
            }
        }
    }
    Header(stringResource(R.string.a_quality))
    Group {
        val acNames = listOf(ctx.getString(R.string.ac_lc), ctx.getString(R.string.ac_he))
        ChoiceRow(Icons.Outlined.AudioFile, stringResource(R.string.audio_codec), acNames, p.audioCodec.coerceIn(0, 1), enabled = p.hasAudio, hint = stringResource(R.string.h2_audio_codec)) { i -> save { it.copy(audioCodec = i) } }
        val abrNow = if (p.audioCodec == 1) p.audioBitrate.coerceIn(32, 128) else p.audioBitrate
        val he = p.audioCodec == 1
        val abrIn = ABR.filter { !he || it <= 128 }.sortedDescending()
        val abrOut = ABR.filter { he && it > 128 }
        val abrList = abrIn + abrOut
        val abrNames = abrList.map { k -> ctx.getString(R.string.kbps, k) + if (k == abrIn.first()) " — " + ctx.getString(R.string.rate_best) else "" }
        ChoiceRow(Icons.Outlined.GraphicEq, stringResource(R.string.audio_bitrate_t), abrNames, abrList.indexOf(abrNow).coerceAtLeast(0), enabled = p.hasAudio,
            disabled = abrOut.map { abrList.indexOf(it) }.toSet(), headers = if (abrOut.isEmpty()) emptyMap() else mapOf(abrIn.size to ctx.getString(R.string.ac_he_header)),
            sub = stringResource(R.string.audio_bitrate_sub)) { i -> save { it.copy(audioBitrate = abrList[i]) } }
        val rates = RATES.sortedDescending()
        ChoiceRow(Icons.Outlined.GraphicEq, stringResource(R.string.sample_rate), rates.map { ctx.getString(R.string.hz_f, it) + if (it == 48000) " — " + ctx.getString(R.string.rate_best) else "" }, rates.indexOf(p.sampleRate).coerceAtLeast(0), enabled = p.hasAudio, hint = stringResource(R.string.h2_sample_rate)) { i -> save { it.copy(sampleRate = rates[i]) } }
        ChoiceRow(Icons.Outlined.SpeakerGroup, stringResource(R.string.channel), listOf(ctx.getString(R.string.mono), ctx.getString(R.string.stereo)), if (p.stereo) 1 else 0, enabled = p.hasAudio, hint = stringResource(R.string.h2_channel)) { i -> save { it.copy(stereo = i == 1) } }

    }
}

/** Live microphone VU meter and silence/clipping check inside Sound settings. */
@Composable
private fun MicTestRow(p: Prefs, onNeedPerm: () -> Unit) {
    val ctx = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf<com.zenkai.recorder.rec.engine.MicMeter.Level?>(null) }
    var failed by remember { mutableStateOf(false) }
    val handle = remember { mutableStateOf<AutoCloseable?>(null) }
    fun stop() {
        runCatching { handle.value?.close() }
        handle.value = null
        running = false
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { stop() } }
    val statusText = when {
        failed -> stringResource(R.string.mic_test_err)
        !running -> stringResource(R.string.mic_test_sub)
        level == null -> stringResource(R.string.mic_test_sub)
        level!!.clipping -> stringResource(R.string.mic_test_clip, Math.round(level!!.db))
        level!!.silent -> stringResource(R.string.mic_test_silent)
        else -> stringResource(R.string.mic_test_ok, Math.round(level!!.db))
    }
    val barColor = when {
        level?.clipping == true -> MaterialTheme.colorScheme.error
        level?.silent == false -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(rowColor())
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.GraphicEq, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.mic_test), style = MaterialTheme.typography.bodyLarge)
                Text(statusText, style = MaterialTheme.typography.bodySmall, color = if (failed || level?.clipping == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = {
                if (running) {
                    stop()
                } else if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    onNeedPerm()
                } else {
                    failed = false
                    level = null
                    running = true
                    val h = com.zenkai.recorder.rec.engine.MicMeter.start(
                        ctx = ctx,
                        p = p,
                        onLevel = { lvl -> level = lvl },
                        onError = { failed = true; running = false },
                    )
                    if (h == null) {
                        failed = true
                        running = false
                    } else {
                        handle.value = h
                    }
                }
            }) {
                Text(stringResource(if (running) R.string.mic_test_stop else R.string.mic_test_start))
            }
        }
        if (running) {
            Spacer(Modifier.height(10.dp))
            val frac = (level?.normalized ?: 0f).coerceIn(0.02f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp)).background(barColor))
            }
        }
    }
}

/** A microphone's name as people know it. */
private fun micName(ctx: Context, i: AudioCapture.Companion.Input): String = when (i.type) {
    android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC -> ctx.getString(R.string.mic_builtin) + when (i.address.lowercase()) {
        "bottom" -> " — " + ctx.getString(R.string.mic_bottom)
        "top", "back" -> " — " + ctx.getString(if (i.address.lowercase() == "top") R.string.mic_top else R.string.mic_back)
        else -> ""
    }
    android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET -> ctx.getString(R.string.mic_wired)
    else -> ctx.getString(R.string.mic_usb) + if (i.product.isNotBlank()) " — ${i.product}" else ""
}
