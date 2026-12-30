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


private class FpsMenu(val values: List<Int>, val names: List<String>, val off: Set<Int>, val heads: Map<Int, String>, val headNotes: Map<Int, String> = emptyMap())
private const val CUSTOM_BR = -2
private val BITRATE = listOf(-1, 0, 1000, 2000, 4000, 6000, 8000, 10000, 12000, 16000, 20000, 25000, 30000, 40000, 50000, 60000, 80000, 100000, 120000, 150000, 200000, CUSTOM_BR)
private val KEYS = listOf(1, 2, 3, 5)
private val RES_NAMES = mapOf(2160 to "2160p (4K)", 1440 to "1440p (2K)", 1080 to "1080p (Full HD)", 900 to "900p", 720 to "720p (HD)", 540 to "540p", 480 to "480p", 360 to "360p", 240 to "240p")
private val ASPECT_NOTES = mapOf(1 to R.string.asp_vertical, 2 to R.string.asp_horizontal, 5 to R.string.asp_square, 6 to R.string.asp_insta, 10 to R.string.asp_cinema)
/** Picture: what will come out, then the choices from the simple to the special. */
@Composable
internal fun Video() {
    val ctx = LocalContext.current
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val p = prefs()
    val plan = remember(p, cfg.orientation, cfg.screenWidthDp, cfg.screenHeightDp) { plan(ctx, p) }
    var sizeEdit by remember { mutableStateOf(false) }
    var brEdit by remember { mutableStateOf(false) }
    Summary(plan, p)
    Group {
        val known = com.zenkai.recorder.rec.engine.PhoneTest.of(p, plan.hz)
        val profiles = listOf(R.string.prof_own, R.string.prof_stable, R.string.prof_balance, R.string.prof_max, R.string.prof_save).map { ctx.getString(it) }
        val profNow = p.profile.coerceIn(0, 4)
        ChoiceRow(Icons.Outlined.HighQuality, stringResource(R.string.profile), profiles, profNow, sub = ctx.getString(listOf(R.string.prof_own_sub, R.string.prof_stable_sub, R.string.prof_balance_sub, R.string.prof_max_sub, R.string.prof_save_sub)[profNow])) { i ->
            save { Store.profile(it, i, known.steady()) }
        }
        TestRow(p, plan)
    }
    Header(stringResource(R.string.v_frame))
    Group {
        // Shape of the picture: the screen's own, a common format, or the person's own size.
        val aspectNames = Quality.ASPECTS.mapIndexed { i, a ->
            when {
                i == 0 -> ctx.getString(R.string.aspect_screen)
                i == Quality.CUSTOM -> ctx.getString(R.string.aspect_custom)
                else -> "${a.first}:${a.second}" + (ASPECT_NOTES[i]?.let { " — " + ctx.getString(it) } ?: "")
            }
        }
        ChoiceRow(Icons.Outlined.Crop, stringResource(R.string.aspect), aspectNames, p.aspect.coerceIn(0, Quality.CUSTOM),
            value = aspectNames[p.aspect.coerceIn(0, Quality.CUSTOM)].substringBefore(" — ") + ", ${plan.w}×${plan.h}", hint = stringResource(R.string.h2_aspect)) { i ->
            save { it.copy(aspect = i) }
            if (i == Quality.CUSTOM) sizeEdit = true
        }
        if (p.aspect != 0) ChoiceRow(Icons.Outlined.FitScreen, stringResource(R.string.fit_mode), listOf(ctx.getString(R.string.fit_crop), ctx.getString(R.string.fit_bars)), p.fit.coerceIn(0, 1),
            sub = ctx.getString(if (p.fit == 0) R.string.fit_crop_sub else R.string.fit_bars_sub)) { i -> save { it.copy(fit = i) } }
        if (p.aspect == Quality.CUSTOM) ItemRow(Icons.Outlined.AspectRatio, stringResource(R.string.custom_size), stringResource(R.string.custom_size_sub), value = "${p.customW}×${p.customH}", onClick = { sizeEdit = true })
        else {
            val screen = remember(cfg.orientation, cfg.screenWidthDp, cfg.screenHeightDp) { com.zenkai.recorder.ui.screenSize(ctx) }
            // The screen first, then smaller sizes, and sizes above the screen last under their own caption.
            val res = remember(p, screen) {
                val short = minOf(screen.w, screen.h)
                val sized = Quality.SHORT_SIDES.map { r -> r to Quality.size(p.copy(resolution = r), screen.w, screen.h) }
                val up = sized.filter { (r, wh) -> r != 0 && minOf(wh.first, wh.second) > short + 2 }.sortedBy { (r, _) -> r }
                val down = sized.filter { it !in up }
                val order = down + up
                // How much a minute takes, when that differs between sizes (at a fixed bitrate it does not).
                val perMin = order.map { (r, _) -> plan(ctx, p.copy(resolution = r)).bytesPerSecond * 60 }
                val showSize = perMin.distinct().size > 1
                val names = order.mapIndexed { i, (r, wh) ->
                    val name = if (r == 0) ctx.getString(R.string.res_native) else RES_NAMES[r] ?: "${r}p"
                    "$name — ${wh.first}×${wh.second}" + if (showSize) " · " + ctx.getString(R.string.per_min, fmtSize(ctx, perMin[i])) else ""
                }
                Triple(order.map { it.first }, names, if (up.isEmpty()) emptyMap() else mapOf(down.size to ctx.getString(R.string.res_up_header)))
            }
            val (resOrder, resNames, resHeaders) = res
            val resNow = resOrder.indexOf(p.resolution).coerceAtLeast(0)
            val upNow = plan.q.upscaled || minOf(plan.w, plan.h) > minOf(screen.w, screen.h) + 2
            ChoiceRow(Icons.Outlined.AspectRatio, stringResource(R.string.resolution), resNames, resNow, headers = resHeaders,
                sub = if (upNow) ctx.getString(R.string.res_up_sub) else null, hint = stringResource(R.string.h2_resolution)) { i ->
                own { it.copy(resolution = resOrder[i]) }
            }
        }
        if (p.aspect == 0) ChoiceRow(Icons.Outlined.ScreenRotation, stringResource(R.string.orientation), listOf(ctx.getString(R.string.or_auto), ctx.getString(R.string.or_portrait), ctx.getString(R.string.or_landscape)), p.orientation, hint = stringResource(R.string.h2_orientation)) { i ->
            save { it.copy(orientation = i) }
        }
        if (Build.VERSION.SDK_INT >= 34) SwitchRow(Icons.Outlined.Fullscreen, stringResource(R.string.whole_screen), stringResource(R.string.whole_screen_hint), p.wholeScreen) { v -> save { it.copy(wholeScreen = v) } }
    }
    Header(stringResource(R.string.v_motion))
    Group {
        // Every menu reads the same way: what this phone does, best first; what goes beyond it, below under a caption.
        val hz = plan.hz
        val encMax = plan.caps?.maxFps ?: hz
        // Every rate the screen has at this resolution, the usual ones up to it, and above it the rest in grey with the reason.
        val fpsMenu = remember(hz, encMax, plan.w, plan.h, p.hzSeen) {
            val rows = Rates.list(Quality.rates(ctx), p.hzSeen, encMax)
            val inside = rows.filter { it.why != Rates.Why.SCREEN }.sortedByDescending { it.fps }
            val above = rows.filter { it.why == Rates.Why.SCREEN }.sortedBy { it.fps }
            // Where the encoder is the limit, the way out is a smaller picture: name the first one that works.
            fun wayOut(f: Int): String {
                val short = minOf(plan.w, plan.h)
                val size = listOf(1440, 1080, 720, 540).firstOrNull { s ->
                    s < short && (com.zenkai.recorder.rec.engine.Encoders.caps(plan.q.mime, plan.w * s / short and 1.inv(), plan.h * s / short and 1.inv())?.maxFps ?: 0) >= f
                }
                return if (size != null) ctx.getString(R.string.fps_at, f, "${size}p") else ctx.getString(R.string.fps_no, f)
            }
            val names = inside.map { r -> if (r.why == Rates.Why.ENCODER) wayOut(r.fps) else if (r.fps == hz) ctx.getString(R.string.fps_top, r.fps) else "${r.fps} FPS" } +
                above.map { r -> "${r.fps} FPS" }
            val off = (inside + above).withIndex().filter { it.value.why != Rates.Why.OK }.map { it.index }.toSet()
            val note = above.firstOrNull()?.let { r ->
                ctx.getString(R.string.fps_screen, r.fps, hz).substringAfter(" — ", "").takeIf { it.isNotBlank() }
            }
            val headNotes = if (above.isEmpty() || note == null) emptyMap() else mapOf(inside.size to note)
            FpsMenu((inside + above).map { if (it.fps == hz && it.why == Rates.Why.OK) 0 else it.fps }, names, off, if (above.isEmpty()) emptyMap() else mapOf(inside.size to ctx.getString(R.string.fps_up_header)), headNotes)
        }
        val fpsNow = fpsMenu.values.indexOf(if (p.fps >= hz) 0 else p.fps)
        val fpsSub = when {
            p.fps > hz -> ctx.getString(R.string.fps_sub_screen, hz)
            p.fps == 0 || p.fps == hz -> ctx.getString(R.string.fps_sub_max)
            encMax < p.fps -> ctx.getString(R.string.fps_sub_no)
            else -> ctx.getString(R.string.fps_sub_ok)
        } + if (p.rungText.isNotEmpty() && p.rungSig == Quality.rungSig(plan.q, p)) "\n" + ctx.getString(R.string.rung_mark, p.rungText) else ""
        ChoiceRow(Icons.Outlined.Speed, stringResource(R.string.fps_t2), fpsMenu.names, fpsNow, headers = fpsMenu.heads, headerNotes = fpsMenu.headNotes, disabled = fpsMenu.off, value = "${if (p.fps == 0) plan.fps else minOf(p.fps, hz)} FPS", sub = fpsSub, hint = stringResource(R.string.h2_fps_t2)) { i -> own { it.copy(fps = fpsMenu.values[i]) } }
        SwitchRow(Icons.Outlined.Timer, stringResource(R.string.cfr), stringResource(if (p.cfr) R.string.cfr_on else R.string.cfr_off) + if (p.cfr && p.engine == 1) "\n" + stringResource(R.string.cfr_engine) else "", p.cfr) { v -> save { it.copy(cfr = v) } }

        val maxBr = plan.caps?.maxBitrate ?: Int.MAX_VALUE
        val mb = { bps: Long -> String.format(Locale.US, if (bps < 10_000_000) "%.1f" else "%.0f", bps / 1e6) }
        val autoBr = com.zenkai.recorder.rec.engine.Geometry.autoBitrate(plan.w, plan.h, plan.fps, plan.hevc).toLong().coerceAtMost(maxBr.toLong())
        val brMenu = run {
            val known = maxBr < Int.MAX_VALUE
            // A fixed amount equal to the maximum would only repeat the first line.
            val presets = BITRATE.filter { it > 0 && it * 1000L != maxBr.toLong() }
            val inside = presets.filter { !known || it * 1000L < maxBr }.sortedDescending()
            val above = presets.filter { known && it * 1000L > maxBr }
            val vals = listOf(-1, 0) + inside + CUSTOM_BR + above
            val codecLabel = com.zenkai.recorder.ui.codecName(plan.q.mime)
            val names = listOf(
                if (known) ctx.getString(R.string.br_max_codec, codecLabel, mb(maxBr.toLong())) else ctx.getString(R.string.br_max_unknown),
                ctx.getString(R.string.br_auto, mb(autoBr)),
            ) + inside.map { ctx.getString(R.string.mbps, it / 1000) } + ctx.getString(R.string.br_custom) +
                above.map { ctx.getString(R.string.mbps, it / 1000) }
            val heads = if (above.isEmpty()) emptyMap() else mapOf(vals.indexOf(above.first()) to ctx.getString(R.string.br_over_codec, codecLabel, mb(maxBr.toLong())))
            val off = above.map { vals.indexOf(it) }.toSet()
            listOf(vals, names, heads, off)
        }
        @Suppress("UNCHECKED_CAST") val brVals = brMenu[0] as List<Int>
        @Suppress("UNCHECKED_CAST") val brNames = brMenu[1] as List<String>
        @Suppress("UNCHECKED_CAST") val brHeads = brMenu[2] as Map<Int, String>
        @Suppress("UNCHECKED_CAST") val brOff = brMenu[3] as Set<Int>
        val brIndex = when {
            p.bitrate > 0 && p.bitrate * 1000L == maxBr.toLong() -> 0
            else -> brVals.indexOf(p.bitrate).let { if (it < 0) brVals.indexOf(CUSTOM_BR) else it }
        }
        ChoiceRow(Icons.Outlined.Tune, stringResource(R.string.bitrate_t), brNames, brIndex, value = ctx.getString(R.string.mbps_s, mb(plan.videoBps)),
            disabled = brOff, headers = brHeads,
            sub = ctx.getString(R.string.bitrate_sub) + (if (maxBr < Int.MAX_VALUE) "\n" + ctx.getString(R.string.br_limit, mb(maxBr.toLong())) else "") +
                (if (plan.bytesPerSecond > 0) "\n" + ctx.getString(R.string.per_hour, com.zenkai.recorder.ui.fmtSize(ctx, plan.bytesPerSecond * 3600)) else "")) { i ->
            if (brVals[i] == CUSTOM_BR) brEdit = true else own { it.copy(bitrate = brVals[i]) }
        }
        // Lowering the quality is the person's choice, never done in secret.
        SwitchRow(Icons.Outlined.Thermostat, stringResource(R.string.heat_save), stringResource(R.string.heat_save_sub), p.heatSave) { v -> save { it.copy(heatSave = v) } }

    }
    Header(stringResource(R.string.v_codec))
    Group {
        // Video types: the ones this phone encodes, then the ones it lacks, greyed.
        val hevcOk = remember { Encoders.has(MediaFormat.MIMETYPE_VIDEO_HEVC) }
        val av1Ok = remember { Encoders.av1() }
        val autoHevc = remember(plan.q.outW, plan.q.outH) { Encoders.bestHevc(plan.q.outW, plan.q.outH) }
        val codecMenu = run {
            data class C(val key: Int, val name: String, val ok: Boolean)
            val all = listOf(
                C(0, ctx.getString(R.string.codec_auto, if (autoHevc) "H.265" else "H.264"), true),
                C(2, ctx.getString(if (hevcOk) R.string.codec_hevc else R.string.codec_hevc_no), hevcOk),
                C(1, ctx.getString(R.string.codec_avc), true),
                C(3, ctx.getString(if (av1Ok) R.string.codec_av1 else R.string.codec_av1_no), av1Ok),
            )
            val inside = all.filter { it.ok }
            val outside = all.filter { !it.ok }
            val list = inside + outside
            Triple(list, if (outside.isEmpty()) emptyMap() else mapOf(inside.size to ctx.getString(R.string.codec_no_header)), outside.map { list.indexOf(it) }.toSet())
        }
        val (codecList, codecHeads, codecOff) = codecMenu
        val codecKey = when { p.codecAuto -> 0; p.av1 && av1Ok -> 3; p.hevc && hevcOk -> 2; else -> 1 }
        val codecIndex = codecList.indexOfFirst { it.key == codecKey }.coerceAtLeast(0)
        ChoiceRow(Icons.Outlined.VideoSettings, stringResource(R.string.codec), codecList.map { it.name }, codecIndex, disabled = codecOff, headers = codecHeads,
            sub = plan.caps?.let { ctx.getString(if (it.hardware) R.string.enc_hw else R.string.enc_sw, it.name) }, hint = stringResource(R.string.h2_codec)) { i ->
            val k = codecList[i].key
            own { it.copy(codecAuto = k == 0, hevc = k == 2, av1 = k == 3) }
        }
        val hdr10Ok = remember { Build.VERSION.SDK_INT >= 33 && Encoders.hasHdr10() }
        if (hdr10Ok) {
            SwitchRow(
                Icons.Outlined.HighQuality,
                stringResource(R.string.hdr_10bit),
                stringResource(R.string.hdr_10bit_sub),
                p.hdr,
            ) { v -> own { it.copy(hdr = v) } }
        }
        val modeAll = listOf(0 to ctx.getString(R.string.mode_vbr), 1 to ctx.getString(R.string.mode_cbr), 2 to ctx.getString(R.string.mode_cq))
        val modeNo = buildSet { if (plan.caps?.cbr == false) add(1); if (plan.caps?.cq != true) add(2) }
        val modeList = modeAll.filter { it.first !in modeNo } + modeAll.filter { it.first in modeNo }
        val modeHeads = if (modeNo.isEmpty()) emptyMap() else mapOf(modeAll.size - modeNo.size to ctx.getString(R.string.mode_no_header))
        val modeIndex = modeList.indexOfFirst { it.first == p.bitrateMode.coerceIn(0, 2) }.coerceAtLeast(0)
        ChoiceRow(Icons.Outlined.Equalizer, stringResource(R.string.bitrate_mode), modeList.map { it.second }, modeIndex,
            disabled = modeList.indices.filter { modeList[it].first in modeNo }.toSet(), headers = modeHeads,
            sub = if (p.bitrateMode in modeNo) ctx.getString(R.string.mode_fallback) else null, hint = stringResource(R.string.h2_bitrate_mode)) { i -> own { it.copy(bitrateMode = modeList[i].first) } }
        ChoiceRow(Icons.Outlined.Key, stringResource(R.string.key_interval), KEYS.map { ctx.getString(R.string.key_every, it) }, KEYS.indexOf(p.keySec).coerceAtLeast(0),
            sub = ctx.getString(R.string.key_sub)) { i -> save { it.copy(keySec = KEYS[i]) } }
        ChoiceRow(Icons.Outlined.Memory, stringResource(R.string.engine), listOf(ctx.getString(R.string.engine_codec), ctx.getString(R.string.engine_recorder)), p.engine,
            sub = if (p.engine == 1 && p.needsInner) ctx.getString(R.string.engine_inner) else null, hint = stringResource(R.string.h2_engine)) { i -> own { it.copy(engine = i) } }
    }
    if (sizeEdit) TextDialog(stringResource(R.string.custom_size), "${p.customW}x${p.customH}", hint = stringResource(R.string.custom_size_hint), onDismiss = { sizeEdit = false }) { v ->
        sizeEdit = false
        val m = Regex("(\\d{2,5})\\s*[x×*хХ:]\\s*(\\d{2,5})").find(v)
        if (m != null) {
            val w = m.groupValues[1].toInt().coerceIn(128, 8192) and 1.inv()
            val h = m.groupValues[2].toInt().coerceIn(128, 8192) and 1.inv()
            save { it.copy(customW = w, customH = h, aspect = Quality.CUSTOM) }
        } else Toast.makeText(ctx, R.string.custom_size_bad, Toast.LENGTH_SHORT).show()
    }
    if (brEdit) TextDialog(stringResource(R.string.br_custom), if (p.bitrate > 0) (p.bitrate / 1000).toString() else "", number = true, hint = stringResource(R.string.br_custom_hint), onDismiss = { brEdit = false }) { v ->
        brEdit = false
        v.trim().replace(',', '.').toDoubleOrNull()?.let { m -> own { it.copy(bitrate = (m * 1000).toInt().coerceIn(500, 400_000)) } }
    }
}

