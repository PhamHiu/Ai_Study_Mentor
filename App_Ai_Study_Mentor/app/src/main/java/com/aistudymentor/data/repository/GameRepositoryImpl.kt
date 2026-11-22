package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.AttemptDao
import com.aistudymentor.data.local.dao.ConversationDao
import com.aistudymentor.data.local.dao.GameDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.QuizStatsRow
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.AttemptStatus
import com.aistudymentor.utils.AppResult
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * [Bước 5 — RepositoryImpl] Hiện thực [IGameRepository] trên Room (06, Mục 5.1, 9.3). Chủ: C.
 *
 * Làm theo mẫu Feedback: ghi dữ liệu + `outboxDao.enqueue(...)` trong CÙNG 1 transaction ⇒ hẹn đồng bộ ⇒ trả kết quả ngay.
 * - `game`: game / màn / câu hỏi không sửa sau khi tạo ⇒ gửi 1 lần, version 1.
 * - `attempt`: chỉ vào Outbox khi đã nộp; sửa sau khi nộp (tích "Cần ghi nhớ") ⇒ `row_version + 1`.
 */
class GameRepositoryImpl internal constructor(
    private val db: AppDatabase,
    private val gameDao: GameDao,
    private val attemptDao: AttemptDao,
    private val conversationDao: ConversationDao,
    private val outboxDao: OutboxDao,
    private val scheduleSync: () -> Unit
) : IGameRepository {
    @Inject constructor(db: AppDatabase, gameDao: GameDao, attemptDao: AttemptDao,
        conversationDao: ConversationDao, outboxDao: OutboxDao, syncScheduler: SyncScheduler
    ) : this(db, gameDao, attemptDao, conversationDao, outboxDao, syncScheduler::enqueue)

    private fun enqueueAfterCommit() {
        try { scheduleSync() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { Log.w("Game", "Dữ liệu đã lưu, chưa hẹn được backup", e) }
    }

    // ── Đọc ──

    override fun observeQuizStats(): Flow<List<QuizStatsRow>> = gameDao.observeQuizStats()

    override fun observeQuizStatsOfGame(gameLocalId: Long): Flow<List<QuizStatsRow>> =
        gameDao.observeQuizStatsOfGame(gameLocalId)

    override suspend fun getGame(gameLocalId: Long): GameEntity? = gameDao.getGame(gameLocalId)
    override suspend fun getGameOfQuiz(quizLocalId: Long): GameEntity? = gameDao.getGameOfQuiz(quizLocalId)
    override suspend fun getQuiz(quizLocalId: Long): QuizEntity? = gameDao.getQuiz(quizLocalId)
    override suspend fun getQuizzes(gameLocalId: Long): List<QuizEntity> = gameDao.getQuizzes(gameLocalId)
    override suspend fun getQuestions(quizLocalId: Long): List<QuestionEntity> = gameDao.getQuestions(quizLocalId)

    /** Chỉ ĐỌC bảng hội thoại của B (không ghi) — dùng hàm có sẵn của `ConversationDao`. */
    override suspend fun getPracticeSource(conversationLocalId: Long): PracticeSource? {
        val conversation = conversationDao.getConversation(conversationLocalId) ?: return null
        return PracticeSource(
            conversationLocalId = conversation.localId,
            title = conversation.title,
            subject = conversation.subject,
            summary = conversationDao.getSummary(conversationLocalId)?.summary
        )
    }

    // ── Tạo game ──

    override suspend fun saveBundle(game: GameEntity, stages: List<NewStage>): AppResult<SavedGame> {
        val saved = try {
            db.withTransaction {
                val gameLocalId = gameDao.insertGame(game)
                val quizIds = stages.map { stage ->
                    val quizLocalId = gameDao.insertQuiz(stage.quiz.copy(gameLocalId = gameLocalId))
                    gameDao.insertQuestions(stage.questions.map { it.copy(quizLocalId = quizLocalId) })
                    quizLocalId
                }
                // Game không sửa sau khi tạo ⇒ version 1; SyncWorker đọc trọn gói từ Room lúc gửi
                outboxDao.enqueue(AppConstants.SyncEntity.GAME, game.uid, version = 1, now = game.createdAt)
                SavedGame(gameLocalId, quizIds)
            }
        } catch (e: Exception) {
            return AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không lưu được trò chơi, vui lòng thử lại")
        }
        enqueueAfterCommit()
        return AppResult.Success(saved)
    }

    // ── Xóa game ──

    /**
     * Xóa theo 11, Mục 3.7 (D5 — xóa đi qua Outbox): máy xóa thật, dòng Outbox ở lại làm "dấu xóa".
     * Lúc gửi không còn bản ghi trong Room ⇒ gửi `deleted = true` ⇒ server xóa mềm (`is_deleted`), máy khác xóa theo.
     */
    override suspend fun deleteGame(gameLocalId: Long): AppResult<Unit> {
        val deleted = try {
            db.withTransaction {
                val game = gameDao.getGame(gameLocalId)
                if (game == null) {
                    false
                } else {
                    val now = System.currentTimeMillis()
                    // Lượt đã nộp là lượt đã / sẽ có trên server ⇒ báo xóa từng lượt; lượt làm dở chưa từng được gửi
                    attemptDao.getAttemptsOfGame(gameLocalId)
                        .filter { it.status == AttemptStatus.DONE }
                        .forEach { outboxDao.enqueue(AppConstants.SyncEntity.ATTEMPT, it.uid, it.rowVersion + 1, now) }   // D5: dấu xóa luôn +1
                    // Game không có row_version (luôn gửi 1) ⇒ dấu xóa mang version 2
                    outboxDao.enqueue(AppConstants.SyncEntity.GAME, game.uid, version = GAME_DELETED_VERSION, now = now)
                    gameDao.deleteGame(gameLocalId)            // CASCADE: màn, câu hỏi, lượt làm, câu trả lời
                    true
                }
            }
        } catch (e: Exception) {
            return AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không xóa được trò chơi, vui lòng thử lại")
        }
        if (deleted) enqueueAfterCommit()
        return AppResult.Success(Unit)
    }

    // ── Làm bài ──

    override suspend fun findInProgressAttempt(quizLocalId: Long): QuizAttemptEntity? =
        attemptDao.findInProgress(quizLocalId)

    override suspend fun startAttempt(quizLocalId: Long): QuizAttemptEntity = db.withTransaction {
        attemptDao.findInProgress(quizLocalId)?.let { return@withTransaction it }
        val attempt = QuizAttemptEntity(
            quizLocalId = quizLocalId,
            status = AttemptStatus.IN_PROGRESS,
            startedAt = System.currentTimeMillis()
        )
        val localId = attemptDao.insertAttempt(attempt)
        attempt.copy(localId = localId)
    }

    override suspend fun getAttempt(attemptLocalId: Long): QuizAttemptEntity? = attemptDao.getAttempt(attemptLocalId)

    override suspend fun getAnswers(attemptLocalId: Long): List<QuizAnswerEntity> = attemptDao.getAnswers(attemptLocalId)

    override suspend fun saveAnswer(answer: QuizAnswerEntity) {
        db.withTransaction {
            val attempt = checkNotNull(attemptDao.getAttempt(answer.attemptLocalId)) { "Lượt làm không tồn tại." }
            check(attempt.status == AttemptStatus.IN_PROGRESS) { "Bài đã nộp, không sửa được câu trả lời." }
            val old = attemptDao.findAnswer(answer.attemptLocalId, answer.questionLocalId)
            attemptDao.upsertAnswer(answer.copy(needRemember = answer.needRemember || old?.needRemember == true))
        }
    }

    override suspend fun hasDoneAttempt(quizLocalId: Long, exceptAttemptLocalId: Long): Boolean =
        attemptDao.hasDoneAttempt(quizLocalId, exceptAttemptLocalId)

    override suspend fun hasRewardedAttempt(quizLocalId: Long, exceptAttemptLocalId: Long): Boolean =
        attemptDao.hasRewardedAttempt(quizLocalId, exceptAttemptLocalId)

    override suspend fun countRetakeXpSince(quizLocalId: Long, fromMillis: Long): Int =
        attemptDao.countRetakeXpSince(quizLocalId, fromMillis)

    override suspend fun submitAttempt(
        attemptLocalId: Long,
        score: Double,
        isXpRewarded: Boolean,
        xpEarned: Int?,
        completedAt: Long
    ): AppResult<QuizAttemptEntity> {
        val result: QuizAttemptEntity? = try {
            db.withTransaction {
                val attempt = attemptDao.getAttempt(attemptLocalId) ?: return@withTransaction null
                if (attempt.status == AttemptStatus.DONE) return@withTransaction attempt   // đã nộp ⇒ không ghi lại
                val done = attempt.copy(
                    status = AttemptStatus.DONE,
                    score = score,
                    isXpRewarded = isXpRewarded && !attemptDao.hasRewardedAttempt(attempt.quizLocalId, attemptLocalId),
                    xpEarned = xpEarned,
                    completedAt = completedAt,
                    rowVersion = outboxDao.nextVersion(AppConstants.SyncEntity.ATTEMPT, attempt.uid, attempt.rowVersion)   // D2
                )
                attemptDao.updateAttempt(done)
                outboxDao.enqueue(AppConstants.SyncEntity.ATTEMPT, done.uid, done.rowVersion, now = completedAt)
                done
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không lưu được bài làm, vui lòng thử lại")
        }
        if (result == null) return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy lượt làm bài")

        try {
            enqueueAfterCommit()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Game", "Bài làm đã lưu, chưa hẹn được backup", e)
        }
        return AppResult.Success(result)
    }

    override suspend fun setNeedRemember(attemptLocalId: Long, questionLocalId: Long, value: Boolean): AppResult<Unit> {
        var queued = false
        try {
            db.withTransaction {
                val updated = attemptDao.updateNeedRemember(attemptLocalId, questionLocalId, value)
                if (updated == 0) {
                    // Câu chưa trả lời (vd Exam bỏ trống) ⇒ tạo dòng 0 điểm chỉ để giữ đánh dấu
                    attemptDao.upsertAnswer(
                        QuizAnswerEntity(
                            attemptLocalId = attemptLocalId, questionLocalId = questionLocalId,
                            selectedAnswer = null, isCorrect = false, pointsEarned = 0.0, needRemember = value
                        )
                    )
                }
                val attempt = attemptDao.getAttempt(attemptLocalId)
                if (attempt != null && attempt.status == AttemptStatus.DONE) {
                    val edited = attempt.copy(rowVersion = outboxDao.nextVersion(AppConstants.SyncEntity.ATTEMPT, attempt.uid, attempt.rowVersion))   // D2 + D4
                    attemptDao.updateAttempt(edited)
                    outboxDao.enqueue(AppConstants.SyncEntity.ATTEMPT, edited.uid, edited.rowVersion)
                    queued = true
                }
            }
        } catch (e: Exception) {
            return AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không lưu được đánh dấu, vui lòng thử lại")
        }
        if (queued) enqueueAfterCommit()
        return AppResult.Success(Unit)
    }

    override fun observeAttemptDetail(attemptLocalId: Long): Flow<AttemptDetail?> =
        combine(attemptDao.observeAttempt(attemptLocalId), attemptDao.observeAnswers(attemptLocalId)) { attempt, answers ->
            if (attempt == null) return@combine null
            val quiz = gameDao.getQuiz(attempt.quizLocalId) ?: return@combine null
            val game = gameDao.getGame(quiz.gameLocalId) ?: return@combine null
            AttemptDetail(attempt, quiz, game, gameDao.getQuestions(quiz.localId), answers)
        }

    private companion object {
        /** Game luôn được gửi với `rowVersion = 1` ⇒ dấu xóa dùng version kế tiếp. */
        const val GAME_DELETED_VERSION = 2
    }
}
