package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.dao.QuizStatsRow
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.repository.AttemptDetail
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.data.repository.NewStage
import com.aistudymentor.data.repository.PracticeSource
import com.aistudymentor.data.repository.SavedGame
import com.aistudymentor.utils.AppConstants.AttemptStatus
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.AppConstants.XpSource
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Test luật cộng XP khi nộp bài — UseCase THẬT + Repository GIẢ trong bộ nhớ (06, Mục 10 bước 12; chữ L, D của SOLID).
 */
class SubmitQuizUseCaseTest {

    private val now = 1_800_000_000_000L   // mốc cố định cho test

    @Test fun `luot dau STANDARD - cong xp_reward cua man`() = runBlocking {
        val repo = FakeGameRepository(GameMode.STANDARD, xpReward = 40)
        val xp = FakeGamificationRepository(repo)
        val attempt = repo.newAttempt(correctAnswers = 3, wrongAnswers = 1)

        val result = SubmitQuizUseCase(repo, xp)(attempt, now) as AppResult.Success

        assertEquals(60.0, result.data.score, 0.0)          // 3 câu đúng × 20 điểm
        assertEquals(40, result.data.xpEarned)
        assertEquals(listOf(XpSource.QUIZ to 40), xp.added)
        assertTrue(repo.attempts.getValue(attempt).isXpRewarded)
        assertEquals(AttemptStatus.DONE, repo.attempts.getValue(attempt).status)
    }

    @Test fun `luot dau PRACTICE - 5 XP moi cau dung`() = runBlocking {
        val repo = FakeGameRepository(GameMode.PRACTICE, xpReward = 0)
        val xp = FakeGamificationRepository(repo)
        val attempt = repo.newAttempt(correctAnswers = 4, wrongAnswers = 2)

        val result = SubmitQuizUseCase(repo, xp)(attempt, now) as AppResult.Success

        assertEquals(20, result.data.xpEarned)
        assertEquals(listOf(XpSource.PRACTICE to 20), xp.added)
    }

    @Test fun `lam lai - 2 XP, toi da 1 lan moi ngay`() = runBlocking {
        val repo = FakeGameRepository(GameMode.STANDARD, xpReward = 20)
        val xp = FakeGamificationRepository(repo)
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(repo.newAttempt(correctAnswers = 1, wrongAnswers = 0), now)            // lượt đầu: 20
        val retake1 = useCase(repo.newAttempt(1, 0), now + 1_000) as AppResult.Success  // làm lại: 2
        val retake2 = useCase(repo.newAttempt(1, 0), now + 2_000) as AppResult.Success  // làm lại lần 2 cùng ngày: 0

        assertEquals(2, retake1.data.xpEarned)
        assertEquals(0, retake2.data.xpEarned)
        assertEquals(listOf(XpSource.QUIZ to 20, XpSource.RETAKE to 2), xp.added)
        assertEquals(repo.getAttempt(1)!!.uid, xp.references.first().second)
        assertEquals(repo.getQuiz(10)!!.uid, xp.references.last().second)
    }

    @Test fun `nop 2 lan khong cong XP 2 lan`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository(repo)
        val attempt = repo.newAttempt(2, 0)
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(attempt, now)
        val again = useCase(attempt, now + 5_000) as AppResult.Success

