package com.zenkai.recorder.core

import android.content.Context
import android.os.Build
import com.zenkai.recorder.BuildConfig
import java.io.File

/**
 * Keeps the last crash on the phone and exposes it for the Compose [ZenkaiOverlayHost] prompt at the next start.
 * Only the error and where it came from: no file names, no pictures.
 */
object Crash {
    private fun file(ctx: Context) = File(ctx.filesDir, "crash.txt")

    fun watch(ctx: Context) {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val head = "Zenkai ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), " +
                    "${Build.MANUFACTURER} ${Build.MODEL}, thread ${t.name}\n"
                file(ctx).writeText(head + Scrub.text(e.stackTraceToString().take(12_000)))
            }
            before?.uncaughtException(t, e)
        }
    }

    /** A note about a failure that did not crash, kept the same way (the last one only). */
    fun note(ctx: Context, where: String, e: Throwable) {
        runCatching {
            File(ctx.filesDir, "last_error.txt").writeText(
                "Zenkai ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL}\n$where\n" + Scrub.text(e.stackTraceToString().take(8000))
            )
        }
    }

    fun lastError(ctx: Context): String? = runCatching { File(ctx.filesDir, "last_error.txt").takeIf { it.exists() }?.readText() }.getOrNull()

    /** Reads and consumes a pending crash report for presentation via ZenkaiGlassDialog inside ZenkaiOverlayHost. */
    fun consumePending(ctx: Context): String? {
        val f = file(ctx)
        if (!f.exists()) return null
        val text = runCatching { f.readText() }.getOrDefault("")
        runCatching { f.delete() }
        return text.takeIf { it.isNotBlank() }
    }
}
