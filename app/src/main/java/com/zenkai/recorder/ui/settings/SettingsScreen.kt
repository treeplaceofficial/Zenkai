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


private val COUNT = listOf(0, 3, 5, 10)
private val LIMIT = listOf(0, 1, 5, 10, 15, 30, 60)
private val SIZES = listOf(0, 500, 1000, 2000, 4000)
private val PATTERNS = listOf("yyyy_MM_dd_HH_mm_ss", "yyyyMMdd_HHmmss", "yyyy-MM-dd_HH-mm-ss", "dd.MM.yyyy_HH.mm.ss")

private const val MAIN = 0
private const val MAGIC = 1
private const val LOGO = 3
private const val BANNER = 4
private const val VIDEO = 5
private const val SOUND = 6
private const val CONTROL = 7
private const val CAMERA = 8
private const val FILES = 9
private const val ISLAND = 10
private const val LOOK = 11

/** Changes a video value by hand: the profile becomes "own". */
internal fun own(change: (Prefs) -> Prefs) = save { change(it).copy(profile = 0) }

@Composable
fun SettingsScreen(
    onSubPageChange: (Boolean) -> Unit = {},
    wide: Boolean = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600,
) {
    var page by rememberSaveable { mutableIntStateOf(MAIN) }
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val overlayHost = com.zenkai.recorder.ui.LocalZenkaiOverlayHost.current
    var backProgress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    androidx.activity.compose.PredictiveBackHandler(
        enabled = page != MAIN && overlayHost?.hasDialog != true && overlayHost?.hasFullScreen != true,
    ) { progress ->
        try {
            progress.collect { backEvent ->
                backProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            backProgress = 0f
            page = MAIN
        } catch (_: kotlinx.coroutines.CancellationException) {
            backProgress = 0f
        }
    }

    androidx.compose.runtime.LaunchedEffect(page) {
        backProgress = 0f
        onSubPageChange(page != MAIN)
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onSubPageChange(false) } }

    fun titleFor(pg: Int): Int = when (pg) {
        VIDEO -> R.string.h_video
        SOUND -> R.string.h_audio
        CONTROL -> R.string.h_control
        MAGIC -> R.string.magic
        CAMERA -> R.string.h_camera
        LOGO -> R.string.logo
        BANNER -> R.string.banner
        FILES -> R.string.h_files
        ISLAND -> R.string.h_island
        LOOK -> R.string.h_look
        else -> R.string.tab_settings
    }

    val busy by remember { Rec.state.map { it.busy }.distinctUntilChanged() }.collectAsState(initial = false)
    val mainScroll = rememberScrollState()

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != MAIN
                if (forward) {
                    com.zenkai.recorder.ui.ZenkaiMotion.nestedEnter(isRtl) togetherWith
                        com.zenkai.recorder.ui.ZenkaiMotion.parentParallaxExit(isRtl)
                } else {
                    com.zenkai.recorder.ui.ZenkaiMotion.parentParallaxPopEnter(isRtl) togetherWith
                        com.zenkai.recorder.ui.ZenkaiMotion.nestedPopExit(isRtl)
                }
            },
            label = "settingsPage",
        ) { pg ->
            val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val isSub = pg != MAIN
            val pageScroll = if (isSub) rememberScrollState() else mainScroll

            val pageMod = Modifier
                .fillMaxSize()
                .then(
                    if (isSub && backProgress > 0f) {
                        Modifier.graphicsLayer {
                            val dir = if (isRtl) -1f else 1f
                            translationX = size.width * 0.14f * backProgress * dir
                            val s = 1f - 0.03f * backProgress
                            scaleX = s
                            scaleY = s
                        }
                    } else {
                        Modifier
                    },
                )
                .background(MaterialTheme.colorScheme.background)

            Column(pageMod) {
                TopBar(
                    title = stringResource(titleFor(pg)),
                    nav = if (!isSub) null else ({
                        IconButton(onClick = { page = MAIN }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                        }
                    }),
                )
                val scrollMod = if (isSub) {
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(pageScroll)
                        .padding(bottom = 24.dp)
                } else {
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(pageScroll)
                        .padding(bottom = if (wide) 32.dp else navBottom + com.zenkai.recorder.ui.FloatingDockBottomClearance)
                }
                Column(scrollMod) {
                    if (busy) Note(stringResource(R.string.settings_busy))
                    when (pg) {
                        VIDEO -> Video()
                        SOUND -> Sound()
                        CONTROL -> Control()
                        MAGIC -> Magic()
                        CAMERA -> Camera()
                        LOGO -> Logo()
                        BANNER -> Banner()
                        FILES -> Files()
                        ISLAND -> Group { Island(prefs()) }
                        LOOK -> Look()
                        else -> Main { page = it }
                    }
                }
            }
        }
    }
}

