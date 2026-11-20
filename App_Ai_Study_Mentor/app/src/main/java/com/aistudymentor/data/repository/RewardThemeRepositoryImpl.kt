package com.aistudymentor.data.repository

import android.util.Log
import androidx.room.withTransaction
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardTheme
import com.aistudymentor.utils.SecureStorage
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Preference được mã hóa bằng SecureStorage; đọc/ghi ngoài main thread.
 * Room chỉ kiểm hồ sơ/quyền CLAIMED. Không đổi schema hoặc ghi lựa chọn user vào cấu hình server.
 * Lưu cả rewardId/value; cấu hình đổi loại/value hoặc mất quyền thì fallback mặc định.
 */
@Singleton
class RewardThemeRepositoryImpl internal constructor(
    private val db: AppDatabase,
    private val readPreference: (String) -> String?,
    private val writePreference: (String, String) -> Boolean
) : IRewardThemeRepository {
    @Inject constructor(db: AppDatabase, storage: SecureStorage) :
        this(db, storage::getString, storage::putStringCommitted)

    private val mutex = Mutex()
    private val changed = MutableStateFlow(0L)

    override fun observeTheme(): Flow<RewardTheme> = combine(
        db.invalidationTracker.createFlow("users", "level_rewards", "user_level_rewards"), changed
    ) { _, _ -> Unit }.map {
        mutex.withLock {
            db.withTransaction {
                val uid = db.profileDao().get()?.userUid ?: return@withTransaction RewardTheme.DEFAULT
                val saved = readPreference(key(uid)) ?: return@withTransaction RewardTheme.DEFAULT
                if (saved == RewardTheme.DEFAULT.rewardValue) return@withTransaction RewardTheme.DEFAULT
                val id = saved.substringBefore(':').toLongOrNull()
                    ?.takeIf { it > 0 } ?: return@withTransaction RewardTheme.DEFAULT
                val theme = RewardTheme.fromRewardValue(saved.substringAfter(':', ""))
                    ?: return@withTransaction RewardTheme.DEFAULT
                val reward = db.gamificationDao().findReward(id)
                val owned = db.gamificationDao().findUserReward(id)
                if (reward?.rewardType == "theme" && reward.rewardValue == theme.rewardValue &&
                    owned?.status == AppConstants.RewardStatus.CLAIMED) theme else RewardTheme.DEFAULT
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    override suspend fun equipTheme(rewardId: Long?): AppResult<Unit> = withContext(Dispatchers.IO) {
        if (rewardId != null && rewardId <= 0) return@withContext failure(
            AppConstants.ErrorCode.VALIDATION, "Phần thưởng không hợp lệ.")
        try {
            mutex.withLock {
                // Chỉ lấy snapshot xác thực trong transaction; preference không giả làm dữ liệu backup.
                val selection = db.withTransaction {
                    val profile = db.profileDao().get()
                        ?: return@withTransaction AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ học tập.")
                    val value = if (rewardId == null) RewardTheme.DEFAULT.rewardValue else {
                        val reward = db.gamificationDao().findReward(rewardId)
                            ?: return@withTransaction AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Không tìm thấy phần thưởng.")
                        val theme = RewardTheme.fromRewardValue(reward.rewardValue)
                        if (reward.rewardType != "theme" || theme == null) {
                            return@withTransaction AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Giao diện này chưa được hỗ trợ.")
                        }
                        if (db.gamificationDao().findUserReward(rewardId)?.status != AppConstants.RewardStatus.CLAIMED) {
                            return@withTransaction AppResult.Error(AppConstants.ErrorCode.FORBIDDEN, "Hãy nhận giao diện trước khi sử dụng.")
                        }
                        "$rewardId:${theme.rewardValue}"
                    }
                    AppResult.Success(key(profile.userUid) to value)
                }
                when (selection) {
                    is AppResult.Error -> selection
                    is AppResult.Success -> {
                        val (preferenceKey, value) = selection.data
                        val previous = readPreference(preferenceKey)
                        if (previous == value || (previous == null && value == RewardTheme.DEFAULT.rewardValue)) {
                            return@withLock AppResult.Success(Unit)
                        }
                        if (!writePreference(preferenceKey, value)) {
                            return@withLock failure(AppConstants.ErrorCode.UNKNOWN, "Không thể lưu giao diện. Vui lòng thử lại.")
                        }
                        changed.value++
                        AppResult.Success(Unit)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("RewardTheme", "Không thể lưu tùy chọn giao diện", e)
            failure(AppConstants.ErrorCode.UNKNOWN, "Không thể lưu giao diện. Vui lòng thử lại.")
        }
    }

    private fun key(userUid: String) = "reward_theme.v1.$userUid"
    private fun failure(code: String, message: String) = AppResult.Error(code, message)
}
