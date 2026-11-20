package com.aistudymentor.ui.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.auth.LoginUseCase
import com.aistudymentor.usecase.auth.LoginWithFacebookUseCase
import com.aistudymentor.usecase.auth.LoginWithGoogleUseCase
import com.aistudymentor.usecase.auth.ValidateLoginFormUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.LoginFormValidator
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Màn Đăng nhập (F02; 06, Mục 9.1): email, Google, Facebook. Chỉ gọi UseCase.
 * Đăng nhập thành công thì KHÔNG tự điều hướng: phiên đổi ⇒ MainViewModel tự chuyển sang ProfileSetup / Home.
 * Email / mật khẩu được kiểm tra theo từng ô trước ([fieldError]); sai thì không gọi Supabase.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginUseCase: LoginUseCase,
    private val loginWithGoogleUseCase: LoginWithGoogleUseCase,
    private val loginWithFacebookUseCase: LoginWithFacebookUseCase,
    private val validateLoginFormUseCase: ValidateLoginFormUseCase
) : ViewModel() {

    private val _fieldError = MutableStateFlow<LoginFormValidator.FieldError?>(null)
    /** Lỗi của 1 ô cụ thể (email trống / sai định dạng, mật khẩu trống) — Fragment hiện dưới đúng ô đó. */
    val fieldError: StateFlow<LoginFormValidator.FieldError?> = _fieldError.asStateFlow()

    private val _uiState = MutableStateFlow<UiState<Unit>>(UiState.Idle)
    val uiState: StateFlow<UiState<Unit>> = _uiState.asStateFlow()

    /** Người dùng bấm "Đăng nhập": kiểm tra từng ô trước, hợp lệ mới gọi Supabase. */
    fun login(email: String, password: String) {
        if (_uiState.value is UiState.Loading) return
        val error = validateLoginFormUseCase(email, password)
        _fieldError.value = error
        if (error != null) {
            _uiState.value = UiState.Idle      // bỏ lỗi server cũ, chỉ hiện lỗi của ô
            return
        }
        run { loginUseCase(email, password) }
    }

    /** Người dùng sửa ô [field] ⇒ bỏ lỗi của ô đó. */
    fun onFieldEdited(field: LoginFormValidator.Field) {
        if (_fieldError.value?.field == field) _fieldError.value = null
    }

    /** "Tiếp tục với Google" — [activity] để hiện hộp chọn tài khoản, không giữ lại. */
    fun loginWithGoogle(activity: Activity) = run { loginWithGoogleUseCase(activity) }

    /** "Tiếp tục với Facebook" — mở trình duyệt; phiên về qua deep link. */
    fun loginWithFacebook() = run { loginWithFacebookUseCase() }

    private fun run(block: suspend () -> AppResult<*>) {
        if (_uiState.value is UiState.Loading) return     // chặn bấm 2 lần
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            _uiState.value = when (val result = block()) {
                is AppResult.Success -> UiState.Success(Unit)
                is AppResult.Error ->
                    if (result.code == AppConstants.ErrorCode.CANCELLED) UiState.Idle else UiState.Error(result.message)
            }
        }
    }
}
