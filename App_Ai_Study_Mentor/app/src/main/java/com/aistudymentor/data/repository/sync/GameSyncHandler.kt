package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.remote.dto.record.GameBundleDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `games` + `quizzes` + `questions` — 1 gói (`GameBundleDto`). Game không sửa được (bảng không có `row_version` ⇒ luôn 1;
 * dấu xóa dùng `GAME_DELETED_VERSION`). Hội thoại cha tùy chọn: `conversationUid` có mà máy chưa có ⇒ `false`.
 * Ghi đè chỉ `UPDATE` dòng game (không REPLACE ⇒ không CASCADE xóa quiz / lượt làm); quiz + câu hỏi không đổi.
 */
class GameSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.GAME
    private val dao get() = db.gameDao()

    override suspend fun localUids(): List<String> = dao.getAllGameUids()

    override suspend fun loadChange(uid: String): SyncChangeDto? = dao.findGameByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, rowVersion = 1, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = dao.findGameByUid(item.uid)
        if (item.deleted) {
            if (local != null) {
                db.attemptDao().getAttemptsOfGame(local.localId).forEach { db.outboxDao().delete(SyncEntity.ATTEMPT, it.uid) }
                dao.deleteGame(local.localId)                                 // CASCADE: quiz, câu hỏi, lượt làm, câu trả lời
                db.outboxDao().delete(entity, item.uid)
            }
            return true
        }
        val (server, normalized) = item.decodeNormalized(GameBundleDto.serializer(), ::sorted)   // D9: cùng thứ tự với toDto
        val conversationLocalId = server.conversationUid?.let { db.conversationDao().findConversationByUid(it)?.localId ?: return false }
        when (SyncApplyRule.decide(local?.let { 1 }, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, normalized)) {
            SyncAction.INSERT -> insertBundle(item.uid, server, conversationLocalId)
            SyncAction.OVERWRITE -> dao.updateGame(local!!.copy(conversationLocalId = conversationLocalId, gameMode = server.gameMode,
                topic = server.topic, createdAt = DateUtils.parseIso(server.createdAt)))
            else -> Unit
        }
        return true
    }

    private suspend fun insertBundle(uid: String, s: GameBundleDto, conversationLocalId: Long?) {
        val gameId = dao.insertGame(GameEntity(uid = uid, conversationLocalId = conversationLocalId, gameMode = s.gameMode, topic = s.topic,
            createdAt = DateUtils.parseIso(s.createdAt)))
        for (q in s.quizzes) {
            val quizId = dao.insertQuiz(QuizEntity(uid = q.uid, gameLocalId = gameId, title = q.title, totalPoints = q.totalPoints,
                timeLimitMinutes = q.timeLimitMinutes, difficultyQuizzes = q.difficultyQuizzes, xpReward = q.xpReward,
                createdAt = DateUtils.parseIso(q.createdAt)))
            dao.insertQuestions(q.questions.map {
                QuestionEntity(uid = it.uid, quizLocalId = quizId, questionText = it.questionText, questionType = it.questionType,
                    optionA = it.optionA, optionB = it.optionB, optionC = it.optionC, optionD = it.optionD, correctAnswer = it.correctAnswer,
                    acceptedAnswers = it.acceptedAnswers, explanation = it.explanation, difficultyQuestions = it.difficultyQuestions,
                    points = it.points, position = it.position)
            })
        }
    }

    private suspend fun toDto(g: GameEntity): GameBundleDto {
        val conversationUid = g.conversationLocalId?.let { db.conversationDao().getConversation(it)?.uid }
        val quizzes = dao.getQuizzes(g.localId).map { q ->
            GameBundleDto.QuizDto(q.uid, q.title, q.totalPoints, q.timeLimitMinutes, q.difficultyQuizzes, q.xpReward, DateUtils.toIso(q.createdAt),
                dao.getQuestions(q.localId).map {
                    GameBundleDto.QuestionDto(it.uid, it.questionText, it.questionType, it.optionA, it.optionB, it.optionC, it.optionD,
                        it.correctAnswer, it.acceptedAnswers, it.explanation, it.difficultyQuestions, it.points, it.position)
                })
        }
        return sorted(GameBundleDto(conversationUid, g.gameMode, g.topic, DateUtils.toIso(g.createdAt), quizzes))
    }

    /** Thứ tự cố định để so D9: quiz theo `uid`, câu hỏi theo `position`. */
    private fun sorted(b: GameBundleDto) = b.copy(quizzes = b.quizzes.sortedBy { it.uid }.map { q -> q.copy(questions = q.questions.sortedBy { it.position }) })
}
