package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** Đọc 1 màn + câu hỏi để làm bài (F24–F27). Đọc từ Room ⇒ làm được khi offline. */
class GetQuizUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(quizLocalId: Long): AppResult<QuizContent> {
        val quiz = gameRepository.getQuiz(quizLocalId) ?: return notFound()
        val game = gameRepository.getGame(quiz.gameLocalId) ?: return notFound()
        val questions = gameRepository.getQuestions(quizLocalId)
        if (questions.isEmpty()) return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Màn này chưa có câu hỏi")
        val quizzes = gameRepository.getQuizzes(game.localId)
        return AppResult.Success(
            QuizContent(
                game = game, quiz = quiz, questions = questions,
                stageIndex = quizzes.indexOfFirst { it.localId == quizLocalId }.coerceAtLeast(0),
                stageCount = quizzes.size.coerceAtLeast(1)
            )
        )
    }

    private fun notFound() = AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy bài làm")
}
