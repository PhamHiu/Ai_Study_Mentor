package com.aistudymentor.data.repository

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import androidx.room.withTransaction
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.remote.api.AccountApi
import com.aistudymentor.data.remote.api.ConfigApi
import com.aistudymentor.data.remote.api.SyncApi
import com.aistudymentor.data.repository.sync.ISyncHandler
import com.aistudymentor.data.remote.dto.account.UpdateFcmTokenRequestDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
import com.aistudymentor.utils.safeApiCall
import com.aistudymentor.utils.safeApiCallNoData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Xem [ISyncRepository]. */
@Singleton
class SyncRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val outboxDao: OutboxDao,
    private val profileDao: ProfileDao,
    private val secureStorage: SecureStorage,
    private val accountApi: AccountApi,
    private val configApi: ConfigApi,
    private val syncApi: SyncApi,
    /** 10 handler — 1 / loại dữ liệu (`@IntoSet`, 11 Mục 2.7). */
    private val handlers: Set<@JvmSuppressWildcards ISyncHandler>,
    private val syncScheduler: SyncScheduler,
    private val progressFiles: com.aistudymentor.data.local.file.ProgressJsonStore
) : ISyncRepository {

    /** Chặn 2 lần gọi chồng nhau (vd phiên phát lại khi xoay máy). */
    private val prepareMutex = Mutex()

    override suspend fun prepareForUser(userUid: String) = prepareMutex.withLock {
        // owner_uid chưa có (bản cũ chưa lưu) ⇒ coi chủ hồ sơ đang có trong Room là chủ dữ liệu
        val owner = secureStorage.getString(SecureStorage.KEY_OWNER_UID) ?: profileDao.get()?.userUid
        if (owner != null && owner != userUid) {
            // 11, Mục 3.3: xóa con trỏ pull TRƯỚC, clearAllTables() SAU
            AppConstants.SyncEntity.ORDER.forEach { secureStorage.remove(SecureStorage.KEY_PULL_CURSOR_PREFIX + it) }
            secureStorage.remove(SecureStorage.KEY_LAST_SYNC_AT)
            withContext(Dispatchers.IO) {
                db.clearAllTables()
                progressFiles.clearOwner(owner)
            }
        }
        if (owner != userUid) secureStorage.putString(SecureStorage.KEY_OWNER_UID, userUid)
    }

    override suspend fun pendingCount(): Int = outboxDao.countPending()

    override suspend fun sendPendingFcmToken(): AppResult<Unit> {
        val token = secureStorage.getString(SecureStorage.KEY_PENDING_FCM_TOKEN) ?: return AppResult.Success(Unit)
        val result = safeApiCallNoData { accountApi.updateFcmToken(UpdateFcmTokenRequestDto(token)) }
        if (result is AppResult.Success) secureStorage.remove(SecureStorage.KEY_PENDING_FCM_TOKEN)
        return result
    }

    override suspend fun refreshConfig(): AppResult<Map<String, Long>> {
        val current = db.configDao().get(AppConstants.ConfigKey.CONFIG_VERSION)?.settingValue?.toLongOrNull()
        val res = safeApiCall { configApi.getConfig(current) }
        if (res !is AppResult.Success) return res as AppResult.Error
        val cfg = res.data
        if (cfg.changed) {
            val now = System.currentTimeMillis()
            db.withTransaction {
                db.configDao().deleteAll()
                db.configDao().upsertAll(cfg.settings.orEmpty().map { (k, v) -> AppSettingEntity(k, v.toString(), now) } +
                    AppSettingEntity(AppConstants.ConfigKey.CONFIG_VERSION, cfg.version.toString(), now))
                // Danh mục reward: chỉ thêm / cập nhật, không xóa — user có thể đang giữ rewardId cũ (RewardCatalogTransactions)
                cfg.rewards?.let { list ->
                    db.gamificationDao().upsertLevelRewards(list.map {
                        LevelRewardEntity(it.rewardId, it.levelRequired, it.rewardName, it.description, it.rewardType, it.rewardValue)
                    })
                }
            }
        }
        return AppResult.Success(cfg.latestSeq)
    }

    override fun requestSync() = syncScheduler.enqueue()
}
