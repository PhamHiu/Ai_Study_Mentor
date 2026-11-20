package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.file.ProgressJsonStore
import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.utils.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProgressInsightRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val files: ProgressJsonStore
) : IProgressInsightRepository {
    override suspend fun currentOwnerUid() = db.profileDao().get()?.userUid

    override fun observe(period: String, fromMillis: Long?, untilMillis: Long?): Flow<InsightCacheSnapshotDto> {
        require(validWindow(period, fromMillis, untilMillis))
        return combine(db.invalidationTracker.createFlow("users"), files.changes) { _, _ ->
            db.withTransaction {
                val owner = currentOwnerUid() ?: return@withTransaction InsightCacheSnapshotDto(null, null)
                val report = files.insight(owner, period)?.takeIf {
                    it.fromMillis == fromMillis && it.untilMillis == untilMillis &&
                        validContent(it.content) && it.fingerprint.matches(Regex("[0-9a-f]{64}")) && it.generatedAt >= 0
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
                files.saveInsight(report)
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
