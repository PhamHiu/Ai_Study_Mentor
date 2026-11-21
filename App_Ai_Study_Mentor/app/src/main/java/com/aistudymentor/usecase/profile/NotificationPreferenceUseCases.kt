package com.aistudymentor.usecase.profile

import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.INotificationPreferenceRepository
import com.aistudymentor.data.repository.NotificationPreferences
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Lựa chọn thông báo của tài khoản đang đăng nhập; `null` khi chưa có hồ sơ trên máy. */
class ObserveNotificationPreferencesUseCase @Inject constructor(
    private val accountRepository: IAccountRepository,
    private val preferenceRepository: INotificationPreferenceRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<NotificationPreferences?> =
        accountRepository.observeProfile()
            .map { it?.userUid }
            .distinctUntilChanged()
            .flatMapLatest { uid -> if (uid == null) flowOf(null) else preferenceRepository.observe(uid) }
}

/** Bật / tắt công tắc tổng "Thông báo" hoặc công tắc con "Thông báo nhắc ôn tập" của tài khoản đang đăng nhập. */
class SetNotificationPreferenceUseCase @Inject constructor(
    private val accountRepository: IAccountRepository,
    private val preferenceRepository: INotificationPreferenceRepository
) {
    enum class Switch { GLOBAL, REMINDER }

    suspend operator fun invoke(switch: Switch, enabled: Boolean): AppResult<Unit> {
        return try {
            val uid = accountRepository.observeProfile().first()?.userUid
                ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ trên máy.")
            when (switch) {
                Switch.GLOBAL -> preferenceRepository.setGlobalEnabled(uid, enabled)
                Switch.REMINDER -> preferenceRepository.setReminderEnabled(uid, enabled)
            }
            AppResult.Success(Unit)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Không lưu được lựa chọn thông báo. Vui lòng thử lại.")
        }
    }
}
