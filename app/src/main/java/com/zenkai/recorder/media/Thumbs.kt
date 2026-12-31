package com.zenkai.recorder.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Two-tier (RAM + disk) thumbnail cache tuned for smooth 120 Hz scrolling across large libraries:
 * - Caches pre-wrapped [ImageBitmap] alongside [Bitmap] so recompositions allocate nothing.
 * - Uses RGB_565 for disk-decoded thumbnails (half the RAM per tile).
 * - Persists compact JPEG thumbnails under `cacheDir/thumbs` (auto-trimmed LRU cap) for instant cold starts.
 * - Deduplicates concurrent requests per key and bounds native MediaMetadataRetriever parallelism.
 */
object Thumbs {
    data class Entry(val bitmap: Bitmap, val image: ImageBitmap)

    private const val DISK_DIR = "thumbs"
    private const val MAX_DISK_BYTES = 24L * 1024 * 1024
    private const val MAX_DISK_FILES = 400

    private val ramBudgetBytes: Int =
        (Runtime.getRuntime().maxMemory() / 10L)
            .coerceIn(16L * 1024 * 1024, 36L * 1024 * 1024)
            .toInt()

    private val cache = object : LruCache<String, Entry>(ramBudgetBytes) {
        override fun sizeOf(key: String, value: Entry): Int = value.bitmap.byteCount.coerceAtLeast(1)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(3)

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Entry?>>()
    private val diskWrites = AtomicInteger(0)

    internal fun cacheKey(item: Item): String = "${item.uri}|${item.date}|${item.size}"

    internal fun diskNameForKey(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(28)
        for (i in 0 until 12) {
            sb.append(String.format(java.util.Locale.US, "%02x", digest[i]))
        }
        sb.append(".jpg")
        return sb.toString()
    }

    fun cached(item: Item): Bitmap? = cache.get(cacheKey(item))?.bitmap

    fun cachedImage(item: Item): ImageBitmap? = cache.get(cacheKey(item))?.image

    /** Synchronous load (backward-compatible for callers outside coroutines). */
    fun load(ctx: Context, item: Item, px: Int = 384): Bitmap? {
        val key = cacheKey(item)
        cache.get(key)?.let { return it.bitmap }
        val bmp = decodeOrDisk(ctx, item, key, px) ?: return null
        val entry = Entry(bmp, bmp.asImageBitmap())
        cache.put(key, entry)
        return bmp
    }

    /** Coroutine-friendly deduplicated load on a bounded decoder pool for smooth 120 Hz scrolling. */
    suspend fun loadEntry(ctx: Context, item: Item, px: Int = 384): Entry? {
        val key = cacheKey(item)
        cache.get(key)?.let { return it }

        val fresh = CompletableDeferred<Entry?>()
        val existing = inFlight.putIfAbsent(key, fresh)
        if (existing != null) return existing.await()

        return try {
            val result = withContext(decodeDispatcher) {
                cache.get(key) ?: decodeOrDisk(ctx, item, key, px)?.let { bmp ->
                    Entry(bmp, bmp.asImageBitmap()).also { cache.put(key, it) }
                }
            }
            fresh.complete(result)
            result
        } catch (t: Throwable) {
            fresh.complete(null)
            null
        } finally {
            inFlight.remove(key, fresh)
        }
    }

    /** Gently warms RAM + disk cache for upcoming items ahead of the visible scroll window. */
    fun prefetch(ctx: Context, items: List<Item>, scope: CoroutineScope, px: Int = 384) {
        if (items.isEmpty()) return
        val appCtx = ctx.applicationContext
        for (item in items) {
            val key = cacheKey(item)
            if (cache.get(key) != null || inFlight.containsKey(key)) continue
            scope.launch(decodeDispatcher) { loadEntry(appCtx, item, px) }
        }
    }

    private fun decodeOrDisk(ctx: Context, item: Item, key: String, px: Int): Bitmap? {
        val dir = File(ctx.cacheDir, DISK_DIR)
        val file = File(dir, diskNameForKey(key))
        if (file.isFile && file.length() > 0L) {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val fromDisk = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
            if (fromDisk != null) {
                runCatching { file.setLastModified(System.currentTimeMillis()) }
                return fromDisk
            }
            runCatching { file.delete() }
        }

        val decoded = runCatching {
            if (item.where == Item.Where.STORE && Build.VERSION.SDK_INT >= 29) {
                ctx.contentResolver.loadThumbnail(item.uri, Size(px, px), null)
            } else if (item.video) {
                MediaMetadataRetriever().run {
                    try {
                        setDataSource(ctx, item.uri)
                        if (Build.VERSION.SDK_INT >= 27) {
                            getScaledFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, px, px)
                        } else {
                            getFrameAtTime(500_000)
                        }
                    } finally {
                        release()
                    }
                }
            } else {
                ctx.contentResolver.openInputStream(item.uri)?.use { s ->
                    val o = BitmapFactory.Options().apply {
                        inSampleSize = 4
                        inPreferredConfig = Bitmap.Config.RGB_565
                    }
                    BitmapFactory.decodeStream(s, null, o)
                }
            }
        }.getOrNull() ?: return null

        // Persist compact JPEG to disk cache for instant subsequent opens.
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "${file.name}.tmp")
            tmp.outputStream().use { os -> decoded.compress(Bitmap.CompressFormat.JPEG, 82, os) }
            if (!tmp.renameTo(file)) tmp.delete()
            if (diskWrites.incrementAndGet() % 30 == 0) trimDiskCache(dir, MAX_DISK_BYTES, MAX_DISK_FILES)
        }
        return decoded
    }

    internal fun trimDiskCache(dir: File, maxBytes: Long = MAX_DISK_BYTES, maxFiles: Int = MAX_DISK_FILES) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".jpg") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (files.size <= maxFiles && totalBytes <= maxBytes) return
        val sorted = files.sortedBy { it.lastModified() }
        var remaining = sorted.size
        for (f in sorted) {
            if (remaining <= maxFiles && totalBytes <= maxBytes) break
            val len = f.length()
            if (f.delete()) {
                totalBytes -= len
                remaining--
            }
        }
    }

    fun forget(item: Item) {
        cache.remove(cacheKey(item))
    }

    /** Releases cached thumbnails under OS memory pressure (onTrimMemory / onLowMemory). */
    fun trimMemory(level: Int) {
        @Suppress("DEPRECATION")
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> cache.evictAll()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> cache.trimToSize(cache.maxSize() / 3)
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> cache.trimToSize(cache.maxSize() / 2)
        }
    }

    fun clear() {
        cache.evictAll()
    }
}
