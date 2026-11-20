package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.data.repository.IAchievementRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetAchievementsUseCase @Inject constructor(private val repository: IAchievementRepository) {
    operator fun invoke(): Flow<List<AchievementDto>> = repository.observeAchievements()
}
