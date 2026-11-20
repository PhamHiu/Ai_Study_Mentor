package com.aistudymentor.data.remote.dto.progress

/** Chỉ cho lưu cục bộ; ownerUid không được đưa vào prompt. */
@kotlinx.serialization.Serializable
data class StoredProgressInsightDto(
    val ownerUid: String, val period: String, val fromMillis: Long?, val untilMillis: Long?,
    val fingerprint: String, val content: InsightDto, val generatedAt: Long
)
data class InsightCacheSnapshotDto(val ownerUid: String?, val report: StoredProgressInsightDto?)
