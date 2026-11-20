package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import javax.inject.Inject

/**
 * Nút "Đồng bộ ngay" ở mục "Đồng bộ và ngoại tuyến" của Hồ sơ (11, Mục 2.5 · 3.9).
 * Chỉ hẹn 1 lượt `SyncWorker`; chưa có mạng thì WorkManager tự chạy khi có mạng.
 */
class RequestSyncUseCase @Inject constructor(
    private val syncRepository: ISyncRepository
) {
    operator fun invoke() = syncRepository.requestSync()
}
