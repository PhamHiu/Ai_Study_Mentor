package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.NetworkMonitor
import javax.inject.Inject

/**
 * Vuốt xuống để làm mới ở các màn chính (11, Mục 2.5 "kéo làm mới"): hẹn 1 lượt đồng bộ đầy đủ ngay (tải lên + tải về).
 * Chưa có mạng thì WorkManager tự chạy khi có mạng.
 */
class RequestSyncUseCase @Inject constructor(
    private val syncRepository: ISyncRepository,
    private val networkMonitor: NetworkMonitor
) {
    /** @return `true` nếu đang có mạng (lượt chạy ngay); `false` ⇒ đã hẹn, chạy khi có mạng. */
    operator fun invoke(): Boolean {
        syncRepository.requestSync()
        return networkMonitor.isOnlineNow()
    }
}
