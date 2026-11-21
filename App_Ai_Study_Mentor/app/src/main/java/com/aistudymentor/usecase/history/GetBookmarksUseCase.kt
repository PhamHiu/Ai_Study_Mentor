package com.aistudymentor.usecase.history

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.IHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import javax.inject.Inject

/** Câu trả lời đã lưu; [query] khác rỗng ⇒ chỉ giữ câu có nội dung chứa từ khóa (không phân biệt hoa thường). */
class GetBookmarksUseCase @Inject constructor(private val repository: IHistoryRepository) {
    operator fun invoke(query: String = ""): Flow<List<MessageEntity>> {
        val keyword = query.trim()
        return repository.observeBookmarks().map { rows ->
            if (keyword.isEmpty()) rows else rows.filter { it.content.contains(keyword, ignoreCase = true) }
        }
    }
}
