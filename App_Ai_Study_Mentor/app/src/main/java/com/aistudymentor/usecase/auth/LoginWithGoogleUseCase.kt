package com.aistudymentor.usecase.auth

import android.app.Activity
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Đăng nhập bằng Google (F02). [activity] chỉ để Credential Manager hiện hộp chọn tài khoản — không giữ lại.
 * Người dùng đóng hộp chọn ⇒ `Error(CANCELLED)`, màn hình không báo lỗi.
 */
class LoginWithGoogleUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val syncRepository: ISyncRepository
) {
    suspend operator fun invoke(activity: Activity): AppResult<AuthState.LoggedIn> =
        finishLogin(authRepository.signInWithGoogle(activity), authRepository, syncRepository)
}
