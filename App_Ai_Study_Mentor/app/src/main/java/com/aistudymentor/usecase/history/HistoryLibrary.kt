package com.aistudymentor.usecase.history

import com.aistudymentor.data.remote.dto.history.HistoryItemDto

/** key rỗng là nhóm chưa có môn; null chỉ dùng trên UI cho bộ lọc Tất cả. */
data class HistorySubject(val key: String, val conversationCount: Int)
data class HistoryLibrary(val items: List<HistoryItemDto>, val subjects: List<HistorySubject>)
