package com.zenkai.recorder

import android.content.Context
import android.os.Build
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.zenkai.recorder.core.Firmware
import com.zenkai.recorder.core.LocaleHelper
import com.zenkai.recorder.core.Phone
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.core.Settings
import com.zenkai.recorder.ui.AppIcon
import com.zenkai.recorder.ui.support.Diagnostics
import com.zenkai.recorder.ui.support.OemReadinessWizardDialog
import com.zenkai.recorder.ui.theme.ZenkaiTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Multi-API Android compatibility matrix (Android 8.0 API 26 through Android 15 API 35).
 *
 * Verifies core OS-version-sensitive subsystems on every supported API tier:
 * - LocaleHelper synchronous wrap() & RTL layoutDirection across all 25 built-in languages
 * - Phone background/battery/exit APIs without NoSuchMethodError / SecurityException on older SDKs
 * - Diagnostics localized parts generation (including localized `d_technical`, zero English leaks)
 * - Persistent Own quality profile & AppIcon visibility invariants
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 28, 29, 30, 31, 33, 34, 35])
class MultiApiCompatibilityTest {

    @After
    fun tearDown() {
        Phone.setDetectedForTest(null)
    }

    @Test
    fun localeHelperWrapsAll25LanguagesIncludingRtlOnEveryApi() {
        val base: Context = RuntimeEnvironment.getApplication()
        val prevLocale = java.util.Locale.getDefault()
        try {
            for (lang in LocaleHelper.SUPPORTED) {
                LocaleHelper.setLanguage(base, lang.tag)
                assertEquals(lang.tag, LocaleHelper.savedTag(base))
                val wrapped = LocaleHelper.wrap(base)
                val isRtl = lang.tag in setOf("ar", "fa", "ur")
                val expectedDir = if (isRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                assertEquals(
                    "RTL mismatch for ${lang.tag} on API ${Build.VERSION.SDK_INT}",
                    expectedDir,
                    wrapped.resources.configuration.layoutDirection,
                )
                // Verify key localized strings resolve non-empty on every API
                assertTrue(wrapped.getString(R.string.d_technical).isNotBlank())
                val langHint = wrapped.getString(R.string.language_hint)
                assertTrue(
                    "Expected 25 languages in ${lang.tag} language_hint: $langHint",
                    langHint.contains("25") || langHint.contains("২৫") || langHint.contains("۲۵"),
                )
                assertTrue(wrapped.getString(R.string.oem_wizard_title).isNotBlank())
            }
        } finally {
            LocaleHelper.setLanguage(base, "")
            java.util.Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun phoneReadinessAndExitApisWorkSafelyAcrossSdk26To35() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        // These must never throw on API 26..35
        Phone.powerSave(ctx)
        Phone.freed(ctx)
        val restricted = Phone.restricted(ctx)
        if (Build.VERSION.SDK_INT < 28) {
            assertFalse("isBackgroundRestricted does not exist below API 28", restricted)
        }
        val exit = Phone.lastExit(ctx)
        if (Build.VERSION.SDK_INT < 30) {
            assertEquals(-1, exit)
        }
    }

    @Test
    fun diagnosticsLocalizedTechnicalHeaderHasNoHardcodedEnglishOnRussianLocale() {
        val base: Context = RuntimeEnvironment.getApplication()
        val prevLocale = java.util.Locale.getDefault()
        try {
            LocaleHelper.setLanguage(base, "ru")
            val ruCtx = LocaleHelper.wrap(base)
            val parts = Diagnostics.parts(ruCtx, names = false)
            assertTrue(parts.isNotEmpty())
            val tech = parts.filter { it.technical }
            assertTrue(tech.isNotEmpty())
            for (p in tech) {
                assertFalse("Hardcoded English 'Technical' leaked in RU: ${p.title}", p.title.contains("Technical"))
            }
            assertTrue(tech.any { it.title.contains(ruCtx.getString(R.string.d_technical)) })
        } finally {
            LocaleHelper.setLanguage(base, "")
            java.util.Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun persistentOwnProfileAndIconVisibilityHoldAcrossAllApis() {
        val custom = Settings.own(Prefs()) {
            it.copy(resolution = 1440, fps = 90, bitrate = 35_000, codecAuto = false, hevc = true, bitrateMode = 1)
        }
        val switched = Settings.profile(Settings.profile(custom, 4), 2)
        val restored = Settings.profile(switched, 0)
        assertEquals(0, restored.profile)
        assertEquals(1440, restored.resolution)
        assertEquals(90, restored.fps)
        assertEquals(35_000, restored.bitrate)
        assertFalse(restored.codecAuto)
        assertTrue(restored.hevc)
        assertEquals(1, restored.bitrateMode)

        assertEquals(3, AppIcon.availableChoices(goldUnlocked = false).size)
        assertEquals(4, AppIcon.availableChoices(goldUnlocked = true).size)
        assertTrue(AppIcon.availableChoices(goldUnlocked = true).any { it.id == AppIcon.GOLD_ID })
    }
}

/**
 * Proprietary OEM Android shell simulation suite (HyperOS, MIUI, ColorOS, OxygenOS, realme UI,
 * One UI, OriginOS, MagicOS, HarmonyOS, HiOS, and Stock Android Pixel).
 *
 * Tests shell detection, readiness wizard Compose rendering, OEM guidance rows, and tip routing
 * in both portrait and landscape configurations.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class OemShellSimulationTest {

    @get:Rule
    val rule = createComposeRule()

    @After
    fun tearDown() {
        Phone.setDetectedForTest(null)
    }

    private data class OemProfile(
        val label: String,
        val signs: Firmware.Signs,
        val expectedHard: Boolean,
        val expectedIsland: String?,
    )

    private val oemProfiles = listOf(
        OemProfile(
            "HyperOS 3",
            Firmware.Signs(setOf("com.miui.securitycenter"), mapOf("ro.mi.os.version.name" to "OS3.0"), "Xiaomi", "Xiaomi"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "MIUI 14",
            Firmware.Signs(setOf("com.miui.securitycenter"), mapOf("ro.miui.ui.version.name" to "V140"), "Xiaomi", "Redmi"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "ColorOS 15.0",
            Firmware.Signs(setOf("com.oplus.battery"), mapOf("ro.build.version.oplusrom" to "V15.0"), "OPPO", "OPPO"),
            expectedHard = true,
            expectedIsland = "Fluid Cloud",
        ),
        OemProfile(
            "OxygenOS 15.0",
            Firmware.Signs(setOf("com.oplus.battery"), mapOf("ro.build.version.oplusrom" to "V15.0"), "OnePlus", "OnePlus"),
            expectedHard = true,
            expectedIsland = "Fluid Cloud",
        ),
        OemProfile(
            "realme UI 6.0",
            Firmware.Signs(setOf("com.coloros.safecenter"), mapOf("ro.build.version.oplusrom" to "V6.0"), "realme", "realme"),
            expectedHard = true,
            expectedIsland = "Fluid Cloud",
        ),
        OemProfile(
            "One UI 7.0",
            Firmware.Signs(setOf("com.samsung.android.lool"), mapOf("ro.build.version.oneui" to "70000"), "samsung", "samsung"),
            expectedHard = false,
            expectedIsland = "Now Bar",
        ),
        OemProfile(
            "OriginOS / Funtouch OS 15.0",
            Firmware.Signs(setOf("com.iqoo.secure"), mapOf("ro.vivo.os.version" to "15.0"), "vivo", "vivo"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "MagicOS 9.0",
            Firmware.Signs(setOf("com.hihonor.systemmanager"), mapOf("ro.build.version.magic" to "9.0"), "HONOR", "HONOR"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "HarmonyOS 4.2",
            Firmware.Signs(setOf("com.huawei.systemmanager"), mapOf("hw_sc.build.platform.version" to "4.2"), "HUAWEI", "HUAWEI"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "HiOS / XOS / itel OS",
            Firmware.Signs(emptySet(), emptyMap(), "TECNO", "TECNO"),
            expectedHard = true,
            expectedIsland = null,
        ),
        OemProfile(
            "Android",
            Firmware.Signs(emptySet(), emptyMap(), "Google", "google"),
            expectedHard = false,
            expectedIsland = null,
        ),
    )

    @Test
    fun allElevenOemShellsDetectCorrectlyAndGenerateValidGuidance() {
        val ctx: Context = RuntimeEnvironment.getApplication()
        for (oem in oemProfiles) {
            val found = Firmware.detect(oem.signs)
            Phone.setDetectedForTest(found)
            assertEquals("Shell label mismatch", oem.label, found.label)
            assertEquals("Hard flag mismatch for ${oem.label}", oem.expectedHard, found.entry.hard)
            assertEquals("Island mismatch for ${oem.label}", oem.expectedIsland, found.entry.island)
            for (row in found.entry.rows) {
                assertTrue(Phone.title(ctx, row.kind).isNotBlank())
                assertTrue(Phone.where(ctx, row).isNotBlank())
                assertTrue(Phone.pathHint(ctx, row).isNotBlank())
                // oemStatus must never crash even under Robolectric without MIUI AppOps
                Phone.oemStatus(ctx, row.kind)
            }
            // Verify kill-recovery tip renders cleanly for every shell
            assertNotNull(Phone.tip(ctx, 10, found.entry))
            assertNotNull(Phone.tip(ctx, 9, found.entry))
        }
    }

    @Test
    @Config(qualifiers = "ru-w390dp-h844dp-port-xhdpi")
    fun oemReadinessWizardRendersCleanlyOnHyperOsPortrait() {
        Phone.setDetectedForTest(
            Firmware.detect(
                Firmware.Signs(setOf("com.miui.securitycenter"), mapOf("ro.mi.os.version.name" to "OS3.0"), "Xiaomi", "Xiaomi"),
            ),
        )
        rule.setContent {
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        OemReadinessWizardDialog(resumed = 0, onDismiss = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("HyperOS 3").assertIsDisplayed()
        rule.onNodeWithText("Готовность к фоновой записи").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "ru-w844dp-h390dp-land-xhdpi")
    fun oemReadinessWizardRendersCleanlyOnColorOsLandscape() {
        Phone.setDetectedForTest(
            Firmware.detect(
                Firmware.Signs(setOf("com.oplus.battery"), mapOf("ro.build.version.oplusrom" to "V15.0"), "OPPO", "OPPO"),
            ),
        )
        rule.setContent {
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        OemReadinessWizardDialog(resumed = 0, onDismiss = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("ColorOS 15.0").assertIsDisplayed()
        rule.onNodeWithText("Готовность к фоновой записи").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "fa-ldrtl-w390dp-h844dp-port-xhdpi")
    fun oemReadinessWizardRendersCleanlyOnOneUiPersianRtl() {
        Phone.setDetectedForTest(
            Firmware.detect(
                Firmware.Signs(setOf("com.samsung.android.lool"), mapOf("ro.build.version.oneui" to "70000"), "samsung", "samsung"),
            ),
        )
        rule.setContent {
            ZenkaiTheme(Prefs(theme = 2, dynamic = false, black = false)) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        OemReadinessWizardDialog(resumed = 0, onDismiss = {})
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("One UI 7.0").assertIsDisplayed()
    }
}
