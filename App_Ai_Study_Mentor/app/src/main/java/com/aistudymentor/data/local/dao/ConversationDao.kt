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

    /** Pull nhận dấu xóa hội thoại (D5): `uid` các tin nhắn con để bỏ dòng Outbox của chúng. */
    @Query("SELECT uid FROM messages WHERE conversation_local_id = :conversationLocalId")
    suspend fun getMessageUids(conversationLocalId: Long): List<String>

    /** Đối chiếu tải lại toàn bộ (11 Mục 3.7). */
    @Query("SELECT uid FROM conversations")
    suspend fun getAllConversationUids(): List<String>

    /** Đối chiếu tải lại toàn bộ (11 Mục 3.7). */
    @Query("SELECT uid FROM messages")
    suspend fun getAllMessageUids(): List<String>

    /** Pull nhận dấu xóa tin nhắn (D5). */
    @Query("DELETE FROM messages WHERE uid = :uid")
    suspend fun deleteMessageByUid(uid: String)

    /** Kiểm tra hội thoại có tin nhắn đã đánh dấu (Bookmark) hay không. */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE conversation_local_id = :conversationLocalId AND bookmark = 1)")
    suspend fun hasBookmarkedMessage(conversationLocalId: Long): Boolean

    /** Lấy tin nhắn trả lời AI mới nhất của 1 hội thoại (phục vụ Semantic Cache >= 85%). */
    @Query("SELECT * FROM messages WHERE conversation_local_id = :conversationLocalId AND sender = 'ai' ORDER BY created_at DESC LIMIT 1")
    suspend fun getLatestAiMessage(conversationLocalId: Long): MessageEntity?

    /**
     * Các câu hỏi đã được AI trả lời (mọi hội thoại, kể cả câu hỏi tiếp), kèm `local_id` câu trả lời liền sau — để chống trùng
     * và tái dùng đáp án. Chỉ đọc, không đổi schema.
     */
    @Query(
        "SELECT u.content AS question, u.conversation_local_id AS conversationLocalId, " +
            "(SELECT a.local_id FROM messages a WHERE a.conversation_local_id = u.conversation_local_id " +
            "AND a.sender = 'ai' AND a.created_at > u.created_at ORDER BY a.created_at ASC LIMIT 1) AS answerLocalId " +
            "FROM messages u WHERE u.sender = 'user' AND u.request_state = 'COMPLETED' " +
            "ORDER BY u.created_at DESC LIMIT :limit"
    )
    suspend fun getAnsweredQuestions(limit: Int): List<AnsweredQuestionRow>

    /** Tên các hội thoại gần đây (mới cập nhật trước) — dùng cá nhân hóa câu trả lời AI; chỉ đọc. */
    @Query("SELECT title FROM conversations WHERE title IS NOT NULL AND title != '' ORDER BY updated_at DESC LIMIT :limit")
    suspend fun getRecentTitles(limit: Int): List<String>

    /**
     * Tên các chủ đề YÊU THÍCH: hội thoại đánh dấu yêu thích hoặc có tin nhắn đã lưu (bookmark), mới cập nhật trước.
     * Dùng cá nhân hóa câu trả lời AI; chỉ đọc.
     */
    @Query(
        "SELECT c.title FROM conversations c WHERE c.title IS NOT NULL AND c.title != '' AND (c.is_favorite = 1 OR EXISTS " +
            "(SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id AND m.bookmark = 1)) " +
            "ORDER BY c.updated_at DESC LIMIT :limit"
    )
    suspend fun getFavoriteTopics(limit: Int): List<String>

    /** Nội dung các câu luyện tập làm SAI gần đây — cho AI biết dạng bài người học hay yếu; chỉ đọc. */
    @Query(
        "SELECT q.question_text FROM quiz_answers a JOIN questions q ON q.local_id = a.question_local_id " +
            "WHERE a.is_correct = 0 ORDER BY a.local_id DESC LIMIT :limit"
    )
    suspend fun getRecentWrongQuestionTexts(limit: Int): List<String>

    /** Giành quyền xử lý câu hỏi: chỉ 1 nơi đổi được RECEIVED/FAILED ⇒ PROCESSING (trả 1), nơi còn lại nhận 0 ⇒ không gọi AI trùng. */
    @Query("UPDATE messages SET request_state = 'PROCESSING' WHERE local_id = :localId AND request_state IN ('RECEIVED','FAILED')")
    suspend fun claimForProcessing(localId: Long): Int

    // ── D: lịch sử · bookmark · thống kê (06, Mục 5.1/6.1) ──
    /** Theo ngày Việt Nam và môn; chỉ đếm câu hỏi user, gồm cả chờ/lỗi AI. */
    @Query("""
        SELECT date(m.created_at / 1000, 'unixepoch', '+7 hours') AS date,
               c.subject, COUNT(*) AS questionCount
        FROM messages m JOIN conversations c ON c.local_id = m.conversation_local_id
        WHERE m.sender = 'user'
          AND (:fromMillis IS NULL OR m.created_at >= :fromMillis)
          AND (:untilMillis IS NULL OR m.created_at < :untilMillis)
        GROUP BY date(m.created_at / 1000, 'unixepoch', '+7 hours'), c.subject
        ORDER BY date
    """)
    suspend fun getProgressQuestions(fromMillis: Long?, untilMillis: Long?): List<ProgressQuestionRow>

    @Query("""
        SELECT c.local_id AS localId, c.uid, c.title, c.subject, s.summary,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'user') AS questionCount,
               c.created_at AS createdAt, c.updated_at AS updatedAt,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id) AS messageCount,
               EXISTS(SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'ai' AND m.bookmark = 1) AS hasBookmark,
               c.is_favorite AS isFavorite
        FROM conversations c LEFT JOIN conversation_summary s ON s.conversation_local_id = c.local_id
        WHERE (:subject IS NULL OR c.subject = :subject)
          AND (:pattern = '' OR c.title LIKE :pattern ESCAPE '\' OR EXISTS(
              SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id
              AND m.content LIKE :pattern ESCAPE '\'
          ))
        ORDER BY c.updated_at DESC, c.local_id DESC
    """)
    fun searchHistory(pattern: String, subject: String?): Flow<List<HistoryRow>>

    @Query("""
        SELECT c.local_id AS localId, c.uid, c.title, c.subject, s.summary,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'user') AS questionCount,
               c.created_at AS createdAt, c.updated_at AS updatedAt,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id) AS messageCount,
               EXISTS(SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'ai' AND m.bookmark = 1) AS hasBookmark,
               c.is_favorite AS isFavorite
        FROM conversations c LEFT JOIN conversation_summary s ON s.conversation_local_id = c.local_id
        WHERE c.local_id = :localId
    """)
    fun observeHistoryConversation(localId: Long): Flow<HistoryRow?>

    @Query("""
        SELECT c.local_id AS localId, c.uid, c.title, c.subject, s.summary,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'user') AS questionCount,
               c.created_at AS createdAt, c.updated_at AS updatedAt,
               (SELECT COUNT(*) FROM messages m WHERE m.conversation_local_id = c.local_id) AS messageCount,
               EXISTS(SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'ai' AND m.bookmark = 1) AS hasBookmark,
               c.is_favorite AS isFavorite
        FROM conversations c LEFT JOIN conversation_summary s ON s.conversation_local_id = c.local_id
        WHERE EXISTS(SELECT 1 FROM messages m WHERE m.conversation_local_id = c.local_id AND m.sender = 'user')
        ORDER BY questionCount DESC, c.updated_at DESC, c.local_id DESC LIMIT :limit
    """)
    fun observeFrequentTopics(limit: Int): Flow<List<HistoryRow>>

    @Query("SELECT * FROM messages WHERE sender = 'ai' AND bookmark = 1 ORDER BY created_at DESC, local_id DESC")
    fun observeBookmarkedAnswers(): Flow<List<MessageEntity>>

    @Query("""
        SELECT c.subject AS subject, COUNT(*) AS questionCount
        FROM conversations c JOIN messages m ON m.conversation_local_id = c.local_id
        WHERE m.sender = 'user' GROUP BY c.subject ORDER BY questionCount DESC, c.subject ASC
    """)
    fun observeHistorySubjects(): Flow<List<com.aistudymentor.data.remote.dto.history.SubjectCountDto>>

    @Query("SELECT * FROM messages WHERE conversation_local_id = :localId ORDER BY created_at, local_id")
    fun observeReviewMessages(localId: Long): Flow<List<MessageEntity>>

    /** F31: nguồn câu trả lời cũ; khoảng đọc được lưu trong file JSON riêng. */
    @Query("SELECT * FROM messages WHERE conversation_local_id = :conversationId AND sender = 'ai' AND created_at < :openedAt ORDER BY created_at, local_id")
    suspend fun savedAnswersForReview(conversationId: Long, openedAt: Long): List<MessageEntity>

    /** F36: môn của câu trả lời AI gốc đã ghi XP; không tính câu chờ/lỗi/improve hay nhóm chưa rõ môn. */
    @Query("""
        SELECT DISTINCT c.subject FROM xp_ledger x
        JOIN messages m ON lower(m.uid) = lower(x.source_ref_uid) AND m.sender = 'ai'
        JOIN conversations c ON c.local_id = m.conversation_local_id
        WHERE x.source_type = 'chat' AND x.xp_amount > 0
          AND x.created_at >= 0 AND x.created_at <= :now
          AND c.subject IS NOT NULL AND length(trim(c.subject)) > 0
    """)
    suspend fun getAchievementSubjects(now: Long): List<String>
}

/** Dòng kết quả của [ConversationDao.getAnsweredQuestions]: câu hỏi của người dùng + câu trả lời AI liền sau (nếu có). */
data class AnsweredQuestionRow(
    val question: String,
    val conversationLocalId: Long,
    val answerLocalId: Long?
)
