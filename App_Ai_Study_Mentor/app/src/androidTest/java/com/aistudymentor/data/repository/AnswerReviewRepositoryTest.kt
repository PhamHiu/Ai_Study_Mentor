package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.utils.AnswerReviewSlice
import com.aistudymentor.utils.AppConstants
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant

class AnswerReviewRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: AnswerReviewRepositoryImpl
    private lateinit var scope: CoroutineScope
    private lateinit var files: com.aistudymentor.data.local.file.ProgressJsonStore
    private var failWrites = false
    private var conversation = 0L
    private var answer = MessageEntity(conversationLocalId = 0, sender = "ai", content = "Lời giải", createdAt = 0)
    private val boundary = Instant.parse("2026-11-17T17:00:00Z").toEpochMilli()
    private val owner = "f31-owner"

    @Before fun setup(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        files = com.aistudymentor.data.local.file.ProgressJsonStore(progressFiles(db).directory) {
            if (failWrites) throw java.io.IOException("write failure")
        }
        repository = AnswerReviewRepositoryImpl(db, files, scope)
        db.profileDao().insert(ProfileEntity(userUid = owner, email = "f31@example.test", updatedAt = 1))
        conversation = db.conversationDao().insertConversation(ConversationEntity(createdAt = 1, updatedAt = 1))
        answer = answer.copy(conversationLocalId = conversation, createdAt = boundary - 10000)
        db.conversationDao().insertMessage(answer)
    }
    @After fun close() {
        runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }
        db.close(); files.directory.deleteRecursively()
    }
    private fun slice(start: Long = boundary, end: Long = start + 5000, uid: String = answer.uid) =
        AnswerReviewSlice(messageUid = uid, startedAt = start, endedAt = end)
    private suspend fun summary(from: Long? = null, until: Long? = null) =
        ProgressRepositoryImpl(db, files).observeSummary(from, until).first()

    @Test fun contextExcludesNewBlankGuardAndUserMessages() = runBlocking {
        for ((sender, content, created) in listOf(
            Triple("ai", "Mới nhận", boundary + 1), Triple("ai", "", boundary - 1),
            Triple("ai", ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX + "blocked", boundary - 1),
            Triple("user", "Đề bài", boundary - 1))) {
            db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation, sender = sender,
                content = content, createdAt = created))
        }
        assertEquals(setOf(answer.uid), repository.open(conversation, boundary)!!.messageUids)
        assertTrue(repository.open(-1, boundary)!!.messageUids.isEmpty())
    }

    @Test fun duplicateCheckpointDoesNotAddXpChangeProfileOrEnqueueSync() = runBlocking {
        val profile = db.profileDao().get()
        val checkpoint = slice()
        repository.save(owner, checkpoint); repository.save(owner, checkpoint)
        assertEquals(5000L, summary().answerReviewTimeMillis)
        assertEquals(1, files.reviewIntervals(owner, null, null).size)
        assertEquals(profile, db.profileDao().get())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun overlappingWindowsCountOnceAndSurviveSourceDeletion() = runBlocking {
        repository.save(owner, slice())
        repository.save(owner, slice(boundary + 2000, boundary + 7000))
        assertEquals(7000L, summary().answerReviewTimeMillis)
        db.conversationDao().deleteConversation(conversation)
        val result = summary()
        assertEquals(7000L, result.answerReviewTimeMillis)
        assertEquals(0L, result.totalQuestions)
        assertFalse(com.aistudymentor.usecase.progress.ProgressSummary(
            com.aistudymentor.usecase.progress.ProgressPeriod.ALL,
            com.aistudymentor.usecase.progress.ProgressWindow(null, null), result).isEmpty)
    }

    @Test fun periodsClipIntervalsAndMidnightUsesVietnam() = runBlocking {
        repository.save(owner, slice(boundary - 1500, boundary + 2500))
        val all = summary()
        assertEquals(4000L, all.answerReviewTimeMillis)
        assertEquals(listOf(1500L, 2500L), all.dailyActivity.map { it.answerReviewTimeMillis })
        assertEquals(1500L, summary(until = boundary).answerReviewTimeMillis)
        assertEquals(2500L, summary(from = boundary).answerReviewTimeMillis)
        assertEquals(1000L, summary(boundary - 500, boundary + 500).answerReviewTimeMillis)
        assertEquals(0L, summary(boundary + 2500, boundary + 5000).answerReviewTimeMillis)
    }

    @Test fun ownerMismatchAndInvalidSourceNeverRecord() = runBlocking {
        repository.save("different-owner", slice())
        repository.save(owner, slice(uid = "deleted-answer"))
        val user = MessageEntity(conversationLocalId = conversation, sender = "user", content = "Đề", createdAt = 1)
        db.conversationDao().insertMessage(user)
        repository.save(owner, slice(uid = user.uid))
        assertEquals(0L, summary().answerReviewTimeMillis)
    }

    @Test fun statsReadOnlyCurrentOwnerAndNoProfileMeansNoReviewData() = runBlocking {
        repository.save(owner, slice())
        files.appendReview("different-owner", AnswerReviewSlice("other", answer.uid,
            boundary, boundary + 9000))
        assertEquals(5000L, summary().answerReviewTimeMillis)
        db.openHelper.writableDatabase.execSQL("DELETE FROM users")
        assertNull(repository.open(conversation, boundary))
        repository.save(owner, slice(boundary + 5000))
        assertEquals(0L, summary().answerReviewTimeMillis)
    }

    @Test fun invalidDurationIsRejectedWithoutWriting() = runBlocking {
        for (bad in listOf(slice(end = boundary), slice(end = boundary - 1),
            slice(end = boundary + 10001))) {
            try { repository.save(owner, bad); fail("Khoảng sai phải bị từ chối") }
            catch (_: IllegalArgumentException) { }
        }
        assertTrue(files.reviewIntervals(owner, null, null).isEmpty())
    }

    @Test fun sourceMustExistBeforeMeasuredInterval() = runBlocking {
        repository.save(owner, slice(answer.createdAt - 100, answer.createdAt + 100))
        assertEquals(0L, summary().answerReviewTimeMillis)
    }

    @Test fun sameSubscriptionUpdatesAfterCommittedCheckpoint() = runBlocking {
        val events = Channel<Long>(Channel.UNLIMITED)
        val job = launch { ProgressRepositoryImpl(db, files).observeSummary().collect { events.send(it.answerReviewTimeMillis) } }
        try {
            assertEquals(0L, withTimeout(5000) { events.receive() })
            repository.save(owner, slice())
            assertEquals(5000L, withTimeout(5000) { events.receive() })
        } finally { job.cancelAndJoin() }
    }

    @Test fun failedJsonCommitRetriesSameCheckpointWithoutChangingRoom() = runBlocking {
        failWrites = true
        val checkpoint = slice()
        repository.enqueue(owner, checkpoint)
        withTimeout(5000) { repository.saveFailed.first { it } }
        assertEquals(0L, summary().answerReviewTimeMillis)
        failWrites = false
        withTimeout(12000) { repository.saveFailed.first { !it } }
        assertEquals(5000L, summary().answerReviewTimeMillis)
        repository.save(owner, checkpoint)
        assertEquals(5000L, summary().answerReviewTimeMillis)
        assertEquals(0, db.outboxDao().countPending())
    }
}
