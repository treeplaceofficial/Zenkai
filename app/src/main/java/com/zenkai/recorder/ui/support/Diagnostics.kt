package com.zenkai.recorder.ui.support

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.App
import com.zenkai.recorder.BuildConfig
import com.zenkai.recorder.R
import com.zenkai.recorder.core.DeviceModelNames
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.core.Scrub
import com.zenkai.recorder.core.Session
import com.zenkai.recorder.core.Sessions
import com.zenkai.recorder.media.Storage
import com.zenkai.recorder.overlay.Overlay
import com.zenkai.recorder.rec.Reports
import com.zenkai.recorder.rec.engine.AudioCapture
import com.zenkai.recorder.rec.engine.DeviceCapabilitiesRepository
import com.zenkai.recorder.rec.engine.PhoneTest
import com.zenkai.recorder.rec.engine.Quality
import com.zenkai.recorder.ui.TopBar
import com.zenkai.recorder.ui.codecName
import com.zenkai.recorder.ui.fmtDate
import com.zenkai.recorder.ui.fmtDur
import com.zenkai.recorder.ui.fmtSize
import com.zenkai.recorder.ui.openIntent
import com.zenkai.recorder.ui.theme.ZenkaiTokens
import java.util.Locale

/**
 * Human-first Diagnostics («Что держит телефон»):
 * 1. Readiness (permissions, battery, storage)
 * 2. Device (marketing name + screen + refresh rate)
 * 3. Codecs & actual container protection (practical display-capped limits, raw HAL values under Technical spoiler)
 * 4. Audio (deduplicated human-readable microphone summary)
 * 5. Collapsible Technical Details (raw model code, raw VideoCapabilities FPS/bitrates, LTPO modes, sessions)
 *
 * Full report is still included when the user explicitly taps Share (without local filenames).
 */
object Diagnostics {
    class Part(val title: String, val lines: List<String>, val technical: Boolean = false)

    private fun mbps(bps: Int) = String.format(Locale.US, "%.0f", bps / 1e6)

    /** Practical recording resolution tier for hardware encoders (capped at 4K). */
    internal fun practicalHardwareTier(width: Int, height: Int): String {
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        return when {
            longSide >= 3840 || shortSide >= 2160 -> "4K"
            longSide >= 2560 || shortSide >= 1440 -> "1440p"
            longSide >= 1920 || shortSide >= 1080 -> "1080p"
            longSide >= 1280 || shortSide >= 720 -> "720p"
            else -> "${shortSide.coerceAtLeast(360)}p"
        }
    }

    /** Practical real-time screen recording tier for software encoders (capped at 720p). */
    internal fun practicalSoftwareTier(width: Int, height: Int): String {
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        return if (longSide >= 1280 || shortSide >= 720) "720p" else "${shortSide.coerceAtLeast(360)}p"
    }

    /** Caps raw MediaCodec VideoCapabilities FPS ceilings (e.g. 312/960 FPS) to the real display refresh rate. */
    internal fun practicalHardwareFps(reportedFps: Int, displayMaxHz: Int): Int {
        val displayCap = displayMaxHz.coerceIn(60, 240)
        val normalized = if (reportedFps > 0) reportedFps else 60
        return minOf(normalized, displayCap)
    }

