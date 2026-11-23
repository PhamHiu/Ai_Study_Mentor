package com.aistudymentor.data.remote.integration.fcm

import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.coroutines.resume

/** Lấy FCM token hiện tại của máy (06, Mục 9.4). Interface để test thay bản giả. Chỉ Repository dùng (A3, A6). */
fun interface FcmTokenSource {
    /** Token hiện tại; Firebase chưa cấu hình / lỗi / quá hạn chờ ⇒ `null`. */
    suspend fun currentToken(): String?
}

/**
 * `FirebaseMessaging.token`. `onNewToken` chỉ chạy khi token mới sinh (thường 1 lần / lần cài) ⇒ phải hỏi trực tiếp
 * để gửi lại token cho user vừa đăng nhập.
 */
class FirebaseFcmTokenSource @Inject constructor() : FcmTokenSource {
    override suspend fun currentToken(): String? = withTimeoutOrNull(TIMEOUT_MS) {
        suspendCancellableCoroutine { cont ->
            // Thiếu google-services.json ⇒ Firebase chưa khởi tạo ⇒ getInstance() ném lỗi
            val task = runCatching { FirebaseMessaging.getInstance().token }.getOrNull()
            if (task == null) cont.resume(null)
            else task.addOnCompleteListener { t ->
                if (cont.isActive) cont.resume(if (t.isSuccessful) t.result else null)
            }
        }
    }

    private companion object { const val TIMEOUT_MS = 10_000L }
}
