package com.aistudymentor.data.repository.temp

import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.entity.XpLedgerEntity
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * ⚠ BẢN TẠM của C — chỉ ghi 1 dòng `xp_ledger`, CHƯA cập nhật level / streak / reward / Outbox (việc của D).
 * Gắn ở khối C của `di/RepositoryModule.kt`.
 *
 * XÓA file này + dòng `@Binds` tạm khi D có `GamificationRepositoryImpl` thật.
 */
class TempGamificationRepository @Inject constructor(
    private val gamificationDao: GamificationDao
) : IGamificationRepository {

    override suspend fun addXp(sourceType: String, sourceRefUid: String, amount: Int): AppResult<Int> {
        if (amount <= 0) return AppResult.Success(0)
        gamificationDao.insertXp(
            XpLedgerEntity(sourceType = sourceType, sourceRefUid = sourceRefUid, xpAmount = amount, createdAt = System.currentTimeMillis())
        )
        return AppResult.Success(amount)
    }
}
