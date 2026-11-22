package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aistudymentor.data.local.entity.NotificationEntity
import kotlinx.coroutines.flow.Flow

/** Dao KHUNG của `notifications` — dùng ở giai đoạn Thông báo (06, Mục 3). */
@Dao
interface NotificationDao {

    /** Thêm thông báo tải về; đã có `uid` thì bỏ qua (cập nhật làm ở SyncHandler theo 06, Mục 6.4). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(notification: NotificationEntity): Long

    @Query("SELECT * FROM notifications WHERE uid = :uid")
    suspend fun findByUid(uid: String): NotificationEntity?

    /** Pull: ghi bản server (`ISyncHandler`). */
    @Update
    suspend fun update(notification: NotificationEntity)

    /** Đối chiếu tải lại toàn bộ (11 Mục 3.7). */
    @Query("SELECT uid FROM notifications")
    suspend fun getAllUids(): List<String>

    /** Pull nhận dấu xóa (Admin xóa — D5). */
    @Query("DELETE FROM notifications WHERE uid = :uid")
    suspend fun deleteByUid(uid: String)

    /** Hộp thư: mới gửi trước. */
    @Query("SELECT * FROM notifications ORDER BY sent_at DESC")
    fun observeAll(): Flow<List<NotificationEntity>>

    /** Số chưa đọc — badge chuông. */
    @Query("SELECT COUNT(*) FROM notifications WHERE is_read = 0")
    fun observeUnreadCount(): Flow<Int>

    /**
     * Đánh dấu đã đọc (R11). [version] = `outboxDao.nextVersion(NOTIFICATION, uid, rowVersion)` (D2, 11 Mục 3.2) — Repository
     * tính trong transaction rồi ghi Outbox `notification` cùng transaction.
     */
    @Query("UPDATE notifications SET is_read = 1, row_version = :version WHERE uid = :uid AND is_read = 0")
    suspend fun markRead(uid: String, version: Int): Int
}
