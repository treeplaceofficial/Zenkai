package com.zenkai.recorder.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ThumbsCacheTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun diskNameIsDeterministicAndUniquePerMetadata() {
        val k1 = "content://media/video/1|1700000000|10240"
        val k2 = "content://media/video/1|1700000000|20480"
        val n1a = Thumbs.diskNameForKey(k1)
        val n1b = Thumbs.diskNameForKey(k1)
        val n2 = Thumbs.diskNameForKey(k2)
        assertEquals(n1a, n1b)
        assertNotEquals(n1a, n2)
        assertTrue(n1a.endsWith(".jpg"))
    }

    @Test
    fun trimDiskCacheEvictsOldestFilesBeyondCap() {
        val dir = tmp.newFolder("thumbs")
        val now = System.currentTimeMillis()
        for (i in 0 until 10) {
            val f = File(dir, "thumb_$i.jpg")
            f.writeBytes(ByteArray(1024) { i.toByte() })
            f.setLastModified(now - (10 - i) * 10_000L)
        }
        // Cap to 4 files max and 5 KB max -> oldest 6 files must be evicted, newest 4 kept
        Thumbs.trimDiskCache(dir, maxBytes = 5 * 1024L, maxFiles = 4)
        val remaining = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertEquals(setOf("thumb_6.jpg", "thumb_7.jpg", "thumb_8.jpg", "thumb_9.jpg"), remaining)
    }
}
