package com.aistudymentor.fakedata

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.local.seed.DefaultRewardCatalog
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.LevelCalculator
import javax.inject.Inject

/**
 * Fixture F35 chỉ cho debug -Pf35Verification=true và package riêng.
 * Thêm XP mẫu đủ cấp cuối trong danh mục mặc định; repository thật tự mở thưởng.
 * Không nhận hộ/áp dụng avatar/theme, không tạo Outbox từ fixture hoặc sửa dữ liệu app thường.
 */
class RewardVerificationSeeder @Inject constructor(private val db: AppDatabase) {
    suspend fun seedIfMissing(enabled: Boolean, applicationId: String, now: Long): Boolean {
        if (!enabled || applicationId != APPLICATION_ID) return false
        return db.withTransaction {
            val profile = db.profileDao().get() ?: return@withTransaction false
            if (profile.userUid != FakeAccount.USER_UID) return@withTransaction false
            val dao = db.gamificationDao()
            if (dao.findXpByUid(MARKER) != null) return@withTransaction false
            val finalLevel = DefaultRewardCatalog.entries.maxOf { it.levelRequired }
            var targetXp = 0L
            repeat(finalLevel - 1) {
                targetXp = checkNotNull(LevelCalculator.calculate(targetXp).nextLevelMinXp)
            }
            val total = dao.sumXp()
            val missing = targetXp - total
            // Không ghi marker 0 XP hoặc chỉnh lại tài khoản đã đủ cấp.
            if (missing <= 0 || missing > Int.MAX_VALUE) return@withTransaction false
            dao.insertXp(XpLedgerEntity(uid = MARKER, sourceType = AppConstants.XpSourceType.QUIZ,
                sourceRefUid = MARKER, xpAmount = missing.toInt(), createdAt = now))
            db.profileDao().updateXp(profile.userUid, targetXp,
                LevelCalculator.calculate(targetXp).level, profile.currentStreak, profile.longestStreak, now,
                Math.addExact(profile.rowVersion, 1))   // dữ liệu giả debug — giữ hành vi cũ (+1), không qua Outbox
            true
        }
    }

    companion object {
        const val APPLICATION_ID = "com.aistudymentor.f35check"
        const val MARKER = "f35f35f3-5f35-4f35-8f35-f35f35f35f35"
    }
}
