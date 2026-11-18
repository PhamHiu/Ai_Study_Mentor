package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.data.repository.IGamificationRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetXpStatusUseCase @Inject constructor(private val repository: IGamificationRepository) {
    operator fun invoke(): Flow<XpStatusDto?> = repository.observeXpStatus()
}
