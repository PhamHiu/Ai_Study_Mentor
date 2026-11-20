package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.*
import org.junit.Assert.*

class ProgressInsightCacheTest {
    private lateinit var db: AppDatabase
    private lateinit var cache: ProgressInsightRepositoryImpl
    private lateinit var files: com.aistudymentor.data.local.file.ProgressJsonStore
    private var failWrites = false
    @Before fun setup(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        files = com.aistudymentor.data.local.file.ProgressJsonStore(progressFiles(db).directory) {
            if (failWrites) throw java.io.IOException("write failure")
        }
        cache = ProgressInsightRepositoryImpl(db, files)
        db.profileDao().insert(ProfileEntity(userUid = "owner", email = "cache@example.test", updatedAt = 1))
    }
    @After fun close() { db.close(); files.directory.deleteRecursively() }
    private fun report(period: String = "WEEK", time: Long = 10) = StoredProgressInsightDto(
        "owner", period, if (period == "ALL") null else 1, if (period == "ALL") null else 2,
        "a".repeat(64), InsightDto("Nhận xét", listOf("Điểm mạnh"), recommendations = listOf("Ôn tập")), time)
    private suspend fun read(period: String = "WEEK") = cache.observe(
        period, if (period == "ALL") null else 1, if (period == "ALL") null else 2).first()

    @Test fun emptyCacheHasOwnerAndDoesNotInventReport(): Unit = runBlocking {
        assertEquals("owner", read().ownerUid)
        assertNull(read().report)
    }

    @Test fun reportSurvivesRepositoryRecreationAndIsWindowScoped(): Unit = runBlocking {
        val original = report()
        assertTrue(cache.save(original) is AppResult.Success)
        cache = ProgressInsightRepositoryImpl(db, com.aistudymentor.data.local.file.ProgressJsonStore(files.directory))
        assertEquals(original, read().report)
        assertNull(cache.observe("WEEK", 2, 3).first().report)
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0L, db.gamificationDao().sumXp())
    }

    @Test fun keepsOnlyLatestForEachOfThreePeriodsAndRejectsLateOlderResponse(): Unit = runBlocking {
        for (period in listOf("WEEK","MONTH","ALL")) cache.save(report(period))
        cache.save(report(time = 20).copy(content = InsightDto("Mới")))
        cache.save(report(time = 5).copy(content = InsightDto("Cũ")))
        assertEquals("Mới", read().report!!.content.summary)
        assertEquals(3, files.ownerDirectory("owner").listFiles()!!.count { it.name.startsWith("insight-") })
        assertNotNull(read("MONTH").report)
        assertNotNull(read("ALL").report)
    }

    @Test fun ownerChangeCannotReadOrWriteOtherAccountsAndCleanupIsExplicit(): Unit = runBlocking {
        cache.save(report())
        assertTrue(cache.save(report().copy(ownerUid = "other")) is AppResult.Error)
        db.openHelper.writableDatabase.execSQL("DELETE FROM users")
        db.profileDao().insert(ProfileEntity(userUid = "other", email = "other@example.test", updatedAt = 2))
        assertNull(read().report)
        assertEquals("other", read().ownerUid)
        assertTrue(cache.save(report()) is AppResult.Error)
        files.clearOwner("owner")
        assertFalse(files.ownerDirectory("owner").exists())
    }

    @Test fun badInputIsRejectedAndCorruptStoredJsonDoesNotCrashRead(): Unit = runBlocking {
        for (bad in listOf(report().copy(period = "BAD"), report().copy(fromMillis = 3),
            report().copy(fingerprint = "bad"), report().copy(content = InsightDto(" ")),
            report().copy(content = InsightDto("x".repeat(16001))))) {
            assertTrue(cache.save(bad) is AppResult.Error)
        }
        cache.save(report())
        java.io.File(files.ownerDirectory("owner"), "insight-WEEK.json").writeText("{bad")
        try { read(); fail("Corrupt file must surface a recoverable read error") }
        catch (_: kotlinx.serialization.SerializationException) { }
        val recovered = report(time = 30).copy(content = InsightDto("Nhận xét mới"))
        assertTrue(cache.save(recovered) is AppResult.Success)
        assertEquals(recovered, read().report)
    }

    @Test fun failedSavePreservesPreviousReportAndCanRetrySamePayload(): Unit = runBlocking {
        cache.save(report())
        failWrites = true
        val newer = report(time = 20).copy(content = InsightDto("Mới"))
        assertTrue(cache.save(newer) is AppResult.Error)
        assertEquals(report(), read().report)
        failWrites = false
        assertTrue(cache.save(newer) is AppResult.Success)
        assertEquals(newer, read().report)
    }

    @Test fun sameSubscriptionReceivesSavedAndRemovedOwner(): Unit = runBlocking {
        val events = Channel<InsightCacheSnapshotDto>(Channel.UNLIMITED)
        val job = launch { cache.observe("WEEK", 1, 2).collect { events.send(it) } }
        try {
            assertNull(withTimeout(5000) { events.receive() }.report)
            cache.save(report())
            assertEquals(report(), withTimeout(5000) { events.receive() }.report)
            db.withTransaction { db.openHelper.writableDatabase.execSQL("DELETE FROM users") }
            assertNull(withTimeout(5000) { events.receive() }.ownerUid)
        } finally { job.cancelAndJoin() }
    }
}
