package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IRewardThemeRepository
import com.aistudymentor.utils.RewardTheme
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetEquippedThemeUseCase @Inject constructor(private val repository: IRewardThemeRepository) {
    operator fun invoke(): Flow<RewardTheme> = repository.observeTheme()
}
