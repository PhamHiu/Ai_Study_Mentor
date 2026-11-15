package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.EmailValidator
import javax.inject.Inject

/**
 * Đăng nhập email + mật khẩu (F02; 06, Mục 5.2 và 9.1).
 *
 * Luật nghiệp vụ:
 * 1. Email đúng định dạng, mật khẩu không rỗng.
 * 2. Đăng nhập qua [IAuthRepository], rồi [finishLogin] (bị khóa ⇒ đăng xuất + báo lỗi).
 * 3. Chuẩn bị Room cho user (đổi user ⇒ xóa dữ liệu cũ, tạo hồ sơ) do `GetStartDestinationUseCase` làm
 *    khi phiên đổi — dùng chung cho email, Google, Facebook và lúc mở app.
 *
 * Giai đoạn sau bổ sung: 2FA (`MfaRequired`).
 */
class LoginUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val syncRepository: ISyncRepository
) {
    suspend operator fun invoke(email: String, password: String): AppResult<AuthState.LoggedIn> {
        val cleanEmail = email.trim()
        if (!EmailValidator.isValid(cleanEmail)) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Email không hợp lệ")
        if (password.isEmpty()) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Vui lòng nhập mật khẩu")

        return finishLogin(authRepository.signIn(cleanEmail, password), authRepository, syncRepository)
    }
}