/** What the next recording will be: the frame in its real proportions, and the numbers beside it. */
@Composable
private fun Summary(plan: com.zenkai.recorder.ui.Plan, p: Prefs) {
    val ctx = LocalContext.current
    val mb = String.format(Locale.US, if (plan.videoBps < 10_000_000) "%.1f" else "%.0f", plan.videoBps / 1e6)
    val perMin = fmtSize(ctx, plan.bytesPerSecond * 60)
    Row(Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Viewfinder(plan.w, plan.h, 104.dp)
        Column(Modifier.padding(start = 24.dp)) {
            Text(stringResource(R.string.sum_title), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${plan.w}×${plan.h}", style = MaterialTheme.typography.headlineSmall)
            Text("${plan.fps} FPS, ${com.zenkai.recorder.ui.codecName(plan.q.mime)}, ${ctx.getString(R.string.mbps_s, mb)}", style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.sum_size, perMin), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (plan.q.compose && p.aspect != 0) Text(stringResource(if (plan.q.crop) R.string.sum_crop else R.string.sum_bars), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (Watermark.wanted(ctx, p)) Text(stringResource(R.string.sum_wm), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
/** The phone check: 4 structured blocks (Summary, Video Codecs, Audio, Readiness & System) with honest progress. */
@Composable
private fun TestRow(p: Prefs, plan: com.zenkai.recorder.ui.Plan) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var part by remember { mutableStateOf<Float?>(null) }
    var table by remember { mutableStateOf(false) }
    val known = com.zenkai.recorder.rec.engine.PhoneTest.of(p, plan.hz)
    fun run() {
        part = null; table = true
        job = scope.launch {
            val r = runCatching { com.zenkai.recorder.rec.engine.PhoneTest.run(ctx.applicationContext) { part = it } }.getOrNull()
            job = null
            if (r == null) { table = false; Toast.makeText(ctx, R.string.test_busy, Toast.LENGTH_SHORT).show() }
        }
    }
    val mark = known.mark(plan.q.mime, plan.w, plan.h, plan.fps)
    ItemRow(Icons.Outlined.Speed, stringResource(R.string.test_title), when {
        job != null -> stringResource(R.string.test_running)
        known.runs.isEmpty() -> stringResource(R.string.test_sub)
        mark == Verified.Mark.OK -> stringResource(R.string.mark_ok) + "\n" + stringResource(R.string.test_honest)
        mark == Verified.Mark.NO -> stringResource(R.string.mark_no) + "\n" + stringResource(R.string.test_honest)
        else -> stringResource(R.string.mark_unknown) + "\n" + stringResource(R.string.test_honest)
    }, onClick = { if (job == null && known.runs.isEmpty()) run() else table = true })
    // Offered once on this system, never insisted on.
    if (known.runs.isEmpty() && p.askedTest != Build.FINGERPRINT && job == null && !table) com.zenkai.recorder.ui.ZenkaiGlassDialog(
        onDismissRequest = { save { it.copy(askedTest = Build.FINGERPRINT) } },
        title = { Text(stringResource(R.string.test_title)) },
        text = { Text(stringResource(R.string.test_offer)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { save { it.copy(askedTest = Build.FINGERPRINT) }; run() }) { Text(stringResource(R.string.test_go)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { save { it.copy(askedTest = Build.FINGERPRINT) } }) { Text(stringResource(R.string.later)) } },
    )
    if (table) com.zenkai.recorder.ui.ZenkaiGlassDialog(
        onDismissRequest = { if (job == null) table = false },
        maxWidth = com.zenkai.recorder.ui.theme.ZenkaiDesignGrid.TableDialogMaxWidth,
        dismissible = job == null,
        title = { Text(stringResource(R.string.phone_table)) },
        scrollable = job == null,
        text = {
            if (job != null) {
                Text(stringResource(R.string.test_running))
                val cur = part
                if (cur == null) {
                    com.zenkai.recorder.ui.ZenkaiLinearProgressBar(modifier = Modifier.padding(top = 12.dp))
                } else {
                    com.zenkai.recorder.ui.ZenkaiLinearProgressBar(progress = { cur }, modifier = Modifier.padding(top = 12.dp))
                    Text(
                        "${(cur * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            } else {
                val snap by androidx.compose.runtime.produceState<com.zenkai.recorder.rec.engine.DeviceCapabilitiesRepository.DeviceSnapshot?>(null, p.phoneRuns, plan.hz) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.zenkai.recorder.rec.engine.DeviceCapabilitiesRepository.snapshot(ctx, p)
                    }
                }
                val rows by androidx.compose.runtime.produceState(emptyList<com.zenkai.recorder.rec.Ready.Row>()) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.zenkai.recorder.rec.Ready.rows(ctx, p) }
                }

                // Block 1: Summary (screen, default encoder, system without "(firmware detected)")
                Text(stringResource(R.string.phone_block_summary), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val d = snap?.display
                val modesText = d?.supportedModesHz?.takeIf { it.isNotEmpty() }?.joinToString("/") { "${it}Hz" } ?: "${plan.hz}Hz"
                Text(
                    buildString {
                        if (d != null) appendLine("${d.width}×${d.height} · $modesText")
                        appendLine("${com.zenkai.recorder.ui.codecName(plan.q.mime)}${plan.caps?.name?.let { " ($it)" } ?: ""}")
                        append(com.zenkai.recorder.core.Phone.line)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )

                // Block 2: Video codecs (H.265 / H.264 / AV1) with encoder name & measured test table
                Text(stringResource(R.string.phone_block_video), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val rates = listOf(30, 60, plan.hz).distinct().filter { it <= plan.hz }
                val codecsByName = snap?.codecs.orEmpty().groupBy { it.codecName }
                for (codecLabel in listOf("H.265", "H.264", "AV1")) {
                    val primary = codecsByName[codecLabel]?.firstOrNull { it.hardware } ?: codecsByName[codecLabel]?.firstOrNull()
                    if (primary != null) {
                        val maxMbps = String.format(Locale.US, "%.0f", primary.declaredMaxBitrateBps / 1e6)
                        Text(
                            "$codecLabel · ${primary.encoderName} · ${primary.maxSupportedWidth}×${primary.maxSupportedHeight} · $maxMbps Mbps",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    val matchingRuns = known.runs.filter { com.zenkai.recorder.ui.codecName(it.mime) == codecLabel }
                    for (r in matchingRuns) {
                        Text(
                            "${r.w}×${r.h}: " + if (r.fps == 0) stringResource(R.string.phone_no)
                            else stringResource(R.string.phone_got, r.fps) + " · " + rates.joinToString("  ") { f -> "$f " + if (known.mark(r.mime, r.w, r.h, f) == Verified.Mark.OK) "✓" else "✗" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    stringResource(R.string.test_honest),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )

                // Block 3: Audio
                Text(stringResource(R.string.phone_block_audio), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                val aud = snap?.audio
                if (aud != null) {
                    val innerLine = stringResource(if (aud.internalCaptureSupported) R.string.d_inner_yes else R.string.d_inner_no)
                    val rawLine = stringResource(if (aud.rawMicSupported) R.string.d_raw_yes else R.string.d_raw_no)
                    val micsLine = stringResource(R.string.d_mics, if (aud.inputNames.isEmpty()) "—" else aud.inputNames.joinToString())
                    Text(
                        "$innerLine\n$rawLine\n$micsLine",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                    )
                }

                // Block 4: Readiness and system (consistent status casing)
                Text(stringResource(R.string.phone_block_ready), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 2.dp))
                for (r in rows) {
                    val normalizedState = r.state.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
                    Text((if (r.ok) "✓ " else "✗ ") + r.name + ": " + normalizedState, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (job != null) androidx.compose.material3.TextButton(onClick = { job?.cancel(); job = null; table = false }) { Text(stringResource(R.string.cancel)) }
            else androidx.compose.material3.TextButton(onClick = { table = false }) { Text(stringResource(R.string.close)) }
        },
        dismissButton = { if (job == null) androidx.compose.material3.TextButton(onClick = { run() }) { Text(stringResource(R.string.test_again)) } },
    )
}


