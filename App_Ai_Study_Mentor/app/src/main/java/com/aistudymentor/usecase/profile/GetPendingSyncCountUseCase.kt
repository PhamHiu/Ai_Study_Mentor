package com.aistudymentor.usecase.profile

import com.aistudymentor.data.repository.ISyncRepository
import javax.inject.Inject

/** Số mục còn chờ sao lưu lên server — dòng "Đồng bộ & ngoại tuyến" ở màn Cá nhân. */
class GetPendingSyncCountUseCase @Inject constructor(
    private val syncRepository: ISyncRepository
) {
    suspend operator fun invoke(): Int = syncRepository.pendingCount()
}
