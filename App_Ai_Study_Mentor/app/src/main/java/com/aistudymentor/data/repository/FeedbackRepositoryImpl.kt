package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.FeedbackDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * [Bước 5 — RepositoryImpl] MẪU CHUNG "ghi Room trước, backup sau" (06, Mục 10, luật A4).
 *
 * Cả nhóm làm theo đúng 3 bước trong [send]:
 * 1. Ghi dữ liệu thật + `outboxDao.enqueue(...)` trong CÙNG 1 transaction.
 * 2. Hẹn đồng bộ `syncScheduler.enqueue()` (chạy nền khi có mạng).
 * 3. Trả kết quả NGAY — không chờ server.
 */
class FeedbackRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val feedbackDao: FeedbackDao,
    private val outboxDao: OutboxDao,
    private val syncScheduler: SyncScheduler
) : IFeedbackRepository {

    override suspend fun send(category: String, content: String): AppResult<Long> {
        val now = System.currentTimeMillis()

        // 1. Dữ liệu + Outbox trong 1 transaction: app tắt giữa chừng thì cả 2 cùng không được ghi
        val localId = db.withTransaction {
            val feedback = FeedbackEntity(category = category, content = content, createdAt = now, updatedAt = now)
            val id = feedbackDao.insert(feedback)
            outboxDao.enqueue(AppConstants.SyncEntity.FEEDBACK, feedback.uid, version = 1, now = now)   // bảng chỉ thêm ⇒ version 1
            id
        }

        // 2. Hẹn backup chạy nền (giai đoạn demo: dòng outbox đứng ở PENDING là đúng — 09, Mục 4.2)
        syncScheduler.enqueue()

        // 3. Xong ngay
        return AppResult.Success(localId)
    }

    override fun observeMine(): Flow<List<FeedbackEntity>> = feedbackDao.observeAll()
}
