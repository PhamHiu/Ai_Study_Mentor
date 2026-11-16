package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.utils.AppConstants
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject

class HomeUsageRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val config: IConfigRepository
) : IHomeUsageRepository {
    override fun observeUsage(fromMillis: Long, untilMillis: Long): Flow<HomeUsage> =
        db.invalidationTracker.createFlow("ai_usage_logs", "app_settings").map {
            db.withTransaction {
                val dao = db.aiUsageDao()
                HomeUsage(
                    dao.countInWindow(listOf(AppConstants.AiFeature.CHAT, AppConstants.AiFeature.ENHANCE,
                        AppConstants.AiFeature.INSIGHT), fromMillis, untilMillis),
                    config.getInt(AppConstants.ConfigKey.QUOTA_CHAT_PER_DAY, AppConstants.Defaults.CHAT_PER_DAY).coerceAtLeast(0),
                    dao.countInWindow(listOf(AppConstants.AiFeature.GAME, AppConstants.AiFeature.PRACTICE), fromMillis, untilMillis),
                    config.getInt(AppConstants.ConfigKey.QUOTA_GAME_PER_DAY, AppConstants.Defaults.GAME_PER_DAY).coerceAtLeast(0)
                )
            }
        }.distinctUntilChanged()
}
