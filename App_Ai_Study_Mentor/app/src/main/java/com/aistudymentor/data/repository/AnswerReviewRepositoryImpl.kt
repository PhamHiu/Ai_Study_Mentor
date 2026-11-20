package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AnswerReviewIntervalEntity
import com.aistudymentor.utils.AnswerReviewSlice
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnswerReviewRepositoryImpl internal constructor(
    private val db: AppDatabase,
    scope: CoroutineScope
) : IAnswerReviewRepository {
    @Inject constructor(db: AppDatabase) : this(db, CoroutineScope(SupervisorJob() + Dispatchers.IO))
    private val failed = MutableStateFlow(false)
    override val saveFailed = failed.asStateFlow()
    private val pending = Channel<Pair<String, AnswerReviewSlice>>(Channel.UNLIMITED)

    init {
        scope.launch {
            for ((owner, slice) in pending) {
                while (true) {
                    try {
                        save(owner, slice)
                        failed.value = false
                        break
                    } catch (error: CancellationException) { throw error }
                    catch (error: Exception) {
                        failed.value = true
                        Log.e("AnswerReview", "Chưa lưu được thời gian ôn, sẽ thử lại", error)
                        delay(5_000)
                    }
                }
            }
        }
    }

    override suspend fun open(conversationId: Long, openedAt: Long): AnswerReviewContext? =
        db.withTransaction {
            val profile = db.profileDao().get() ?: return@withTransaction null
            val answers = db.answerReviewDao().savedAnswers(conversationId, openedAt)
                .filter { it.content.isNotBlank() && !ChatRepositoryImpl.isGuardMessage(it.content) }
            AnswerReviewContext(profile.userUid, answers.map { it.uid }.toSet())
        }

    override fun enqueue(ownerUid: String, slice: AnswerReviewSlice) {
        if (slice.startedAt < 0 || slice.endedAt <= slice.startedAt ||
            slice.endedAt - slice.startedAt > 10_000) return
        pending.trySend(ownerUid to slice)
    }

    /** Idempotent, owner/source được kiểm tra trong cùng transaction. Chỉ dùng scope IO hoặc test. */
    internal suspend fun save(ownerUid: String, slice: AnswerReviewSlice) {
        require(slice.startedAt >= 0 && slice.endedAt > slice.startedAt &&
            slice.endedAt - slice.startedAt <= 10_000)
        db.withTransaction {
            if (db.profileDao().get()?.userUid != ownerUid) return@withTransaction
            val answer = db.conversationDao().findMessageByUid(slice.messageUid) ?: return@withTransaction
            if (answer.sender != "ai" || answer.createdAt >= slice.startedAt || answer.content.isBlank() ||
                ChatRepositoryImpl.isGuardMessage(answer.content)) return@withTransaction
            db.answerReviewDao().insert(AnswerReviewIntervalEntity(
                slice.uid, ownerUid, slice.messageUid, slice.startedAt, slice.endedAt
            ))
        }
    }
}
