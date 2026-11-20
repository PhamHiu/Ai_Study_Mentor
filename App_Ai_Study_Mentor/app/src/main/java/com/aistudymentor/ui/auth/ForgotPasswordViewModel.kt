package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.ResetPasswordUseCase
import com.aistudymentor.usecase.auth.VerifyRecoveryOtpUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Quên mật khẩu (F02). `Success(email)` ⇒ hiện bước nhập mã OTP gửi tới email đã nhập.
 * Xác thực mã thành công ⇒ MainActivity tự mở màn Đặt mật khẩu mới (không điều hướng ở đây).
 * Gửi thành công ⇒ đếm ngược [RESEND_SECONDS] giây ([resendSecondsLeft]); hết giờ mới được gửi lại mã.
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

    private val _resendSecondsLeft = MutableStateFlow(0)
    /** Số giây còn lại trước khi được gửi lại mã (0 ⇒ bấm "Gửi lại mã" được). */
    val resendSecondsLeft: StateFlow<Int> = _resendSecondsLeft.asStateFlow()
    private var countdown: Job? = null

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
        if (_uiState.value is UiState.Loading || _resendSecondsLeft.value > 0) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val r = resetPasswordUseCase(email)) {
                is AppResult.Success -> UiState.Success(email.trim()).also { startCountdown() }
                is AppResult.Error -> UiState.Error(r.message)
            }
        }
    }

    /** Nút quay lại ở bước nhập mã ⇒ về bước nhập email (không thoát màn), dừng đếm ngược. */
    fun backToEmail() {
        countdown?.cancel()
        _resendSecondsLeft.value = 0
        _verifyState.value = UiState.Idle
        _uiState.value = UiState.Idle
    }

    private fun startCountdown() {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            for (left in RESEND_SECONDS downTo 1) {
                _resendSecondsLeft.value = left
                delay(1_000)
            }
            _resendSecondsLeft.value = 0
        }
    }

    companion object {
        /** Thời gian chờ trước khi được gửi lại mã OTP (chủ dự án chốt 60 giây). */
        const val RESEND_SECONDS = 60
    }
}
