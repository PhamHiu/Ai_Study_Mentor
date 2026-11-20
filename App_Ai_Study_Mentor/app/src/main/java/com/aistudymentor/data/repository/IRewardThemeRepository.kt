package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardTheme
import kotlinx.coroutines.flow.Flow

/** Tùy chọn theme cục bộ theo user_uid; tách khỏi app_settings/cấu hình server và hợp đồng XP B/C. */
interface IRewardThemeRepository {
    /** DEFAULT khi chưa có hồ sơ, chưa chọn hoặc phần thưởng không còn hợp lệ/đã nhận. */
    fun observeTheme(): Flow<RewardTheme>

    /** Chỉ dùng theme CLAIMED có palette hỗ trợ; null = mặc định. Không nhận thưởng hộ/cộng XP/ghi Outbox. */
    suspend fun equipTheme(rewardId: Long?): AppResult<Unit>
}
