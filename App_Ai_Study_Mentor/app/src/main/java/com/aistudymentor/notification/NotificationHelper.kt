package com.aistudymentor.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.utils.AppConstants.Notification as N
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hiển thị thông báo push (06, Mục 9.4): 1 channel cho mỗi loại (reminder · mistake · motivation · summary · system),
 * bấm vào ⇒ [MainActivity] với extra `open = notifications`.
 * Chỉ lo phần hiển thị; lọc theo công tắc của người dùng do [com.aistudymentor.data.remote.integration.fcm.AppFirebaseMessagingService] làm.
 */
@Singleton
class NotificationHelper @Inject constructor(@ApplicationContext private val context: Context) {

    /** Tạo channel (gọi lại nhiều lần không sao). Gọi khi mở app để người dùng thấy đủ loại trong Cài đặt Android. */
    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = N.CHANNEL_TYPES.map { type ->
            val (name, desc) = channelText(type)
            NotificationChannel(channelId(type), context.getString(name), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(desc) }
        }
        manager.createNotificationChannels(channels)
    }

    /** Hiện 1 thông báo. Máy chặn quyền thông báo (Android 13+) ⇒ bỏ qua, không lỗi. */
    fun show(title: String, body: String, type: String?) {
        if (!canPost()) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(N.EXTRA_OPEN, N.OPEN_INBOX)
        }
        val tap = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId(normalizeType(type)))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        try {
            // id khác nhau ⇒ nhiều thông báo không đè nhau
            NotificationManagerCompat.from(context).notify(System.currentTimeMillis().toInt(), notification)
        } catch (_: SecurityException) {
            // Người dùng thu hồi quyền ngay lúc đang hiện ⇒ bỏ qua
        }
    }

    /** Có được phép hiện thông báo không: quyền POST_NOTIFICATIONS (Android 13+) và người dùng không tắt toàn bộ trong Cài đặt. */
    fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Loại lạ hoặc thiếu ⇒ `system`. */
    fun normalizeType(type: String?): String =
        type?.lowercase()?.takeIf { it in N.CHANNEL_TYPES } ?: N.TYPE_SYSTEM

    private fun channelId(type: String) = N.CHANNEL_PREFIX + type

    private fun channelText(type: String): Pair<Int, Int> = when (type) {
        N.TYPE_REMINDER -> R.string.notify_channel_reminder to R.string.notify_channel_reminder_desc
        N.TYPE_MISTAKE -> R.string.notify_channel_mistake to R.string.notify_channel_mistake_desc
        N.TYPE_MOTIVATION -> R.string.notify_channel_motivation to R.string.notify_channel_motivation_desc
        N.TYPE_SUMMARY -> R.string.notify_channel_summary to R.string.notify_channel_summary_desc
        else -> R.string.notify_channel_system to R.string.notify_channel_system_desc
    }
}
