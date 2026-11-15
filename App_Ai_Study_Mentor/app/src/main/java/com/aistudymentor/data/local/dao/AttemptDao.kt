package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import kotlinx.coroutines.flow.Flow

/**
 * Dao KHUNG của lượt làm bài: `quiz_attempts` · `quiz_answers` (06, Mục 3). Chủ: C.
 * D thêm truy vấn thống kê (độ chính xác D5, thời gian ôn D11) ở khối D.
 */
@Dao
interface AttemptDao {

    // ── Cơ bản (A tạo) ───────────────────────────────────────────────────

    /** Tạo lượt làm IN_PROGRESS; trả `local_id`. */
    @Insert
    suspend fun insertAttempt(attempt: QuizAttemptEntity): Long

    /** Sửa lượt làm (nộp bài, tích ôn lại — nhớ tăng `rowVersion`). */
    @Update
    suspend fun updateAttempt(attempt: QuizAttemptEntity)

    @Query("SELECT * FROM quiz_attempts WHERE uid = :uid")
    suspend fun findAttemptByUid(uid: String): QuizAttemptEntity?

    @Query("SELECT * FROM quiz_attempts WHERE local_id = :localId")
    fun observeAttempt(localId: Long): Flow<QuizAttemptEntity?>

    /** Lượt đang làm dở của 1 màn (để làm tiếp). */
    @Query("SELECT * FROM quiz_attempts WHERE quiz_local_id = :quizLocalId AND status = 'IN_PROGRESS' LIMIT 1")
    suspend fun findInProgress(quizLocalId: Long): QuizAttemptEntity?

    /**
     * Lưu câu trả lời của 1 câu. Trả lời lại cùng câu trong cùng lượt ⇒ thay câu cũ.
     * (REPLACE an toàn ở đây vì `quiz_answers` không có bảng con.)
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAnswer(answer: QuizAnswerEntity): Long

    @Query("SELECT * FROM quiz_answers WHERE attempt_local_id = :attemptLocalId")
    suspend fun getAnswers(attemptLocalId: Long): List<QuizAnswerEntity>

    // ── C: thêm truy vấn ở đây ──

    // ── D: thêm truy vấn thống kê ở đây ──
}
