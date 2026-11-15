package com.aistudymentor.usecase.auth

import android.util.Patterns
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Đăng nhập (F02; 06, Mục 5.2 và 9.1).
 *
 * Luật nghiệp vụ:
 * 1. Email đúng định dạng, mật khẩu không rỗng.
 * 2. Đăng nhập qua [IAuthRepository].
 * 3. Thành công ⇒ bảo đảm Room có hồ sơ của user (giai đoạn demo app tự tạo — 09, Mục 4.2).
 *
 * Giai đoạn sau bổ sung: 2FA (`MfaRequired`), `prepareForUser` + `loadAfterLogin` của ISyncRepository (06, Mục 8.3).
 */
class LoginUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val accountRepository: IAccountRepository
) {
    suspend operator fun invoke(email: String, password: String): AppResult<AuthState.LoggedIn> {
        val cleanEmail = email.trim()
        if (!isValidEmail(cleanEmail)) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Email không hợp lệ")
        if (password.isEmpty()) return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Vui lòng nhập mật khẩu")

        val result = authRepository.signIn(cleanEmail, password)
        if (result is AppResult.Success) {
            accountRepository.ensureLocalProfile(result.data.userUid, result.data.email)
        }
        return result
    }

    /** Dùng Patterns của Android; để `internal` hàm kiểm tra riêng nếu cần test trên JVM. */
    private fun isValidEmail(email: String): Boolean =
        email.isNotEmpty() && runCatching { Patterns.EMAIL_ADDRESS.matcher(email).matches() }
            .getOrElse { EMAIL_REGEX.matches(email) }   // unit test JVM không có Patterns ⇒ dùng regex dự phòng

    private companion object {
        val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