/** The menu: each section with what is chosen in it now. */
@Composable
private fun Main(go: (Int) -> Unit) {
    val ctx = LocalContext.current
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val p = prefs()
    val plan = remember(p, cfg.orientation, cfg.screenWidthDp, cfg.screenHeightDp) { plan(ctx, p) }
    val off = stringResource(R.string.off)
    val sound = stringResource(listOf(R.string.audio_none, R.string.audio_mic, R.string.audio_inner, R.string.audio_both)[p.audio.coerceIn(0, 3)])
    val over = Overlay.possible(ctx)
    val tree = if (Storage.treeUsable(ctx, p.folder)) Storage.treeName(ctx, p.folder) else null
    Header(stringResource(R.string.m_record))
    Group {
        MenuRow(Icons.Outlined.HighQuality, stringResource(R.string.h_video), "${plan.w}×${plan.h}, ${plan.fps} FPS, ${com.zenkai.recorder.ui.codecName(plan.q.mime)}") { go(VIDEO) }
        MenuRow(Icons.Outlined.GraphicEq, stringResource(R.string.h_audio), sound) { go(SOUND) }
        MenuRow(Icons.Outlined.Timer, stringResource(R.string.h_control), stringResource(R.string.m_control)) { go(CONTROL) }
        MenuRow(Icons.Outlined.RadioButtonChecked, stringResource(R.string.magic), stringResource(R.string.magic_sub)) { go(MAGIC) }
    }
    Header(stringResource(R.string.m_frame))
    Group {
        MenuRow(Icons.Outlined.Videocam, stringResource(R.string.h_camera), if (p.cam && over) stringResource(R.string.shown) else off) { go(CAMERA) }
        MenuRow(Icons.AutoMirrored.Outlined.BrandingWatermark, stringResource(R.string.logo), if (p.logoOn && Watermark.logoFile(ctx).exists()) stringResource(R.string.shown) else off) { go(LOGO) }
        MenuRow(Icons.Outlined.Title, stringResource(R.string.banner), if (p.textOn && p.text.isNotBlank()) p.text else off) { go(BANNER) }
    }
    Header(stringResource(R.string.m_app))
    Group {
        MenuRow(Icons.Outlined.Folder, stringResource(R.string.h_files), tree ?: stringResource(R.string.folder_default)) { go(FILES) }
        MenuRow(Icons.Outlined.Notifications, stringResource(R.string.h_island), stringResource(if (p.island) R.string.shown else R.string.off)) { go(ISLAND) }
        MenuRow(Icons.Outlined.Palette, stringResource(R.string.h_look), stringResource(R.string.m_look)) { go(LOOK) }
    }
}

