package com.aistudymentor.usecase.progress

import com.aistudymentor.data.repository.IAnswerReviewRepository
import com.aistudymentor.utils.AnswerReviewSlice
import javax.inject.Inject

class RecordAnswerReviewUseCase @Inject constructor(private val repository: IAnswerReviewRepository) {
    operator fun invoke(ownerUid: String, slice: AnswerReviewSlice) = repository.enqueue(ownerUid, slice)
    val saveFailed get() = repository.saveFailed
}
