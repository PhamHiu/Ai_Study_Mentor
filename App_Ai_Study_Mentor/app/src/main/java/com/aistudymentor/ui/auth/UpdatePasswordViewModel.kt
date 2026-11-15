package com.aistudymentor.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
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

/** Đặt mật khẩu mới sau khi mở liên kết đặt lại mật khẩu (F02, F42). */
@HiltViewModel
class UpdatePasswordViewModel @Inject constructor(
    private val updatePasswordUseCase: UpdatePasswordUseCase,
    private val evaluatePasswordUseCase: EvaluatePasswordUseCase
) : ViewModel() {

    private val _strength = MutableStateFlow(evaluatePasswordUseCase(""))
    val strength: StateFlow<PasswordValidator.Strength> = _strength.asStateFlow()

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    fun onPasswordChanged(password: String) {
        _strength.value = evaluatePasswordUseCase(password)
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
