package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.remote.dto.record.UserRewardDto
import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncItemDto
import com.aistudymentor.utils.AppConstants.RewardStatus
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.DateUtils
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject

/**
 * `user_level_rewards` — D3 một chiều: `claimed` không bao giờ lùi về `unclaimed`.
 * GHI NHỚ #12: 2 máy cùng mở 1 reward ⇒ 2 `uid` khác nhau; server gộp theo `rewardId` ⇒ app khớp theo `rewardId`, nhận `uid`
 * server, bỏ dòng Outbox `uid` cũ; máy đã nhận mà server chưa ⇒ xếp gửi lại theo `uid` server.
 */
class UserRewardSyncHandler @Inject constructor(private val db: AppDatabase) : ISyncHandler {
    override val entity = SyncEntity.USER_REWARD
    private val dao get() = db.gamificationDao()

    override suspend fun loadChange(uid: String): SyncChangeDto? = dao.findUserRewardByUid(uid)?.let {
        SyncChangeDto(entity, it.uid, it.rowVersion, data = AppJson.encodeToJsonElement(toDto(it)))
    }

    override suspend fun applyPulled(item: SyncItemDto, hasPendingChange: Boolean): Boolean {
        if (item.deleted) return true                                         // reward không bị xóa qua đồng bộ
        val (server, normalized) = item.decodeNormalized(UserRewardDto.serializer())
        val sameUid = dao.findUserRewardByUid(item.uid)
        if (sameUid == null) {
            val other = dao.findUserReward(server.rewardId)
            if (other == null) dao.insertUserReward(fromServer(server, item)) else adoptServerUid(other, server, item)
            return true
        }
        if (SyncApplyRule.decide(sameUid.rowVersion, AppJson.encodeToJsonElement(toDto(sameUid)), hasPendingChange, normalized) == SyncAction.OVERWRITE) {
            dao.updateUserReward(merge(sameUid, server).copy(rowVersion = item.rowVersion))
        }
        return true                                                           // KEEP_LOCAL / SKIP: không làm gì
    }

    /** Cùng `rewardId`, khác `uid` ⇒ dùng `uid` server; máy đã nhận mà server chưa ⇒ xếp gửi theo `uid` mới. */
    private suspend fun adoptServerUid(local: UserLevelRewardEntity, server: UserRewardDto, item: SyncItemDto) {
        val mustPush = local.status == RewardStatus.CLAIMED && server.status != RewardStatus.CLAIMED
        db.outboxDao().delete(entity, local.uid)
        // D2: bản "đã nhận" của máy là bản SỬA trên bản server ⇒ nextVersion (uid server chưa có dòng Outbox ⇒ +1)
        val version = if (mustPush) db.outboxDao().nextVersion(entity, item.uid, item.rowVersion) else item.rowVersion
        dao.updateUserReward(merge(local, server).copy(uid = item.uid, rowVersion = version))
        if (mustPush) db.outboxDao().enqueue(entity, item.uid, version)
    }

    private fun merge(local: UserLevelRewardEntity, server: UserRewardDto): UserLevelRewardEntity {
        val claimed = local.status == RewardStatus.CLAIMED || server.status == RewardStatus.CLAIMED
        return local.copy(
            status = if (claimed) RewardStatus.CLAIMED else RewardStatus.UNCLAIMED,
            unlockedAt = minOf(local.unlockedAt, DateUtils.parseIso(server.unlockedAt)),
            claimedAt = local.claimedAt ?: server.claimedAt?.let(DateUtils::parseIso)
        )
    }

    private fun fromServer(server: UserRewardDto, item: SyncItemDto) = UserLevelRewardEntity(uid = item.uid, rewardId = server.rewardId,
        status = server.status, unlockedAt = DateUtils.parseIso(server.unlockedAt), claimedAt = server.claimedAt?.let(DateUtils::parseIso),
        rowVersion = item.rowVersion)

    private fun toDto(e: UserLevelRewardEntity) =
        UserRewardDto(e.rewardId, e.status, DateUtils.toIso(e.unlockedAt), e.claimedAt?.let(DateUtils::toIso))
}
