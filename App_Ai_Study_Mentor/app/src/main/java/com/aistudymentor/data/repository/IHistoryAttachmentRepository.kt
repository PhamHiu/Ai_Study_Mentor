package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage
import com.aistudymentor.utils.AppResult

interface IHistoryAttachmentRepository {
    /** Chỉ đọc tệp của tin nhắn còn trong Room. thumbnail=true không render trang PDF. */
    suspend fun read(messageUid: String, pageIndex: Int, maxEdge: Int, thumbnail: Boolean): AppResult<HistoryAttachmentPage>
}
