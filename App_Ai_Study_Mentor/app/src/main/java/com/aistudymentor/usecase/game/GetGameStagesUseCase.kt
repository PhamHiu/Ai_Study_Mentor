package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IGameRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Các màn của 1 game (prototype "Bản đồ 3 màn"): điểm cao nhất, số câu đúng, XP đã nhận, màn đang làm dở.
 * Phát `null` nếu game không còn.
 */
class GetGameStagesUseCase @Inject constructor(
    private val gameRepository: IGameRepository
) {
    operator fun invoke(gameLocalId: Long): Flow<GameCard?> =
        gameRepository.observeQuizStatsOfGame(gameLocalId).map { it.toGameCards().firstOrNull() }
}
