package com.aistudymentor.data.repository

import kotlinx.coroutines.flow.Flow

/**
 * Lựa chọn thông báo của TỪNG tài khoản trên máy này (màn Cá nhân, mục Ứng dụng).
 *
 * - [globalEnabled]: công tắc tổng "Thông báo".
 * - [reminderEnabled]: công tắc con "Thông báo nhắc ôn tập" — giữ nguyên giá trị khi tổng tắt.
 *
 * Mặc định cả hai BẬT: prototype `m-profile` vẽ công tắc nhắc ôn ở trạng thái bật; công tắc tổng là yêu cầu bổ sung,
 * bật để không làm tắt ngầm nhắc ôn. Đây là quyết định triển khai, không có trong tài liệu.
 */
data class NotificationPreferences(
    val globalEnabled: Boolean = true,
    val reminderEnabled: Boolean = true
) {
    /** Nhắc ôn chỉ thực sự được gửi khi cả 2 công tắc bật VÀ máy cho phép hiện thông báo. */
    fun isReminderEffective(osPermissionGranted: Boolean): Boolean =
        globalEnabled && reminderEnabled && osPermissionGranted
}

/**
 * Chỉ lưu trên máy (mã hóa bằng Keystore qua `SecureStorage`), theo `userUid` ⇒ đổi tài khoản không lẫn lựa chọn.
 * Server chưa có chỗ lưu và chưa lọc FCM theo lựa chọn này ⇒ chưa đồng bộ sang máy khác.
 */
interface INotificationPreferenceRepository {
    fun observe(userUid: String): Flow<NotificationPreferences>
    suspend fun setGlobalEnabled(userUid: String, enabled: Boolean)
    suspend fun setReminderEnabled(userUid: String, enabled: Boolean)
}
