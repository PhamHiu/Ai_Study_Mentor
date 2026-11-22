package com.aistudymentor.data.repository

import androidx.room.withTransaction
import com.aistudymentor.data.local.Converters
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.sync.SyncScheduler
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Đọc / ghi hồ sơ trong bảng `users`. Xem [IAccountRepository]. */
class AccountRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val profileDao: ProfileDao,
    private val outboxDao: OutboxDao,
    private val syncScheduler: SyncScheduler
) : IAccountRepository {

    override fun observeProfile(): Flow<ProfileEntity?> = profileDao.observe()

    override suspend fun ensureLocalProfile(userUid: String, email: String, displayName: String?): ProfileEntity {
        // insert dùng IGNORE: hồ sơ đã có thì không ghi đè (giữ XP, cấp học… đang có)
        val name = displayName?.trim()?.takeIf { it.isNotEmpty() }
        profileDao.insert(ProfileEntity(userUid = userUid, email = email, displayName = name, updatedAt = System.currentTimeMillis()))
        if (name != null) profileDao.fillMissingName(userUid, name)
        // Không ghi Outbox: dòng `users` trên server do trigger Supabase tạo; chỉ khi user SỬA hồ sơ mới cần backup.
        return checkNotNull(profileDao.get()) { "Không tạo được hồ sơ trong Room" }
    }

    override suspend fun saveProfile(
        displayName: String?,
        educationLevel: String,
        subjects: List<String>,
        explanationStyle: String?
    ): AppResult<ProfileEntity> {
        val saved = db.withTransaction {
            val current = profileDao.get() ?: return@withTransaction null
            val version = outboxDao.nextVersion(AppConstants.SyncEntity.PROFILE, current.userUid, current.rowVersion)   // D2
            profileDao.updateLearningProfile(
                current.userUid, displayName ?: current.displayName, educationLevel,
                Converters().fromList(subjects), explanationStyle, System.currentTimeMillis(), version
            )
            val updated = checkNotNull(profileDao.get())
            outboxDao.enqueue(AppConstants.SyncEntity.PROFILE, updated.userUid, updated.rowVersion, updated.updatedAt)
            updated
        } ?: return AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, "Chưa đăng nhập")

        try {
            syncScheduler.enqueue()
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (error: Exception) {
            android.util.Log.w("AccountRepository", "Đã lưu hồ sơ, Outbox còn chờ xử lý", error)
        }
        return AppResult.Success(saved)
    }
}
