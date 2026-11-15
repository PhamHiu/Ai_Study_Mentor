package com.aistudymentor.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Theo dõi có mạng hay không (06, Mục 4 — `utils/NetworkMonitor.kt`).
 *
 * Dùng cho:
 * - Repository: quyết định gọi AI ngay hay giữ câu hỏi `RECEIVED` chờ mạng (B).
 * - Banner "Đang offline" trên màn hình (qua UseCase ⇒ ViewModel, không tiêm thẳng vào Fragment).
 *
 * "Có mạng" = mạng có khả năng INTERNET và đã được hệ thống xác thực (VALIDATED).
 */
@Singleton
class NetworkMonitor @Inject constructor(@ApplicationContext context: Context) {

    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)

    /** Kiểm tra ngay lúc gọi. */
    fun isOnlineNow(): Boolean {
        val caps = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /**
     * Luồng trạng thái mạng: phát giá trị hiện tại ngay khi collect, sau đó phát mỗi khi đổi.
     * Ngừng collect ⇒ tự hủy đăng ký callback (không rò rỉ).
     */
    val isOnline: Flow<Boolean> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(isOnlineNow()) }
            override fun onLost(network: Network) { trySend(isOnlineNow()) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(isOnlineNow()) }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, callback)
        trySend(isOnlineNow())                                   // giá trị ban đầu
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
}
