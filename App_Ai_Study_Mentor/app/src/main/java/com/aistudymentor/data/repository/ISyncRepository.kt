package com.aistudymentor.data.repository

import com.aistudymentor.data.repository.sync.SyncOutcome
import com.aistudymentor.data.repository.sync.SyncStatus
import kotlinx.coroutines.flow.Flow
import com.aistudymentor.utils.AppResult

/**
 * Nơi duy nhất nói chuyện với server về dữ liệu (06, Mục 5.1 · 11, Mục 3.3). Chủ: A.
 *
 * Giai đoạn Đăng nhập mới có: [prepareForUser], [pendingCount], [sendPendingFcmToken].
 * Giai đoạn Đồng bộ thêm: `loadAfterLogin`, `refreshConfig`, `pushOutbox`, `pullAll`, `requestSync`.
 */
interface ISyncRepository {

    /**
     * Gọi mỗi khi có phiên của [userUid] (đăng nhập mới hoặc khôi phục phiên), TRƯỚC khi đọc/ghi Room.
     * Room đang chứa dữ liệu của user khác ⇒ xóa con trỏ pull trước, `clearAllTables()` sau, rồi lưu `owner_uid`.
     * Cùng user ⇒ giữ nguyên.
     *
     * Hỏi xác nhận khi còn mục chưa sao lưu được làm lúc ĐĂNG XUẤT (`LogoutUseCase`), vì đăng nhập
     * Facebook trả phiên qua deep link nên không có chỗ hỏi lại giữa chừng.
     */
    suspend fun prepareForUser(userUid: String)

    /** Số mục trong Outbox chưa gửi được lên server. */
    suspend fun pendingCount(): Int

    /**
     * Gửi FCM token (`PUT /me/fcm-token`): token chờ, không có thì token hiện tại của Firebase. Gọi lúc đăng nhập và
     * MỖI lượt đồng bộ (server trùng token thì bỏ qua); Firebase không có token ⇒ `Success` ngay.
     * 403 `ACCOUNT_LOCKED` ⇒ trả lỗi để UseCase đăng xuất + báo "Tài khoản đã bị khóa".
     */
    suspend fun sendPendingFcmToken(): AppResult<Unit>

    /**
     * `GET /config?version=<đang có>` (05 Mục 5.7). `changed = true` ⇒ thay toàn bộ `app_settings` + cập nhật `level_rewards`
     * trong 1 transaction. Trả `latestSeq` (D9 — bỏ qua pull loại không có gì mới). Lỗi (mạng, 403…) ⇒ giữ cấu hình đang có.
     */
    suspend fun refreshConfig(): AppResult<Map<String, Long>>

    /**
     * Sau đăng nhập, khi hồ sơ trên máy chưa đủ (máy mới / cài lại): `GET /config` bản đủ + pull CHỈ `profile` (11 Mục 3.3)
     * ⇒ quyết định màn đúng (Home thay vì nhập hồ sơ). Các loại khác khôi phục ở nền qua [requestSync].
     * Lỗi mạng ⇒ `NETWORK` (người gọi vẫn cho vào app) · bị khóa ⇒ `ACCOUNT_LOCKED`.
     */
    suspend fun loadAfterLogin(): AppResult<Unit>

    /**
     * 1 lượt đồng bộ (11 Mục 2.5, trừ bước 3 hỏi AI — `SyncWorker` làm): dọn ⇒ `refreshConfig` ⇒ FCM ⇒ push ⇒ pull (tải lại toàn bộ
     * khi quá `TOMBSTONE_DAYS`) ⇒ pull xong lưu `last_sync_at`; lượt có lỗi lưu `last_sync_error` (D8), lượt xong hết thì xóa.
     */
    suspend fun runSync(now: Long = System.currentTimeMillis()): SyncOutcome

    /** Nút "Đồng bộ" (màn Đồng bộ): như [runSync] nhưng chỉ tải lên (dọn ⇒ cấu hình ⇒ FCM ⇒ push), không pull. */
    suspend fun runPush(now: Long = System.currentTimeMillis()): SyncOutcome

    /**
     * Nút "Khôi phục" (màn Đồng bộ): dọn ⇒ cấu hình ⇒ FCM ⇒ pull TẢI LẠI TOÀN BỘ (11 Mục 3.7: con trỏ về 0, bản ghi server không trả
     * và không còn trong Outbox bị xóa ở máy). Thay đổi chưa tải lên (còn trong Outbox) được giữ. Không push.
     */
    suspend fun runRestore(now: Long = System.currentTimeMillis()): SyncOutcome

    /** D6 "Thử lại": mọi mục FAILED về hàng chờ (chưa gửi — người gọi hẹn [requestSync]). @return số mục. */
    suspend fun retryFailed(): Int

    /** D8 (11 Mục 3.9): đang đồng bộ · số chờ / lỗi trong Outbox · lần thành công cuối · lỗi lượt gần nhất — phát lại khi Outbox / WorkManager đổi. */
    fun observeStatus(): Flow<SyncStatus>

    /** Hẹn 1 lượt đồng bộ đầy đủ NGAY (mở app, vuốt làm mới) — bỏ lượt đang chờ thử lại; chưa có mạng ⇒ WorkManager tự chạy khi có mạng. */
    fun requestSync()

    /** Hẹn 1 lượt [runPush] (chưa có mạng ⇒ chạy khi có mạng). */
    fun requestPush()

    /** Hẹn 1 lượt [runRestore] (chưa có mạng ⇒ chạy khi có mạng). */
    fun requestRestore()
}
