package com.zenkai.recorder.rec

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.app.NotificationCompat
import com.zenkai.recorder.App
import com.zenkai.recorder.R
import com.zenkai.recorder.core.Prefs
import com.zenkai.recorder.ui.MainActivity

/**
 * Builds and dispatches foreground recording, Live Update island, and finalizing notifications
 * for [CaptureService].
 */
internal object CaptureNotifications {

    fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx,
        0,
        Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun serviceAction(ctx: Context, action: String, req: Int): PendingIntent = PendingIntent.getService(
        ctx,
        req,
        Intent(ctx, CaptureService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun status(ctx: Context, title: String, text: String?): Notification =
        NotificationCompat.Builder(ctx, App.CH_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_stop, ctx.getString(R.string.stop), serviceAction(ctx, CaptureService.ACTION_STOP, 1))
            .build()

    fun islandBadge(paused: Boolean): Bitmap {
        val sz = 96
        val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Sleek obsidian circular badge matching modern dark-glass island aesthetics across Android shells.
        paint.color = 0xFF141519.toInt()
        c.drawCircle(sz / 2f, sz / 2f, sz / 2f - 2f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.5f
        paint.color = 0x33FFFFFF
        c.drawCircle(sz / 2f, sz / 2f, sz / 2f - 3f, paint)
        paint.style = Paint.Style.FILL
        if (paused) {
            paint.color = 0xFFFFFFFF.toInt()
            val barW = 10f
            val barH = 32f
            val top = (sz - barH) / 2f
            c.drawRoundRect(sz / 2f - 14f, top, sz / 2f - 14f + barW, top + barH, 4f, 4f, paint)
            c.drawRoundRect(sz / 2f + 4f, top, sz / 2f + 4f + barW, top + barH, 4f, 4f, paint)
        } else {
            paint.color = 0x38FF5A52
            c.drawCircle(sz / 2f, sz / 2f, 24f, paint)
            paint.color = 0xFFFF5A52.toInt()
            c.drawCircle(sz / 2f, sz / 2f, 15f, paint)
        }
        return bmp
    }

    fun recording(ctx: Context, p: Prefs, s: RecState): Notification {
        val paused = s.phase == Phase.PAUSED
        val b = NotificationCompat.Builder(ctx, App.CH_REC)
            .setSmallIcon(if (paused) R.drawable.ic_pause else R.drawable.ic_dot)
            .setLargeIcon(islandBadge(paused))
            .setContentTitle(ctx.getString(if (paused) R.string.n_paused else R.string.n_recording))
            .setContentText(
                when {
                    paused -> ctx.getString(R.string.n_paused_text, Rec.clock(s.elapsed()))
                    s.hidden -> ctx.getString(R.string.app_hidden)
                    s.micBusy -> ctx.getString(
                        when (s.micWhy) {
                            2 -> R.string.mic_call
                            3 -> R.string.mic_switched
                            else -> R.string.mic_busy_short
                        },
                    )
                    s.hot -> ctx.getString(R.string.hot_short)
                    s.w > 0 -> "${s.w}×${s.h} · " + (if (s.fps >= 0) "${s.fps}/${s.fpsChosen} FPS" else "${s.fpsChosen} FPS") + " · ${s.codec}"
                    else -> ctx.getString(R.string.n_recording_text)
                },
            )
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setShowWhen(!paused) // on pause the time stands: it is in the text
            .setWhen(System.currentTimeMillis() - s.elapsed())
            .setUsesChronometer(!paused)
            .setColor(0xFFE53935.toInt())
        if (p.island) {
            // Live Update chip: status bar chip, HyperOS island, Fluid Cloud on ColorOS, Now Bar on One UI.
            b.setRequestPromotedOngoing(true)
            val chip = when {
                paused -> ctx.getString(R.string.chip_pause)
                p.islandShow == 1 -> "REC"
                p.islandShow == 2 && s.fps >= 0 -> "${s.fps} FPS"
                p.islandShow == 3 -> com.zenkai.recorder.ui.fmtSize(ctx, s.bytes).replace(" ", "")
                else -> null
            }
            if (chip != null) b.setShortCriticalText(chip.take(7))
        }
        if (paused) b.addAction(R.drawable.ic_play, ctx.getString(R.string.resume), serviceAction(ctx, CaptureService.ACTION_RESUME, 2))
        else b.addAction(R.drawable.ic_pause, ctx.getString(R.string.pause), serviceAction(ctx, CaptureService.ACTION_PAUSE, 3))
        b.addAction(R.drawable.ic_shot, ctx.getString(R.string.screenshot), serviceAction(ctx, CaptureService.ACTION_SHOT, 4))
        b.addAction(R.drawable.ic_stop, ctx.getString(R.string.stop), serviceAction(ctx, CaptureService.ACTION_STOP, 1))
        return b.build()
    }

    fun saving(ctx: Context, pct: Int): Notification =
        NotificationCompat.Builder(ctx, App.CH_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle(ctx.getString(R.string.saving_title))
            .setContentText(ctx.getString(R.string.saving_pct, pct))
            .setProgress(100, pct, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    fun notify(ctx: Context, id: Int, n: Notification) {
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(id, n) }
    }
}
