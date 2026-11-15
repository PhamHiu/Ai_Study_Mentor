package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.usecase.profile.GetProfileUseCase
import com.aistudymentor.usecase.profile.SaveProfileUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Thiết lập hồ sơ (F03–F05; 06, Mục 7.1). Dùng cho lần đầu đăng nhập và khi sửa hồ sơ.
 * Lần đầu: lưu xong ⇒ hồ sơ có cấp học ⇒ MainViewModel tự chuyển sang Home.
 */
@HiltViewModel
class ProfileSetupViewModel @Inject constructor(
    getProfileUseCase: GetProfileUseCase,
    private val saveProfileUseCase: SaveProfileUseCase
) : ViewModel() {

    /** Hồ sơ hiện tại để điền sẵn form khi sửa. */
    val profile: StateFlow<ProfileEntity?> = getProfileUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    /** Người dùng bấm "Lưu". */
    fun save(displayName: String, educationLevel: String?, subjects: List<String>, explanationStyle: String?) {
        if (_uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val result = saveProfileUseCase(displayName, educationLevel, subjects, explanationStyle)) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error -> UiState.Error(result.message)
            }
        }
    }
}
