package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
import com.aistudymentor.usecase.auth.GetSessionEmailUseCase
import com.aistudymentor.usecase.auth.UpdatePasswordUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.PasswordValidator
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Đặt mật khẩu mới sau khi xác nhận OTP / mở liên kết đặt lại mật khẩu (F02, F42).
 * Nút lưu chỉ bật khi mật khẩu đủ mạnh VÀ hai ô khớp nhau ([canSave]); ô nhập lại khác ⇒ [mismatch] (gợi ý ngay khi gõ).
 */
@HiltViewModel
class UpdatePasswordViewModel @Inject constructor(
    private val updatePasswordUseCase: UpdatePasswordUseCase,
    private val evaluatePasswordUseCase: EvaluatePasswordUseCase,
    getSessionEmailUseCase: GetSessionEmailUseCase
) : ViewModel() {

    private val _email = MutableStateFlow<String?>(null)
    /** Email tài khoản đang đặt lại mật khẩu (null ⇒ Fragment hiện "tài khoản của bạn"). */
    val email: StateFlow<String?> = _email.asStateFlow()

    private var password = ""
    private var confirm = ""
    private val _canSave = MutableStateFlow(false)
    /** Mật khẩu đủ mạnh (≥ Khá mạnh) VÀ hai ô khớp nhau. */
    val canSave: StateFlow<Boolean> = _canSave.asStateFlow()
    private val _mismatch = MutableStateFlow(false)
    /** Ô nhập lại đã gõ và khác mật khẩu mới ⇒ hiện "Mật khẩu nhập lại chưa khớp." */
    val mismatch: StateFlow<Boolean> = _mismatch.asStateFlow()

    init {
        viewModelScope.launch { _email.value = getSessionEmailUseCase() }
    }

    private val _strength = MutableStateFlow(evaluatePasswordUseCase(""))
    val strength: StateFlow<PasswordValidator.Strength> = _strength.asStateFlow()

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    fun onPasswordChanged(password: String) {
        this.password = password
        _strength.value = evaluatePasswordUseCase(password)
        updateMatch()
    }

    fun onConfirmChanged(confirm: String) {
        this.confirm = confirm
        updateMatch()
    }

    private fun updateMatch() {
        _mismatch.value = confirm.isNotEmpty() && confirm != password
        _canSave.value = _strength.value.isAcceptable && confirm == password
    }

    fun save(password: String, confirm: String) {
        if (_uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val r = updatePasswordUseCase(password, confirm)) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error -> UiState.Error(r.message)
            }
        }
    }
}
