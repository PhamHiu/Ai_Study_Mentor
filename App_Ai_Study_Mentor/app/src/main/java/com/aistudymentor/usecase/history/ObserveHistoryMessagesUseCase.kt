package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository

import javax.inject.Inject

class ObserveHistoryMessagesUseCase @Inject constructor(private val repository: IHistoryRepository) {
    operator fun invoke(localId: Long) = repository.observeMessages(localId)
}
