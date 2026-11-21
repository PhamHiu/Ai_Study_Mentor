package com.aistudymentor.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
import com.aistudymentor.usecase.profile.ChangePasswordUseCase
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.PasswordValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Màn Bảo mật (prototype `m-security`, F42): đổi mật khẩu khi đang đăng nhập. 2FA chưa có ở máy chủ. */
@HiltViewModel
class SecurityViewModel @Inject constructor(
    private val changePassword: ChangePasswordUseCase,
    private val evaluatePassword: EvaluatePasswordUseCase
) : ViewModel() {

    private val _strength = MutableStateFlow(evaluatePassword(""))
    val strength: StateFlow<PasswordValidator.Strength> = _strength.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    sealed interface Event {
        data object PasswordChanged : Event
        data class Error(val message: String) : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun onNewPasswordChanged(password: String) {
        _strength.value = evaluatePassword(password)
    }

    fun submit(current: String, new: String, confirm: String) {
        if (_saving.value) return
        viewModelScope.launch {
            _saving.value = true
            try {
                when (val r = changePassword(current, new, confirm)) {
                    is AppResult.Success -> _events.send(Event.PasswordChanged)
                    is AppResult.Error -> _events.send(Event.Error(r.message))
                }
            } finally {
                _saving.value = false
            }
        }
    }
}
