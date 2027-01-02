package com.zenkai.recorder.rec.engine

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Bounded, thread-safe FIFO queue decoupling MediaCodec output callbacks from disk I/O and fd.sync().
 *
 * Documented backpressure policy when [maxBytes] or [maxItems] is reached:
 * 1. Oldest video non-keyframes are dropped first to preserve GOP continuity and audio sync.
 * 2. Oldest video keyframes are dropped next if no non-keyframe video sample remains.
 * 3. Hard memory-cap fallback: if only audio samples remain (e.g. stalled storage) and the hard
 *    memory/item ceiling would otherwise be breached, oldest audio samples are evicted so the
 *    process never OOMs. Video and audio drops are tracked separately via [droppedVideoSamples]
 *    and [droppedAudioSamples].
 * 4. Overflow callbacks are rate-limited so a burst never spams the caller.
 */
internal class SampleQueue(
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val maxItems: Int = DEFAULT_MAX_ITEMS,
    private val overflowIntervalMs: Long = 3_000L,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val onOverflow: (() -> Unit)? = null,
) {
    companion object {
        const val DEFAULT_MAX_BYTES = 32L shl 20 // 32 MiB
        const val DEFAULT_MAX_ITEMS = 512
        private const val POOL_MAX_BYTES = 8L shl 20 // 8 MiB max retained pool memory
        private const val POOL_MAX_BUFFERS = 64
        private const val POOL_MAX_SINGLE = 2 shl 20 // do not pool giant >2 MiB keyframes
    }

    class Item(
        val kind: Int,
        val data: ByteArray,
        val ptsUs: Long,
        val flags: Int,
        val isVideo: Boolean,
        val isKeyFrame: Boolean,
        val length: Int = data.size,
        val pooled: Boolean = false,
    )

    private val lock = ReentrantLock()
    private val notEmpty = lock.newCondition()
    private val queue = ArrayDeque<Item>()
    private val pool = ArrayDeque<ByteArray>()
    private var poolBytes = 0L
    private var closed = false
    private var currentBytes = 0L
    private var lastOverflowAt = Long.MIN_VALUE

    @Volatile var droppedVideoSamples = 0L
        private set
    @Volatile var droppedAudioSamples = 0L
        private set
    @Volatile var peakBytes = 0L
        private set
    @Volatile var poolHits = 0L
        private set

    val sizeBytes: Long get() = lock.withLock { currentBytes }
    val sizeItems: Int get() = lock.withLock { queue.size }

    /**
     * Borrows a reusable byte array of at least [minSize] bytes to avoid per-frame GC allocations
     * on the 120 FPS MediaCodec callback hot path.
     */
    fun borrow(minSize: Int): ByteArray {
        if (minSize <= 0) return ByteArray(0)
        lock.withLock {
            var bestIdx = -1
            var bestLen = Int.MAX_VALUE
            for (i in pool.indices) {
                val len = pool[i].size
                if (len >= minSize && len < bestLen && len <= minSize * 2 + 4096) {
                    bestIdx = i
                    bestLen = len
                }
            }
            if (bestIdx >= 0) {
                val buf = pool.removeAt(bestIdx)
                poolBytes -= buf.size.toLong()
                poolHits++
                return buf
            }
        }
        val cap = if (minSize <= 4096) 4096 else Integer.highestOneBit(minSize - 1) shl 1
        return ByteArray(cap.coerceAtLeast(minSize))
    }

    /** Returns a borrowed [Item]'s buffer back to the bounded pool after the muxer has consumed it. */
    fun recycle(item: Item) {
        if (!item.pooled) return
        recycleBuffer(item.data)
    }

    private fun recycleBuffer(buf: ByteArray) {
        val len = buf.size
        if (len == 0 || len > POOL_MAX_SINGLE) return
        lock.withLock {
            if (closed || pool.size >= POOL_MAX_BUFFERS || poolBytes + len > POOL_MAX_BYTES) return
            pool.addLast(buf)
            poolBytes += len.toLong()
        }
    }

    private fun recycleLocked(item: Item) {
        if (!item.pooled) return
        val len = item.data.size
        if (len == 0 || len > POOL_MAX_SINGLE || closed) return
        if (pool.size < POOL_MAX_BUFFERS && poolBytes + len <= POOL_MAX_BYTES) {
            pool.addLast(item.data)
            poolBytes += len.toLong()
        }
    }

    /**
     * Enqueues a sample without blocking on disk I/O while strictly enforcing [maxBytes] and [maxItems].
     * Returns true if enqueued, false if the queue is closed or the sample itself had to be dropped.
     */
    fun offer(item: Item): Boolean {
        var notifyOverflow = false
        val accepted = lock.withLock {
            if (closed) {
                recycleLocked(item)
                return false
            }
            val itemSize = item.length.toLong()
            // Never allow a single pathological sample to breach the hard memory ceiling.
            if (itemSize > maxBytes || maxItems <= 0) {
                if (item.isVideo) droppedVideoSamples++ else droppedAudioSamples++
                recycleLocked(item)
                notifyOverflow = true
                return@withLock false
            }
            while ((currentBytes + itemSize > maxBytes || queue.size >= maxItems) && queue.isNotEmpty()) {
                val victimIdx = findDropIndex(allowKeyFrame = !item.isVideo || item.isKeyFrame, allowAudio = false)
                if (victimIdx < 0) break
                evictAtLocked(victimIdx)
                notifyOverflow = true
            }
            if (item.isVideo && (currentBytes + itemSize > maxBytes || queue.size >= maxItems)) {
                // Still no room even after evicting older video samples: drop incoming non-keyframe first.
                if (!item.isKeyFrame) {
                    droppedVideoSamples++
                    recycleLocked(item)
                    notifyOverflow = true
                    return@withLock false
                }
            }
            // Hard ceiling fallback: if only audio remains and queue is still full (e.g. stalled storage),
            // evict oldest audio samples so memory and item count never exceed bounds.
            while ((currentBytes + itemSize > maxBytes || queue.size >= maxItems) && queue.isNotEmpty()) {
                val victimIdx = findDropIndex(allowKeyFrame = true, allowAudio = true)
                if (victimIdx < 0) break
                evictAtLocked(victimIdx)
                notifyOverflow = true
            }
            if (currentBytes + itemSize > maxBytes || queue.size >= maxItems) {
                if (item.isVideo) droppedVideoSamples++ else droppedAudioSamples++
                recycleLocked(item)
                notifyOverflow = true
                return@withLock false
            }
            queue.addLast(item)
            currentBytes += itemSize
            if (currentBytes > peakBytes) peakBytes = currentBytes
            notEmpty.signal()
            true
        }
        if (notifyOverflow) maybeFireOverflow()
        return accepted
    }

    /**
     * Evicts the sample at [idx]. If it is a video keyframe, atomically evicts all immediately
     * following dependent non-keyframe video frames belonging to that same GOP (never leaving
     * unplayable orphan P/B frames, while preserving interleaved audio samples).
     */
    private fun evictAtLocked(idx: Int) {
        val removed = queue.removeAt(idx)
        currentBytes -= removed.length.toLong()
        recycleLocked(removed)
        if (removed.isVideo) droppedVideoSamples++ else droppedAudioSamples++
        if (removed.isVideo && removed.isKeyFrame) {
            var cursor = idx
            while (cursor < queue.size) {
                val next = queue[cursor]
                if (!next.isVideo) {
                    cursor++
                    continue
                }
                if (next.isKeyFrame) break
                queue.removeAt(cursor)
                currentBytes -= next.length.toLong()
                recycleLocked(next)
                droppedVideoSamples++
            }
        }
    }

    /**
     * Blocks until an item is available, or returns null once [close] is called and the queue is empty.
     */
    fun take(): Item? = lock.withLock {
        while (queue.isEmpty() && !closed) {
            try {
                notEmpty.await()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return null
            }
        }
        if (queue.isEmpty()) return null
        val item = queue.removeFirst()
        currentBytes -= item.length.toLong()
        item
    }

    /** Marks the queue closed; existing items remain drainable via [take], and pooled buffers are freed. */
    fun close() = lock.withLock {
        closed = true
        pool.clear()
        poolBytes = 0L
        notEmpty.signalAll()
    }

    private fun findDropIndex(allowKeyFrame: Boolean, allowAudio: Boolean): Int {
        // 1. Prefer oldest non-keyframe video sample.
        for (i in queue.indices) {
            val e = queue[i]
            if (e.isVideo && !e.isKeyFrame) return i
        }
        // 2. Next, drop oldest video keyframe when permitted.
        if (allowKeyFrame) {
            for (i in queue.indices) {
                if (queue[i].isVideo) return i
            }
        }
        // 3. Last resort to enforce hard memory cap: oldest sample (audio).
        if (allowAudio && queue.isNotEmpty()) return 0
        return -1
    }

    private fun maybeFireOverflow() {
        val cb = onOverflow ?: return
        val now = clockMs()
        val fire = lock.withLock {
            if (lastOverflowAt == Long.MIN_VALUE || now - lastOverflowAt >= overflowIntervalMs) {
                lastOverflowAt = now
                true
            } else false
        }
        if (fire) runCatching { cb.invoke() }
    }
}