    private fun humanEncoders(ctx: Context, sw: Int, sh: Int, hz: Int, maxHz: Int, p: Prefs): List<String> {
        val out = ArrayList<String>()
        val capsList = DeviceCapabilitiesRepository.inspectEncoders(sw, sh, hz)
        val byCodec = capsList.groupBy { it.codecName }
        for (label in listOf("H.265", "H.264", "AV1")) {
            val found = byCodec[label].orEmpty()
            val best = found.firstOrNull { it.hardware } ?: found.firstOrNull()
            if (best == null) {
                out += "$label — " + ctx.getString(R.string.d_none)
                continue
            }
            out += if (best.hardware) {
                val tier = practicalHardwareTier(best.maxSupportedWidth, best.maxSupportedHeight)
                val fps = practicalHardwareFps(best.maxFpsAtScreen, maxHz)
                ctx.getString(R.string.d_codec_hw, label, tier, fps)
            } else {
                val tier = practicalSoftwareTier(best.maxSupportedWidth, best.maxSupportedHeight)
                val swLabel = ctx.getString(R.string.d_sw)
                ctx.getString(R.string.d_codec_sw, label, tier, swLabel)
            }
        }
        // ZK-02: transparent container protection level based on actual active configuration.
        val activeCodecAv1 = !p.codecAuto && p.av1
        val fmp4 = p.safeFile && p.engine == 0 && !activeCodecAv1
        out += if (fmp4) {
            "fMP4\u00A0✓ — " + ctx.getString(R.string.safe_file_sub)
        } else {
            "Classic MP4 — " + ctx.getString(R.string.safe_file) + ": " + ctx.getString(R.string.off)
        }
        return out
    }

    private fun rawEncoders(ctx: Context, sw: Int, sh: Int, hz: Int): List<String> {
        val out = ArrayList<String>()
        val capsList = DeviceCapabilitiesRepository.inspectEncoders(sw, sh, hz)
        val byCodec = capsList.groupBy { it.codecName }
        for (label in listOf("H.265", "H.264", "AV1")) {
            val found = byCodec[label].orEmpty()
            if (found.isEmpty()) {
                out += "$label — " + ctx.getString(R.string.d_none)
                continue
            }
            for (c in found) {
                val modes = c.bitrateModes.joinToString("/").ifEmpty { "—" }
                out += "${c.codecName} · ${c.encoderName} · " + ctx.getString(if (c.hardware) R.string.d_hw else R.string.d_sw) +
                    "\n   " + ctx.getString(R.string.d_enc_line, c.maxSupportedWidth, c.maxSupportedHeight, c.maxFpsAtScreen, mbps(c.declaredMaxBitrateBps), modes)
            }
        }
        val av1 = DeviceCapabilitiesRepository.inspectAv1Support(capsList)
        val decLabel = if (av1.decoderName != null) {
            "AV1 Decoder · ${av1.decoderName} · " + ctx.getString(if (av1.decoderHardware) R.string.d_hw else R.string.d_sw)
        } else {
            "AV1 Decoder — " + ctx.getString(R.string.d_none)
        }
        out += decLabel
        return out
    }

