package com.aistudymentor.usecase.progress

import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.utils.AppJson
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/** Nhận xét gắn với kỳ + snapshot; không lưu cả lịch sử dài vào SavedStateHandle. */
@Serializable
data class ProgressInsight(
    val period: ProgressPeriod,
    val window: ProgressWindow,
    val statisticsFingerprint: String,
    val content: InsightDto,
    val generatedAt: Long,
    val ownerUid: String? = null,
    val savedLocally: Boolean = false
) {
    fun toStored() = ownerUid?.let { com.aistudymentor.data.remote.dto.progress.StoredProgressInsightDto(
        it, period.name, window.fromMillis, window.untilMillis, statisticsFingerprint, content, generatedAt) }

    fun isFor(summary: ProgressSummary) = period == summary.period && window == summary.window
    fun isStale(summary: ProgressSummary) = statisticsFingerprint != fingerprint(summary)

    /** Chủ đề gợi ý để điền vào form C; người dùng vẫn sửa/xác nhận trước khi gọi AI tạo bài. */
    val suggestedTopic: String? get() =
        (content.weakAreas + content.recommendations).firstOrNull { it.isNotBlank() }?.trim()?.take(160)

    companion object {
        fun fingerprint(summary: ProgressSummary): String {
            val bytes = AppJson.encodeToString(summary.statistics).toByteArray(Charsets.UTF_8)
            return MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        }
    }
}
