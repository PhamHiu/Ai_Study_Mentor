package com.aistudymentor.usecase.feedback

import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.repository.IFeedbackRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** [Bước 7 — UseCase] Trả `Flow` phản hồi của tôi từ Room (06, Mục 5.2). */
class GetMyFeedbackUseCase @Inject constructor(
    private val feedbackRepository: IFeedbackRepository
) {
    operator fun invoke(): Flow<List<FeedbackEntity>> = feedbackRepository.observeMine()
}
