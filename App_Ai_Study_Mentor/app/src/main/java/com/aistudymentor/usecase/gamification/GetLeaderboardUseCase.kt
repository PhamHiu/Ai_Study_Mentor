package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/** F37 — bảng xếp hạng tuần: top 50 + hạng của tôi (`GET /leaderboard`, cần mạng, không lưu Room — 06 Mục 7.1). */
class GetLeaderboardUseCase @Inject constructor(private val repository: IGamificationRepository) {
    suspend operator fun invoke(): AppResult<LeaderboardDto> = repository.getLeaderboard()
}