/** The start of a recording and the ways it ends. */
@Composable
private fun Control() {
    val ctx = LocalContext.current
    val p = prefs()
    Header(stringResource(R.string.c_start))
    Group {
        ChoiceRow(Icons.Outlined.Timer, stringResource(R.string.countdown), COUNT.map { if (it == 0) ctx.getString(R.string.off) else ctx.getString(R.string.seconds, it) }, COUNT.indexOf(p.countdown).coerceAtLeast(0), hint = stringResource(R.string.h2_countdown)) { i -> save { it.copy(countdown = COUNT[i]) } }
        // The tiles: start and screenshot from the quick settings panel, the system asks once for each.
        ItemRow(Icons.Outlined.Dashboard, stringResource(R.string.tiles_add), stringResource(R.string.tiles_add_sub), onClick = {
            com.zenkai.recorder.tile.TileAsk.ask(ctx) { n ->
                Toast.makeText(ctx, if (n < 0) ctx.getString(R.string.tiles_manual) else ctx.getString(R.string.tiles_done, n), Toast.LENGTH_LONG).show()
            }
        })
        ItemRow(Icons.Outlined.Gesture, stringResource(R.string.touches), stringResource(R.string.touches_hint), onClick = {
            if (!openIntent(ctx, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) Toast.makeText(ctx, R.string.touches_off, Toast.LENGTH_LONG).show()
        })
    }
    Header(stringResource(R.string.stop_options))
    Group {
        ItemRow(Icons.Outlined.Notifications, stringResource(R.string.stop_notif), stringResource(R.string.stop_notif_sub), onClick = null)
        val moves = shakeWorks()
        SwitchRow(Icons.Outlined.Vibration, stringResource(R.string.shake), stringResource(if (moves) R.string.shake_hint else R.string.shake_none), p.shakeStop && moves, enabled = moves) { v -> save { it.copy(shakeStop = v) } }
        // One choice: a dark screen cannot both pause and end the recording.
        ChoiceRow(Icons.Outlined.MobileOff, stringResource(R.string.screen_off), listOf(R.string.dark_go, R.string.dark_pause, R.string.dark_stop).map { ctx.getString(it) }, p.screenOff.coerceIn(0, 2),
            sub = if (p.screenOff == 1 && Build.VERSION.SDK_INT >= 35) stringResource(R.string.lock_note) else null) { i -> save { it.copy(screenOff = i) } }
        ChoiceRow(Icons.Outlined.Schedule, stringResource(R.string.limit), LIMIT.map { if (it == 0) ctx.getString(R.string.off) else ctx.getString(R.string.minutes, it) }, LIMIT.indexOf(p.maxMinutes).coerceAtLeast(0), hint = stringResource(R.string.h2_limit)) { i -> save { it.copy(maxMinutes = LIMIT[i]) } }
        val sizeNames = SIZES.map { if (it == 0) ctx.getString(R.string.off) else if (it >= 1000) ctx.getString(R.string.gb, it / 1000) else ctx.getString(R.string.mb, it) }
        ChoiceRow(Icons.Outlined.SaveAs, stringResource(R.string.auto_file), sizeNames, SIZES.indexOf(p.sizeLimitMb).coerceAtLeast(0),
            value = if (p.sizeLimitMb == 0) null else ctx.getString(R.string.auto_file_on, sizeNames[SIZES.indexOf(p.sizeLimitMb).coerceAtLeast(0)]), sub = ctx.getString(R.string.auto_file_sub)) { i ->
            save { it.copy(sizeLimitMb = SIZES[i]) }
        }
    }
}

/** Names, the folder and the format of screenshots. */
@Composable
private fun Files() {
    val ctx = LocalContext.current
    val p = prefs()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            save { it.copy(folder = uri.toString()) }
            Lib.refresh(ctx)
        }.onFailure { Toast.makeText(ctx, R.string.err_folder, Toast.LENGTH_SHORT).show() }
    }
    var prefixEdit by remember { mutableStateOf(false) }
    Group {
        val now = remember { Date() }
        val stamp = { pat: String -> SimpleDateFormat(pat, Locale.US).format(now) }
        ChoiceRow(Icons.Outlined.VideoFile, stringResource(R.string.name_format), PATTERNS.map { stamp(it) }, PATTERNS.indexOf(p.namePattern).coerceAtLeast(0), hint = stringResource(R.string.h2_name_format)) { i -> save { it.copy(namePattern = PATTERNS[i]) } }
        ItemRow(Icons.Outlined.TextFields, stringResource(R.string.prefix), stringResource(R.string.prefix_sub), value = (if (p.prefix.isBlank()) "" else p.prefix.trim() + "_") + stamp(p.namePattern) + ".mp4", onClick = { prefixEdit = true })
        val tree = if (Storage.treeUsable(ctx, p.folder)) Storage.treeName(ctx, p.folder) else null
        ItemRow(Icons.Outlined.Folder, stringResource(R.string.folder), stringResource(R.string.folder_sub), value = tree ?: stringResource(R.string.folder_default), onClick = { runCatching { folder.launch(null) } })
        if (tree != null) ItemRow(Icons.Outlined.Restore, stringResource(R.string.folder_reset), stringResource(R.string.folder_reset_sub), onClick = { save { it.copy(folder = "") }; Lib.refresh(ctx) })
        SwitchRow(Icons.Outlined.Shield, stringResource(R.string.safe_file), stringResource(R.string.safe_file_sub), p.safeFile) { v -> save { it.copy(safeFile = v) } }

    }
    Header(stringResource(R.string.h_shots))
    Group {
        ChoiceRow(Icons.Outlined.Image, stringResource(R.string.shot_format), listOf("PNG", "JPEG", "WebP"), p.shotFormat, hint = stringResource(R.string.h2_shot_format)) { i -> save { it.copy(shotFormat = i) } }
        if (p.shotFormat != 0) SliderRow(Icons.Outlined.ScreenshotMonitor, stringResource(R.string.shot_quality), p.shotQuality.toFloat(), 50f..100f, 9, { "${it.toInt()}" }, hint = stringResource(R.string.h2_shot_quality)) { v -> save { it.copy(shotQuality = v.toInt()) } }

    }
    if (prefixEdit) TextDialog(stringResource(R.string.prefix), p.prefix, hint = stringResource(R.string.prefix_hint), onDismiss = { prefixEdit = false }) { v ->
        prefixEdit = false
        save { it.copy(prefix = v.trim().take(40)) }
    }
}

