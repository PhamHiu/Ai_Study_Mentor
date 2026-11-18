package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.data.local.seed.DefaultRewardCatalog
import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.utils.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Fixture qua DAO thật, DB riêng trong RAM; không gọi AI và không đọc/sửa dữ liệu demo. */
class AchievementRepositoryTest {
    private lateinit var db: AppDatabase
    private val now = Instant.parse("2026-11-18T06:00:00Z").toEpochMilli()
    private val clock = Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC)
    private val scheduled = AtomicInteger()
    private lateinit var original: ProfileEntity

    @Before fun setUp(): Unit = runBlocking {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        original = ProfileEntity(userUid = UUID.randomUUID().toString(), email = "badges@example.com",
            displayName = "Giữ hồ sơ", subjects = listOf("MATH"), updatedAt = now, rowVersion = 7)
        db.profileDao().insert(original)
    }
    @After fun tearDown() { db.close() }

    @Test fun freshProfileGetsSixLockedBadgesWithoutFakeXp(): Unit = runBlocking {
        val rows = snapshot()
        assertEquals(Achievement.entries.map { it.rewardValue }, rows.map { it.code })
        assertTrue(rows.all { !it.earned && it.progress == 0L })
        assertEquals(11, db.gamificationDao().countLevelRewards())
        assertEquals(original, db.profileDao().get())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0L, db.gamificationDao().sumXp())
        assertEquals(0, scheduled.get())
    }

    @Test fun upgradesBundledCatalogOnceAndKeepsLegacyClaimedMetadata(): Unit = runBlocking {
        val legacy = DefaultRewardCatalog.entries.map {
            if (it.rewardId == 3L) it.copy(description = "Mô tả cũ cần giữ") else it
        }
        db.gamificationDao().upsertLevelRewards(legacy)
        val owned = UserLevelRewardEntity(rewardId = 3, status = "claimed",
            unlockedAt = now - 2000, claimedAt = now - 1000, rowVersion = 9)
        val id = db.gamificationDao().insertUserReward(owned)
        repeat(3) { assertEquals(6, snapshot().size) }
        assertEquals(11, db.gamificationDao().countLevelRewards())
        assertEquals(legacy[2], db.gamificationDao().findReward(3))
        assertEquals(owned.copy(localId = id), db.gamificationDao().findUserReward(3))
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun customPartialAndCollidingCatalogsAreNotModified(): Unit = runBlocking {
        val custom = LevelRewardEntity(900, 1, "Giữ cấu hình server", null, "theme", "custom")
        db.gamificationDao().upsertLevelRewards(listOf(custom))
        assertTrue(snapshot().isEmpty())
        assertEquals(custom, db.gamificationDao().findReward(900))
        assertEquals(1, db.gamificationDao().countLevelRewards())
        db.openHelper.writableDatabase.execSQL("DELETE FROM level_rewards")
        db.gamificationDao().upsertLevelRewards(DefaultRewardCatalog.entries.take(1))
        assertTrue(snapshot().isEmpty())
        assertEquals(1, db.gamificationDao().countLevelRewards())
        db.gamificationDao().upsertLevelRewards(DefaultRewardCatalog.entries)
        val collision = LevelRewardEntity(3601, 1, "ID đã được dùng", null, "avatar", "server_avatar")
        db.gamificationDao().upsertLevelRewards(listOf(collision))
        assertTrue(snapshot().isEmpty())
        assertEquals(collision, db.gamificationDao().findReward(3601))
        assertEquals(6, db.gamificationDao().countLevelRewards())
        assertEquals(0, db.outboxDao().countPending())
    }

    @Test fun levelAndDirectClaimCannotBypassPerformanceConditions(): Unit = runBlocking {
        snapshot()
        val gamification = gamification()
        gamification.addXp("quiz", UUID.randomUUID().toString(), 10000)
        assertTrue(db.profileDao().get()!!.level > 6)
        for (rule in Achievement.entries) {
            assertNull(db.gamificationDao().findUserReward(rule.defaultRewardId))
            assertEquals(AppConstants.ErrorCode.FORBIDDEN,
                (gamification.claimReward(rule.defaultRewardId) as AppResult.Error).code)
        }
        assertTrue(snapshot().none { it.earned })
        assertNotNull(db.gamificationDao().findUserReward(3)) // huy hiệu Chăm chỉ theo cấp vẫn mở bình thường
    }

    @Test fun countsUniqueSuccessfulAnswersNotFailedPendingOrDuplicateLedgerRefs(): Unit = runBlocking {
        val conversation = conversation("MATH")
        var answerUid = ""
        db.withTransaction { repeat(99) { answerUid = successfulChat(conversation) } }
        assertEquals(99L, badge(Achievement.QUESTIONS_100).progress)
        ledger("chat", 5, now, answerUid.uppercase())
        ledger("chat", 0)
        db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation, sender = "user",
            content = "Chờ AI", requestId = UUID.randomUUID().toString(), requestState = "FAILED", createdAt = now))
        db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation, sender = "ai",
            content = "Improve không có XP", createdAt = now))
        assertEquals(99L, badge(Achievement.QUESTIONS_100).progress)
        successfulChat(conversation)
        val total = db.gamificationDao().sumXp()
        val earned = badge(Achievement.QUESTIONS_100)
        assertTrue(earned.earned)
        assertEquals(100L, earned.progress)
        assertEquals(total, db.gamificationDao().sumXp())
        assertEquals(original, db.profileDao().get())
    }

    @Test fun explorerUsesFiveCanonicalSubjectsAndExcludesOtherAndMissingXp(): Unit = runBlocking {
        for (subject in listOf("MATH", "Toán", "PHYSICS", "CHEMISTRY", "BIOLOGY", "OTHER")) {
            successfulChat(conversation(subject))
        }
        assertEquals(4L, badge(Achievement.EXPLORER).progress)
        conversation("HISTORY") // chỉ có nhãn, chưa có câu trả lời thành công
        assertEquals(4L, badge(Achievement.EXPLORER).progress)
        successfulChat(conversation(" Kinh tế vi mô "))
        assertTrue(badge(Achievement.EXPLORER).earned)
        successfulChat(conversation("kinh tế vi mô"))
        assertEquals(5L, badge(Achievement.EXPLORER).progress)
    }

    @Test fun streakUsesUniqueXpDaysAndKeepsHistoricalAchievement(): Unit = runBlocking {
        val day = DateUtils.toVnDate(now).minusDays(10)
        repeat(7) { i ->
            val at = day.plusDays(i.toLong()).atTime(12, 0).atZone(DateUtils.VN_ZONE).toInstant().toEpochMilli()
            ledger("review", 2, at)
            ledger("review", 2, at + 1000)
        }
        ledger("chat", 5, now + 86400000) // tương lai không nối chuỗi
        val result = badge(Achievement.STREAK_7)
        assertTrue(result.earned)
        assertEquals(7L, result.progress)
        val owned = db.gamificationDao().findUserReward(3601)
        db.openHelper.writableDatabase.execSQL("DELETE FROM xp_ledger")
        assertEquals(result, badge(Achievement.STREAK_7))
        assertEquals(owned, db.gamificationDao().findUserReward(3601))
    }

    @Test fun recordedLongestStreakMatchesExistingHomeSemantics(): Unit = runBlocking {
        db.profileDao().update(original.copy(longestStreak = 7))
        assertTrue(badge(Achievement.STREAK_7).earned)
        assertEquals(original.copy(longestStreak = 7), db.profileDao().get())
    }

    @Test fun nightHoursAreVietnamTimeWithExclusiveFiveAmBoundary(): Unit = runBlocking {
        val cases = listOf("2026-11-17T14:59:59Z" to false, "2026-11-17T15:00:00Z" to true,
            "2026-11-17T21:59:59Z" to true, "2026-11-17T22:00:00Z" to false)
        var expected = 0L
        for ((iso, night) in cases) {
            ledger("review", 2, Instant.parse(iso).toEpochMilli())
            if (night) expected++
            assertEquals(expected, db.gamificationDao().countAchievementNightXp(now))
        }
        ledger("chat", 0, Instant.parse("2026-11-17T16:00:00Z").toEpochMilli())
        ledger("unknown", 5, Instant.parse("2026-11-17T16:00:00Z").toEpochMilli())
        ledger("chat", 5, Instant.parse("2026-11-18T16:00:00Z").toEpochMilli())
        assertEquals(expected, db.gamificationDao().countAchievementNightXp(now))
        assertTrue(badge(Achievement.NIGHT_OWL).earned)
    }

    @Test fun perfectRequiresRealAnswersAndIgnoresScoreBlankForeignOrUnfinishedRows(): Unit = runBlocking {
        val quiz = quiz()
        attempt(quiz, correct = 4, answered = 0) // điểm cache có thể cao nhưng nộp trắng
        attempt(quiz, correct = 4, status = "IN_PROGRESS")
        val foreign = quiz()
        val attempt = attempt(quiz, correct = 3)
        db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = attempt,
            questionLocalId = foreign.questions.first(), selectedAnswer = "A", isCorrect = true, pointsEarned = 10.0))
        attempt(quiz(questionCount = 0), correct = 0)
        assertFalse(badge(Achievement.PERFECT).earned)
        attempt(quiz, correct = 4) // làm lại hợp lệ, XP có thể đang chờ
        assertTrue(badge(Achievement.PERFECT).earned)
        assertEquals(1, db.attemptDao().getAchievementQuizResults(now).count { it.perfect })
    }

    @Test fun mathCountsDistinctPracticeQuizzesAtEightyPercentIncludingUnansweredAsWrong(): Unit = runBlocking {
        val math = conversation("MATH")
        val first = quiz(mode = "PRACTICE", conversation = math, questionCount = 5)
        repeat(12) { attempt(first, correct = 4, answered = 4) }
        assertEquals(1L, badge(Achievement.MATH_MASTER).progress)
        repeat(8) {
            attempt(quiz(mode = "PRACTICE", conversation = math, questionCount = 5), correct = 4, answered = 4)
        }
        attempt(quiz(mode = "STANDARD", conversation = math, questionCount = 5), correct = 4)
        attempt(quiz(mode = "PRACTICE", conversation = conversation("PHYSICS"), questionCount = 5), correct = 4)
        attempt(quiz(mode = "PRACTICE", conversation = math, questionCount = 5), correct = 3)
        assertEquals(9L, badge(Achievement.MATH_MASTER).progress)
        attempt(quiz(mode = "PRACTICE", conversation = conversation("Toán"), questionCount = 5), correct = 4)
        assertTrue(badge(Achievement.MATH_MASTER).earned)
    }

    @Test fun persistsOnceWhenSourceGameIsDeletedAndRepositoryIsRecreated(): Unit = runBlocking {
        val quiz = quiz()
        attempt(quiz, correct = 4)
        val first = badge(Achievement.PERFECT)
        val owned = db.gamificationDao().findUserReward(3603)!!
        db.gameDao().deleteGame(quiz.game)
        repeat(3) { assertEquals(first, badge(Achievement.PERFECT)) }
        assertEquals(owned, db.gamificationDao().findUserReward(3603))
        assertEquals(1, owned.rowVersion)
        assertEquals(1, db.outboxDao().find("user_reward", owned.uid)!!.queuedVersion)
        assertEquals(1, scheduled.get())
    }

    @Test fun rollbackIncludesEarlierBadgesCatalogAndOutboxThenRetrySucceeds(): Unit = runBlocking {
        db.profileDao().update(original.copy(longestStreak = 7))
        ledger("review", 2, Instant.parse("2026-11-17T15:00:00Z").toEpochMilli())
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_second_badge BEFORE INSERT ON outbox " +
                "WHEN NEW.entity = 'user_reward' AND (SELECT COUNT(*) FROM user_level_rewards) >= 2 " +
                "BEGIN SELECT RAISE(ABORT, 'test batch failure'); END")
        try { snapshot(); fail("Expected rollback") } catch (_: Exception) { }
        assertEquals(0, db.gamificationDao().countLevelRewards())
        assertTrue(db.gamificationDao().getUserRewards().isEmpty())
        assertEquals(0, db.outboxDao().countPending())
        assertEquals(0, scheduled.get())
        assertEquals(2L, db.gamificationDao().sumXp())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_second_badge")
        assertEquals(2, snapshot().count { it.earned })
        assertEquals(2, db.outboxDao().countPending())
        assertEquals(1, scheduled.get())
    }

    @Test fun concurrentCollectorsOnlyAwardOnceAndDoNotOverwriteConcurrentXp(): Unit = runBlocking {
        db.profileDao().update(original.copy(longestStreak = 7))
        coroutineScope {
            val collectors = List(10) { async(Dispatchers.Default) { assertTrue(badge(Achievement.STREAK_7).earned) } }
            val grant = async(Dispatchers.Default) { gamification().addXp("quiz", UUID.randomUUID().toString(), 5) }
            collectors.awaitAll()
            assertEquals(5, (grant.await() as AppResult.Success).data)
        }
        assertEquals(1, db.gamificationDao().getUserRewards().count { it.rewardId == 3601L })
        assertEquals(1, db.gamificationDao().findUserReward(3601)!!.rowVersion)
        assertEquals(5L, db.profileDao().get()!!.totalXp)
        assertEquals(original.displayName, db.profileDao().get()!!.displayName)
        assertEquals(3, db.outboxDao().countPending()) // XP + profile + huy hiệu
    }

    @Test fun existingUnclaimedBadgeKeepsUidAndIncrementsVersionOnlyOnce(): Unit = runBlocking {
        val old = UserLevelRewardEntity(rewardId = 3605, status = "unclaimed", unlockedAt = now - 1000, rowVersion = 7)
        val id = db.gamificationDao().insertUserReward(old)
        ledger("review", 2, Instant.parse("2026-11-17T15:00:00Z").toEpochMilli())
        repeat(3) { assertTrue(badge(Achievement.NIGHT_OWL).earned) }
        val earned = db.gamificationDao().findUserReward(3605)!!
        assertEquals(old.copy(localId = id, status = "claimed", claimedAt = now, rowVersion = 8), earned)
        assertEquals(8, db.outboxDao().find("user_reward", old.uid)!!.queuedVersion)
        assertEquals(1, scheduled.get())
    }

    @Test fun serverBadgeUsesServerIdAndDuplicateCodesFailWithoutWrites(): Unit = runBlocking {
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(900, 99, "Cú đêm cấu hình", null, "badge", "badge_night_owl")))
        assertEquals(AppConstants.ErrorCode.FORBIDDEN, (gamification().claimReward(900) as AppResult.Error).code)
        ledger("review", 2, Instant.parse("2026-11-17T15:00:00Z").toEpochMilli())
        val earned = snapshot().single()
        assertEquals(900L, earned.rewardId)
        assertTrue(earned.earned)
        assertEquals(1, db.gamificationDao().countLevelRewards())
        val oldCount = db.outboxDao().countPending()
        db.gamificationDao().upsertLevelRewards(listOf(
            LevelRewardEntity(901, 1, "Trùng", null, "badge", "badge_night_owl")))
        try { snapshot(); fail("Expected invalid catalog") } catch (_: IllegalStateException) { }
        assertEquals(oldCount, db.outboxDao().countPending())
        assertNull(db.gamificationDao().findUserReward(901))
    }

    @Test fun schedulerFailureDoesNotLoseCommittedBadge(): Unit = runBlocking {
        db.profileDao().update(original.copy(longestStreak = 7))
        val repo = AchievementRepositoryImpl(db, clock) { error("scheduler unavailable") }
        assertTrue(repo.observeAchievements().first().first { it.code == "badge_streak_7" }.earned)
        val owned = db.gamificationDao().findUserReward(3601)!!
        assertNotNull(db.outboxDao().find("user_reward", owned.uid))
    }

    @Test fun missingProfileAndNewAccountDoNotInheritEarnedBadges(): Unit = runBlocking {
        db.profileDao().update(original.copy(longestStreak = 7))
        assertTrue(badge(Achievement.STREAK_7).earned)
        db.clearAllTables()
        assertTrue(snapshot().isEmpty())
        assertEquals(0, db.gamificationDao().countLevelRewards())
        db.profileDao().insert(original.copy(userUid = UUID.randomUUID().toString()))
        assertTrue(snapshot().none { it.earned })
        assertTrue(db.gamificationDao().getUserRewards().isEmpty())
    }

    @Test fun sameSubscriptionChangesFromLockedToEarnedAfterTheCommittedEvent(): Unit = runBlocking {
        val repo = repository()
        val events = Channel<List<AchievementDto>>(Channel.UNLIMITED)
        val job = launch { repo.observeAchievements().collect { events.send(it) } }
        try {
            assertTrue(withTimeout(5000) { events.receive() }.none { it.earned })
            ledger("review", 2, Instant.parse("2026-11-17T15:00:00Z").toEpochMilli())
            val updated = withTimeout(5000) {
                var rows = events.receive()
                while (rows.none { it.code == "badge_night_owl" && it.earned }) rows = events.receive()
                rows
            }
            assertTrue(updated.first { it.code == "badge_night_owl" }.earned)
        } finally { job.cancelAndJoin() }
    }

    private fun repository() = AchievementRepositoryImpl(db, clock) { scheduled.incrementAndGet(); Unit }
    private fun gamification() = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(),
        db.configDao(), db.outboxDao(), clock) { /* hẹn sync của luồng XP tách với badge */ }
    private suspend fun snapshot() = repository().observeAchievements().first()
    private suspend fun badge(rule: Achievement) = snapshot().first { it.code == rule.rewardValue }
    private suspend fun ledger(source: String, amount: Int, at: Long = now, ref: String = UUID.randomUUID().toString()) {
        db.gamificationDao().insertXp(XpLedgerEntity(sourceType = source, sourceRefUid = ref, xpAmount = amount, createdAt = at))
    }
    private suspend fun conversation(subject: String) = db.conversationDao().insertConversation(
        ConversationEntity(title = "Dữ liệu test", subject = subject, createdAt = now, updatedAt = now))
    private suspend fun successfulChat(conversation: Long): String {
        db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation, sender = "user",
            content = "Câu hỏi test", requestId = UUID.randomUUID().toString(), requestState = "COMPLETED", createdAt = now))
        val answer = MessageEntity(conversationLocalId = conversation, sender = "ai", content = "Trả lời test", createdAt = now)
        db.conversationDao().insertMessage(answer)
        ledger("chat", 5, ref = answer.uid)
        return answer.uid
    }
    private data class QuizFixture(val game: Long, val id: Long, val questions: List<Long>)
    private suspend fun quiz(mode: String = "STANDARD", conversation: Long? = null, questionCount: Int = 4): QuizFixture {
        val game = db.gameDao().insertGame(GameEntity(gameMode = mode, conversationLocalId = conversation,
            topic = "Dữ liệu test", createdAt = now))
        val quiz = db.gameDao().insertQuiz(QuizEntity(gameLocalId = game, title = "Bài test",
            totalPoints = questionCount * 10.0, difficultyQuizzes = "EASY", xpReward = 20, createdAt = now))
        val questions = db.gameDao().insertQuestions(List(questionCount) { i -> QuestionEntity(
            quizLocalId = quiz, questionText = "Câu $i", questionType = "MULTIPLE_CHOICE", correctAnswer = "A",
            difficultyQuestions = "EASY", points = 10.0, position = i) })
        return QuizFixture(game, quiz, questions)
    }
    private suspend fun attempt(quiz: QuizFixture, correct: Int, answered: Int = quiz.questions.size,
        status: String = "DONE"): Long {
        val id = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz.id, status = status,
            score = quiz.questions.size * 10.0, startedAt = now - 60000, completedAt = if (status == "DONE") now else null))
        quiz.questions.forEachIndexed { i, question ->
            db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = id, questionLocalId = question,
                selectedAnswer = if (i < answered) { if (i < correct) "A" else "B" } else "\u2003", isCorrect = i < correct,
                pointsEarned = if (i < correct) 10.0 else 0.0, needRemember = i >= answered))
        }
        return id
    }
}
