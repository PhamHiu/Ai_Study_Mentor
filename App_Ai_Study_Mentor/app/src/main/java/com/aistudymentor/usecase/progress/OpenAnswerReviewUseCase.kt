package com.aistudymentor.usecase.progress

import com.aistudymentor.data.repository.IAnswerReviewRepository
import javax.inject.Inject

class OpenAnswerReviewUseCase @Inject constructor(private val repository: IAnswerReviewRepository) {
    suspend operator fun invoke(conversationId: Long, openedAt: Long) = repository.open(conversationId, openedAt)
}
