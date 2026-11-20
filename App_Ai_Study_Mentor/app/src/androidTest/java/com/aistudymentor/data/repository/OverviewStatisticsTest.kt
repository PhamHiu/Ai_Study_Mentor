package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** Chỉ dùng DB trong bộ nhớ, không sửa dữ liệu trên điện thoại. */
class OverviewStatisticsTest {
    private lateinit var db: AppDatabase
    private val start = Instant.parse("2026-11-16T17:00:00Z").toEpochMilli()
    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
    }
    @After fun tearDown() { db.close() }

    @Test fun usageMatchesQuotaFeaturesSuccessAndLocalDayBounds() = runBlocking {
        for ((feature, status, at) in listOf(
            Triple("chat", "success", start), Triple("enhance", "success", start + 1),
            Triple("insight", "success", start + 2), Triple("game", "success", start),
            Triple("practice", "success", start), Triple("chat", "error", start),
            Triple("image_extract", "success", start), Triple("chat", "success", start - 1),
            Triple("game", "success", start + 86400000)
        )) db.aiUsageDao().insert(AiUsageLogEntity(feature = feature, status = status,
            provider = "gemini", model = "test", createdAt = at))
        val config = object : IConfigRepository {
            override suspend fun getInt(key: String, default: Int?) = if (key.contains("chat")) 7 else 4
            override suspend fun getString(key: String): String? = null
            override suspend fun getIntList(key: String) = emptyList<Int>()
            override suspend fun getStringList(key: String) = emptyList<String>()
        }
        val usage = HomeUsageRepositoryImpl(db, config).observeUsage(start, start + 86400000).first()
        assertEquals(HomeUsage(3, 7, 2, 4), usage)
    }

    @Test fun accuracyByTypeUsesGlobalFirstAttemptAndExcludesBlankAnswers() = runBlocking {
        val (quiz, questions) = quiz()
        val first = attempt(quiz, start - 1)
        answer(first, questions[0], "A", true)
        answer(first, questions[1], "B", false)
        answer(first, questions[2], " \t\u00a0", true)
        answer(first, questions[3], "42", true)
        val retake = attempt(quiz, start + 1)
        questions.forEach { answer(retake, it, "A", true) }
        val all = ProgressRepositoryImpl(db, progressFiles(db)).observeSummary().first()
        val byType = all.questionTypeAccuracy.associateBy { it.questionType }
        assertEquals(2L, byType.getValue("MULTIPLE_CHOICE").totalAnswers)
        assertEquals(1L, byType.getValue("MULTIPLE_CHOICE").correctAnswers)
        assertEquals(1L, byType.getValue("SHORT_ANSWER").correctAnswers)
        assertFalse(byType.containsKey("FILL_BLANK"))
        assertEquals(all.totalAnswers, byType.values.sumOf { it.totalAnswers })
        assertEquals(all.correctAnswers, byType.values.sumOf { it.correctAnswers })
        assertTrue(ProgressRepositoryImpl(db, progressFiles(db)).observeSummary(start, start + 86400000)
            .first().questionTypeAccuracy.isEmpty())
    }

    @Test fun tiedCompletionTimeUsesSmallerIdAndUnfinishedDoesNotCount() = runBlocking {
        val (quiz, questions) = quiz()
        val first = attempt(quiz, start)
        answer(first, questions[0], "B", false)
        val tied = attempt(quiz, start)
        answer(tied, questions[0], "A", true)
        val unfinished = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz,
            startedAt = start - 100, status = "IN_PROGRESS", completedAt = start - 1))
        answer(unfinished, questions[0], "A", true)
        val row = db.attemptDao().getProgressAccuracyByType(start, start + 1).single()
        assertEquals(1L, row.totalAnswers)
        assertEquals(0L, row.correctAnswers)
        assertTrue(db.attemptDao().getProgressAccuracyByType(start + 1, null).isEmpty())
    }

    private suspend fun quiz(): Pair<Long, List<Long>> {
        val game = db.gameDao().insertGame(GameEntity(gameMode = "STANDARD", createdAt = start))
        val quiz = db.gameDao().insertQuiz(QuizEntity(gameLocalId = game, difficultyQuizzes = "EASY",
            totalPoints = 40.0, xpReward = 20, createdAt = start))
        val questions = db.gameDao().insertQuestions(
            listOf("MULTIPLE_CHOICE", "MULTIPLE_CHOICE", "FILL_BLANK", "SHORT_ANSWER")
                .mapIndexed { index, type -> QuestionEntity(quizLocalId = quiz, questionText = "Test",
                    questionType = type, correctAnswer = "A", difficultyQuestions = "EASY",
                    points = 10.0, position = index) })
        return quiz to questions
    }
    private suspend fun attempt(quiz: Long, completedAt: Long) =
        db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz, status = "DONE",
            startedAt = completedAt - 100, completedAt = completedAt))
    private suspend fun answer(attempt: Long, question: Long, selected: String, correct: Boolean) {
        db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = attempt, questionLocalId = question,
            selectedAnswer = selected, isCorrect = correct, pointsEarned = 0.0))
    }
}