        assertEquals(50, again.data.xpEarned)
        assertEquals(1, xp.added.size)
    }

    @Test fun `nop trang - 0 XP va khong tinh la luot dau`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository(repo)
        val useCase = SubmitQuizUseCase(repo, xp)

        val blank = useCase(repo.newAttempt(correctAnswers = 0, wrongAnswers = 0), now) as AppResult.Success
        val real = useCase(repo.newAttempt(correctAnswers = 1, wrongAnswers = 1), now + 1_000) as AppResult.Success

        assertEquals(0, blank.data.xpEarned)
        assertFalse(blank.data.xpPending)
        assertFalse(repo.attempts.getValue(1L).isXpRewarded)
        assertEquals(1, xp.settleCalls) // chỉ lượt trả lời thật cần chốt XP
        assertEquals(50, real.data.xpEarned)                  // lần làm thật vẫn là "lượt đầu"
        assertEquals(listOf(XpSource.QUIZ to 50), xp.added)
    }

    @Test fun `hai lan nop chay cung luc chi cong XP 1 lan`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository(repo)
        val attempt = repo.newAttempt(2, 0)
        repo.staleReads = true                                // lần nộp thứ 2 đọc được trạng thái cũ (chưa nộp)
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(attempt, now)
        val second = useCase(attempt, now + 5_000) as AppResult.Success

        assertEquals(50, second.data.xpEarned)
        assertEquals(1, xp.added.size)
    }

    @Test fun zeroGrantIsSavedAndNeverReplacedByExpectedXp() = runBlocking {
        val game = FakeGameRepository(GameMode.STANDARD, 40)
        val xp = FakeGamificationRepository(game).apply { nextResult = AppResult.Success(0) }
        val attempt = game.newAttempt(3, 1)
        val useCase = SubmitQuizUseCase(game, xp)
        val first = (useCase(attempt, now) as AppResult.Success).data
        assertEquals(0, first.xpEarned)
        assertFalse(first.xpPending)
        assertEquals(0, game.attempts.getValue(attempt).xpEarned)
        assertEquals(0, (useCase(attempt, now + 86_400_000) as AppResult.Success).data.xpEarned)
        assertEquals(1, xp.settleCalls)
    }

    @Test fun xpFailureKeepsScoreAndRetryUsesOriginalFirstAttempt() = runBlocking {
        val game = FakeGameRepository(GameMode.STANDARD, 40)
        val xp = FakeGamificationRepository(game).apply { nextResult = AppResult.Error("UNKNOWN", "SQLite failure") }
        val attempt = game.newAttempt(3, 1)
        val failed = (SubmitQuizUseCase(game, xp)(attempt, now) as AppResult.Success).data
        assertEquals(60.0, failed.score, 0.0)
        assertEquals(0, failed.xpEarned)
        assertTrue(failed.xpPending)
        val pending = game.attempts.getValue(attempt)
        assertEquals(AttemptStatus.DONE, pending.status)
        assertTrue(pending.isXpRewarded)
        assertNull(pending.xpEarned)
        val retried = (SubmitQuizUseCase(game, xp)(attempt, now + 86_400_000) as AppResult.Success).data
        assertEquals(40, retried.xpEarned)
        assertFalse(retried.xpPending)
        assertEquals(now, game.attempts.getValue(attempt).completedAt)
        assertEquals(listOf(XpSource.QUIZ to 40), xp.added)
        assertEquals(pending.uid, xp.references.single().second)
    }

    @Test fun practiceRetryStillUsesCorrectAnswerReward() = runBlocking {
        val game = FakeGameRepository(GameMode.PRACTICE, 0)
        val xp = FakeGamificationRepository(game).apply { nextResult = AppResult.Error("UNKNOWN", "failure") }
        val attempt = game.newAttempt(4, 2)
        val useCase = SubmitQuizUseCase(game, xp)
        assertTrue((useCase(attempt, now) as AppResult.Success).data.xpPending)
        assertEquals(20, (useCase(attempt, now + 1) as AppResult.Success).data.xpEarned)
        assertEquals(listOf(XpSource.PRACTICE to 20), xp.added)
    }

    @Test fun savedPendingAttemptCanResumeAfterUseCaseIsRecreated() = runBlocking {
        val game = FakeGameRepository(GameMode.EXAM, 50)
        val xp = FakeGamificationRepository(game)
        val id = game.newAttempt(2, 0)
        game.attempts[id] = game.attempts.getValue(id).copy(
            status = AttemptStatus.DONE, score = 40.0, isXpRewarded = true, completedAt = now
        )
        val result = (SubmitQuizUseCase(game, xp)(id, now + 1) as AppResult.Success).data
        assertEquals(50, result.xpEarned)
        assertFalse(result.xpPending)
        assertEquals(40.0, result.score, 0.0)
    }

    @Test fun saveFailureDoesNotRequestXp() = runBlocking {
        val game = FakeGameRepository(GameMode.STANDARD, 40).apply { failSubmit = true }
        val xp = FakeGamificationRepository(game)
        val id = game.newAttempt(2, 0)
        assertTrue(SubmitQuizUseCase(game, xp)(id, now) is AppResult.Error)
        assertEquals(0, xp.settleCalls)
        assertEquals(AttemptStatus.IN_PROGRESS, game.attempts.getValue(id).status)
    }

    @Test fun cancellationDoesNotBecomeCompletedZeroXp() = runBlocking {
        val game = FakeGameRepository(GameMode.STANDARD, 40)
        val xp = FakeGamificationRepository(game).apply { cancel = true }
        val id = game.newAttempt(2, 0)
        try {
            SubmitQuizUseCase(game, xp)(id, now)
            fail("Expected cancellation")
        } catch (expected: kotlinx.coroutines.CancellationException) {
            assertNull(game.attempts.getValue(id).xpEarned)
            assertEquals(AttemptStatus.DONE, game.attempts.getValue(id).status)
        }
    }

    @Test fun practiceWithNoCorrectAnswersSettlesZero() = runBlocking {
        val game = FakeGameRepository(GameMode.PRACTICE, 0)
        val xp = FakeGamificationRepository(game)
        val id = game.newAttempt(0, 2)
        val result = (SubmitQuizUseCase(game, xp)(id, now) as AppResult.Success).data
        assertEquals(0, result.xpEarned)
        assertFalse(result.xpPending)
        assertEquals(0, game.attempts.getValue(id).xpEarned)
    }

    @Test fun blankRetakeDoesNotAwardOrConsumeDailyRetakeXp() = runBlocking {
        val repo = FakeGameRepository(GameMode.STANDARD, xpReward = 40)
        val xp = FakeGamificationRepository(repo)
        val useCase = SubmitQuizUseCase(repo, xp)
        useCase(repo.newAttempt(1, 0), now)
        val blank = (useCase(repo.newAttempt(0, 0), now + 1) as AppResult.Success).data
        assertEquals(0, blank.xpEarned)
        assertFalse(blank.xpPending)
        assertEquals(1, xp.settleCalls)
        val real = (useCase(repo.newAttempt(1, 0), now + 2) as AppResult.Success).data
        assertEquals(2, real.xpEarned)
        assertEquals(listOf(XpSource.QUIZ to 40, XpSource.RETAKE to 2), xp.added)
    }

    // ── Repository giả ───────────────────────────────────────────────────

    private class FakeGamificationRepository(private val game: FakeGameRepository) : IGamificationRepository {
        val added = mutableListOf<Pair<String, Int>>()
        val references = mutableListOf<Pair<String, String>>()
        var nextResult: AppResult<Int>? = null
        var settleCalls = 0
        var cancel = false
        private val rewardedRetakes = mutableSetOf<String>()

        override suspend fun settleAttemptXp(attemptLocalId: Long, sourceType: String, xpAmount: Int): AppResult<Int> {
            settleCalls++
            if (cancel) throw kotlinx.coroutines.CancellationException("cancel test")
            val attempt = game.attempts.getValue(attemptLocalId)
            assertEquals(AttemptStatus.DONE, attempt.status)
            assertNull(attempt.xpEarned) // UseCase phải lưu bài với XP chưa chốt.
            val ref = if (sourceType == XpSource.RETAKE) game.getQuiz(attempt.quizLocalId)!!.uid else attempt.uid
            val forced = nextResult.also { nextResult = null }
            val result = forced ?: AppResult.Success(
                if (sourceType == XpSource.RETAKE && ref in rewardedRetakes) 0 else xpAmount
            )
            if (result is AppResult.Success) {
                if (result.data > 0) {
                    added += sourceType to result.data
                    references += sourceType to ref
                    if (sourceType == XpSource.RETAKE) rewardedRetakes += ref
                }
                game.attempts[attemptLocalId] = attempt.copy(xpEarned = result.data, rowVersion = attempt.rowVersion + 1)
            }
            return result
        }
        override suspend fun addXp(sourceType: String, sourceRefUid: String, xpAmount: Int): AppResult<Int> =
            error("Nộp bài phải dùng transaction settleAttemptXp")
        override suspend fun hasXpToday(sourceType: String, sourceRefUid: String) = false
        override fun observeXpStatus() = flowOf<com.aistudymentor.data.remote.dto.gamification.XpStatusDto?>(null)
        override fun observeRewards() = flowOf(emptyList<com.aistudymentor.data.remote.dto.config.LevelRewardDto>())
        override fun observeUserRewards() = flowOf(emptyList<com.aistudymentor.data.remote.dto.record.UserRewardDto>())
        override suspend fun claimReward(rewardId: Long): AppResult<com.aistudymentor.data.remote.dto.record.UserRewardDto> = error("không dùng")
        override suspend fun getLeaderboard(): AppResult<com.aistudymentor.data.remote.dto.gamification.LeaderboardDto> = error("không dùng")
    }

    /** 1 game, 1 màn, các câu 20 điểm. */
    private class FakeGameRepository(mode: String, xpReward: Int) : IGameRepository {
        private val game = GameEntity(localId = 1, gameMode = mode, topic = "Test", createdAt = 0)
        private val quiz = QuizEntity(
            localId = 10, gameLocalId = 1, totalPoints = 200.0,
            difficultyQuizzes = Difficulty.MEDIUM, xpReward = xpReward, createdAt = 0
        )
        private val questions = mutableListOf<QuestionEntity>()
        val attempts = linkedMapOf<Long, QuizAttemptEntity>()
        var failSubmit = false
        private val answers = mutableListOf<QuizAnswerEntity>()

        /** Tạo lượt IN_PROGRESS với số câu đúng / sai cho trước; trả `local_id`. */
        fun newAttempt(correctAnswers: Int, wrongAnswers: Int): Long {
            val id = (attempts.size + 1).toLong()
            attempts[id] = QuizAttemptEntity(localId = id, quizLocalId = quiz.localId, status = AttemptStatus.IN_PROGRESS, startedAt = 0)
            repeat(correctAnswers + wrongAnswers) { i ->
                val questionId = 100L + i
                if (questions.none { it.localId == questionId }) {
                    questions += QuestionEntity(
                        localId = questionId, quizLocalId = quiz.localId, questionText = "Q$i",
                        questionType = QuestionType.SHORT_ANSWER, correctAnswer = "x",
                        difficultyQuestions = Difficulty.MEDIUM, points = 20.0, position = i + 1
                    )
                }
                val ok = i < correctAnswers
                answers += QuizAnswerEntity(
                    attemptLocalId = id, questionLocalId = questionId, selectedAnswer = "a",
                    isCorrect = ok, pointsEarned = if (ok) 20.0 else 0.0
                )
            }
            return id
        }

        /** Giả lập 2 lần nộp chạy song song: `getAttempt` trả bản lúc chưa nộp. */
        var staleReads = false
        private val firstSeen = mutableMapOf<Long, QuizAttemptEntity>()

        override suspend fun getAttempt(attemptLocalId: Long): QuizAttemptEntity? {
            val current = attempts[attemptLocalId] ?: return null
            val first = firstSeen.getOrPut(attemptLocalId) { current }
            return if (staleReads) first else current
        }
        override suspend fun getQuiz(quizLocalId: Long) = quiz.takeIf { it.localId == quizLocalId }
        override suspend fun getGame(gameLocalId: Long) = game.takeIf { it.localId == gameLocalId }
        override suspend fun getQuestions(quizLocalId: Long) = questions.toList()
        override suspend fun getAnswers(attemptLocalId: Long) = answers.filter { it.attemptLocalId == attemptLocalId }

        override suspend fun hasDoneAttempt(quizLocalId: Long, exceptAttemptLocalId: Long) =
            attempts.values.any { it.status == AttemptStatus.DONE && it.localId != exceptAttemptLocalId }

        override suspend fun hasRewardedAttempt(quizLocalId: Long, exceptAttemptLocalId: Long) =
            attempts.values.any { it.status == AttemptStatus.DONE && it.isXpRewarded && it.localId != exceptAttemptLocalId }

        override suspend fun countRetakeXpSince(quizLocalId: Long, fromMillis: Long) =
            attempts.values.count {
                it.status == AttemptStatus.DONE && !it.isXpRewarded && (it.xpEarned ?: 0) > 0 && (it.completedAt ?: 0) >= fromMillis
            }

        override suspend fun submitAttempt(
            attemptLocalId: Long, score: Double, isXpRewarded: Boolean, xpEarned: Int?, completedAt: Long
        ): AppResult<QuizAttemptEntity> {
            if (failSubmit) return AppResult.Error("UNKNOWN", "save failure")
            val old = attempts.getValue(attemptLocalId)
            if (old.status == AttemptStatus.DONE) return AppResult.Success(old)
            val done = old.copy(
                status = AttemptStatus.DONE, score = score, isXpRewarded = isXpRewarded,
                xpEarned = xpEarned, completedAt = completedAt, rowVersion = old.rowVersion + 1
            )
            attempts[attemptLocalId] = done
            return AppResult.Success(done)
        }

        // Không dùng trong test này
        override fun observeQuizStats(): Flow<List<QuizStatsRow>> = flowOf(emptyList())
        override fun observeQuizStatsOfGame(gameLocalId: Long): Flow<List<QuizStatsRow>> = flowOf(emptyList())
        override suspend fun getGameOfQuiz(quizLocalId: Long) = game
        override suspend fun getQuizzes(gameLocalId: Long) = listOf(quiz)
        override suspend fun getPracticeSource(conversationLocalId: Long): PracticeSource? = null
        override suspend fun saveBundle(game: GameEntity, stages: List<NewStage>): AppResult<SavedGame> = error("không dùng")
        override suspend fun deleteGame(gameLocalId: Long): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun findInProgressAttempt(quizLocalId: Long): QuizAttemptEntity? = null
        override suspend fun startAttempt(quizLocalId: Long): QuizAttemptEntity = error("không dùng")
        override suspend fun saveAnswer(answer: QuizAnswerEntity) = Unit
        override suspend fun setNeedRemember(attemptLocalId: Long, questionLocalId: Long, value: Boolean) = AppResult.Success(Unit)
        override fun observeAttemptDetail(attemptLocalId: Long): Flow<AttemptDetail?> = flowOf(null)
    }
}