/** The app's own look. */
@Composable
private fun Look() {
    val ctx = LocalContext.current
    val p = prefs()
    Group {
        val night = listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark, R.string.theme_amoled).map { ctx.getString(it) }
        val nightNow = if (p.black && p.theme != 1) 3 else p.theme
        ChoiceRow(Icons.Outlined.DarkMode, stringResource(R.string.theme_t), night, nightNow, hint = stringResource(R.string.h2_theme_t)) { i ->
            save { it.copy(theme = if (i == 3) 2 else i, black = i == 3) }
        }
        if (Build.VERSION.SDK_INT >= 31) SwitchRow(Icons.Outlined.Palette, stringResource(R.string.dynamic), stringResource(R.string.dynamic_hint), p.dynamic) { v -> save { it.copy(dynamic = v) } }
        IconPicker(p)
        val rotOptions = listOf(
            stringResource(R.string.ui_rot_free),
            stringResource(R.string.ui_rot_system),
            stringResource(R.string.ui_rot_portrait),
        )
        ChoiceRow(
            icon = Icons.Outlined.ScreenRotation,
            title = stringResource(R.string.ui_rotation),
            options = rotOptions,
            selected = p.uiRotation.coerceIn(0, 2),
            sub = stringResource(R.string.ui_rotation_hint),
        ) { idx ->
            save { it.copy(uiRotation = idx) }
        }
        val sysLangLabel = stringResource(R.string.theme_system)
        val langOptions = remember(sysLangLabel) { listOf(sysLangLabel) + com.zenkai.recorder.core.LocaleHelper.SUPPORTED.map { it.nativeName } }
        val savedTag = remember { com.zenkai.recorder.core.LocaleHelper.savedTag(ctx) }
        val langIdx = remember(savedTag) {
            val i = com.zenkai.recorder.core.LocaleHelper.SUPPORTED.indexOfFirst { it.tag == savedTag }
            if (i >= 0) i + 1 else 0
        }
        ChoiceRow(
            icon = Icons.Outlined.Language,
            title = stringResource(R.string.language),
            options = langOptions,
            selected = langIdx,
            sub = stringResource(R.string.language_hint),
        ) { idx ->
            val newTag = if (idx == 0) "" else com.zenkai.recorder.core.LocaleHelper.SUPPORTED[idx - 1].tag
            if (newTag != savedTag) {
                com.zenkai.recorder.core.LocaleHelper.setLanguage(ctx, newTag)
                (ctx as? android.app.Activity)?.recreate()
            }
        }
    }
}

