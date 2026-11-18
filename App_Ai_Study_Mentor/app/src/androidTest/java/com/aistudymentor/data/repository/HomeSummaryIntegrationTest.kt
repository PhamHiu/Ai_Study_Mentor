package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.usecase.history.ReviewConversationUseCase
import com.aistudymentor.usecase.home.GetHomeSummaryUseCase
import com.aistudymentor.usecase.home.HomeSummary
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

/** Room thật trong bộ nhớ riêng; không mở DB demo, không gọi mạng/WorkManager. */
class HomeSummaryIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var xp: GamificationRepositoryImpl
    private lateinit var history: HistoryRepositoryImpl
    private lateinit var home: GetHomeSummaryUseCase
    private val now = Instant.parse("2026-11-16T04:00:00Z").toEpochMilli()

    @Before fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        xp = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(),
            db.outboxDao(), Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)) {}
        history = HistoryRepositoryImpl(db, db.conversationDao(), db.outboxDao()) {}
        home = GetHomeSummaryUseCase(xp, history)
        db.profileDao().insert(ProfileEntity(userUid = UUID.randomUUID().toString(),
            email = "home-test@example.com", updatedAt = now))
    }

    @After fun tearDown() { db.close() }

    @Test fun homeReceivesSavedTopicsAndRealReviewXpWithoutReload() = runBlocking {
        val events = Channel<HomeSummary?>(Channel.UNLIMITED)
        val collector = launch { home().collect { events.send(it) } }
        try {
            assertEquals(0L, awaitHome(events) { true }.xp.totalXp)
            val id = db.withTransaction {
                val localId = db.conversationDao().insertConversation(
                    ConversationEntity(title = "Newton", subject = "PHYSICS", createdAt = now, updatedAt = now))
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = localId,
                    sender = "user", content = "Định luật Newton là gì?", createdAt = now))
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = localId,
                    sender = "ai", content = "F = ma", createdAt = now))
                localId
            }
            val topic = awaitHome(events) { it.topics.any { row -> row.localId == id } }
            assertEquals(0L, topic.xp.totalXp) // Xem gợi ý không thưởng XP.
            assertEquals(2, (ReviewConversationUseCase(history, xp)(id) as AppResult.Success).data)
            val updated = awaitHome(events) { it.xp.totalXp == 2L }
            assertEquals(2L, updated.xp.weeklyXp)
            assertEquals(1, updated.xp.currentStreak)
            assertEquals(2, updated.progressPercent)
            assertEquals(98L, updated.remainingToNext)
            assertEquals(0, (ReviewConversationUseCase(history, xp)(id) as AppResult.Success).data)
            assertEquals(2L, home().first()!!.xp.totalXp)
        } finally { collector.cancelAndJoin() }
    }

    @Test fun homeReceivesQuizSettlementAndLevelUpFromRoom() = runBlocking {
        val gameId = db.gameDao().insertGame(GameEntity(gameMode = AppConstants.GameMode.STANDARD, createdAt = now))
        val quizId = db.gameDao().insertQuiz(QuizEntity(gameLocalId = gameId, totalPoints = 100.0,
            difficultyQuizzes = AppConstants.Difficulty.EASY, xpReward = 100, createdAt = now))
        val attemptId = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quizId,
            status = AppConstants.AttemptStatus.DONE, score = 100.0, isXpRewarded = true,
            startedAt = now - 60_000, completedAt = now))
        val events = Channel<HomeSummary?>(Channel.UNLIMITED)
        val collector = launch { home().collect { events.send(it) } }
        try {
            awaitHome(events) { it.xp.totalXp == 0L }
            assertEquals(100, (xp.settleAttemptXp(attemptId, "quiz", 100) as AppResult.Success).data)
            val updated = awaitHome(events) { it.xp.totalXp == 100L }
            assertEquals(100L, updated.xp.weeklyXp)
            assertEquals(2, updated.xp.level)
            assertEquals(0, updated.progressPercent)
            assertEquals(150L, updated.remainingToNext)
            assertEquals(100, db.attemptDao().getAttempt(attemptId)!!.xpEarned)
        } finally { collector.cancelAndJoin() }
    }

    @Test fun homeIsEmptyWhenRoomHasNoProfile() = runBlocking {
        db.clearAllTables()
        assertNull(home().first())
    }

    private suspend fun awaitHome(events: Channel<HomeSummary?>, matches: (HomeSummary) -> Boolean): HomeSummary =
        withTimeout(5000) {
            var next = events.receive()
            while (next == null || !matches(next)) next = events.receive()
            next
        }
}
