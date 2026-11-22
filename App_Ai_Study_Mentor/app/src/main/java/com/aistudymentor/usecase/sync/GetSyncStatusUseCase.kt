package com.aistudymentor.usecase.sync

import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.data.repository.sync.SyncStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** D8 (11 Mục 3.9): trạng thái đồng bộ cả lượt — Home / Cá nhân hiện "Đang đồng bộ…", "Chờ 3 · Lỗi 1", "Lần cuối 10:25". */
class GetSyncStatusUseCase @Inject constructor(private val syncRepository: ISyncRepository) {
    operator fun invoke(): Flow<SyncStatus> = syncRepository.observeStatus()
}
