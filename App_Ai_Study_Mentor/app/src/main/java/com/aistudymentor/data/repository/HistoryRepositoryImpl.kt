package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.ConversationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.history.HistoryItemDto
import com.aistudymentor.data.remote.dto.history.SubjectCountDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** F16–F20: Room là nguồn dữ liệu; chỉ bookmark ghi Outbox, không gọi AI / server. */
@Singleton
class HistoryRepositoryImpl internal constructor(
    private val db: AppDatabase,
    private val conversationDao: ConversationDao,
    private val outboxDao: OutboxDao,
    private val scheduleSync: () -> Unit
) : IHistoryRepository {
    @Inject constructor(
        db: AppDatabase, conversationDao: ConversationDao, outboxDao: OutboxDao, scheduler: SyncScheduler
    ) : this(db, conversationDao, outboxDao, scheduler::enqueue)

    override fun searchHistory(query: String, subject: String?): Flow<List<HistoryItemDto>> {
        // LIKE dùng ESCAPE: %, _ và dấu gạch chéo ngược của user đều là ký tự thường.
        val escaped = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val pattern = if (query.isEmpty()) "" else "%$escaped%"
        return conversationDao.searchHistory(pattern, subject).map { rows -> rows.map { it.toDto() } }
    }

    override fun observeConversation(conversationLocalId: Long): Flow<HistoryItemDto?> =
        conversationDao.observeHistoryConversation(conversationLocalId).map { it?.toDto() }

    override fun observeMessages(conversationLocalId: Long): Flow<List<MessageEntity>> =
        conversationDao.observeReviewMessages(conversationLocalId)

    override fun observeBookmarks(): Flow<List<MessageEntity>> = conversationDao.observeBookmarkedAnswers()

    override fun observeSubjectCounts(): Flow<List<SubjectCountDto>> = conversationDao.observeHistorySubjects()

    override fun observeFrequentTopics(limit: Int): Flow<List<HistoryItemDto>> {
        require(limit > 0) { "limit must be positive" }
        return conversationDao.observeFrequentTopics(limit).map { rows -> rows.map { it.toDto() } }
    }

    override suspend fun toggleBookmark(messageUid: String): AppResult<Boolean> {
        if (messageUid.isBlank()) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Thiếu tin nhắn cần đánh dấu.")
        val result = try {
            db.withTransaction {
                val message = conversationDao.findMessageByUid(messageUid)
                    ?: return@withTransaction AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Câu trả lời không còn tồn tại.")
                if (message.sender != "ai") {
                    return@withTransaction AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Chỉ đánh dấu câu trả lời AI.")
                }
                val version = outboxDao.nextVersion(AppConstants.SyncEntity.MESSAGE, message.uid, message.rowVersion)   // D2
                val updated = message.copy(bookmark = !message.bookmark, rowVersion = version)
                conversationDao.updateMessage(updated)
                outboxDao.enqueue(AppConstants.SyncEntity.MESSAGE, updated.uid, updated.rowVersion)
                AppResult.Success(updated.bookmark)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("History", "Không thể lưu bookmark", e)
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không thể lưu đánh dấu. Vui lòng thử lại.")
        }
        if (result is AppResult.Success) {
            try { scheduleSync() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("History", "Bookmark đã lưu, chưa hẹn được backup", e) }
        }
        return result
    }
}
