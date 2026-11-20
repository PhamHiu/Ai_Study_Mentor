package com.aistudymentor.data.repository

import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

interface IProgressInsightRepository {
    suspend fun currentOwnerUid(): String?
    fun observe(period: String, fromMillis: Long?, untilMillis: Long?): Flow<InsightCacheSnapshotDto>
    /** Kiểm lại owner, không ghi đè report mới hơn nếu phản hồi cũ tới muộn. */
    suspend fun save(report: StoredProgressInsightDto): AppResult<Unit>
}