    /** [names]: with the names of the files; they are shown to the person and never sent. */
    fun parts(ctx: Context, names: Boolean = true): List<Part> {
        val p = App.app.settings.now()
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val d = dm.getDisplay(Display.DEFAULT_DISPLAY)
        val (sw, sh) = com.zenkai.recorder.ui.screenSize(ctx).let { it.w to it.h }
        val rates = runCatching { d.supportedModes.map { it.refreshRate.toInt() }.distinct().sortedDescending() }.getOrDefault(emptyList())
        val hz = Quality.displayHz(ctx, p)
        val maxHz = rates.firstOrNull() ?: hz
        val res = mutableListOf<Part>()

        // 1. Readiness at the very top
        fun has(perm: String) = ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
        val yes = ctx.getString(R.string.granted)
        val no = ctx.getString(R.string.not_granted)
        val pm = ctx.getSystemService(android.os.PowerManager::class.java)
        res += Part(
            ctx.getString(R.string.s_access),
            listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) ctx.getString(R.string.p_notif) + ": " + (if (has(Manifest.permission.POST_NOTIFICATIONS)) "$yes\u00A0✓" else no) else null,
                ctx.getString(R.string.p_mic) + ": " + (if (has(Manifest.permission.RECORD_AUDIO)) "$yes\u00A0✓" else no),
                ctx.getString(R.string.p_cam) + ": " + (if (has(Manifest.permission.CAMERA)) "$yes\u00A0✓" else no),
                ctx.getString(R.string.p_overlay) + ": " + (if (Overlay.can(ctx)) "$yes\u00A0✓" else no),
                ctx.getString(R.string.d_battery) + ": " + ctx.getString(if (pm.isIgnoringBatteryOptimizations(ctx.packageName)) R.string.d_battery_free else R.string.d_battery_limited),
                ctx.getString(R.string.d_free, fmtSize(ctx, Storage.free())),
            ),
        )

        // 2. Human-readable device overview
        val humanModel = DeviceModelNames.humanName()
        res += Part(
            ctx.getString(R.string.d_device),
            listOf(
                "$humanModel · Android ${Build.VERSION.RELEASE}",
                "Zenkai ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                "${sw}×${sh} · ${maxHz}\u00A0Hz",
            ),
        )

        // 3. Human-readable codecs & container protection
        res += Part(ctx.getString(R.string.d_video), humanEncoders(ctx, sw, sh, hz, maxHz, p))

        // 4. Clean audio summary (deduplicated mic count instead of raw model code duplicates)
        val inputs = AudioCapture.inputs(ctx)
        val micSummary = when {
            inputs.isEmpty() -> "—"
            inputs.all { it.product.equals(Build.MODEL, ignoreCase = true) || it.product.isBlank() } -> "${inputs.size}"
            else -> inputs.map { it.product.ifBlank { it.address }.ifBlank { "#${it.type}" } }.distinct().joinToString()
        }
        res += Part(
            ctx.getString(R.string.d_audio),
            listOf(
                ctx.getString(if (Build.VERSION.SDK_INT >= 29) R.string.d_inner_yes else R.string.d_inner_no),
                ctx.getString(R.string.d_mics, micSummary),
                ctx.getString(if (AudioCapture.hasRaw(ctx)) R.string.d_raw_yes else R.string.d_raw_no),
            ),
        )

        // 5. Collapsible technical details (always included in shared text report)
        val techLines = buildList {
            add("${DeviceModelNames.rawIdentifier()} · API ${Build.VERSION.SDK_INT}")
            add(Build.DISPLAY)
            add(ctx.getString(R.string.d_screen, sw, sh, ctx.resources.displayMetrics.densityDpi, rates.joinToString("/")))
            addAll(rawEncoders(ctx, sw, sh, hz))
            val runs = PhoneTest.of(p, hz).runs
            add(
                ctx.getString(R.string.phone_table) + ": " +
                    if (runs.isEmpty()) ctx.getString(R.string.phone_none)
                    else runs.joinToString("") { "\n   ${codecName(it.mime)} ${it.w}×${it.h}: ${it.fps}\u00A0FPS" },
            )
        }
        res += Part(ctx.getString(R.string.d_device) + " · " + ctx.getString(R.string.d_technical), techLines, technical = true)

        val list = Sessions.list(ctx).take(10)
        res += Part(
            ctx.getString(R.string.d_sessions),
            if (list.isEmpty()) listOf(ctx.getString(R.string.d_no_sessions)) else list.map { session(ctx, it, names) },
            technical = true,
        )
        return res
    }

    private fun session(ctx: Context, s: Session, names: Boolean): String {
        val sound = when (s.sound) {
            Prefs.AUDIO_MIC -> ctx.getString(R.string.audio_mic)
            Prefs.AUDIO_INNER -> ctx.getString(R.string.audio_inner)
            Prefs.AUDIO_BOTH -> ctx.getString(R.string.audio_both)
            else -> ctx.getString(R.string.audio_none)
        }
        val why = ctx.getString(R.string.ev_stop, Reports.stop(ctx, s.end))
        val fps = if (s.fpsAvg >= 0) ctx.getString(R.string.d_fps, s.fpsAvg, s.fpsWanted, if (s.fpsLow >= 0) s.fpsLow.toString() else "—") else "${s.fpsWanted} FPS"
        return buildString {
            append(fmtDate(ctx, s.at)).append(" · ").append(fmtDur(s.ms)).append(" · ").append(why)
            if (names && s.file.isNotEmpty()) append("\n   ").append(s.file)
            if (s.w > 0) append("\n   ${s.w}×${s.h} · $fps · ${s.codec}")
            if (s.encoder.isNotEmpty()) append(" (${s.encoder})")
            if (s.bitrate > 0) append(" · ${mbps(s.bitrate)} Mbit/s")
            append("\n   ").append(sound)
            if (s.tracks > 1) append(" · ").append(ctx.getString(R.string.d_tracks, s.tracks))
            if (s.bytes > 0) append(" · ").append(fmtSize(ctx, s.bytes))
            if (s.parts > 0) append(" · ").append(ctx.getString(R.string.parts, s.parts))
            if (s.marks > 0) append(" · ").append(ctx.getString(R.string.marks_n, s.marks))
            if (s.lowered) append("\n   ").append(ctx.getString(R.string.d_lowered))
            if (s.heatMax >= android.os.PowerManager.THERMAL_STATUS_SEVERE) append("\n   ").append(ctx.getString(R.string.d_hot))
            if (s.error.isNotEmpty()) append("\n   ").append(Scrub.text(s.error).take(200))
        }
    }

    fun text(parts: List<Part>): String = parts.joinToString("\n\n") { part -> part.title.uppercase() + "\n" + part.lines.joinToString("\n") }
}

