package com.aistudymentor.data.repository

import androidx.room.withTransaction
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

    override suspend fun ensureLocalProfile(userUid: String, email: String): ProfileEntity {
        // insert dùng IGNORE: hồ sơ đã có thì không ghi đè (giữ XP, cấp học… đang có)
        profileDao.insert(ProfileEntity(userUid = userUid, email = email, updatedAt = System.currentTimeMillis()))
        // Không ghi Outbox: dòng `users` trên server do trigger Supabase tạo; chỉ khi user SỬA hồ sơ mới cần backup.
        return checkNotNull(profileDao.get()) { "Không tạo được hồ sơ trong Room" }
    }

    override suspend fun saveProfile(
        displayName: String?,
        educationLevel: String,
        subjects: List<String>,
        explanationStyle: String?
    ): AppResult<ProfileEntity> {
        val current = profileDao.get()
            ?: return AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, "Chưa đăng nhập")
        val now = System.currentTimeMillis()
        val updated = current.copy(
            displayName = displayName,
            educationLevel = educationLevel,
            subjects = subjects,
            explanationStyle = explanationStyle,
            updatedAt = now,
            rowVersion = current.rowVersion + 1          // R11: mỗi lần sửa +1
        )
        // Dữ liệu + Outbox trong 1 transaction (06, Mục 6.1 — quy tắc 1)
        db.withTransaction {
            profileDao.update(updated)
            outboxDao.enqueue(AppConstants.SyncEntity.PROFILE, updated.userUid, updated.rowVersion, now)
        }
        syncScheduler.enqueue()
        return AppResult.Success(updated)
    }
}
