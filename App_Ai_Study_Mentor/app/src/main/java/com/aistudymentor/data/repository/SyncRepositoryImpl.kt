package com.aistudymentor.data.repository

import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.remote.api.AccountApi
import com.aistudymentor.data.remote.dto.account.UpdateFcmTokenRequestDto
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.SecureStorage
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

    override fun requestSync() = syncScheduler.enqueue()
}