private val DiagCardOuterShape = RoundedCornerShape(ZenkaiTokens.CardRadius)
private val DiagCardInnerShape = RoundedCornerShape(ZenkaiTokens.CardRadius - 1.dp)

@Composable
private fun DiagnosticsSectionCard(
    part: Diagnostics.Part,
    modifier: Modifier = Modifier,
    subtleText: Boolean = false,
) {
    Column(modifier = modifier) {
        Text(
            text = part.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)
                .semantics { heading() },
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(DiagCardOuterShape)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                .padding(ZenkaiTokens.Hairline)
                .clip(DiagCardInnerShape),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            for (line in part.lines) {
                Text(
                    text = line,
                    style = if (subtleText) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = if (subtleText) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/**
 * Diagnostics sub-screen hosted directly inside the root NavHost (100% opaque Push/Pop).
 * Displays sections in Support-style rounded cards, adapts to 2 columns in landscape,
 * and pads bottom content cleanly above system navigation bars while staying edge-to-edge.
 */
@Composable
fun DiagnosticsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val cfg = LocalConfiguration.current
    val wide = cfg.screenWidthDp >= 600
    val parts = remember(cfg.orientation, cfg.screenWidthDp, cfg.screenHeightDp) { Diagnostics.parts(ctx) }
    val summaryParts = remember(parts) { parts.filterNot { it.technical } }
    val technicalParts = remember(parts) { parts.filter { it.technical } }
    var showTechnical by remember { mutableStateOf(false) }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar(
            title = stringResource(R.string.diag),
            nav = {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                }
            },
        ) {
            // Only on the person's tap, and only this text: no video, sound or files.
            IconButton(onClick = {
                openIntent(
                    ctx,
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, Diagnostics.text(Diagnostics.parts(ctx, names = false))),
                        null,
                    ),
                )
            }) {
                Icon(Icons.Rounded.Share, stringResource(R.string.d_share))
            }
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = if (wide) 1120.dp else 640.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                    .padding(horizontal = 16.dp)
                    .padding(bottom = navBottom + 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = stringResource(R.string.d_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                )

                if (wide) {
                    for (pair in summaryParts.chunked(2)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            DiagnosticsSectionCard(
                                part = pair[0],
                                modifier = Modifier.weight(1f),
                            )
                            if (pair.size > 1) {
                                DiagnosticsSectionCard(
                                    part = pair[1],
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    for (part in summaryParts) {
                        DiagnosticsSectionCard(
                            part = part,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                if (technicalParts.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DiagCardOuterShape)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                            .padding(ZenkaiTokens.Hairline)
                            .clip(DiagCardInnerShape),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { showTechnical = !showTechnical }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (showTechnical) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.d_sessions) + " · " + stringResource(R.string.d_technical),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    if (showTechnical) {
                        for (part in technicalParts) {
                            DiagnosticsSectionCard(
                                part = part,
                                modifier = Modifier.fillMaxWidth(),
                                subtleText = true,
                            )
                        }
                    }
                }
            }
        }
    }
}
