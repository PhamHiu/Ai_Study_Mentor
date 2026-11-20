package com.aistudymentor.data.repository

import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.file.ProgressJsonStore
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.dto.progress.StoredProgressInsightDto
import com.aistudymentor.utils.AnswerReviewSlice
import com.aistudymentor.utils.DateUtils
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.UUID

class ProgressJsonStoreTest {
    private lateinit var directory: File
    private lateinit var files: ProgressJsonStore
    private val start = Instant.parse("2026-11-20T16:59:58Z").toEpochMilli()

    @Before fun setup() {
        directory = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "progress-json-store-" + UUID.randomUUID())
        files = ProgressJsonStore(directory)
    }
    @After fun cleanup() { directory.deleteRecursively() }
    private fun slice(uid: String = UUID.randomUUID().toString(), at: Long = start) =
        AnswerReviewSlice(uid, "answer", at, at + 5000)
    private fun report(owner: String = "owner", time: Long = 10) =
        StoredProgressInsightDto(owner, "ALL", null, null, "a".repeat(64), InsightDto("Nhận xét"), time)

    @Test fun recreatingStoreReadsSameJsonWithoutDatabase() {
        val interval = slice()
        files.appendReview("owner", interval)
        files.saveInsight(report())
        val reopened = ProgressJsonStore(directory)
        assertEquals(listOf(interval), reopened.reviewIntervals("owner", null, null))
        assertEquals(report(), reopened.insight("owner", "ALL"))
        assertTrue(files.ownerDirectory("owner").listFiles()!!.all { it.extension == "json" })
    }

    @Test fun concurrentInstancesKeepAllCheckpointsAndIgnoreDuplicates(): Unit = runBlocking {
        val instances = List(4) { ProgressJsonStore(directory) }
        val intervals = List(40) { slice("checkpoint-$it", start + it) }
        intervals.mapIndexed { i, checkpoint ->
            async(Dispatchers.IO) {
                instances[i % 4].appendReview("owner", checkpoint)
                instances[(i + 1) % 4].appendReview("owner", checkpoint)
            }
        }.awaitAll()
        assertEquals(intervals.toSet(), files.reviewIntervals("owner", null, null).toSet())
    }

    @Test fun failedAtomicCommitPreservesOldJsonAndSameCheckpointCanRetry() {
        files.appendReview("owner", slice("first"))
        var reject = true
        val writer = ProgressJsonStore(directory) { if (reject) throw IOException("disk failure") }
        val second = slice("second", start + 5000)
        val revision = files.changes.value
        try { writer.appendReview("owner", second); fail("Expected file failure") }
        catch (_: IOException) { }
        assertEquals(listOf("first"), files.reviewIntervals("owner", null, null).map { it.uid })
        assertEquals(revision, files.changes.value)
        reject = false
        writer.appendReview("owner", second)
        writer.appendReview("owner", second)
        assertEquals(setOf("first", "second"), files.reviewIntervals("owner", null, null).map { it.uid }.toSet())
    }

    @Test fun ownerPathsCannotEscapeAndCleanupDoesNotRemoveOtherUsers() {
        files.appendReview("../other/user", slice())
        files.appendReview("second", slice())
        val folder = files.ownerDirectory("../other/user")
        assertEquals(directory.canonicalPath, folder.parentFile!!.canonicalPath)
        assertFalse(folder.name.contains("/"))
        files.clearOwner("../other/user")
        assertTrue(files.reviewIntervals("../other/user", null, null).isEmpty())
        assertEquals(1, files.reviewIntervals("second", null, null).size)
    }

    @Test fun movedCacheWithWrongOwnerIsRejected() {
        files.saveInsight(report())
        val other = files.ownerDirectory("second").apply { mkdirs() }
        File(files.ownerDirectory("owner"), "insight-ALL.json")
            .copyTo(File(other, "insight-ALL.json"))
        try { files.insight("second", "ALL"); fail("Must reject wrong-owner file") }
        catch (_: IOException) { }
    }

    @Test fun corruptHistoryIsReportedAndNotOverwritten() {
        files.appendReview("owner", slice())
        val file = files.ownerDirectory("owner").listFiles()!!.single()
        file.writeText("{broken")
        try { files.appendReview("owner", slice()); fail("Must not replace unreadable history") }
        catch (_: kotlinx.serialization.SerializationException) { }
        assertEquals("{broken", file.readText())
    }

    @Test fun midnightCheckpointIsClippedIntoRequestedPeriod() {
        files.appendReview("owner", slice())
        val midnight = Instant.parse("2026-11-20T17:00:00Z").toEpochMilli()
        val clipped = files.reviewIntervals("owner", midnight, midnight + 10000).single()
        assertEquals(midnight, clipped.startedAt)
        assertEquals(3000L, clipped.endedAt - clipped.startedAt)
        assertEquals(2000L, files.reviewIntervals("owner", null, midnight).single().let { it.endedAt - it.startedAt })
        assertEquals("2026-11-21", DateUtils.toVnDate(clipped.startedAt).toString())
    }

    @Test fun unsupportedJsonVersionIsNotSilentlyReadAsEmpty() {
        files.saveInsight(report())
        val file = File(files.ownerDirectory("owner"), "insight-ALL.json")
        file.writeText(file.readText().replace("\"version\": 1", "\"version\": 99"))
        try { files.insight("owner", "ALL"); fail("Unknown format must be rejected") }
        catch (_: IOException) { }
    }
}
