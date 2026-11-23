package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.remote.dto.record.ConversationDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `conversations` + `conversation_summary` (bảng con không đồng bộ riêng). Bảng CHA: ghi đè bằng `UPDATE` theo khóa,
 * KHÔNG `REPLACE` (xóa rồi chèn ⇒ `ON DELETE CASCADE` xóa mất tin nhắn — 11 Mục 3.1).
 * Dấu xóa ⇒ xóa hội thoại (CASCADE tin nhắn + summary) + dòng Outbox của nó và của tin nhắn con.
 */
class ConversationSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.CONVERSATION
    private val dao get() = db.conversationDao()

    override suspend fun localUids(): List<String> = dao.getAllConversationUids()

    override suspend fun loadChange(uid: String): SyncChangeDto? = dao.findConversationByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, it.rowVersion, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = dao.findConversationByUid(item.uid)
        if (item.deleted) {
            if (local != null) {
                dao.getMessageUids(local.localId).forEach { db.outboxDao().delete(SyncEntity.MESSAGE, it) }
                dao.deleteConversation(local.localId)
                db.outboxDao().delete(entity, item.uid)
            }
            return true
        }
        val (server, normalized) = item.decodeNormalized(ConversationDto.serializer())
        when (SyncApplyRule.decide(local?.rowVersion, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, normalized)) {
            SyncAction.INSERT -> {
                val id = dao.insertConversation(ConversationEntity(uid = item.uid, title = server.title, subject = server.subject,
                    isFavorite = server.isFavorite, createdAt = DateUtils.parseIso(server.createdAt),
                    updatedAt = DateUtils.parseIso(server.updatedAt), rowVersion = item.rowVersion))
                saveSummary(id, server)
            }
            SyncAction.OVERWRITE -> {
                dao.updateConversation(local!!.copy(title = server.title, subject = server.subject, isFavorite = server.isFavorite,
                    createdAt = DateUtils.parseIso(server.createdAt), updatedAt = DateUtils.parseIso(server.updatedAt),
                    rowVersion = item.rowVersion))
                saveSummary(local.localId, server)
            }
            else -> Unit                                                      // KEEP_LOCAL / SKIP: không có field server sở hữu
        }
        return true
    }

    private suspend fun saveSummary(conversationLocalId: Long, server: ConversationDto) {
        server.summary?.let { dao.upsertSummary(ConversationSummaryEntity(conversationLocalId, it, DateUtils.parseIso(server.updatedAt))) }
    }

    private suspend fun toDto(e: ConversationEntity) = ConversationDto(e.title, e.subject, e.isFavorite,
        dao.getSummary(e.localId)?.summary, DateUtils.toIso(e.createdAt), DateUtils.toIso(e.updatedAt))
}
