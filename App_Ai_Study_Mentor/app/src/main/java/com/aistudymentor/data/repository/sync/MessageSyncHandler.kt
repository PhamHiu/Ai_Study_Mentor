package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.remote.dto.record.MessageDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.RequestState
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `messages` — con của `conversations` (tra `local_id` cha theo `conversationUid`; chưa có cha ⇒ `false`, dừng loại này).
 * GHI NHỚ #13: cột chỉ-app không có trong DTO ⇒ khôi phục: tin `user` `request_state = COMPLETED` (không bị coi là đang chờ AI),
 * tin `ai` `null` như lúc tạo; `local_attachment_uri = null` (ảnh tải theo `imageUrl`). Ghi đè giữ 2 cột này của máy.
 */
class MessageSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.MESSAGE
    private val dao get() = db.conversationDao()

    override suspend fun localUids(): List<String> = dao.getAllMessageUids()

    override suspend fun loadChange(uid: String): SyncChangeDto? {
        val m = dao.findMessageByUid(uid) ?: return null
        val conversationUid = dao.getConversation(m.conversationLocalId)?.uid ?: return null
        return SyncChangeDto(entity, m.uid, m.rowVersion, data = AppJson.encodeToJsonElement(toDto(m, conversationUid)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = dao.findMessageByUid(item.uid)
        if (item.deleted) {                                                   // chưa có (kể cả chưa có cha) ⇒ bỏ qua (D5 bước 4)
            if (local != null) { dao.deleteMessageByUid(item.uid); db.outboxDao().delete(entity, item.uid) }
            return true
        }
        val (server, normalized) = item.decodeNormalized(MessageDto.serializer())
        val parent = dao.findConversationByUid(server.conversationUid) ?: return false
        val localData = local?.let { AppJson.encodeToJsonElement(toDto(it, dao.getConversation(it.conversationLocalId)?.uid.orEmpty())) }
        when (SyncApplyRule.decide(local?.rowVersion, localData, hasPendingChange, normalized)) {
            SyncAction.INSERT -> dao.insertMessage(MessageEntity(uid = item.uid, conversationLocalId = parent.localId, sender = server.sender,
                content = server.content, imageUrl = server.imageUrl, bookmark = server.bookmark, requestId = server.requestId,
                requestState = if (server.sender == SENDER_USER) RequestState.COMPLETED else null,
                createdAt = DateUtils.parseIso(server.createdAt), rowVersion = item.rowVersion, localAttachmentUri = null))
            SyncAction.OVERWRITE -> dao.updateMessage(local!!.copy(conversationLocalId = parent.localId, sender = server.sender,
                content = server.content, imageUrl = server.imageUrl, bookmark = server.bookmark, requestId = server.requestId,
                createdAt = DateUtils.parseIso(server.createdAt), rowVersion = item.rowVersion))
            else -> Unit
        }
        return true
    }

    private fun toDto(m: MessageEntity, conversationUid: String) = MessageDto(conversationUid, m.sender, m.content, m.imageUrl,
        m.bookmark, m.requestId, DateUtils.toIso(m.createdAt))

    private companion object { const val SENDER_USER = "user" }
}
