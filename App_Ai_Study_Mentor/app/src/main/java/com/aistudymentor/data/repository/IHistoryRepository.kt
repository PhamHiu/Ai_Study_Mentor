package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/** Lịch sử / bookmark đọc từ Room, dùng được offline (06, Mục 5.1; F16–F20). Chủ: D. */
interface IHistoryRepository {

    /**
     * Mỗi phần tử là một hội thoại; query tìm trong tiêu đề và nội dung tin nhắn (LIKE của MVP).
     * summary trả về văn bản, không có vector/cờ khóa tên; messageCount đếm mọi tin nhắn.
     * hasBookmark chỉ xét bookmark của tin nhắn AI, dùng lọc tab Đã đánh dấu.
     * Chuỗi rỗng = tất cả; subject null = mọi môn. query được hiểu là chữ, không phải wildcard SQL.
     * Kết quả không lặp hội thoại, sắp updatedAt giảm dần rồi localId giảm dần.
     */
    fun searchHistory(query: String = "", subject: String? = null): Flow<List<HistoryItemDto>>

    /** Mở lại hội thoại cục bộ; null nếu đã bị xóa. uid dùng cộng XP tại ReviewConversationUseCase. */
    fun observeConversation(conversationLocalId: Long): Flow<HistoryItemDto?>

    /** Đọc lại hội thoại offline trong History; không tạo tin nhắn hay gọi AI của B. */
    fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>>

    /** Chỉ câu trả lời AI có bookmark = true, mới nhất trước; vẫn xem được khi mất mạng. */
    fun observeBookmarks(): Flow<List<MessageEntity>>

    /**
     * Đảo bookmark của một tin nhắn AI theo UUID; trả trạng thái mới.
     * Ghi message (rowVersion + 1) và Outbox message trong cùng transaction, rồi hẹn đồng bộ.
     * Không có tin nhắn trả NO_DATA; tin nhắn không phải AI trả VALIDATION_ERROR.
     */
    suspend fun toggleBookmark(messageUid: String): AppResult<Boolean>

    /** Đếm câu hỏi user theo môn, giảm dần theo số lượng; không bỏ nhóm subject null. */
    fun observeSubjectCounts(): Flow<List<SubjectCountDto>>

    /**
     * Gợi ý chủ đề nên ôn cho History/Home: MVP dùng title/summary của hội thoại làm nhãn chủ đề,
     * xếp questionCount giảm dần, rồi updatedAt/localId giảm dần; tối đa limit phần tử (limit > 0).
     * Chỉ đọc dữ liệu đã lưu, không gọi AI và không tự cộng XP khi chỉ hiển thị gợi ý.
     */
    fun observeFrequentTopics(limit: Int = 5): Flow<List<HistoryItemDto>>
}
