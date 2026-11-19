package com.aistudymentor.data.repository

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
     * Gửi FCM token đang chờ (`PUT /me/fcm-token`); không có token chờ ⇒ `Success` ngay.
     * 403 `ACCOUNT_LOCKED` ⇒ trả lỗi để UseCase đăng xuất + báo "Tài khoản đã bị khóa".
     */
    suspend fun sendPendingFcmToken(): AppResult<Unit>

    /** Hẹn 1 lượt đồng bộ ngay (nút "Đồng bộ ngay" ở Hồ sơ); chưa có mạng ⇒ WorkManager tự chạy khi có mạng. */
    fun requestSync()
}
