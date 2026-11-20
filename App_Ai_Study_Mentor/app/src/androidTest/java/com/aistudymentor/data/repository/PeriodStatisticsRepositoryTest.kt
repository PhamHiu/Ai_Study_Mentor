package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import com.aistudymentor.usecase.progress.*
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class PeriodStatisticsRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: ProgressRepositoryImpl
    private val start = Instant.parse("2026-11-15T17:00:00Z").toEpochMilli()
    private val week = 7 * 86400000L
    private val now = start + 100000
    private val owner = UUID.randomUUID().toString()
    @Before fun setup(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        repository = ProgressRepositoryImpl(db, progressFiles(db))
        db.profileDao().insert(ProfileEntity(userUid = owner, email = "period@example.test",
            totalXp = 9999, updatedAt = now))
    }
    @After fun close() { db.close() }
    private fun xpRepository(clock: Clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)) =
        GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), clock) {}
    private fun paired() = repository.observePeriodSummary(start, start + week, start - week, start)
    private suspend fun xp(amount: Int, at: Long, type: String = "chat") =
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = type,
            sourceRefUid = UUID.randomUUID().toString(), xpAmount = amount, createdAt = at))
    private suspend fun question(at: Long) {
        val conversation = db.conversationDao().insertConversation(ConversationEntity(
            createdAt = at, updatedAt = at, title = "Câu hỏi mẫu", subject = "MATH"))
        db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
            sender = "user", content = "Đề", createdAt = at, requestState = "RECEIVED"))
    }

    @Test fun xpBoundsMatchLedgerAndWeeklyHomeUsesVietnamMonday(): Unit = runBlocking {
        xp(1, start - week - 1); xp(2, start - week); xp(3, start - 1)
        xp(5, start); xp(7, start + week - 1, "quiz"); xp(11, start + week)
        val result = paired().first()
        assertEquals(12L, result.totalXp)
        assertEquals(5L, result.previousPeriod!!.totalXp)
        val status = xpRepository().observeXpStatus().first()!!
        assertEquals(12L, status.weeklyXp)
        assertEquals(29L, status.totalXp)
        assertEquals(status.weeklyXp, result.totalXp)
        assertEquals(29L, repository.observeSummary().first().totalXp)
        assertEquals(6L, repository.observeSummary(untilMillis = start).first().totalXp)
        assertEquals(23L, repository.observeSummary(fromMillis = start).first().totalXp)
    }

    @Test fun currentAndPreviousAccuracyUseSameGlobalFirstAttemptRule(): Unit = runBlocking {
        question(start - 1); question(start); question(start + 1)
        val oldQuiz = quiz()
        answerAttempt(oldQuiz, start - 1, listOf(true, false))
        answerAttempt(oldQuiz, start + 1, listOf(true, true)) // retake không nâng độ chính xác kỳ này
        val currentQuiz = quiz()
        answerAttempt(currentQuiz, start + 2, listOf(true, true))
        val data = paired().first()
        assertEquals(2L, data.totalQuestions)
        assertEquals(1L, data.previousPeriod!!.totalQuestions)
        assertEquals(2L, data.totalAnswers)
        assertEquals(2L, data.correctAnswers)
        assertEquals(2L, data.previousPeriod!!.totalAnswers)
        assertEquals(1L, data.previousPeriod!!.correctAnswers)
        val ui = ProgressSummary(ProgressPeriod.WEEK, ProgressWindow(start, start + week), data)
        assertEquals(50.0, ui.accuracyDelta!!, 0.001)
    }

    @Test fun previousEmptyAndXpOnlyPeriodsHaveExplicitSemantics(): Unit = runBlocking {
        xp(5, start)
        val data = paired().first()
        assertFalse(data.previousPeriod!!.hasActivity)
        val ui = ProgressSummary(ProgressPeriod.WEEK, ProgressWindow(start, start + week), data)
        assertFalse(ui.isEmpty)
        assertTrue(ui.hasCurrentActivity)
        assertNull(ui.xpDelta)
        assertNull(ui.accuracyDelta)
        assertEquals(0, db.outboxDao().countPending()) // đọc không tự hẹn backup/cộng XP
        assertEquals(9999L, db.profileDao().get()!!.totalXp)
    }

    @Test fun baselineWithoutCurrentActivityStillProvidesNegativeCountDeltas(): Unit = runBlocking {
        xp(5, start - 1); question(start - 1)
        val ui = ProgressSummary(ProgressPeriod.WEEK, ProgressWindow(start, start + week), paired().first())
        assertFalse(ui.isEmpty)
        assertFalse(ui.hasCurrentActivity)
        assertEquals(-5L, ui.xpDelta)
        assertEquals(-1L, ui.questionDelta)
    }

    @Test fun atomicWritesNeverMixTwoPeriodsAndSameSubscriptionUpdates(): Unit = runBlocking {
        val events = Channel<ProgressSummaryDto>(Channel.UNLIMITED)
        val job = launch { paired().collect { events.send(it) } }
        try {
            assertEquals(0L, withTimeout(5000) { events.receive() }.totalXp)
            repeat(10) {
                db.withTransaction { xp(1, start); xp(2, start - 1) }
            }
            withTimeout(5000) {
                do {
                    val next = events.receive()
                    assertEquals(next.totalXp * 2, next.previousPeriod!!.totalXp)
                } while (next.totalXp < 10L)
            }
        } finally { job.cancelAndJoin() }
    }

    @Test fun realXpGrantUpdatesHomeWeeklyAndProgressWithoutResubscription(): Unit = runBlocking {
        val xp = xpRepository()
        val events = Channel<ProgressSummaryDto>(Channel.UNLIMITED)
        val job = launch { paired().collect { events.send(it) } }
        try {
            withTimeout(5000) { events.receive() }
            assertEquals(5, (xp.addXp("chat", UUID.randomUUID().toString(), 5) as AppResult.Success).data)
            val updated = withTimeout(5000) { events.receive() }
            assertEquals(5L, updated.totalXp)
            assertEquals(5L, xp.observeXpStatus().first()!!.weeklyXp)
        } finally { job.cancelAndJoin() }
    }

    @Test fun mondayRolloverChangesWeeklyValueWithoutXpWrite(): Unit = runBlocking {
        xp(5, start - 1)
        class MovingClock : Clock() {
            @Volatile var value = start - 20
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId) = this
            override fun instant() = Instant.ofEpochMilli(value)
            override fun millis() = value
        }
        val clock = MovingClock()
        val events = Channel<Long>(Channel.UNLIMITED)
        val job = launch { xpRepository(clock).observeXpStatus().collect { events.send(it!!.weeklyXp) } }
        try {
            assertEquals(5L, withTimeout(5000) { events.receive() })
            clock.value = start
            assertEquals(0L, withTimeout(5000) { events.receive() })
        } finally { job.cancelAndJoin() }
    }

    @Test fun invalidOverlappingOrEmptyRangesFailBeforeRead() {
        for (bounds in listOf(listOf(start,start,start-week,start),
            listOf(start,start+week,start-1,start+1))) {
            try {
                repository.observePeriodSummary(bounds[0],bounds[1],bounds[2],bounds[3])
                fail("Khoảng sai phải bị từ chối")
            } catch (_: IllegalArgumentException) { }
        }
    }

    private suspend fun quiz(): Pair<Long, List<Long>> {
        val game = db.gameDao().insertGame(GameEntity(gameMode = "STANDARD", createdAt = start - week))
        val quiz = db.gameDao().insertQuiz(QuizEntity(gameLocalId = game, difficultyQuizzes = "EASY",
            totalPoints = 20.0, xpReward = 20, createdAt = start - week))
        val questions = db.gameDao().insertQuestions((0..1).map { QuestionEntity(quizLocalId = quiz,
            questionText = "Mẫu", questionType = "MULTIPLE_CHOICE", correctAnswer = "A",
            difficultyQuestions = "EASY", points = 10.0, position = it) })
        return quiz to questions
    }
    private suspend fun answerAttempt(quiz: Pair<Long, List<Long>>, at: Long, correct: List<Boolean>) {
        val attempt = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz.first, status = "DONE",
            startedAt = at - 100, completedAt = at))
        quiz.second.forEachIndexed { index, question ->
            db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = attempt, questionLocalId = question,
                selectedAnswer = "A", isCorrect = correct[index], pointsEarned = 0.0))
        }
    }
}
