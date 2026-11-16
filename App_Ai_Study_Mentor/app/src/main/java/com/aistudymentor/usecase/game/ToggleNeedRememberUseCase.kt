package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Bật / tắt "Cần ghi nhớ" cho 1 câu (F23 — `quiz_answers.need_remember`), dùng ở màn Làm bài và màn Kết quả.
 * Lượt đã nộp ⇒ Repository tăng `row_version` và xếp lại Outbox để backup bản mới.
 */
class ToggleNeedRememberUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(attemptLocalId: Long, questionLocalId: Long, value: Boolean): AppResult<Unit> =
        gameRepository.setNeedRemember(attemptLocalId, questionLocalId, value)
}