/** The floating button: while recording and between recordings. */
@Composable
private fun Magic() {
    val ctx = LocalContext.current
    val p = prefs()
    val over = Overlay.possible(ctx)
    val shows = listOf(R.string.magic_v0, R.string.magic_v1, R.string.magic_v2).map { ctx.getString(it) }
    Header(stringResource(R.string.m_live))
    Group {
        ChoiceRow(Icons.Outlined.Layers, stringResource(R.string.magic_show), shows, p.bubbleShow, enabled = over, value = if (over) shows[p.bubbleShow.coerceIn(0, 2)].substringBefore(" — ") else "", sub = if (!over) stringResource(R.string.no_overlays_sub) else stringResource(R.string.magic_whole_tip) + (if (p.bubbleShow == 1 && p.wholeScreen) "\n" + stringResource(R.string.magic_only_whole) else "")) { i ->
            save { it.copy(bubbleShow = i) }
            if (i > 0 && !Overlay.can(ctx)) openOverlaySettings(ctx)
        }
        val shown = p.bubbleShow > 0 && over
        SwitchRow(Icons.Outlined.Gesture, stringResource(R.string.magic_simple), stringResource(R.string.magic_simple_sub), p.simpleBubble, enabled = shown) { v -> save { it.copy(simpleBubble = v) } }
        ChoiceRow(Icons.Outlined.FormatSize, stringResource(R.string.magic_size), listOf(R.string.small, R.string.middle, R.string.big).map { ctx.getString(it) }, p.bubbleSize, enabled = shown, hint = stringResource(R.string.h2_magic_size)) { i -> save { it.copy(bubbleSize = i) } }
        SliderRow(Icons.Outlined.Opacity, stringResource(R.string.magic_alpha), p.bubbleAlpha.coerceIn(0.05f, 1f), 0.05f..1f, 18, { "${(it * 100).toInt()}%" }, hint = stringResource(R.string.h2_magic_alpha)) { v -> save { it.copy(bubbleAlpha = v) } }
        SwitchRow(Icons.Outlined.Lock, stringResource(R.string.lock), stringResource(R.string.lock_sub), p.bubbleLock, enabled = shown) { v -> save { it.copy(bubbleLock = v) } }
    }
    Header(stringResource(R.string.h_between))
    Group {
        SwitchRow(Icons.Outlined.TouchApp, stringResource(R.string.quick_btn), stringResource(if (over) R.string.quick_hint else R.string.no_overlays_sub), p.quickBubble && over, enabled = over) { v ->
            if (v && !Overlay.can(ctx)) { openOverlaySettings(ctx); return@SwitchRow }
            save { it.copy(quickBubble = v) }
            if (v) BubbleService.start(ctx) else BubbleService.stop(ctx)
        }
    }
}

/** Copies the chosen picture to the app's files, no larger than 512 px. */

@Composable
internal fun Swatch(c: Int) {
    androidx.compose.foundation.layout.Box(
        Modifier.padding(end = 8.dp).size(28.dp).clip(CircleShape)
            .background(if (c == 0) MaterialTheme.colorScheme.surfaceVariant else Color(c))
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
    )
}


