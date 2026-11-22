package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.remote.dto.record.FeedbackDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `feedback` — user chỉ thêm (`rowVersion` 1); Admin sửa `status` + `adminNote` (field server sở hữu — người dùng duyệt
 * 22/11) ⇒ pull luôn nhận 2 field này, kể cả khi bản máy còn dòng Outbox; `content` / `category` giữ của máy.
 */
class FeedbackSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.FEEDBACK

    override suspend fun loadChange(uid: String): SyncChangeDto? = db.feedbackDao().findByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, rowVersion = 1, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = db.feedbackDao().findByUid(item.uid)
        val action = SyncApplyRule.decide(local?.let { 1 }, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, item.decodeNormalized(FeedbackDto.serializer()).second)
        if (action == SyncAction.SKIP || action == SyncAction.DELETE) return true       // phản hồi không bị xóa
        val dto = AppJson.decodeFromJsonElement(FeedbackDto.serializer(), item.data)
        if (action == SyncAction.INSERT) {
            val created = DateUtils.parseIso(dto.createdAt)
            db.feedbackDao().insert(FeedbackEntity(uid = item.uid, category = dto.category, content = dto.content, status = dto.status,
                adminNote = dto.adminNote, createdAt = created, updatedAt = created))
        } else {
            db.feedbackDao().updateServerFields(item.uid, dto.status, dto.adminNote)    // OVERWRITE / KEEP_LOCAL
        }
        return true
    }

    private fun toDto(e: FeedbackEntity) = FeedbackDto(e.category, e.content, e.status, e.adminNote, DateUtils.toIso(e.createdAt))
}
