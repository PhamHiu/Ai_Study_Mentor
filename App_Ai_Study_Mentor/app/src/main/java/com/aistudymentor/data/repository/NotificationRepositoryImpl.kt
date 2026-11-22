package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.NotificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Xem [INotificationRepository]. */
class NotificationRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val notificationDao: NotificationDao,
    private val outboxDao: OutboxDao,
    private val syncScheduler: SyncScheduler
) : INotificationRepository {

    override fun observeNotifications(): Flow<List<NotificationEntity>> = notificationDao.observeAll()

    override fun observeUnreadCount(): Flow<Int> = notificationDao.observeUnreadCount()

    override suspend fun markRead(uid: String): AppResult<Unit> {
        // Đọc + nextVersion + ghi + enqueue trong CÙNG transaction (P9 của A0) ⇒ không ghi đè bản pull đang áp dụng
        val changed = db.withTransaction {
            val n = notificationDao.findByUid(uid) ?: return@withTransaction null
            if (n.isRead) return@withTransaction false
            val version = outboxDao.nextVersion(AppConstants.SyncEntity.NOTIFICATION, uid, n.rowVersion)   // D2
            notificationDao.markRead(uid, version)
            outboxDao.enqueue(AppConstants.SyncEntity.NOTIFICATION, uid, version)
            true
        } ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy thông báo")
        if (changed) syncScheduler.enqueue()
        return AppResult.Success(Unit)
    }
}
