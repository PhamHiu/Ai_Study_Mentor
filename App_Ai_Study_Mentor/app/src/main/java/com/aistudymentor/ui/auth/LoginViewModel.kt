package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.LoginUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Đăng nhập (F02; 06, Mục 9.1). Chỉ gọi [LoginUseCase].
 * Đăng nhập thành công thì KHÔNG tự điều hướng: phiên đổi ⇒ MainViewModel tự chuyển sang ProfileSetup / Home.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    /** Người dùng bấm "Đăng nhập". */
    fun login(email: String, password: String) {
        if (_uiState.value is UiState.Loading) return     // chặn bấm 2 lần
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val result = loginUseCase(email, password)) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error -> UiState.Error(result.message)
            }
        }
    }
}
