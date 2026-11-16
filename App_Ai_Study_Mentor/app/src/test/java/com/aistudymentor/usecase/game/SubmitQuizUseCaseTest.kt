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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Test luật cộng XP khi nộp bài — UseCase THẬT + Repository GIẢ trong bộ nhớ (06, Mục 10 bước 12; chữ L, D của SOLID).
 */
class SubmitQuizUseCaseTest {

    private val now = 1_800_000_000_000L   // mốc cố định cho test

    @Test fun `luot dau STANDARD - cong xp_reward cua man`() = runBlocking {
        val repo = FakeGameRepository(GameMode.STANDARD, xpReward = 40)
        val xp = FakeGamificationRepository()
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
        val xp = FakeGamificationRepository()
        val attempt = repo.newAttempt(correctAnswers = 4, wrongAnswers = 2)

        val result = SubmitQuizUseCase(repo, xp)(attempt, now) as AppResult.Success

        assertEquals(20, result.data.xpEarned)
        assertEquals(listOf(XpSource.PRACTICE to 20), xp.added)
    }

    @Test fun `lam lai - 2 XP, toi da 1 lan moi ngay`() = runBlocking {
        val repo = FakeGameRepository(GameMode.STANDARD, xpReward = 20)
        val xp = FakeGamificationRepository()
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(repo.newAttempt(correctAnswers = 1, wrongAnswers = 0), now)            // lượt đầu: 20
        val retake1 = useCase(repo.newAttempt(1, 0), now + 1_000) as AppResult.Success  // làm lại: 2
        val retake2 = useCase(repo.newAttempt(1, 0), now + 2_000) as AppResult.Success  // làm lại lần 2 cùng ngày: 0

        assertEquals(2, retake1.data.xpEarned)
        assertEquals(0, retake2.data.xpEarned)
        assertEquals(listOf(XpSource.QUIZ to 20, XpSource.RETAKE to 2), xp.added)
    }

    @Test fun `nop 2 lan khong cong XP 2 lan`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository()
        val attempt = repo.newAttempt(2, 0)
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(attempt, now)
        val again = useCase(attempt, now + 5_000) as AppResult.Success

        assertEquals(50, again.data.xpEarned)
        assertEquals(1, xp.added.size)
    }

    @Test fun `nop trang - 0 XP va khong tinh la luot dau`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository()
        val useCase = SubmitQuizUseCase(repo, xp)

        val blank = useCase(repo.newAttempt(correctAnswers = 0, wrongAnswers = 0), now) as AppResult.Success
        val real = useCase(repo.newAttempt(correctAnswers = 1, wrongAnswers = 1), now + 1_000) as AppResult.Success

        assertEquals(0, blank.data.xpEarned)
        assertEquals(50, real.data.xpEarned)                  // lần làm thật vẫn là "lượt đầu"
        assertEquals(listOf(XpSource.QUIZ to 50), xp.added)
    }

    @Test fun `hai lan nop chay cung luc chi cong XP 1 lan`() = runBlocking {
        val repo = FakeGameRepository(GameMode.EXAM, xpReward = 50)
        val xp = FakeGamificationRepository()
        val attempt = repo.newAttempt(2, 0)
        repo.staleReads = true                                // lần nộp thứ 2 đọc được trạng thái cũ (chưa nộp)
        val useCase = SubmitQuizUseCase(repo, xp)

        useCase(attempt, now)
        val second = useCase(attempt, now + 5_000) as AppResult.Success

        assertEquals(50, second.data.xpEarned)
        assertEquals(1, xp.added.size)
    }

    // ── Repository giả ───────────────────────────────────────────────────

    private class FakeGamificationRepository : IGamificationRepository {
        val added = mutableListOf<Pair<String, Int>>()
        override suspend fun addXp(sourceType: String, sourceRefUid: String, amount: Int): AppResult<Int> {
            added += sourceType to amount
            return AppResult.Success(amount)
        }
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
            attemptLocalId: Long, score: Double, isXpRewarded: Boolean, xpEarned: Int, completedAt: Long
        ): AppResult<QuizAttemptEntity> {
            val current = attempts.getValue(attemptLocalId)
            if (current.status == AttemptStatus.DONE) return AppResult.Success(current)   // giống Repository thật
            val done = current.copy(
                status = AttemptStatus.DONE, score = score, isXpRewarded = isXpRewarded, xpEarned = xpEarned, completedAt = completedAt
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
