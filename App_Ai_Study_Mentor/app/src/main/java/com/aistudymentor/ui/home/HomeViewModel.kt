package com.aistudymentor.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.home.GetHomeSummaryUseCase
import com.aistudymentor.usecase.home.HomeSummary
import com.aistudymentor.usecase.history.SearchHistoryUseCase
import com.aistudymentor.usecase.profile.GetProfileUseCase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RandomName
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val getHomeSummary: GetHomeSummaryUseCase,
    getProfile: GetProfileUseCase,
    searchHistory: SearchHistoryUseCase,
    getHomeUsage: com.aistudymentor.usecase.home.GetHomeUsageUseCase,
    getEquippedAvatar: com.aistudymentor.usecase.gamification.GetEquippedAvatarUseCase,
    private val saveProfile: com.aistudymentor.usecase.profile.SaveProfileUseCase,
    observeUnreadNotifications: com.aistudymentor.usecase.notification.ObserveUnreadNotificationCountUseCase,
    getAccountPhoto: com.aistudymentor.usecase.profile.GetAccountPhotoUseCase
) : ViewModel() {
    /** Ảnh tài khoản Google / Facebook — hiện khi chưa dùng avatar phần thưởng (như màn Hồ sơ). */
    val accountPhotoUrl = getAccountPhoto().catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    /** A4: số thông báo chưa đọc trên chuông. */
    val unreadNotifications = observeUnreadNotifications().catch { emit(0) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    private val reload = MutableStateFlow(0)
    val usage = reload.flatMapLatest { getHomeUsage().map { it as com.aistudymentor.data.repository.HomeUsage? }
        .catch { emit(null) } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val avatar = getEquippedAvatar().catch { emit(com.aistudymentor.usecase.gamification.EquippedAvatar()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000),
            com.aistudymentor.usecase.gamification.EquippedAvatar())
    private val profile = getProfile().catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Hồ sơ chưa có tên ⇒ tự tạo tên ngắn 5 chữ cái (giữ qua xoay màn hình) và lưu 1 lần; người dùng đổi lại được. */
    private val autoName: String
        get() = savedState[KEY_AUTO_NAME] ?: RandomName.generate().also { savedState[KEY_AUTO_NAME] = it }
    private var autoNameSaved = false

    val displayName = profile.map { p ->
        p?.displayName?.trim()?.takeIf(String::isNotEmpty) ?: p?.let {
            if (!autoNameSaved) {
                autoNameSaved = true
                save(it, autoName, reportError = false)
            }
            autoName
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val message: SharedFlow<String> = _message

    /** Đổi tên hiển thị từ Home; để trống ⇒ dùng lại tên ngẫu nhiên (không để hồ sơ thiếu tên). */
    fun renameDisplayName(name: String) {
        val current = profile.value ?: return
        save(current, name.trim().ifEmpty { autoName }, reportError = true)
    }

    /** Giữ nguyên cấp học / môn / phong cách, lưu qua SaveProfileUseCase (Room + Outbox). */
    private fun save(current: ProfileEntity, name: String, reportError: Boolean) {
        viewModelScope.launch {
            val result = saveProfile(name, current.educationLevel, current.subjects, current.explanationStyle)
            if (reportError && result is AppResult.Error) _message.tryEmit(result.message)
        }
    }
    val recent = searchHistory().map { it.take(3) }.catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val uiState: StateFlow<UiState<HomeSummary>> = reload.flatMapLatest {
        flow<UiState<HomeSummary>> {
            emit(UiState.Loading)
            emitAll(getHomeSummary().map { summary ->
                if (summary == null) UiState.Empty else UiState.Success(summary)
            })
        }.catch { emit(UiState.Error("Không thể đọc dữ liệu học tập. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    val scrollY: Int get() = savedState["home_scroll_y"] ?: 0
    fun saveScrollPosition(value: Int) { savedState["home_scroll_y"] = value.coerceAtLeast(0) }
    fun retry() { reload.value++ }

    private companion object {
        const val KEY_AUTO_NAME = "home_auto_name"
    }
}
