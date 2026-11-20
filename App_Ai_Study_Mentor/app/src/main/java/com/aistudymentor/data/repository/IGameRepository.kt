package com.aistudymentor.data.repository

import com.aistudymentor.data.local.dao.QuizStatsRow
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * [Bước 4 — Interface Repository] Game · màn · câu hỏi · lượt làm · câu trả lời (F21–F27; 06, Mục 5.1). Chủ: C.
 *
 * Mọi thứ đọc / ghi Room (chạy được khi offline). Ghi dữ liệu cần backup ⇒ ghi kèm Outbox trong cùng transaction
 * rồi hẹn đồng bộ (luật A4). Không chứa luật nghiệp vụ — chấm điểm, cộng XP nằm ở UseCase.
 */
interface IGameRepository {

    // ── Đọc ──

    /** Mọi màn của mọi game + số liệu làm bài (thư viện game). */
    fun observeQuizStats(): Flow<List<QuizStatsRow>>

    /** Các màn của 1 game + số liệu làm bài (bản đồ màn). */
    fun observeQuizStatsOfGame(gameLocalId: Long): Flow<List<QuizStatsRow>>

    suspend fun getGame(gameLocalId: Long): GameEntity?
    suspend fun getGameOfQuiz(quizLocalId: Long): GameEntity?
    suspend fun getQuiz(quizLocalId: Long): QuizEntity?
    suspend fun getQuizzes(gameLocalId: Long): List<QuizEntity>

    /** Câu hỏi của 1 màn theo thứ tự `position`. */
    suspend fun getQuestions(quizLocalId: Long): List<QuestionEntity>

    /** Hội thoại nguồn để tạo Practice; `null` nếu không tìm thấy. */
    suspend fun getPracticeSource(conversationLocalId: Long): PracticeSource?

    // ── Tạo game ──

    /** Lưu TRỌN GÓI game + các màn + câu hỏi + Outbox `game` trong 1 transaction, rồi hẹn đồng bộ. */
    suspend fun saveBundle(game: GameEntity, stages: List<NewStage>): AppResult<SavedGame>

    // ── Xóa game ──

    /**
     * Xóa 1 game (11, Mục 3.7 — D5). Trong 1 transaction: xóa thật ở Room game + các màn, câu hỏi, lượt làm,
     * câu trả lời, đồng thời xếp "dấu xóa" của game và các lượt đã nộp vào Outbox ⇒ lúc đồng bộ server xóa mềm
     * (`is_deleted`). XP đã nhận (`xp_ledger`) được giữ nguyên. Không hoàn tác được.
     * Game không còn tồn tại ⇒ vẫn trả thành công.
     */
    suspend fun deleteGame(gameLocalId: Long): AppResult<Unit>

    // ── Làm bài ──

    suspend fun findInProgressAttempt(quizLocalId: Long): QuizAttemptEntity?

    /** Tạo lượt làm `IN_PROGRESS` (chưa vào Outbox — chỉ backup khi đã nộp). */
    suspend fun startAttempt(quizLocalId: Long): QuizAttemptEntity

    suspend fun getAttempt(attemptLocalId: Long): QuizAttemptEntity?
    suspend fun getAnswers(attemptLocalId: Long): List<QuizAnswerEntity>

    /** Lưu câu trả lời của 1 câu (trả lời lại cùng câu ⇒ thay câu cũ). */
    suspend fun saveAnswer(answer: QuizAnswerEntity)

    /** Màn đã có lượt nộp nào khác [exceptAttemptLocalId] chưa. */
    suspend fun hasDoneAttempt(quizLocalId: Long, exceptAttemptLocalId: Long): Boolean

    /** Màn đã có lượt nhận XP lượt đầu (`is_xp_rewarded`) — khác [hasDoneAttempt]: lượt nộp trắng không tính. */
    suspend fun hasRewardedAttempt(quizLocalId: Long, exceptAttemptLocalId: Long): Boolean

    /** Số lần làm lại đã được +XP của màn kể từ [fromMillis]. */
    suspend fun countRetakeXpSince(quizLocalId: Long, fromMillis: Long): Int

    /**
     * Nộp bài: lưu DONE (điểm, giờ nộp) + Outbox attempt trong 1 transaction.
     * Bài có đáp án dùng xpEarned = null để settleAttemptXp ghi XP thực cùng ledger; nộp trắng chốt 0 ngay.
     * Lượt đầu tính theo hasRewardedAttempt: lượt nộp trắng không chiếm suất thưởng.
     * Kiểm tra lượt đầu lại trong transaction để hai lượt nộp đồng thời không cùng được đánh dấu đầu.
     * Nộp lại lượt đã `DONE` ⇒ trả lượt cũ, không làm gì thêm.
     */
    suspend fun submitAttempt(
        attemptLocalId: Long,
        score: Double,
        isXpRewarded: Boolean,
        xpEarned: Int?,
        completedAt: Long
    ): AppResult<QuizAttemptEntity>

    /**
     * Bật / tắt "Cần ghi nhớ" của 1 câu (F23). Lượt đã nộp ⇒ `row_version + 1` và xếp lại Outbox `attempt`.
     */
    suspend fun setNeedRemember(attemptLocalId: Long, questionLocalId: Long, value: Boolean): AppResult<Unit>

    /** Theo dõi 1 lượt làm + câu hỏi + câu trả lời (màn Kết quả). `null` nếu không còn lượt đó. */
    fun observeAttemptDetail(attemptLocalId: Long): Flow<AttemptDetail?>
}
