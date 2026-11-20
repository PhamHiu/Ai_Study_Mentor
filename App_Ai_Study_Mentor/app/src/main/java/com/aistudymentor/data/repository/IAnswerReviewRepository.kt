package com.aistudymentor.data.repository

import com.aistudymentor.utils.AnswerReviewSlice
import kotlinx.coroutines.flow.StateFlow

data class AnswerReviewContext(val ownerUid: String, val messageUids: Set<String>)

/** F31: chỉ đọc lại câu trả lời đã tồn tại khi mở màn; không cộng XP. */
interface IAnswerReviewRepository {
    suspend fun open(conversationId: Long, openedAt: Long): AnswerReviewContext?
    /** Xếp ghi trong scope ứng dụng để không mất lần flush khi pop Fragment. */
    fun enqueue(ownerUid: String, slice: AnswerReviewSlice)
    /** Có checkpoint chưa ghi được: app thử lại, UI báo để không giả là đã lưu. */
    val saveFailed: StateFlow<Boolean>
}
