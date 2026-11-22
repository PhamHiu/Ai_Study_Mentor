package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.remote.dto.record.AiUsageLogDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/** `ai_usage_logs` — bảng chỉ thêm (`rowVersion` luôn 1); server chỉ trả 2 ngày gần nhất (đếm quota trên máy mới). */
class AiUsageSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.AI_USAGE

    override suspend fun loadChange(uid: String): SyncChangeDto? = db.aiUsageDao().findByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, rowVersion = 1, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = db.aiUsageDao().findByUid(item.uid)
        val action = SyncApplyRule.decide(local?.let { 1 }, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, item.decodeNormalized(AiUsageLogDto.serializer()).second)
        if (action == SyncAction.INSERT) {
            val dto = AppJson.decodeFromJsonElement(AiUsageLogDto.serializer(), item.data)
            db.aiUsageDao().insert(AiUsageLogEntity(uid = item.uid, feature = dto.feature, provider = dto.provider, model = dto.model,
                inputTokens = dto.inputTokens, outputTokens = dto.outputTokens, status = dto.status, errorMessage = dto.errorMessage,
                createdAt = DateUtils.parseIso(dto.createdAt)))
        }
        return true
    }

    private fun toDto(e: AiUsageLogEntity) = AiUsageLogDto(e.feature, e.provider, e.model, e.inputTokens, e.outputTokens,
        e.status, e.errorMessage, DateUtils.toIso(e.createdAt))
}
