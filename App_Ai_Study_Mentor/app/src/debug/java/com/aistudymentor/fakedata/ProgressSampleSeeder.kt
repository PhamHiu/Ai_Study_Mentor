package com.aistudymentor.fakedata

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.*
import com.aistudymentor.utils.AppConstants
import java.util.UUID
import kotlinx.coroutines.flow.first

/**
 * Fixture Progress v1, chỉ cho tài khoản demo. Marker UID ổn định + transaction tránh nhân đôi.
 * Các DONE cố ý xpEarned=null (đã lưu điểm, XP chờ chốt): không sửa XP/phần thưởng hiện có.
 * Không ghi Outbox hay app_settings; không có trong release.
 */
class ProgressSampleSeeder(private val db: AppDatabase) {
    suspend fun seedIfMissing(now: Long): Boolean {
        if (db.profileDao().get()?.userUid != FakeAccount.USER_UID) return false
        val marker = db.gameDao().findGameByUid(MARKER_UID)
        if (marker != null) {
            repairLegacyDemoRequests(marker.createdAt + 36 * DAY)
            return false
        }
        return insertIfMissing(now)
    }

    /** Chỉ sửa đúng cặp tin mẫu của fixture v1; snapshot đọc trước transaction, kiểm lại trước ghi. */
    private suspend fun repairLegacyDemoRequests(seededAt: Long) {
        val subjects = listOf(AppConstants.Subject.MATH, AppConstants.Subject.PHYSICS, null, AppConstants.Subject.ENGLISH)
        val dates = listOf(seededAt - 35 * DAY, seededAt - 8 * DAY, seededAt - DAY, seededAt - MINUTE)
        val pairs = mutableListOf<Pair<MessageEntity, MessageEntity>>()
        for (conversation in db.conversationDao().observeConversations().first()) {
            val index = subjects.indices.firstOrNull {
                conversation.title == "Ôn tập mẫu tiến độ ${it + 1}" &&
                    conversation.subject == subjects[it] && conversation.createdAt == dates[it]
            } ?: continue
            val messages = db.conversationDao().observeMessages(conversation.localId).first()
            repeat(index + 1) { n ->
                val user = messages.firstOrNull { it.sender == "user" && it.createdAt == dates[index] + n &&
                    it.content == "Câu hỏi ôn tập mẫu ${n + 1}" &&
                    it.requestState == AppConstants.RequestState.RECEIVED }
                val ai = messages.firstOrNull { it.sender == "ai" && it.createdAt == dates[index] + n + 1 &&
                    it.content == "Cùng luyện tập và kiểm tra lại các bước giải." }
                if (user != null && ai != null) pairs += user to ai
            }
        }
        if (pairs.isEmpty()) return
        db.withTransaction {
            if (db.profileDao().get()?.userUid != FakeAccount.USER_UID ||
                db.gameDao().findGameByUid(MARKER_UID)?.createdAt != seededAt - 36 * DAY) return@withTransaction
            for ((user, ai) in pairs) {
                if (db.conversationDao().getMessage(user.localId) == user &&
                    db.conversationDao().getMessage(ai.localId) == ai) {
                    db.conversationDao().updateMessageRequestState(user.localId, AppConstants.RequestState.COMPLETED)
                }
            }
        }
    }

    private suspend fun insertIfMissing(now: Long): Boolean = db.withTransaction {
        if (db.profileDao().get()?.userUid != FakeAccount.USER_UID ||
            db.gameDao().findGameByUid(MARKER_UID) != null) return@withTransaction false

        val game = db.gameDao().insertGame(GameEntity(uid = MARKER_UID,
            gameMode = AppConstants.GameMode.STANDARD,
            topic = "Dữ liệu mẫu tiến độ: lần đầu và làm lại", createdAt = now - 36 * DAY))
        val dates = listOf(now - 35 * DAY, now - 8 * DAY, now - 20 * MINUTE)
        dates.forEachIndexed { index, firstDone ->
            val quiz = db.gameDao().insertQuiz(QuizEntity(gameLocalId = game,
                title = "Tiến độ mẫu — Màn ${index + 1}", totalPoints = 40.0,
                difficultyQuizzes = AppConstants.Difficulty.EASY, xpReward = 20,
                createdAt = now - 36 * DAY))
            val questionIds = db.gameDao().insertQuestions((1..4).map { n ->
                QuestionEntity(quizLocalId = quiz, questionText = "$n + $n = ?",
                    questionType = AppConstants.QuestionType.SHORT_ANSWER, correctAnswer = "${n * 2}",
                    difficultyQuestions = AppConstants.Difficulty.EASY, points = 10.0, position = n)
            })
            suspend fun attempt(done: Long, duration: Long, correctCount: Int, first: Boolean) {
                val id = db.attemptDao().insertAttempt(QuizAttemptEntity(quizLocalId = quiz,
                    status = AppConstants.AttemptStatus.DONE, score = correctCount * 10.0,
                    isXpRewarded = first, xpEarned = null, startedAt = done - duration, completedAt = done))
                questionIds.forEachIndexed { i, question ->
                    db.attemptDao().upsertAnswer(QuizAnswerEntity(attemptLocalId = id,
                        questionLocalId = question, selectedAnswer = if (i < correctCount) "${(i + 1) * 2}" else "0",
                        isCorrect = i < correctCount, pointsEarned = if (i < correctCount) 10.0 else 0.0,
                        needRemember = i >= correctCount))
                }
            }
            attempt(firstDone, 4 * MINUTE, 3 - index, true)
            // Lượt đầu trước kỳ, làm lại trong kỳ; kết quả 100% không được nâng độ chính xác.
            val retakeDone = if (index == 0) now - DAY else now - (10L - index) * MINUTE
            attempt(retakeDone, (5L + index) * MINUTE, 4, false)
        }

        val subjects = listOf(AppConstants.Subject.MATH, AppConstants.Subject.PHYSICS, null, AppConstants.Subject.ENGLISH)
        val questionDates = listOf(now - 35 * DAY, now - 8 * DAY, now - DAY, now - MINUTE)
        subjects.forEachIndexed { i, subject ->
            val time = questionDates[i]
            val conversation = db.conversationDao().insertConversation(ConversationEntity(
                title = "Ôn tập mẫu tiến độ ${i + 1}", subject = subject, createdAt = time, updatedAt = time))
            repeat(i + 1) { n ->
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
                    sender = "user", content = "Câu hỏi ôn tập mẫu ${n + 1}", requestId = UUID.randomUUID().toString(),
                    requestState = AppConstants.RequestState.COMPLETED, createdAt = time + n))
                db.conversationDao().insertMessage(MessageEntity(conversationLocalId = conversation,
                    sender = "ai", content = "Cùng luyện tập và kiểm tra lại các bước giải.", createdAt = time + n + 1))
            }
        }
        true
    }

    companion object {
        const val MARKER_UID = "d401f12e-c67b-4fc3-922c-d56c55573101"
        private const val MINUTE = 60_000L
        private const val DAY = 86_400_000L
    }
}
