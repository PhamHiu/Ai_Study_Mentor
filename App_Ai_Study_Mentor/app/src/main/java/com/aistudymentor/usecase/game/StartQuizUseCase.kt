package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/**
 * Bắt đầu làm 1 màn (06, Mục 5.2): màn đang có lượt dở ⇒ LÀM TIẾP lượt đó (kèm câu đã trả lời);
 * chưa có ⇒ tạo lượt mới `IN_PROGRESS` (sinh `uid`). Lượt dở chưa vào Outbox — chỉ backup khi nộp.
 */
class StartQuizUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(quizLocalId: Long): AppResult<StartedQuiz> = try {
        val existing = gameRepository.findInProgressAttempt(quizLocalId)
        if (existing != null) {
            AppResult.Success(StartedQuiz(existing, gameRepository.getAnswers(existing.localId), resumed = true))
        } else {
            AppResult.Success(StartedQuiz(gameRepository.startAttempt(quizLocalId), emptyList(), resumed = false))
        }
    } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
        AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không bắt đầu được bài làm, vui lòng thử lại")
    }
}
