package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.MessageEntity
import kotlinx.coroutines.flow.Flow

/**
 * Dao KHUNG của nhóm hội thoại: `conversations` · `messages` · `conversation_summary` (06, Mục 3). Chủ: B.
 *
 * Đã có sẵn hàm cơ bản (thêm / sửa / tìm theo uid / theo dõi). B thêm truy vấn nghiệp vụ ở khối B;
 * D thêm truy vấn đọc (lịch sử, tiến độ) ở khối D — chỉ THÊM, không sửa hàm có sẵn (09, Mục 2).
 */
@Dao
interface ConversationDao {

    // ── Cơ bản (A tạo) ───────────────────────────────────────────────────

    /** Thêm hội thoại; trả `local_id`. */
    @Insert
    suspend fun insertConversation(conversation: ConversationEntity): Long

    /** Sửa hội thoại (nhớ tăng `rowVersion`). Dùng UPDATE, không REPLACE — tránh CASCADE xóa tin nhắn. */
    @Update
    suspend fun updateConversation(conversation: ConversationEntity)

    @Query("SELECT * FROM conversations WHERE uid = :uid")
    suspend fun findConversationByUid(uid: String): ConversationEntity?

    @Query("SELECT * FROM conversations WHERE local_id = :localId")
    suspend fun getConversation(localId: Long): ConversationEntity?

    /** Danh sách hội thoại, mới cập nhật trước. */
    @Query("SELECT * FROM conversations ORDER BY updated_at DESC")
    fun observeConversations(): Flow<List<ConversationEntity>>

    /** Thêm tin nhắn; trả `local_id`. */
    @Insert
    suspend fun insertMessage(message: MessageEntity): Long

    @Update
    suspend fun updateMessage(message: MessageEntity)

    @Query("SELECT * FROM messages WHERE uid = :uid")
    suspend fun findMessageByUid(uid: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE local_id = :localId")
    suspend fun getMessage(localId: Long): MessageEntity?

    /** Tin nhắn của 1 hội thoại theo thời gian — ChatFragment đọc từ đây (luật A4). */
    @Query("SELECT * FROM messages WHERE conversation_local_id = :conversationLocalId ORDER BY created_at ASC")
    fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>>

    /** Thêm hoặc cập nhật tóm tắt (khóa = conversation_local_id, không có bảng con nên Upsert an toàn). */
    @Upsert
    suspend fun upsertSummary(summary: ConversationSummaryEntity)

    @Query("SELECT * FROM conversation_summary WHERE conversation_local_id = :conversationLocalId")
    suspend fun getSummary(conversationLocalId: Long): ConversationSummaryEntity?

    // ── B: thêm truy vấn ở đây (câu hỏi RECEIVED, tìm câu trùng…) ─────────

    /** Theo dõi 1 hội thoại theo `local_id` để cập nhật tiêu đề, môn học, trạng thái yêu thích. */
    @Query("SELECT * FROM conversations WHERE local_id = :localId")
    fun observeConversation(localId: Long): Flow<ConversationEntity?>

    /** Số tin nhắn đã có trong hội thoại (dùng kiểm tra câu hỏi đầu tiên). */
    @Query("SELECT COUNT(*) FROM messages WHERE conversation_local_id = :conversationLocalId")
    suspend fun countMessages(conversationLocalId: Long): Int

    /** Danh sách tin nhắn của user đang ở trạng thái `RECEIVED` chờ gửi AI (06, Mục 8.2 — Bước 3). */
    @Query("SELECT * FROM messages WHERE sender = 'user' AND request_state = 'RECEIVED' ORDER BY created_at ASC")
    suspend fun getPendingUserMessages(): List<MessageEntity>

    /** Đưa các tin nhắn bị kẹt ở `PROCESSING` (do app tắt giữa chừng) về lại `RECEIVED` (06, Mục 8.2 — Bước 0). */
    @Query("UPDATE messages SET request_state = 'RECEIVED' WHERE sender = 'user' AND request_state = 'PROCESSING' AND created_at < :createdBefore")
    suspend fun resetStuckProcessingMessages(createdBefore: Long)

    /** Đổi trạng thái chờ AI trả lời (`RECEIVED` | `PROCESSING` | `COMPLETED` | `FAILED`). */
    @Query("UPDATE messages SET request_state = :state WHERE local_id = :localId")
    suspend fun updateMessageRequestState(localId: Long, state: String)

    /** Lấy toàn bộ tóm tắt hội thoại để kiểm tra câu hỏi trùng offline (06, Mục 9.2). */
    @Query("SELECT * FROM conversation_summary ORDER BY updated_at DESC")
    suspend fun getAllSummaries(): List<ConversationSummaryEntity>

    /** Xóa hội thoại nháp khi người dùng chọn "Mở hội thoại cũ" ở popup phát hiện trùng (06, Mục 9.2). */
    @Query("DELETE FROM conversations WHERE local_id = :localId")
    suspend fun deleteConversation(localId: Long)

    /** Kiểm tra hội thoại có tin nhắn đã đánh dấu (Bookmark) hay không. */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE conversation_local_id = :conversationLocalId AND bookmark = 1)")
    suspend fun hasBookmarkedMessage(conversationLocalId: Long): Boolean

    /** Lấy tin nhắn trả lời AI mới nhất của 1 hội thoại (phục vụ Semantic Cache >= 85%). */
    @Query("SELECT * FROM messages WHERE conversation_local_id = :conversationLocalId AND sender = 'ai' ORDER BY created_at DESC LIMIT 1")
    suspend fun getLatestAiMessage(conversationLocalId: Long): MessageEntity?

    // ── D: thêm truy vấn đọc ở đây (tìm kiếm, lọc môn, bookmark, thống kê…) ──
}
