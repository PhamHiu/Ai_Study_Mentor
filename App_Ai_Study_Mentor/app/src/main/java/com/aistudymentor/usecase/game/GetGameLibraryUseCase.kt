package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Thư viện game (F21, F22; prototype "Danh sách game"): mọi game, mới tạo trước, kèm tiến độ từng màn.
 * Đọc từ Room ⇒ xem và chơi được khi offline; tự cập nhật khi tạo game / nộp bài.
 */
class GetGameLibraryUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    operator fun invoke(): Flow<List<GameCard>> =
        gameRepository.observeQuizStats().map { it.toGameCards() }
}
