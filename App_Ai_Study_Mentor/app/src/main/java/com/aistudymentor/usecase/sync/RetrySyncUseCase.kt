package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import javax.inject.Inject

/** Nút "Thử lại" (D6 — 11 Mục 3.4): đưa mọi mục gửi lỗi về hàng chờ rồi hẹn 1 lượt đồng bộ. */
class RetrySyncUseCase @Inject constructor(private val syncRepository: ISyncRepository) {
    suspend operator fun invoke() {
        syncRepository.retryFailed()
        syncRepository.requestSync()
    }
}
