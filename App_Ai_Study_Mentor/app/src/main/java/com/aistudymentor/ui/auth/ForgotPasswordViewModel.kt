package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.ResetPasswordUseCase
import com.aistudymentor.usecase.auth.VerifyRecoveryOtpUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Quên mật khẩu (F02). `Success(email)` ⇒ hiện bước nhập mã OTP gửi tới email đã nhập.
 * Xác thực mã thành công ⇒ MainActivity tự mở màn Đặt mật khẩu mới (không điều hướng ở đây).
 */
@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    private val resetPasswordUseCase: ResetPasswordUseCase,
    private val verifyRecoveryOtpUseCase: VerifyRecoveryOtpUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow<UiState<String>>(UiState.Idle)
    val uiState: StateFlow<UiState<String>> = _uiState.asStateFlow()

    /** Trạng thái xác thực mã OTP (bước 2). */
    private val _verifyState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val verifyState: StateFlow<UiState<Unit>> = _verifyState.asStateFlow()

    fun verify(code: String) {
        val email = (_uiState.value as? UiState.Success)?.data ?: return
        if (_verifyState.value is UiState.Loading) return
        viewModelScope.launch {
            _verifyState.value = UiState.Loading
            _verifyState.value = when (val r = verifyRecoveryOtpUseCase(email, code)) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error -> UiState.Error(r.message)
            }
        }
    }

    fun send(email: String) {
        if (_uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val r = resetPasswordUseCase(email)) {
                is AppResult.Success -> UiState.Success(email.trim())
                is AppResult.Error -> UiState.Error(r.message)
            }
        }
    }
}
