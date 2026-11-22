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

    // ── Vòng đời dòng Outbox — chỉ SyncRepositoryImpl dùng (11 Mục 2.3, 3.4, 3.9) ──────────────────────────

    /** Lô PENDING để push: cha trước con theo [AppConstants.SyncEntity.ORDER], cùng loại theo `created_at`. */
    @Query("SELECT * FROM outbox WHERE status = '${AppConstants.SyncState.PENDING}' ORDER BY $ORDER_BY_ENTITY, created_at, local_id LIMIT :limit")
    abstract suspend fun getPendingBatch(limit: Int = AppConstants.Sync.PUSH_BATCH): List<OutboxEntity>

    /** Bắt đầu gửi các dòng này. */
    @Query("UPDATE outbox SET status = '${AppConstants.SyncState.SYNCING}', updated_at = :now WHERE local_id IN (:ids)")
    abstract suspend fun markSyncing(ids: List<Long>, now: Long = System.currentTimeMillis())

    /** Mất mạng / HTTP 429 ⇒ về PENDING, ghi lỗi, KHÔNG tăng `retry_count`. */
    @Query("UPDATE outbox SET status = '${AppConstants.SyncState.PENDING}', last_error = :lastError, updated_at = :now WHERE local_id = :id")
    abstract suspend fun markPending(id: Long, lastError: String, now: Long = System.currentTimeMillis())

    /**
     * 5xx / server trả RETRY ⇒ `retry_count + 1`; VƯỢT `MAX_RETRY` (lần lỗi thứ 6) ⇒ FAILED, còn lại PENDING.
     * (SQLite: mọi biểu thức trong SET dùng giá trị CŨ của `retry_count`.)
     */
    @Query(
        "UPDATE outbox SET retry_count = retry_count + 1, last_error = :error, updated_at = :now, " +
            "status = CASE WHEN retry_count + 1 > ${AppConstants.Sync.MAX_RETRY} THEN '${AppConstants.SyncState.FAILED}' ELSE '${AppConstants.SyncState.PENDING}' END WHERE local_id = :id"
    )
    abstract suspend fun markRetry(id: Long, error: String, now: Long = System.currentTimeMillis())

    /** Server trả REJECTED (dữ liệu sai) ⇒ FAILED; chỉ gửi lại khi người dùng bấm "Thử lại". */
    @Query("UPDATE outbox SET status = '${AppConstants.SyncState.FAILED}', last_error = :error, updated_at = :now WHERE local_id = :id")
    abstract suspend fun markFailed(id: Long, error: String, now: Long = System.currentTimeMillis())

    /** Lượt trước chết giữa chừng ⇒ mọi dòng SYNCING về PENDING (bước 0 của SyncWorker). */
    @Query("UPDATE outbox SET status = '${AppConstants.SyncState.PENDING}', updated_at = :now WHERE status = '${AppConstants.SyncState.SYNCING}'")
    abstract suspend fun resetSyncing(now: Long = System.currentTimeMillis())

    /**
     * D6: FAILED do lỗi TẠM (`SERVER_ERROR`, `PARENT_MISSING`, `NETWORK`) và `updated_at` < [before] (now − 24 giờ)
     * ⇒ PENDING, `retry_count = 0`. GIỮ `last_error` ⇒ D2 vẫn +1 khi sửa tiếp (bản cũ có thể đã tới server).
     */
    @Query(
        "UPDATE outbox SET status = '${AppConstants.SyncState.PENDING}', retry_count = 0, updated_at = :now WHERE status = '${AppConstants.SyncState.FAILED}' " +
            "AND last_error IN ('${AppConstants.ErrorCode.SERVER_ERROR}', '${AppConstants.ErrorCode.PARENT_MISSING}', '${AppConstants.ErrorCode.NETWORK}') AND updated_at < :before"
    )
    abstract suspend fun resetStaleFailed(before: Long, now: Long = System.currentTimeMillis())

    /** Pull nhận bản ghi đã xóa (D5 — xóa thắng sửa) / bản ghi đổi `uid` (GHI NHỚ #12) ⇒ bỏ dòng chờ của nó. */
    @Query("DELETE FROM outbox WHERE entity = :entity AND entity_uid = :uid")
    abstract suspend fun delete(entity: String, uid: String)

    /**
     * D6: người dùng bấm "Thử lại" ⇒ MỌI dòng FAILED (kể cả `VALIDATION_ERROR` / `FORBIDDEN`, và con `PARENT_MISSING`) ⇒ PENDING,
     * `retry_count = 0`. GIỮ `last_error` ⇒ D2 vẫn +1 khi sửa tiếp. @return số dòng đưa lại hàng chờ.
     */
    @Query("UPDATE outbox SET status = '${AppConstants.SyncState.PENDING}', retry_count = 0, updated_at = :now WHERE status = '${AppConstants.SyncState.FAILED}'")
    abstract suspend fun retryFailed(now: Long = System.currentTimeMillis()): Int

    /** D8: số bản ghi gửi lỗi. */
    @Query("SELECT COUNT(*) FROM outbox WHERE status = '${AppConstants.SyncState.FAILED}'")
    abstract suspend fun countFailed(): Int

    /** D8: đếm theo trạng thái cho Home / Cài đặt. */
    @Query(
        "SELECT COALESCE(SUM(status = '${AppConstants.SyncState.PENDING}'), 0) AS pending, COALESCE(SUM(status = '${AppConstants.SyncState.SYNCING}'), 0) AS syncing, " +
            "COALESCE(SUM(status = '${AppConstants.SyncState.FAILED}'), 0) AS failed FROM outbox"
    )
    abstract fun observeCounts(): Flow<OutboxCounts>

    companion object {
        /** `CASE` sắp theo vị trí trong [AppConstants.SyncEntity.ORDER] — `SyncOrderSqlTest` chặn lệch. */
        const val ORDER_BY_ENTITY = "CASE entity" +
            " WHEN '${AppConstants.SyncEntity.PROFILE}' THEN 0 WHEN '${AppConstants.SyncEntity.CONVERSATION}' THEN 1" +
            " WHEN '${AppConstants.SyncEntity.MESSAGE}' THEN 2 WHEN '${AppConstants.SyncEntity.GAME}' THEN 3" +
            " WHEN '${AppConstants.SyncEntity.ATTEMPT}' THEN 4 WHEN '${AppConstants.SyncEntity.XP}' THEN 5" +
            " WHEN '${AppConstants.SyncEntity.AI_USAGE}' THEN 6 WHEN '${AppConstants.SyncEntity.USER_REWARD}' THEN 7" +
            " WHEN '${AppConstants.SyncEntity.NOTIFICATION}' THEN 8 WHEN '${AppConstants.SyncEntity.FEEDBACK}' THEN 9 ELSE 99 END"
    }
}

/** D8 — số dòng Outbox theo trạng thái. */
data class OutboxCounts(val pending: Int, val syncing: Int, val failed: Int)
