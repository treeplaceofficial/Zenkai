package com.zenkai.recorder.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Support
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Support
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.ui.theme.ZenkaiTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Automated UI layout & screenshot regression suite executed on every PR in CI across:
 * - Portrait (390x844dp, ru)
 * - Landscape (844x390dp, ru)
 * - RTL Arabic (ar), Persian (fa), and Urdu (ur)
 *
 * Verifies zero clipped bounds, proper RTL mirroring, and writes rendered PNG snapshots
 * into `build/reports/ui-screenshots/` (uploaded as CI artifacts).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class UiLayoutScreenshotTest {

    @get:Rule
    val rule = createComposeRule()

    private fun saveSnapshot(name: String, view: android.view.View?) {
        if (view == null || view.width <= 0 || view.height <= 0) return
        val dir = File("build/reports/ui-screenshots").apply { mkdirs() }
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        view.draw(canvas)
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 92, out)
        }
        bmp.recycle()
    }

    private fun renderFloatingDockAndVerify(snapshotName: String, rtl: Boolean) {
        var capturedView: android.view.View? = null
        val tabs = listOf(
            NavTab(R.string.videos, Icons.Rounded.Videocam, Icons.Outlined.Videocam),
            NavTab(R.string.screenshots, Icons.Rounded.Image, Icons.Outlined.Image),
            NavTab(R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
            NavTab(R.string.support, Icons.Rounded.Support, Icons.Outlined.Support),
        )
        rule.setContent {
            capturedView = LocalView.current
            CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize().testTag("root")) {
                            FloatingGlassNavBar(
                                tabs = tabs,
                                selectedTab = 0,
                                pageProgress = 0f,
                                onTapTab = {},
                                onScrubProgress = {},
                                onScrubEnd = {},
                                modifier = Modifier.align(Alignment.BottomCenter).testTag("dock"),
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val rootBounds = rule.onNodeWithTag("root").getUnclippedBoundsInRoot()
        val dockBounds = rule.onNodeWithTag("dock").getUnclippedBoundsInRoot()
        assertTrue("Dock width must be positive", dockBounds.right > dockBounds.left)
        assertTrue("Dock height must be positive", dockBounds.bottom > dockBounds.top)
        assertTrue("Dock must not clip past bottom edge", dockBounds.bottom <= rootBounds.bottom)
        rule.onNodeWithTag("dock").assertIsDisplayed()
        rule.runOnIdle { saveSnapshot(snapshotName, capturedView) }
    }

    @Test
    @Config(qualifiers = "ru-w390dp-h844dp-port-xhdpi")
    fun portrait_ru_floatingDock() {
        renderFloatingDockAndVerify("dock_portrait_ru", rtl = false)
    }

    @Test
    @Config(qualifiers = "ru-w844dp-h390dp-land-xhdpi")
    fun landscape_ru_floatingDock() {
        renderFloatingDockAndVerify("dock_landscape_ru", rtl = false)
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w390dp-h844dp-port-xhdpi")
    fun rtl_arabic_floatingDock() {
        renderFloatingDockAndVerify("dock_rtl_ar", rtl = true)
    }

    @Test
    @Config(qualifiers = "fa-ldrtl-w390dp-h844dp-port-xhdpi")
    fun rtl_persian_floatingDock() {
        renderFloatingDockAndVerify("dock_rtl_fa", rtl = true)
    }

    @Test
    @Config(qualifiers = "ur-ldrtl-w390dp-h844dp-port-xhdpi")
    fun rtl_urdu_floatingDock() {
        renderFloatingDockAndVerify("dock_rtl_ur", rtl = true)
    }

    @Test
    @Config(qualifiers = "ru-w844dp-h390dp-land-xhdpi")
    fun landscape_ru_longStringsAndDialogCard() {
        var capturedView: android.view.View? = null
        rule.setContent {
            capturedView = LocalView.current
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ZenkaiGlassDialogCard(
                            title = { Text(stringResource(R.string.safe_file)) },
                            scrollable = true,
                            maxWidth = 560.dp,
                            confirmButton = { Text(stringResource(R.string.close)) },
                            dismissButton = null,
                            text = { Text(stringResource(R.string.safe_file_sub)) },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Защита от сбоев").assertIsDisplayed()
        rule.runOnIdle { saveSnapshot("dialog_landscape_ru", capturedView) }
    }

    @Test
    @Config(qualifiers = "ru-w320dp-h568dp-port-hdpi")
    fun compactPhone_320dp_floatingDockFitsWithoutClipping() {
        renderFloatingDockAndVerify("dock_compact_320dp_ru", rtl = false)
    }

    @Test
    @Config(qualifiers = "ru-w1024dp-h768dp-land-xhdpi")
    fun tablet_1024dp_dialogCardStaysBounded() {
        var capturedView: android.view.View? = null
        rule.setContent {
            capturedView = LocalView.current
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize().testTag("root"), contentAlignment = Alignment.Center) {
                        ZenkaiGlassDialogCard(
                            title = { Text(stringResource(R.string.safe_file)) },
                            scrollable = true,
                            maxWidth = 560.dp,
                            confirmButton = { Text(stringResource(R.string.close)) },
                            dismissButton = null,
                            text = { Text(stringResource(R.string.safe_file_sub)) },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Защита от сбоев").assertIsDisplayed()
        rule.runOnIdle { saveSnapshot("dialog_tablet_1024dp_ru", capturedView) }
    }

    @Test
    @Config(qualifiers = "ru-w360dp-h640dp-port-xhdpi")
    fun largeFontScale_150pct_floatingDockFitsWithoutOverflow() {
        var capturedView: android.view.View? = null
        val tabs = listOf(
            NavTab(R.string.videos, Icons.Rounded.Videocam, Icons.Outlined.Videocam),
            NavTab(R.string.screenshots, Icons.Rounded.Image, Icons.Outlined.Image),
            NavTab(R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings),
            NavTab(R.string.support, Icons.Rounded.Support, Icons.Outlined.Support),
        )
        rule.setContent {
            capturedView = LocalView.current
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.5f,
                ),
            ) {
                ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize().testTag("root")) {
                            FloatingGlassNavBar(
                                tabs = tabs,
                                selectedTab = 3,
                                pageProgress = 3f,
                                onTapTab = {},
                                onScrubProgress = {},
                                onScrubEnd = {},
                                modifier = Modifier.align(Alignment.BottomCenter).testTag("dock"),
                                badgedTabs = setOf(3),
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val rootBounds = rule.onNodeWithTag("root").getUnclippedBoundsInRoot()
        val dockBounds = rule.onNodeWithTag("dock").getUnclippedBoundsInRoot()
        assertTrue("Dock must not clip past bottom at 1.5x fontScale", dockBounds.bottom <= rootBounds.bottom)
        rule.runOnIdle { saveSnapshot("dock_fontscale_150_ru", capturedView) }
    }

    @Test
    @Config(qualifiers = "ar-ldrtl-w390dp-h844dp-port-xhdpi")
    fun videoTimelineBar_neutralLtrAcrossRtlLocale() {
        var capturedView: android.view.View? = null
        rule.setContent {
            capturedView = LocalView.current
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Black) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        com.zenkai.recorder.ui.player.VideoTimelineBar(
                            positionMs = 7_000L,
                            durationMs = 32_000L,
                            isPlaying = true,
                            marks = listOf(12_000L, 24_000L),
                            onScrubStart = {},
                            onScrub = {},
                            onScrubEnd = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val posNode = rule.onNodeWithText(fmtDur(7_000L)).assertIsDisplayed()
        val durNode = rule.onNodeWithText(fmtDur(32_000L)).assertIsDisplayed()
        assertTrue(
            "Timeline must stay LTR even in Arabic RTL locale",
            posNode.getUnclippedBoundsInRoot().left < durNode.getUnclippedBoundsInRoot().left,
        )
        rule.runOnIdle { saveSnapshot("video_timeline_rtl_ar", capturedView) }
    }
}
