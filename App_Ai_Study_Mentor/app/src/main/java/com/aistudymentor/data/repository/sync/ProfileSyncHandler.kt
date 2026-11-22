package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.remote.dto.record.ProfileDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `users` (1 dòng, `uid` = `user_uid`). Field server sở hữu: `email` (người dùng duyệt 22/11) — luôn nhận.
 * `totalXp` KHÔNG lấy từ pull: app tính lại từ `xp_ledger` (A3, 11 Mục 3.1).
 */
class ProfileSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.PROFILE

    override suspend fun loadChange(uid: String): SyncChangeDto? = local(uid)?.let {
        SyncChangeDto(entity, it.userUid, it.rowVersion, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        val local = local(item.uid)
        val (server, normalized) = item.decodeNormalized(ProfileDto.serializer()) { it.copy(email = null, totalXp = null) }
        when (SyncApplyRule.decide(local?.rowVersion, local?.let { AppJson.encodeToJsonElement(toDto(it)) }, hasPendingChange, normalized)) {
            SyncAction.INSERT -> db.profileDao().insert(ProfileEntity(userUid = item.uid, email = server.email.orEmpty(),
                displayName = server.displayName, educationLevel = server.educationLevel, explanationStyle = server.explanationStyle,
                subjects = server.subjects, urlAvt = server.urlAvt, level = server.level, currentStreak = server.currentStreak,
                longestStreak = server.longestStreak, updatedAt = DateUtils.parseIso(server.updatedAt), rowVersion = item.rowVersion))
            SyncAction.OVERWRITE -> db.profileDao().update(local!!.copy(displayName = server.displayName,
                educationLevel = server.educationLevel, explanationStyle = server.explanationStyle, subjects = server.subjects,
                urlAvt = server.urlAvt, level = server.level, currentStreak = server.currentStreak, longestStreak = server.longestStreak,
                updatedAt = DateUtils.parseIso(server.updatedAt), email = server.email ?: local.email, rowVersion = item.rowVersion))
            SyncAction.KEEP_LOCAL, SyncAction.SKIP ->
                if (server.email != null && server.email != local!!.email) db.profileDao().update(local.copy(email = server.email))
            SyncAction.DELETE -> Unit                                         // hồ sơ không bị xóa qua đồng bộ
        }
        return true
    }

    private suspend fun local(uid: String) = db.profileDao().get()?.takeIf { it.userUid == uid }

    private fun toDto(e: ProfileEntity) = ProfileDto(e.displayName, e.educationLevel, e.explanationStyle, e.subjects, e.urlAvt,
        e.level, e.currentStreak, e.longestStreak, DateUtils.toIso(e.updatedAt))
}
