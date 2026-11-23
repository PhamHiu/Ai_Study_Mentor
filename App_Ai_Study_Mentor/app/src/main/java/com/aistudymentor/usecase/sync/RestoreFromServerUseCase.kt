package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.NetworkMonitor
import javax.inject.Inject

/**
 * Nút "Khôi phục" ở màn Đồng bộ: hẹn 1 lượt tải lại toàn bộ dữ liệu từ server (giữ thay đổi chưa tải lên).
 * @return `true` nếu đang có mạng (lượt chạy ngay); `false` ⇒ WorkManager chạy khi có mạng.
 */
class RestoreFromServerUseCase @Inject constructor(
    private val syncRepository: ISyncRepository,
    private val networkMonitor: NetworkMonitor
) {
    operator fun invoke(): Boolean {
        syncRepository.requestRestore()
        return networkMonitor.isOnlineNow()
    }
}
