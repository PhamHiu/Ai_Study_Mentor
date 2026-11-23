package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.remote.dto.record.AttemptDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `quiz_attempts` + `quiz_answers` — con của quiz (tra theo `quizUid`; chưa có ⇒ `false`). Câu trả lời tra câu hỏi theo `questionUid`.
 * GHI NHỚ #13: `xp_earned` chỉ có ở app ⇒ khôi phục tính từ `xp_ledger` đang có; `xp` về sau ⇒ A3 gọi
 * `AttemptDao.refreshXpEarnedFromLedger()`. Ghi đè giữ `xp_earned` của máy.
 */
class AttemptSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.ATTEMPT
    private val dao get() = db.attemptDao()

    override suspend fun localUids(): List<String> = dao.getAllAttemptUids()

    override suspend fun loadChange(uid: String): SyncChangeDto? {
        val a = dao.findAttemptByUid(uid) ?: return null
        val dto = toDto(a) ?: return null
        return SyncChangeDto(entity, a.uid, a.rowVersion, data = AppJson.encodeToJsonElement(dto))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = dao.findAttemptByUid(item.uid)
        if (item.deleted) {
            if (local != null) { dao.deleteAttemptByUid(item.uid); db.outboxDao().delete(entity, item.uid) }
            return true
        }
        val (server, normalized) = item.decodeNormalized(AttemptDto.serializer()) { it.copy(answers = it.answers.sortedBy { a -> a.questionUid }) }   // D9: cùng thứ tự với toDto
        val quiz = db.gameDao().findQuizByUid(server.quizUid) ?: return false
        when (SyncApplyRule.decide(local?.rowVersion, local?.let { toDto(it)?.let(AppJson::encodeToJsonElement) }, hasPendingChange, normalized)) {
            SyncAction.INSERT -> {
                val id = dao.insertAttempt(QuizAttemptEntity(uid = item.uid, quizLocalId = quiz.localId, status = server.status,
                    score = server.score, isXpRewarded = server.isXpRewarded, requestId = server.requestId,
                    startedAt = DateUtils.parseIso(server.startedAt), completedAt = server.completedAt?.let(DateUtils::parseIso),
                    rowVersion = item.rowVersion))
                saveAnswers(id, quiz.localId, server)
                dao.refreshXpEarnedFromLedger()
            }
            SyncAction.OVERWRITE -> {
                dao.updateAttempt(local!!.copy(quizLocalId = quiz.localId, status = server.status, score = server.score,
                    isXpRewarded = server.isXpRewarded, requestId = server.requestId, startedAt = DateUtils.parseIso(server.startedAt),
                    completedAt = server.completedAt?.let(DateUtils::parseIso), rowVersion = item.rowVersion))
                saveAnswers(local.localId, quiz.localId, server)
            }
            else -> Unit
        }
        return true
    }

    private suspend fun saveAnswers(attemptLocalId: Long, quizLocalId: Long, server: AttemptDto) {
        val questionIds = db.gameDao().getQuestions(quizLocalId).associate { it.uid to it.localId }
        for (a in server.answers) {
            val questionLocalId = questionIds[a.questionUid] ?: continue      // câu hỏi không thuộc quiz ⇒ bỏ (server đã kiểm)
            dao.upsertAnswer(QuizAnswerEntity(attemptLocalId = attemptLocalId, questionLocalId = questionLocalId, selectedAnswer = a.selectedAnswer,
                isCorrect = a.isCorrect, pointsEarned = a.pointsEarned, needRemember = a.needRemember))
        }
    }

    /** `null` ⇒ quiz của lượt làm không còn (không dựng được snapshot). */
    private suspend fun toDto(a: QuizAttemptEntity): AttemptDto? {
        val quiz = db.gameDao().getQuiz(a.quizLocalId) ?: return null
        val questionUids = db.gameDao().getQuestions(quiz.localId).associate { it.localId to it.uid }
        val answers = dao.getAnswers(a.localId).mapNotNull { ans ->
            questionUids[ans.questionLocalId]?.let { AttemptDto.AnswerDto(it, ans.selectedAnswer, ans.isCorrect, ans.pointsEarned, ans.needRemember) }
        }.sortedBy { it.questionUid }
        return AttemptDto(quiz.uid, a.status, a.score, a.isXpRewarded, a.requestId, DateUtils.toIso(a.startedAt),
            a.completedAt?.let(DateUtils::toIso), answers)
    }
}
