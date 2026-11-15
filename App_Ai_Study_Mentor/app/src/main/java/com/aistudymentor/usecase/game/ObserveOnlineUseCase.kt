package com.aistudymentor.usecase.game

import com.aistudymentor.utils.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Có mạng hay không, phát lại mỗi khi đổi (prototype "Popup tạo trò chơi": mất mạng ⇒ khóa nút tạo game).
 * Tạo game phải gọi AI nên cần mạng; làm game đã lưu thì không cần.
 * ViewModel đọc qua UseCase này, không tiêm thẳng [NetworkMonitor] (xem KDoc của `NetworkMonitor`).
 */
class ObserveOnlineUseCase @Inject constructor(
    private val networkMonitor: NetworkMonitor
) {
    operator fun invoke(): Flow<Boolean> = networkMonitor.isOnline
}
