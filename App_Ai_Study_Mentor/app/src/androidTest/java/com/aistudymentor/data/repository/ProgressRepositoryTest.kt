package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** Kiểm tra truy vấn SQL thật, không giả DAO và không mở DB của app. */
class ProgressRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: ProgressRepositoryImpl
    private val boundary = epoch("2026-11-15T17:00:00Z") // T2 00:00 VN

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        repository = ProgressRepositoryImpl(db, progressFiles(db))
    }
    @After fun tearDown() { db.close() }

    @Test fun emptyAndInvalidRangesHaveExplicitSemantics() = runBlocking {
        val result = repository.observeSummary().first()
        assertEquals(0L, result.totalQuestions)
        assertEquals(0L, result.completedAttempts)
        assertTrue(result.subjectCounts.isEmpty())
        assertTrue(result.dailyActivity.isEmpty())
        try { repository.observeSummary(boundary, boundary); fail("from phải nhỏ hơn until") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun countsOnlyUserMessagesKeepsUnknownSubjectAndUsesHalfOpenRange() = runBlocking {
        val math = conversation("MATH", boundary - 86400000)
        val unknown = conversation(null, boundary)
        message(math, "user", boundary - 1) // ngoài kỳ, dù hội thoại tồn tại trong DB
        message(math, "user", boundary, "RECEIVED")
        message(math, "user", boundary + 1, "FAILED")
        message(math, "ai", boundary + 2)
        message(unknown, "user", boundary + 100)
        message(unknown, "user", boundary + 86400000) // đúng until, loại
        val result = repository.observeSummary(boundary, boundary + 86400000).first()
        assertEquals(3L, result.totalQuestions)
        assertEquals(listOf("MATH", null), result.subjectCounts.map { it.subject })
        assertEquals(listOf(2L, 1L), result.subjectCounts.map { it.questionCount })
        assertEquals("2026-11-16", result.dailyActivity.single().date)
        assertEquals(3L, result.dailyActivity.single().questionCount)
    }

    @Test fun firstIsChosenGloballyBeforeRangeAndIgnoresXpFlags() = runBlocking {
        val quiz = quiz()
        val first = attempt(quiz, boundary - 1, boundary - 60001, first = false, xp = null)
        answers(first, listOf("A" to true, "B" to false, null to true, " \t\n\u00a0" to true))
        val retake = attempt(quiz, boundary + 120000, boundary, first = true, xp = 99)
        answers(retake, listOf("A" to true, "A" to true, "A" to true, "A" to true))
        val current = repository.observeSummary(boundary, boundary + 86400000).first()
        assertEquals(1L, current.completedAttempts)
        assertEquals(0L, current.totalAnswers) // không nâng lượt làm lại thành lượt đầu
        assertEquals(0L, current.correctAnswers)
        assertEquals(120000L, current.reviewTimeMillis)
        val all = repository.observeSummary().first()
        assertEquals(2L, all.totalAnswers)
        assertEquals(1L, all.correctAnswers)
        assertEquals(120000L, all.reviewTimeMillis)
        assertEquals(listOf("2026-11-15", "2026-11-16"), all.dailyActivity.map { it.date })
        assertEquals(2L, all.dailyActivity.first().totalAnswers)
        assertEquals(0L, all.dailyActivity.last().totalAnswers)
    }

    @Test fun tiesUseLocalIdAndExcludeUnfinishedOrMissingCompletion() = runBlocking {
        val quiz = quiz()
        val first = attempt(quiz, boundary, boundary - 60000, xp = null)
        answers(first, listOf("A" to true, "" to true, null to true, "B" to false))
        val tied = attempt(quiz, boundary, boundary - 30000)
        answers(tied, listOf("A" to true, "A" to true))
        val malformed = attempt(quiz, boundary + 1, boundary + 1000) // âm → 0
        answers(malformed, listOf("A" to true))
        val inProgress = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz,
            status = "IN_PROGRESS", startedAt = boundary - 90000, completedAt = boundary - 1))
        answers(inProgress, listOf("A" to true))
        val noTime = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz,
            status = "DONE", startedAt = boundary - 90000))
        answers(noTime, listOf("A" to true))
        val result = repository.observeSummary().first()
        assertEquals(3L, result.completedAttempts)
        assertEquals(2L, result.totalAnswers)
        assertEquals(1L, result.correctAnswers)
        assertEquals(30000L, result.reviewTimeMillis)
    }

    @Test fun sameSubscriptionReceivesAtomicQuestionAndAttemptChanges() = runBlocking {
        val quiz = quiz()
        val conversation = conversation(null, boundary)
        val events = Channel<ProgressSummaryDto>(Channel.UNLIMITED)
        val job = launch { repository.observeSummary().collect { events.send(it) } }
        try {
            withTimeout(5000) { events.receive() }
            db.withTransaction {
                message(conversation, "user", boundary)
                val id = attempt(quiz, boundary, boundary - 60000)
                answers(id, listOf("A" to true, "B" to false))
            }
            val next = withTimeout(5000) { events.receive() }
            assertEquals(1L, next.totalQuestions)
            assertEquals(1L, next.completedAttempts)
            assertEquals(2L, next.totalAnswers)
            assertEquals(1L, next.correctAnswers)
            assertEquals(1L, next.dailyActivity.single().questionCount)
        } finally { job.cancelAndJoin() }
    }

    @Test fun retakeOnlyRangeMayStartWithOneSidedBounds() = runBlocking {
        val quiz = quiz()
        val first = attempt(quiz, boundary - 1, boundary - 60001)
        answers(first, listOf("A" to true))
        attempt(quiz, boundary, boundary - 90000)
        assertEquals(1L, repository.observeSummary(untilMillis = boundary).first().completedAttempts)
        val after = repository.observeSummary(fromMillis = boundary).first()
        assertEquals(1L, after.completedAttempts)
        assertEquals(0L, after.totalAnswers)
        assertEquals(90000L, after.reviewTimeMillis)
    }

    private suspend fun conversation(subject: String?, at: Long): Long =
        db.conversationDao().insertConversation(ConversationEntity(subject = subject, createdAt = at, updatedAt = at))
    private suspend fun message(conversation: Long, sender: String, at: Long, state: String? = null) {
        db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation, sender = sender,
            content = "Nội dung", requestState = state, createdAt = at))
    }
    private suspend fun quiz(): Long {
        val game = db.gameDao().insertGame(GameEntity(gameMode = "STANDARD", createdAt = boundary - 86400000))
        return db.gameDao().insertQuiz(QuizEntity(gameLocalId = game, totalPoints = 100.0,
            difficultyQuizzes = "EASY", xpReward = 20, createdAt = boundary - 86400000))
    }
    private suspend fun attempt(quiz: Long, done: Long, start: Long, first: Boolean = true, xp: Int? = 0): Long =
        db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz, status = "DONE",
            startedAt = start, completedAt = done, isXpRewarded = first, xpEarned = xp))
    private suspend fun answers(attempt: Long, values: List<Pair<String?, Boolean>>) {
        values.forEachIndexed { i, (selected, correct) ->
            db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = attempt, questionLocalId = i + 1L,
                selectedAnswer = selected, isCorrect = correct, pointsEarned = if (correct) 10.0 else 0.0,
                needRemember = selected.isNullOrBlank()))
        }
    }
    private fun epoch(value: String) = Instant.parse(value).toEpochMilli()
}
