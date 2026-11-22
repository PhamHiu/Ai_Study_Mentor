package com.aistudymentor.data.remote.integration.fcm

import android.util.Log
import com.aistudymentor.BuildConfig
import com.aistudymentor.notification.NotificationHelper
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.usecase.profile.ObserveNotificationPreferencesUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.SecureStorage
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Nhận FCM (06, Mục 9.4 · 11, Mục 2.5):
 * - [onNewToken]: lưu token chờ trong `SecureStorage` (không qua Outbox) + hẹn đồng bộ. Token được gửi
 *   `PUT /me/fcm-token` lúc đăng nhập (`FinishLogin`) và ở bước FCM của `SyncWorker`.
 * - [onMessageReceived]: hiện thông báo theo công tắc ở màn Cá nhân + hẹn đồng bộ để pull `notification` về hộp thư.
 *
 * Server nên gửi tin **chỉ có `data`** (`title`, `body`, `type`): app ở nền mà tin có phần `notification` thì
 * Android tự hiện, KHÔNG qua hàm này ⇒ không lọc được theo công tắc và dùng channel mặc định (`notify_system`).
 */
@AndroidEntryPoint
class AppFirebaseMessagingService : FirebaseMessagingService() {

    @Inject lateinit var secureStorage: SecureStorage
    @Inject lateinit var syncScheduler: SyncScheduler
    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var observeNotificationPreferences: ObserveNotificationPreferencesUseCase

    override fun onNewToken(token: String) {
        // Chỉ bản debug: in token ra Logcat để gửi thử từ Firebase Console (HUONG_DAN_FIREBASE.md, Mục 3)
        if (BuildConfig.DEBUG) Log.d(TAG, "FCM token: $token")
        secureStorage.putString(SecureStorage.KEY_PENDING_FCM_TOKEN, token)
        syncScheduler.enqueue()
    }

    /** Chạy trên luồng nền của Firebase ⇒ được phép chờ ngắn để đọc lựa chọn thông báo. */
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = message.notification?.title ?: data[AppConstants.Notification.DATA_TITLE]
        val body = message.notification?.body ?: data[AppConstants.Notification.DATA_BODY]
        val type = notificationHelper.normalizeType(data[AppConstants.Notification.DATA_TYPE])

        // Chưa có hồ sơ trên máy (chưa đăng nhập / vừa đăng xuất) ⇒ null ⇒ không hiện, không đồng bộ
        val prefs = runBlocking {
            withTimeoutOrNull(PREFS_TIMEOUT_MS) { observeNotificationPreferences().first() }
        } ?: return

        // Thông báo luôn được tải về hộp thư, kể cả khi người dùng tắt hiển thị
        syncScheduler.enqueue()

        if (title.isNullOrBlank() || body.isNullOrBlank()) return
        if (!prefs.globalEnabled) return
        if (type == AppConstants.Notification.TYPE_REMINDER && !prefs.reminderEnabled) return
        notificationHelper.show(title, body, type)
    }

    private companion object {
        const val TAG = "AppFcm"
        const val PREFS_TIMEOUT_MS = 3_000L
    }
}
