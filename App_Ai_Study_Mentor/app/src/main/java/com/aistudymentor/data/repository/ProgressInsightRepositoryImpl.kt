package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProgressInsightEntity
import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.utils.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProgressInsightRepositoryImpl @Inject constructor(private val db: AppDatabase) : IProgressInsightRepository {
    override suspend fun currentOwnerUid() = db.profileDao().get()?.userUid

    override fun observe(period: String, fromMillis: Long?, untilMillis: Long?): Flow<InsightCacheSnapshotDto> {
        require(validWindow(period, fromMillis, untilMillis))
        return db.invalidationTracker.createFlow("users", "progress_insight_cache").map {
            db.withTransaction {
                val owner = currentOwnerUid() ?: return@withTransaction InsightCacheSnapshotDto(null, null)
                val row = db.progressInsightDao().get(owner, period)
                val report = row?.takeIf { it.fromMillis == fromMillis && it.untilMillis == untilMillis }?.let {
                    val content = runCatching { AppJson.decodeFromString<InsightDto>(it.contentJson) }.getOrNull()
                    content?.takeIf { validContent(it) && row.fingerprint.matches(Regex("[0-9a-f]{64}")) &&
                        row.generatedAt >= 0 }?.let { body -> StoredProgressInsightDto(
                        owner, period, fromMillis, untilMillis, row.fingerprint, body, row.generatedAt) }
                }
                InsightCacheSnapshotDto(owner, report)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)
    }

    override suspend fun save(report: StoredProgressInsightDto): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (!validWindow(report.period, report.fromMillis, report.untilMillis) ||
            !validContent(report.content) || !report.fingerprint.matches(Regex("[0-9a-f]{64}")) ||
            report.generatedAt < 0) return@withContext AppResult.Error(
                AppConstants.ErrorCode.VALIDATION, "Nhận xét không hợp lệ để lưu.")
        try {
            db.withTransaction {
                if (currentOwnerUid() != report.ownerUid) return@withTransaction AppResult.Error(
                    AppConstants.ErrorCode.FORBIDDEN, "Tài khoản đã thay đổi. Vui lòng mở lại Tiến độ.")
                val existing = db.progressInsightDao().get(report.ownerUid, report.period)
                if (existing != null && existing.generatedAt > report.generatedAt)
                    return@withTransaction AppResult.Success(Unit)
                db.progressInsightDao().put(ProgressInsightEntity(
                    existing?.uid ?: UUID.randomUUID().toString(), report.ownerUid, report.period,
                    report.fromMillis, report.untilMillis, report.fingerprint,
                    AppJson.encodeToString(report.content), report.generatedAt, existing?.localId ?: 0))
                AppResult.Success(Unit)
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Chưa lưu được nhận xét trên máy. Vui lòng thử lưu lại.")
        }
    }

    private fun validWindow(period: String, from: Long?, until: Long?) = when (period) {
        "ALL" -> from == null && until == null
        "WEEK", "MONTH" -> from != null && until != null && from < until
        else -> false
    }
    private fun validContent(content: InsightDto): Boolean = content.summary.isNotBlank() &&
        content.summary.length + (content.strengths + content.weakAreas + content.recommendations)
            .sumOf(String::length) <= 16_000
}
