package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.NotificationPreferences
import com.aistudymentor.usecase.auth.LogoutResult
import com.aistudymentor.data.repository.sync.SyncStatus
import com.aistudymentor.usecase.auth.LogoutUseCase
import com.aistudymentor.usecase.sync.GetSyncStatusUseCase
import com.aistudymentor.usecase.sync.RetrySyncUseCase
import com.aistudymentor.usecase.gamification.EquippedAvatar
import com.aistudymentor.usecase.gamification.GetEquippedAvatarUseCase
import com.aistudymentor.usecase.profile.GetProfileUseCase
import com.aistudymentor.usecase.profile.ObserveNotificationPreferencesUseCase
import com.aistudymentor.usecase.profile.SetNotificationPreferenceUseCase
import com.aistudymentor.utils.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tab Cá nhân (prototype `m-profile`): hồ sơ (F03–F05), avatar (F35, của D — chỉ đọc), 2 công tắc thông báo,
 * đồng bộ, bảo mật, phản hồi (F59), đăng xuất (F02). Đăng xuất xong KHÔNG tự điều hướng: phiên đổi ⇒ MainViewModel về màn Chào mừng.
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val logoutUseCase: LogoutUseCase,
    private val setNotificationPreference: SetNotificationPreferenceUseCase,
    getProfile: GetProfileUseCase,
    observeNotificationPreferences: ObserveNotificationPreferencesUseCase,
    getEquippedAvatar: GetEquippedAvatarUseCase,
    getSyncStatus: GetSyncStatusUseCase,
    private val retrySync: RetrySyncUseCase
) : ViewModel() {

    /** Hồ sơ đang tải ⇒ [Loading]; chưa có dòng `users` trên máy ⇒ [Missing]. */
    sealed interface ProfileState {
        data object Loading : ProfileState
        data object Missing : ProfileState
        data class Ready(val profile: ProfileEntity) : ProfileState
    }

    val profile: StateFlow<ProfileState> = getProfile()
        .map { it?.let(ProfileState::Ready) ?: ProfileState.Missing }
        .catch { emit(ProfileState.Missing) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProfileState.Loading)

    // D/F35: chỉ đọc avatar qua UseCase.
    val avatar: StateFlow<EquippedAvatar> = getEquippedAvatar()
        .catch { emit(EquippedAvatar()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EquippedAvatar())

    /** `null` khi chưa có hồ sơ (chưa biết lưu cho tài khoản nào) ⇒ khóa 2 công tắc. */
    val notificationPreferences: StateFlow<NotificationPreferences?> = observeNotificationPreferences()
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** D8: trạng thái đồng bộ (đang chạy · chờ / lỗi · lần cuối · lỗi gần nhất); `null` = chưa đọc xong. */
    val syncStatus: StateFlow<SyncStatus?> = getSyncStatus()
        .map<SyncStatus, SyncStatus?> { it }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Sự kiện 1 lần cho Fragment. */
    sealed interface Event {
        data class ConfirmLogout(val pendingCount: Int) : Event
        data class Error(val message: String) : Event
        /** Vừa bật một công tắc mà máy chưa cho hiện thông báo ⇒ Fragment xin quyền. */
        data object RequestNotificationPermission : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** D6: người dùng chạm dòng "Đồng bộ" khi có mục lỗi ⇒ đưa lại hàng chờ + hẹn đồng bộ. */
    fun retrySync() {
        viewModelScope.launch { runCatching { retrySync.invoke() } }
    }

    fun setGlobalNotifications(enabled: Boolean, osPermissionGranted: Boolean) =
        setSwitch(SetNotificationPreferenceUseCase.Switch.GLOBAL, enabled, osPermissionGranted)

    fun setReminderNotifications(enabled: Boolean, osPermissionGranted: Boolean) =
        setSwitch(SetNotificationPreferenceUseCase.Switch.REMINDER, enabled, osPermissionGranted)

    private fun setSwitch(switch: SetNotificationPreferenceUseCase.Switch, enabled: Boolean, osPermissionGranted: Boolean) {
        viewModelScope.launch {
            when (val r = setNotificationPreference(switch, enabled)) {
                is AppResult.Success -> if (enabled && !osPermissionGranted) _events.send(Event.RequestNotificationPermission)
                is AppResult.Error -> _events.send(Event.Error(r.message))
            }
        }
    }

    /** [force] = người dùng đã đồng ý đăng xuất dù còn mục chưa sao lưu. */
    fun logout(force: Boolean = false) {
        viewModelScope.launch {
            when (val r = logoutUseCase(force)) {
                is AppResult.Success -> (r.data as? LogoutResult.PendingData)?.let { _events.send(Event.ConfirmLogout(it.count)) }
                is AppResult.Error -> _events.send(Event.Error(r.message))
            }
        }
    }
}
