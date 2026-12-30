package com.zenkai.recorder

import com.zenkai.recorder.media.Item
import com.zenkai.recorder.media.RecoveryJournal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.SyncFailedException

class RecoveryJournalTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun roundTripAcrossAllBackendsAndSpecialChars() {
        val entries = listOf(
            RecoveryJournal.Entry(
                sessionId = "sess-1",
                uri = "content://media/external_primary/video/media/42",
                name = "rec_2026|100%.mp4",
                where = Item.Where.STORE,
                startedAtSec = 1000L,
                state = RecoveryJournal.State.RECORDING,
                partIndex = 1,
            ),
            RecoveryJournal.Entry(
                sessionId = "sess-1",
                uri = "content://com.android.externalstorage.documents/document/primary%3AMovies%2Fpart2.mp4",
                name = "part 2\nline.mp4",
                where = Item.Where.TREE,
                startedAtSec = 1050L,
                state = RecoveryJournal.State.FINALIZING,
                partIndex = 2,
            ),
            RecoveryJournal.Entry(
                sessionId = "sess-2",
                uri = "file:///storage/emulated/0/Movies/Zenkai/old.mp4",
                name = "old.mp4",
                where = Item.Where.FILE,
                filePath = "/storage/emulated/0/Movies/Zenkai/old.mp4",
                startedAtSec = 900L,
                state = RecoveryJournal.State.QUARANTINED,
                partIndex = 1,
            ),
        )
        val encoded = RecoveryJournal.format(entries)
        val res = RecoveryJournal.parseDetailed(encoded)
        assertTrue(res.isFullyValid)
        assertEquals(0, res.corruptedLines)
        assertEquals(entries, res.entries)
    }

    @Test
    fun truncatedLineFlagsCorruptionWhileSalvagingValidEntries() {
        val good = RecoveryJournal.Entry("s1", "content://video/1", "a.mp4", Item.Where.STORE, "", 500L)
        val raw = RecoveryJournal.format(listOf(good)) + "s2|content://video/2|b.mp4|STORE"
        val detailed = RecoveryJournal.parseDetailed(raw)
        assertFalse(detailed.isFullyValid)
        assertEquals(1, detailed.corruptedLines)
        assertEquals(listOf(good), detailed.entries)
    }

    @Test
    fun corruptedFirstMiddleOrLastLineWithIntactHeaderFallsBackToBackupAndNeverDestroysBak() {
        val file = File(tmp.root, "recovery_journal.txt")
        val bak = File(tmp.root, "recovery_journal.txt.bak")
        val store = RecoveryJournal.Store(file)

        val e1 = RecoveryJournal.Entry("s1", "content://video/1", "v1.mp4", Item.Where.STORE, "", 100L)
        val e2 = RecoveryJournal.Entry("s1", "content://video/2", "v2.mp4", Item.Where.STORE, "", 200L)
        val e3 = RecoveryJournal.Entry("s1", "content://video/3", "v3.mp4", Item.Where.STORE, "", 300L)
        store.upsert(e1)
        store.upsert(e2)
        store.upsert(e3) // .bak now holds [e1, e2]

        val validLines = RecoveryJournal.format(listOf(e1, e2, e3)).trimEnd().lines()
        val header = validLines[0]

        // 1. Corrupt FIRST data line (header intact)
        file.writeText(listOf(header, "CORRUPT_FIRST_LINE", validLines[2], validLines[3]).joinToString("\n"), Charsets.UTF_8)
        assertEquals(listOf(e1, e2), store.list())

        // 2. Corrupt MIDDLE data line (header intact)
        file.writeText(listOf(header, validLines[1], "s1|broken|middle", validLines[3]).joinToString("\n"), Charsets.UTF_8)
        assertEquals(listOf(e1, e2), store.list())

        // 3. Corrupt LAST data line (header intact)
        file.writeText(listOf(header, validLines[1], validLines[2], "s1|content://video/3|truncated").joinToString("\n"), Charsets.UTF_8)
        assertEquals(listOf(e1, e2), store.list())

        // 4. Subsequent upsert MUST NOT overwrite .bak with the corrupted primary; .bak remains valid.
        val bakBefore = bak.readText(Charsets.UTF_8)
        val e4 = RecoveryJournal.Entry("s2", "content://video/4", "v4.mp4", Item.Where.STORE, "", 400L)
        store.upsert(e4)
        assertEquals(bakBefore, bak.readText(Charsets.UTF_8))
        assertEquals(listOf(e1, e2, e4), store.list())
    }

    @Test
    fun fdSyncFailureIsTrackedAndNotSilentlySwallowed() {
        val file = File(tmp.root, "recovery_journal.txt")
        val failingStore = RecoveryJournal.Store(file) { throw SyncFailedException("simulated disk sync error") }
        val e1 = RecoveryJournal.Entry("s1", "content://video/1", "v1.mp4", Item.Where.STORE, "", 100L)
        failingStore.upsert(e1)
        assertFalse("Expected lastSyncDurable to be false on SyncFailedException", failingStore.lastSyncDurable)
    }

    @Test
    fun storeTracksTransitionsQuarantineAndCompletion() {
        val file = File(tmp.root, "recovery_journal.txt")
        val store = RecoveryJournal.Store(file)

        val e1 = RecoveryJournal.Entry("s1", "content://video/1", "v1.mp4", Item.Where.STORE, "", 100L)
        val e2 = RecoveryJournal.Entry("s1", "file:///v2.mp4", "v2.mp4", Item.Where.FILE, "/tmp/v2.mp4", 200L)
        val e3 = RecoveryJournal.Entry("s2", "content://tree/3", "v3.mp4", Item.Where.TREE, "", 500L)
        store.upsert(e1)
        store.upsert(e2)
        store.upsert(e3)

        assertTrue(store.lastSyncDurable)
        assertEquals(listOf(e1, e2), store.pendingBefore(300L))

        assertTrue(store.markState(e1.uri, RecoveryJournal.State.FINALIZING))
        assertEquals(RecoveryJournal.State.FINALIZING, store.list().first { it.uri == e1.uri }.state)
        assertEquals(2, store.pendingBefore(300L).size)

        assertTrue(store.markState(e2.uri, RecoveryJournal.State.QUARANTINED))
        assertEquals(listOf(e1.copy(state = RecoveryJournal.State.FINALIZING)), store.pendingBefore(300L))
        assertEquals(RecoveryJournal.State.QUARANTINED, store.list().first { it.uri == e2.uri }.state)

        assertTrue(store.remove(e1.uri))
        assertFalse(store.remove(e1.uri))
        assertEquals(2, store.list().size)
    }

    @Test
    fun backupRecoversWhenPrimaryFileIsCorruptedOrTruncated() {
        val file = File(tmp.root, "recovery_journal.txt")
        val store = RecoveryJournal.Store(file)
        val e1 = RecoveryJournal.Entry("s1", "content://video/1", "v1.mp4", Item.Where.STORE, "", 100L)
        val e2 = RecoveryJournal.Entry("s1", "content://video/2", "v2.mp4", Item.Where.STORE, "", 200L)
        store.upsert(e1)
        store.upsert(e2)

        file.writeText("", Charsets.UTF_8)
        assertEquals(listOf(e1), store.list())

        file.writeText("CORRUPT_GARBAGE_NO_DELIMITERS", Charsets.UTF_8)
        assertEquals(listOf(e1), store.list())
    }

    @Test
    fun removingLastEntryDoesNotResurrectStaleEntryFromBackup() {
        val file = File(tmp.root, "recovery_journal.txt")
        val store = RecoveryJournal.Store(file)
        val e1 = RecoveryJournal.Entry("s1", "content://video/1", "v1.mp4", Item.Where.STORE, "", 100L)
        store.upsert(e1)
        assertEquals(listOf(e1), store.list())

        assertTrue(store.remove(e1.uri))
        assertEquals(emptyList<RecoveryJournal.Entry>(), store.list())
        assertEquals(emptyList<RecoveryJournal.Entry>(), store.pendingBefore(999L))
    }
}
