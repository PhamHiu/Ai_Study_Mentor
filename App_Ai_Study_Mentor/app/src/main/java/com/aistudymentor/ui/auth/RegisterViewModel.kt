package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
import com.aistudymentor.usecase.auth.RegisterUseCase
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
 * Màn Đăng ký (F01, F42). Thanh độ mạnh cập nhật theo từng ký tự gõ.
 * `uiState = Success(true)` ⇒ phải mở email xác nhận; `Success(false)` ⇒ đã đăng nhập, MainViewModel tự chuyển màn.
 */
@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val registerUseCase: RegisterUseCase,
    private val evaluatePasswordUseCase: EvaluatePasswordUseCase
) : ViewModel() {

    private val _strength = MutableStateFlow(evaluatePasswordUseCase(""))
    val strength: StateFlow<PasswordValidator.Strength> = _strength.asStateFlow()

    private val _uiState = MutableStateFlow<UiState<Boolean>>(UiState.Idle)
    val uiState: StateFlow<UiState<Boolean>> = _uiState.asStateFlow()

    fun onPasswordChanged(password: String) {
        _strength.value = evaluatePasswordUseCase(password)
    }

    fun register(displayName: String, email: String, password: String, confirm: String, acceptedTerms: Boolean) {
        if (_uiState.value is UiState.Loading) return
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val r = registerUseCase(displayName, email, password, confirm, acceptedTerms)) {
                is AppResult.Success -> UiState.Success(r.data)
                is AppResult.Error -> UiState.Error(r.message)
            }
        }
    }
}
