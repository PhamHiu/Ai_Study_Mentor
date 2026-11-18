package com.aistudymentor.usecase.game

import com.aistudymentor.data.local.dao.QuizStatsRow
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.repository.AttemptDetail
import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.data.repository.NewStage
import com.aistudymentor.data.repository.PracticeSource
import com.aistudymentor.data.repository.SavedGame
import com.aistudymentor.utils.AppConstants.AttemptStatus
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Luật trả lời được giữ ở UseCase, không chỉ ở màn hình. */
class AnswerQuestionUseCaseTest {

    private val start = 1_800_000_000_000L

    @Test fun `standard - moi cau chi tra loi 1 lan`() = runBlocking {
        val repo = FakeRepo(timeLimitMinutes = null)
        val useCase = AnswerQuestionUseCase(repo)
        assertTrue(useCase(1, repo.question, "B", start + 1_000) is AppResult.Success)
        assertTrue(useCase(1, repo.question, "A", start + 2_000) is AppResult.Error)   // không đổi được sau khi lộ đáp án
        assertEquals("B", repo.answers.single().selectedAnswer)
    }

    @Test fun `exam - sua duoc trong gio, qua gio thi tu choi`() = runBlocking {
        val repo = FakeRepo(timeLimitMinutes = 10)
        val useCase = AnswerQuestionUseCase(repo)
        assertTrue(useCase(1, repo.question, "B", start + 60_000) is AppResult.Success)
        assertTrue(useCase(1, repo.question, "A", start + 9 * 60_000) is AppResult.Success)
        val late = useCase(1, repo.question, "C", start + 11 * 60_000)
        assertEquals(AnswerQuestionUseCase.MSG_TIME_UP, (late as AppResult.Error).message)
        assertEquals("A", repo.answers.single().selectedAnswer)
    }

    @Test fun `tu choi cau khong thuoc bai dang lam`() = runBlocking {
        val repo = FakeRepo(timeLimitMinutes = null)
        val other = repo.question.copy(localId = 999, quizLocalId = 77)
        assertTrue(AnswerQuestionUseCase(repo)(1, other, "A", start) is AppResult.Error)
    }

    private inner class FakeRepo(timeLimitMinutes: Int?) : IGameRepository {
        private val game = GameEntity(localId = 1, gameMode = GameMode.STANDARD, topic = "Test", createdAt = 0)
        private val quiz = QuizEntity(
            localId = 10, gameLocalId = 1, totalPoints = 10.0, timeLimitMinutes = timeLimitMinutes,
            difficultyQuizzes = Difficulty.EASY, xpReward = 20, createdAt = 0
        )
        val question = QuestionEntity(
            localId = 100, quizLocalId = 10, questionText = "Q", questionType = QuestionType.MULTIPLE_CHOICE,
            optionA = "1", optionB = "2", optionC = "3", optionD = "4", correctAnswer = "B",
            difficultyQuestions = Difficulty.EASY, points = 10.0, position = 1
        )
        private val attempt = QuizAttemptEntity(localId = 1, quizLocalId = 10, status = AttemptStatus.IN_PROGRESS, startedAt = start)
        val answers = mutableListOf<QuizAnswerEntity>()

        override suspend fun getAttempt(attemptLocalId: Long) = attempt.takeIf { it.localId == attemptLocalId }
        override suspend fun getQuiz(quizLocalId: Long) = quiz.takeIf { it.localId == quizLocalId }
        override suspend fun getAnswers(attemptLocalId: Long) = answers.filter { it.attemptLocalId == attemptLocalId }
        override suspend fun saveAnswer(answer: QuizAnswerEntity) {
            answers.removeAll { it.attemptLocalId == answer.attemptLocalId && it.questionLocalId == answer.questionLocalId }
            answers += answer
        }

        // Không dùng trong test này
        override suspend fun getGame(gameLocalId: Long) = game
        override suspend fun getQuestions(quizLocalId: Long) = listOf(question)
        override suspend fun hasDoneAttempt(quizLocalId: Long, exceptAttemptLocalId: Long) = false
        override suspend fun hasRewardedAttempt(quizLocalId: Long, exceptAttemptLocalId: Long) = false
        override suspend fun countRetakeXpSince(quizLocalId: Long, fromMillis: Long) = 0
        override suspend fun submitAttempt(
            attemptLocalId: Long, score: Double, isXpRewarded: Boolean, xpEarned: Int?, completedAt: Long
        ): AppResult<QuizAttemptEntity> = error("không dùng")
        override fun observeQuizStats(): Flow<List<QuizStatsRow>> = flowOf(emptyList())
        override fun observeQuizStatsOfGame(gameLocalId: Long): Flow<List<QuizStatsRow>> = flowOf(emptyList())
        override suspend fun getGameOfQuiz(quizLocalId: Long) = game
        override suspend fun getQuizzes(gameLocalId: Long) = listOf(quiz)
        override suspend fun getPracticeSource(conversationLocalId: Long): PracticeSource? = null
        override suspend fun saveBundle(game: GameEntity, stages: List<NewStage>): AppResult<SavedGame> = error("không dùng")
        override suspend fun deleteGame(gameLocalId: Long): AppResult<Unit> = AppResult.Success(Unit)
        override suspend fun findInProgressAttempt(quizLocalId: Long): QuizAttemptEntity? = null
        override suspend fun startAttempt(quizLocalId: Long): QuizAttemptEntity = error("không dùng")
        override suspend fun setNeedRemember(attemptLocalId: Long, questionLocalId: Long, value: Boolean) = AppResult.Success(Unit)
        override fun observeAttemptDetail(attemptLocalId: Long): Flow<AttemptDetail?> = flowOf(null)
    }
}
