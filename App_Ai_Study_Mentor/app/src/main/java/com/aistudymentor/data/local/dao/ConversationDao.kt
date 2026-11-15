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

    // ── D: thêm truy vấn đọc ở đây (tìm kiếm, lọc môn, bookmark, thống kê…) ──
}
