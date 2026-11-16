package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Xóa 1 game (Standard / Exam / Luyện tập) khỏi thư viện cùng toàn bộ màn, câu hỏi và bài đã làm của game đó.
 * XP đã nhận được giữ nguyên. Chạy được khi offline: máy xóa ngay, dấu xóa nằm trong Outbox chờ gửi ⇒ server xóa mềm ở lần đồng bộ tới. Không hoàn tác được ⇒ màn hình phải hỏi lại trước khi gọi.
 */
class DeleteGameUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    suspend operator fun invoke(gameLocalId: Long): AppResult<Unit> = gameRepository.deleteGame(gameLocalId)
}
