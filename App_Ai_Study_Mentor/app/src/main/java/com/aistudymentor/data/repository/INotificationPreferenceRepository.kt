package com.aistudymentor.data.repository

import kotlinx.coroutines.flow.Flow

/**
 * Lựa chọn thông báo của TỪNG tài khoản trên máy này (màn Cá nhân, mục Ứng dụng).
 *
 * - [globalEnabled]: công tắc DUY NHẤT "Thông báo" — gồm cả nhắc ôn tập (đã gom công tắc "Thông báo nhắc ôn tập" vào đây).
 *
 * Mặc định BẬT (prototype `m-profile` vẽ công tắc ở trạng thái bật).
 */
data class NotificationPreferences(
    val globalEnabled: Boolean = true
) {
    /** Nhắc ôn chỉ thực sự được gửi khi công tắc bật VÀ máy cho phép hiện thông báo. */
    fun isReminderEffective(osPermissionGranted: Boolean): Boolean =
        globalEnabled && osPermissionGranted
}

/**
 * Chỉ lưu trên máy (mã hóa bằng Keystore qua `SecureStorage`), theo `userUid` ⇒ đổi tài khoản không lẫn lựa chọn.
 * Server chưa có chỗ lưu và chưa lọc FCM theo lựa chọn này ⇒ chưa đồng bộ sang máy khác.
 */
interface INotificationPreferenceRepository {
    fun observe(userUid: String): Flow<NotificationPreferences>
    suspend fun setGlobalEnabled(userUid: String, enabled: Boolean)
}
