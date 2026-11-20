package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.LogoutResult
import com.aistudymentor.usecase.auth.LogoutUseCase
import com.aistudymentor.usecase.sync.RequestSyncUseCase
import com.aistudymentor.utils.AppResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tab Hồ sơ — đăng xuất (F02). Đăng xuất xong KHÔNG tự điều hướng: phiên đổi ⇒ MainViewModel về màn Chào mừng.
 * Sau thêm: thông tin tài khoản, bật / tắt 2FA (06, Mục 7.1).
 */
@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val logoutUseCase: LogoutUseCase,
    private val requestSyncUseCase: RequestSyncUseCase,
    getEquippedAvatar: com.aistudymentor.usecase.gamification.GetEquippedAvatarUseCase

) : ViewModel() {

    // D/F35: chỉ đọc avatar qua UseCase; giữ nguyên luồng đăng xuất của A.
    val avatar = getEquippedAvatar()
        .catch { emit(com.aistudymentor.usecase.gamification.EquippedAvatar()) }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
            com.aistudymentor.usecase.gamification.EquippedAvatar())

    /** Sự kiện 1 lần cho Fragment. */
    sealed interface Event {
        data class ConfirmLogout(val pendingCount: Int) : Event
        data class Error(val message: String) : Event
        data object SyncRequested : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** Nút "Đồng bộ ngay" (mục "Đồng bộ và ngoại tuyến"). */
    fun syncNow() {
        requestSyncUseCase()
        _events.trySend(Event.SyncRequested)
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
