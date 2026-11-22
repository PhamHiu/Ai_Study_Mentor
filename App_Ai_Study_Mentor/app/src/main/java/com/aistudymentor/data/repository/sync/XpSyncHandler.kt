package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.remote.dto.record.XpEntryDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `xp_ledger` — bảng chỉ thêm (`rowVersion` luôn 1). Pull chỉ thêm bản chưa có; `total_xp` / `level` / streak
 * do `SyncRepositoryImpl` tính lại từ `xp_ledger` sau trang pull (A3, 11 Mục 3.1).
 */
class XpSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.XP

    override suspend fun loadChange(uid: String): SyncChangeDto? = db.gamificationDao().findXpByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, rowVersion = 1, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = db.gamificationDao().findXpByUid(item.uid)
        val action = SyncApplyRule.decide(local?.let { 1 }, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, item.decodeNormalized(XpEntryDto.serializer()).second)
        if (action == SyncAction.INSERT) {
            val dto = AppJson.decodeFromJsonElement(XpEntryDto.serializer(), item.data)
            db.gamificationDao().insertXp(XpLedgerEntity(uid = item.uid, sourceType = dto.sourceType, sourceRefUid = dto.sourceRefUid,
                xpAmount = dto.xpAmount, createdAt = DateUtils.parseIso(dto.createdAt)))
        }
        return true                                                   // chỉ thêm, không sửa / xóa; không có cha
    }

    private fun toDto(e: XpLedgerEntity) = XpEntryDto(e.sourceType, e.sourceRefUid, e.xpAmount, DateUtils.toIso(e.createdAt))
}
