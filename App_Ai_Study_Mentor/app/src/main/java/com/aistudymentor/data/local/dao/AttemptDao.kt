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

    /** Đối chiếu tải lại toàn bộ (11 Mục 3.7). */
    @Query("SELECT uid FROM quiz_attempts")
    suspend fun getAllAttemptUids(): List<String>

    /** Pull nhận dấu xóa lượt làm (D5) — CASCADE xóa câu trả lời. */
    @Query("DELETE FROM quiz_attempts WHERE uid = :uid")
    suspend fun deleteAttemptByUid(uid: String)

    /**
     * GHI NHỚ #13: `xp_earned` chỉ có ở app ⇒ lượt làm khôi phục tính lại = tổng `xp_ledger` có `source_ref_uid = uid`.
     * Thứ tự đồng bộ `attempt` TRƯỚC `xp` ⇒ SyncRepositoryImpl (A3) gọi hàm này sau khi pull xong `xp`.
     */
    @Query(
        "UPDATE quiz_attempts SET xp_earned = (SELECT SUM(x.xp_amount) FROM xp_ledger x WHERE lower(x.source_ref_uid) = lower(quiz_attempts.uid)) " +
            "WHERE xp_earned IS NULL AND EXISTS (SELECT 1 FROM xp_ledger x WHERE lower(x.source_ref_uid) = lower(quiz_attempts.uid))"
    )
    suspend fun refreshXpEarnedFromLedger(): Int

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
     * Màn đã có lượt giữ suất XP đầu tiên chưa (`is_xp_rewarded = 1`), kể cả XP đang chờ chốt.
     * Lượt nộp trắng không giữ suất; lần làm thật sau đó vẫn có thể nhận đủ `xp_reward`.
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

    // ── D: thống kê lượt đầu / làm lại (06, Mục 6.1 — D5/D11) ──
    /** Chọn lượt đầu trên toàn lịch sử, SAU ĐÓ mới lọc kỳ; không dùng cờ XP. */
    @Query("""
        WITH ranked AS (
            SELECT a.*, NOT EXISTS(
                SELECT 1 FROM quiz_attempts older
                WHERE older.quiz_local_id = a.quiz_local_id
                  AND older.status = 'DONE' AND older.completed_at IS NOT NULL
                  AND (older.completed_at < a.completed_at OR
                      (older.completed_at = a.completed_at AND older.local_id < a.local_id))
            ) AS isFirst
            FROM quiz_attempts a WHERE a.status = 'DONE' AND a.completed_at IS NOT NULL
        ), answered AS (
            SELECT attempt_local_id, COUNT(*) AS totalAnswers,
                   SUM(CASE WHEN is_correct = 1 THEN 1 ELSE 0 END) AS correctAnswers
            FROM quiz_answers
            WHERE selected_answer IS NOT NULL
              AND length(trim(selected_answer, char(9,10,11,12,13,28,29,30,31,32,160,5760,
                  8192,8193,8194,8195,8196,8197,8198,8199,8200,8201,8202,8232,8233,8239,8287,12288))) > 0
            GROUP BY attempt_local_id
        )
        SELECT date(a.completed_at / 1000, 'unixepoch', '+7 hours') AS date,
               COUNT(*) AS completedAttempts,
               COALESCE(SUM(CASE WHEN a.isFirst THEN answered.totalAnswers ELSE 0 END), 0) AS totalAnswers,
               COALESCE(SUM(CASE WHEN a.isFirst THEN answered.correctAnswers ELSE 0 END), 0) AS correctAnswers,
               SUM(CASE WHEN NOT a.isFirst AND a.completed_at > a.started_at
                   THEN a.completed_at - a.started_at ELSE 0 END) AS reviewTimeMillis
        FROM ranked a LEFT JOIN answered ON answered.attempt_local_id = a.local_id
        WHERE (:fromMillis IS NULL OR a.completed_at >= :fromMillis)
          AND (:untilMillis IS NULL OR a.completed_at < :untilMillis)
        GROUP BY date(a.completed_at / 1000, 'unixepoch', '+7 hours')
        ORDER BY date
    """)
    suspend fun getProgressAttempts(fromMillis: Long?, untilMillis: Long?): List<ProgressAttemptRow>

    /** D: chọn lượt đầu toàn lịch sử trước khi lọc kỳ; bỏ đáp án trắng. */
    @Query("""
        SELECT q.question_type AS questionType, COUNT(*) AS totalAnswers,
            SUM(CASE WHEN ans.is_correct = 1 THEN 1 ELSE 0 END) AS correctAnswers
        FROM quiz_attempts a
        JOIN quiz_answers ans ON ans.attempt_local_id = a.local_id
        JOIN questions q ON q.local_id = ans.question_local_id
        WHERE a.status = 'DONE' AND a.completed_at IS NOT NULL
          AND (:fromMillis IS NULL OR a.completed_at >= :fromMillis)
          AND (:untilMillis IS NULL OR a.completed_at < :untilMillis)
          AND NOT EXISTS (
              SELECT 1 FROM quiz_attempts older WHERE older.quiz_local_id = a.quiz_local_id
                AND older.status = 'DONE' AND older.completed_at IS NOT NULL
                AND (older.completed_at < a.completed_at OR
                    (older.completed_at = a.completed_at AND older.local_id < a.local_id))
          )
          AND ans.selected_answer IS NOT NULL
          AND length(trim(ans.selected_answer, char(9,10,11,12,13,28,29,30,31,32,160,5760,
              8192,8193,8194,8195,8196,8197,8198,8199,8200,8201,8202,8232,8233,8239,8287,12288))) > 0
        GROUP BY q.question_type ORDER BY q.question_type
    """)
    suspend fun getProgressAccuracyByType(fromMillis: Long?, untilMillis: Long?):
        List<com.aistudymentor.data.remote.dto.progress.ProgressSummaryDto.QuestionTypeAccuracyDto>

    /**
     * F36: mỗi quiz tính tối đa một lần, cho phép làm lại. Đếm đáp án thực thuộc đúng quiz;
     * bỏ dòng chỉ ghi nhớ/đáp án trắng, không tin score hay is_xp_rewarded để suy ra 100%.
     * Môn chỉ xác định cho PRACTICE từ hội thoại còn lưu; STANDARD/EXAM không có cột môn.
     */
    @Query("""
        WITH results AS (
            SELECT a.local_id, a.quiz_local_id,
                (SELECT COUNT(*) FROM questions q WHERE q.quiz_local_id = a.quiz_local_id) AS total,
                COUNT(ans.local_id) AS answered,
                COALESCE(SUM(CASE WHEN ans.is_correct = 1 THEN 1 ELSE 0 END), 0) AS correct
            FROM quiz_attempts a
            LEFT JOIN quiz_answers ans ON ans.attempt_local_id = a.local_id
                AND ans.selected_answer IS NOT NULL
                AND length(trim(ans.selected_answer, char(9,10,11,12,13,28,29,30,31,32,160,5760,8192,8193,8194,8195,8196,8197,8198,8199,8200,8201,8202,8232,8233,8239,8287,12288))) > 0
                AND EXISTS (SELECT 1 FROM questions real
                    WHERE real.local_id = ans.question_local_id AND real.quiz_local_id = a.quiz_local_id)
            WHERE a.status = 'DONE' AND a.completed_at IS NOT NULL
                AND a.completed_at <= :now AND a.completed_at >= a.started_at
            GROUP BY a.local_id
        )
        SELECT r.quiz_local_id AS quizLocalId,
            CASE WHEN g.game_mode = 'PRACTICE' THEN c.subject ELSE NULL END AS subject,
            MAX(CASE WHEN r.total > 0 AND r.answered = r.total AND r.correct = r.total THEN 1 ELSE 0 END) AS perfect,
            MAX(CASE WHEN r.total > 0 AND r.answered > 0 AND r.correct * 5 >= r.total * 4 THEN 1 ELSE 0 END) AS qualified
        FROM results r
        JOIN quizzes q ON q.local_id = r.quiz_local_id
        JOIN games g ON g.local_id = q.game_local_id
        LEFT JOIN conversations c ON c.local_id = g.conversation_local_id
        GROUP BY r.quiz_local_id, subject
    """)
    suspend fun getAchievementQuizResults(now: Long): List<AchievementQuizRow>
}