/** The motion sensor is there and sends data: some systems let the person switch the sensors off for an app. */
@Composable
private fun shakeWorks(): Boolean {
    val ctx = LocalContext.current
    var works by remember { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val sm = ctx.getSystemService(android.hardware.SensorManager::class.java)
        val s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        if (s == null) { works = false; return@LaunchedEffect }
        var got = false
        val l = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) { if (e.values.any { it != 0f }) got = true }
            override fun onAccuracyChanged(s: android.hardware.Sensor, a: Int) {}
        }
        try { sm.registerListener(l, s, android.hardware.SensorManager.SENSOR_DELAY_UI); kotlinx.coroutines.delay(1500); works = got } finally { sm.unregisterListener(l) }
    }
    return works
}

/** The recording in the status bar chip and the island. */
@Composable
private fun Island(p: Prefs) {
    val ctx = LocalContext.current
    var resumed by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { resumed++ }
    SwitchRow(Icons.Outlined.Notifications, stringResource(R.string.island), stringResource(R.string.island_sub, com.zenkai.recorder.core.Phone.island(ctx)) + if (Build.VERSION.SDK_INT >= 35) "\n" + stringResource(R.string.island_system) else "", p.island) { v -> save { it.copy(island = v) } }
    if (p.island) {
        val shows = listOf(
            stringResource(R.string.is_time),
            stringResource(R.string.is_rec),
            stringResource(R.string.is_fps),
            stringResource(R.string.is_size),
        )
        ChoiceRow(Icons.Outlined.Title, stringResource(R.string.island_show), shows, p.islandShow.coerceIn(0, 3), hint = stringResource(R.string.h2_island_show)) { i -> save { it.copy(islandShow = i) } }
        val allowed = remember(resumed) {
            Build.VERSION.SDK_INT < 36 || runCatching { androidx.core.app.NotificationManagerCompat.from(ctx).canPostPromotedNotifications() }.getOrDefault(true)
        }
        if (Build.VERSION.SDK_INT >= 36 && !allowed) ItemRow(Icons.Outlined.Lock, stringResource(R.string.island_allow), stringResource(R.string.island_allow_sub), onClick = {
            if (!openIntent(ctx, Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS").putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)))
                openIntent(ctx, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        })
        if (Build.VERSION.SDK_INT < 36) Note(stringResource(R.string.island_old))
    }
}

/** The app icons to tap, each with its name; the launcher shows the chosen one when the app is left. */
@Composable
private fun IconPicker(p: Prefs) {
    val ctx = LocalContext.current
    val now = com.zenkai.recorder.ui.AppIcon.normalize(p.icon)
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.roundToPx() }
    val choices = com.zenkai.recorder.ui.AppIcon.choices
    val icons = remember(px) { choices.map { com.zenkai.recorder.ui.AppIcon.bitmap(ctx, it.id, px)?.asImageBitmap() } }
    ItemRow(Icons.Outlined.Apps, stringResource(R.string.app_icon), stringResource(R.string.app_icon_sub), onClick = null)
    Column(Modifier.fillMaxWidth().background(rowColor()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        // One even row across the whole width: every icon the same size and place, the chosen one in a ring.
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
            choices.forEachIndexed { i, c ->
                val on = c.id == now
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(26)
                Column(
                    Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .clickable {
                            if (!on) { save { it.copy(icon = c.id) }; Toast.makeText(ctx, R.string.icon_changed, Toast.LENGTH_SHORT).show() }
                        }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                ) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.size(74.dp)
                            .border(2.5.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                            .padding(5.dp),
                        contentAlignment = androidx.compose.ui.Alignment.Center,
                    ) { icons[i]?.let { androidx.compose.foundation.Image(it, null, Modifier.size(64.dp)) } }
                    Text(
                        stringResource(c.name), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.icon_adaptive_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        )
    }
}

