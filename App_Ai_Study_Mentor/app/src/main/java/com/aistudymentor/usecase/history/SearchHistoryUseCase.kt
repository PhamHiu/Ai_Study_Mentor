package com.aistudymentor.usecase.history

import com.aistudymentor.data.repository.IHistoryRepository

import javax.inject.Inject

class SearchHistoryUseCase @Inject constructor(private val repository: IHistoryRepository) {
    operator fun invoke(query: String = "", subject: String? = null) =
        repository.searchHistory(query.trim(), subject?.trim()?.takeIf { it.isNotEmpty() })
}
