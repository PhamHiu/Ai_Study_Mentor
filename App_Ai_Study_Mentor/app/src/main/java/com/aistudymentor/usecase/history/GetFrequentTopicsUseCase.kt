package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository

import javax.inject.Inject

class GetFrequentTopicsUseCase @Inject constructor(private val repository: IHistoryRepository) {
    operator fun invoke(limit: Int = 3) = repository.observeFrequentTopics(limit.coerceIn(1, 20))
}
