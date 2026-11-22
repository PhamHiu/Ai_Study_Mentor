package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.aistudymentor.data.local.entity.OutboxEntity
import com.aistudymentor.utils.AppConstants
import kotlinx.coroutines.flow.Flow

/**
 * Truy vấn bảng `outbox` (06, Mục 6.1, 6.5).
 *
 * Ai được dùng (luật A3): chỉ Repository.
 * - RepositoryImpl nghiệp vụ (Feedback, Chat, Game…): chỉ gọi [enqueue].
 * - `SyncRepositoryImpl` (giai đoạn Đồng bộ): đọc và cập nhật trạng thái.
 *
 * Viết dạng `abstract class` (không phải interface) để có hàm [enqueue] có thân hàm.
 */
@Dao
abstract class OutboxDao {

    /** Tìm dòng của 1 bản ghi; `null` nếu bản ghi đó không chờ backup. */
    @Query("SELECT * FROM outbox WHERE entity = :entity AND entity_uid = :uid")
    abstract suspend fun find(entity: String, uid: String): OutboxEntity?

    @Insert
    protected abstract suspend fun insert(row: OutboxEntity): Long

    /** Bản ghi được sửa thêm ⇒ cập nhật version cần gửi, đưa về PENDING, reset số lần thử. */
    @Query(
        "UPDATE outbox SET queued_version = :version, status = '${AppConstants.SyncState.PENDING}', " +
            "retry_count = 0, last_error = NULL, updated_at = :now WHERE local_id = :id"
    )
    protected abstract suspend fun requeue(id: Long, version: Int, now: Long)

    /**
     * Gửi xong: chỉ xóa khi KHÔNG có bản sửa mới hơn bản vừa gửi.
     * @return số dòng đã xóa. Trả 0 ⇒ người dùng đã sửa tiếp trong lúc gửi ⇒ để lượt sau gửi bản mới.
     */
    @Query("DELETE FROM outbox WHERE local_id = :id AND queued_version <= :sentVersion")
    abstract suspend fun deleteIfSent(id: Long, sentVersion: Int): Int

    /** Số bản ghi chưa backup (PENDING, SYNCING, FAILED) — dùng cho Home / hỏi lại khi đăng xuất. */
    @Query("SELECT COUNT(*) FROM outbox")
    abstract suspend fun countPending(): Int

    /**
     * Theo dõi trạng thái backup của 1 bản ghi để hiện icon:
     * `null` = đã đồng bộ · PENDING / SYNCING = chờ · FAILED = lỗi (06, Mục 6.2).
     */
    @Query("SELECT status FROM outbox WHERE entity = :entity AND entity_uid = :uid")
    abstract fun observeState(entity: String, uid: String): Flow<String?>

    /**
     * HÀM DUY NHẤT để xếp 1 bản ghi vào hàng chờ backup.
     *
     * - Chưa có dòng ⇒ thêm dòng PENDING.
     * - Đã có (kể cả đang SYNCING / FAILED) ⇒ cập nhật [version], về PENDING, `retry_count = 0`.
     *
     * Quan trọng: Repository gọi hàm này BÊN TRONG `db.withTransaction { … }` cùng lúc ghi dữ liệu
     * thật ⇒ app crash giữa chừng cũng không có dữ liệu "đã lưu mà không được backup".
     *
     * @param entity `AppConstants.SyncEntity.*`
     * @param uid `uid` của bản ghi
     * @param version `row_version` hiện tại của bản ghi (bảng chỉ thêm: 1)
     */
    @Transaction
    open suspend fun enqueue(entity: String, uid: String, version: Int, now: Long = System.currentTimeMillis()) {
        val row = find(entity, uid)
        if (row == null) {
            insert(
                OutboxEntity(
                    entity = entity, entityUid = uid, queuedVersion = version,
                    status = AppConstants.SyncState.PENDING, createdAt = now, updatedAt = now
                )
            )
        } else {
            requeue(row.localId, version, now)
        }
    }

    /**
     * `row_version` mới cho 1 lần SỬA bản ghi, theo D2 ([OutboxVersion], 11 Mục 3.2): bản hiện tại chưa gửi lần nào
     * ⇒ giữ [current]; còn lại ⇒ +1. Dùng cho mọi chỗ sửa thay cho tự `+1`; thao tác XÓA (D5) vẫn `+1`.
     *
     * ⚠️ Chỉ gọi BÊN TRONG `db.withTransaction { }` của Repository, cùng transaction với lệnh ghi bản ghi + [enqueue]
     * (đọc ngoài ⇒ SyncWorker có thể đổi dòng sang SYNCING / xóa ở giữa ⇒ giữ version sai ⇒ mất bản sửa mới).
     *
     * @param current `row_version` hiện tại của bản ghi — đọc trong CÙNG transaction.
     */
    open suspend fun nextVersion(entity: String, uid: String, current: Int): Int =
        OutboxVersion.next(find(entity, uid), current)

    // Giai đoạn Đồng bộ (SyncRepositoryImpl) thêm: markSyncing, markPending, markRetry, markFailed, getPendingBatch…
}
