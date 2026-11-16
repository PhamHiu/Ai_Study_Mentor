package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.utils.AppConstants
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

    @Query("SELECT * FROM quiz_attempts WHERE local_id = :localId")
    suspend fun getAttempt(localId: Long): QuizAttemptEntity?

    /** Câu trả lời của 1 lượt — màn Kết quả theo dõi để cập nhật khi bật "Cần ghi nhớ". */
    @Query("SELECT * FROM quiz_answers WHERE attempt_local_id = :attemptLocalId")
    fun observeAnswers(attemptLocalId: Long): Flow<List<QuizAnswerEntity>>

    @Query("SELECT * FROM quiz_answers WHERE attempt_local_id = :attemptLocalId AND question_local_id = :questionLocalId")
    suspend fun findAnswer(attemptLocalId: Long, questionLocalId: Long): QuizAnswerEntity?

    /** Màn đã có lượt nộp nào khác [exceptLocalId] chưa ⇒ quyết định lượt này là "lượt đầu" (thưởng XP) hay "làm lại". */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM quiz_attempts WHERE quiz_local_id = :quizLocalId " +
            "AND status = '${AppConstants.AttemptStatus.DONE}' AND local_id != :exceptLocalId)"
    )
    suspend fun hasDoneAttempt(quizLocalId: Long, exceptLocalId: Long): Boolean

    /**
     * Màn đã có lượt ĐÃ NHẬN XP lượt đầu chưa (`is_xp_rewarded = 1`). Lượt nộp trắng không nhận XP
     * ⇒ không tính là "lượt đầu", lần làm thật sau đó vẫn nhận đủ `xp_reward`.
     */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM quiz_attempts WHERE quiz_local_id = :quizLocalId " +
            "AND status = '${AppConstants.AttemptStatus.DONE}' AND is_xp_rewarded = 1 AND local_id != :exceptLocalId)"
    )
    suspend fun hasRewardedAttempt(quizLocalId: Long, exceptLocalId: Long): Boolean

    /** Số lần làm lại ĐÃ được +XP của 1 màn kể từ [fromMillis] — luật "làm lại +2 XP, 1 lần / màn / ngày". */
    @Query(
        "SELECT COUNT(*) FROM quiz_attempts WHERE quiz_local_id = :quizLocalId " +
            "AND status = '${AppConstants.AttemptStatus.DONE}' AND is_xp_rewarded = 0 " +
            "AND xp_earned > 0 AND completed_at >= :fromMillis"
    )
    suspend fun countRetakeXpSince(quizLocalId: Long, fromMillis: Long): Int

    /** Bật / tắt "Cần ghi nhớ" của 1 câu; trả số dòng đã sửa (0 ⇒ câu đó chưa có câu trả lời). */
    @Query(
        "UPDATE quiz_answers SET need_remember = :value " +
            "WHERE attempt_local_id = :attemptLocalId AND question_local_id = :questionLocalId"
    )
    suspend fun updateNeedRemember(attemptLocalId: Long, questionLocalId: Long, value: Boolean): Int

    /** Mọi lượt làm của 1 game — đọc `uid` + `row_version` để báo xóa lên server trước khi xóa game. */
    @Query(
        "SELECT a.* FROM quiz_attempts a JOIN quizzes q ON q.local_id = a.quiz_local_id " +
            "WHERE q.game_local_id = :gameLocalId"
    )
    suspend fun getAttemptsOfGame(gameLocalId: Long): List<QuizAttemptEntity>

    // ── D: thêm truy vấn thống kê ở đây ──
}
