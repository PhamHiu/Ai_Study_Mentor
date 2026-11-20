package com.aistudymentor.data.repository

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.seed.DefaultRewardCatalog
import com.aistudymentor.utils.AppConstants

/** Thành phần nội bộ Repository; caller giữ transaction và hẹn backup sau commit. */
internal class RewardCatalogTransactions(
    private val db: AppDatabase,
    private val dao: GamificationDao,
    private val outbox: OutboxDao
) {
    suspend fun seedIfEmpty() {
        check(db.inTransaction()) { "Khởi tạo danh mục phải nằm trong transaction Room." }
        if (dao.countLevelRewards() == 0) {
            // Không upsert/recreate: giữ cấu hình đã tải và các rewardId đang được user tham chiếu.
            dao.insertDefaultLevelRewards(DefaultRewardCatalog.entries)
        }
    }

    /** Chỉ thêm bản ghi chưa có; không sửa uid, trạng thái, thời điểm hay version đã lưu. */
    suspend fun unlockThroughLevel(level: Int, now: Long): Int {
        check(db.inTransaction()) { "Mở thưởng phải nằm trong transaction Room." }
        var created = 0
        for (reward in dao.getRewardsThroughLevel(level)) {
            if (com.aistudymentor.utils.Achievement.isAchievement(reward.rewardType, reward.rewardValue)) continue
            if (dao.findUserReward(reward.rewardId) == null) {
                val unlocked = UserLevelRewardEntity(rewardId = reward.rewardId,
                    status = AppConstants.RewardStatus.UNCLAIMED, unlockedAt = now)
                dao.insertUserReward(unlocked)
                outbox.enqueue(AppConstants.SyncEntity.USER_REWARD, unlocked.uid, 1, now)
                created++
            }
        }
        return created
    }
}
