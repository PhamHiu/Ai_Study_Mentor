package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.NetworkMonitor
import javax.inject.Inject

/**
 * Nút "Đồng bộ" ở màn Đồng bộ: đưa mục gửi lỗi về hàng chờ (D6 — 11 Mục 3.4) RỒI hẹn 1 lượt chỉ tải lên.
 * Chưa có mạng thì WorkManager tự chạy khi có mạng. @return `true` nếu đang có mạng (lượt chạy ngay).
 */
class PushToServerUseCase @Inject constructor(
    private val syncRepository: ISyncRepository,
    private val networkMonitor: NetworkMonitor
) {
    suspend operator fun invoke(): Boolean {
        syncRepository.retryFailed()
        syncRepository.requestPush()
        return networkMonitor.isOnlineNow()
    }
}
