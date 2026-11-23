package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.remote.dto.record.NotificationDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `notifications` — Admin tạo / sửa / xóa; app chỉ sửa `isRead` (người dùng duyệt 22/11: mọi field khác do server sở hữu).
 * `isRead` một chiều: đã đọc ở máy hay ở server đều giữ là đã đọc.
 */
class NotificationSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.NOTIFICATION
    private val dao get() = db.notificationDao()

    override suspend fun localUids(): List<String> = dao.getAllUids()

    override suspend fun loadChange(uid: String): SyncChangeDto? = dao.findByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, it.rowVersion, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = dao.findByUid(item.uid)
        if (item.deleted) {
            if (local != null) { dao.deleteByUid(item.uid); db.outboxDao().delete(entity, item.uid) }
            return true
        }
        val (server, normalized) = item.decodeNormalized(NotificationDto.serializer())
        when (SyncApplyRule.decide(local?.rowVersion, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, normalized)) {
            SyncAction.INSERT -> dao.insert(NotificationEntity(uid = item.uid, type = server.type, title = server.title, body = server.body,
                isRead = server.isRead, sentAt = server.sentAt?.let(DateUtils::parseIso), createdAt = DateUtils.parseIso(server.createdAt),
                rowVersion = item.rowVersion))
            SyncAction.OVERWRITE -> dao.update(serverFields(local!!, server).copy(isRead = local.isRead || server.isRead, rowVersion = item.rowVersion))
            SyncAction.KEEP_LOCAL -> dao.update(serverFields(local!!, server))           // giữ isRead + rowVersion máy
            else -> Unit
        }
        return true
    }

    private fun serverFields(local: NotificationEntity, s: NotificationDto) = local.copy(type = s.type, title = s.title, body = s.body,
        sentAt = s.sentAt?.let(DateUtils::parseIso), createdAt = DateUtils.parseIso(s.createdAt))

    private fun toDto(e: NotificationEntity) = NotificationDto(e.type, e.title, e.body, e.isRead,
        e.sentAt?.let(DateUtils::toIso), DateUtils.toIso(e.createdAt))
}
