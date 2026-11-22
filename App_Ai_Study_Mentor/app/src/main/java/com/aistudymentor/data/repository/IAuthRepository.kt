package com.aistudymentor.data.repository

import android.app.Activity
import android.content.Intent
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Đăng ký, đăng nhập (email · Google · Facebook), đăng xuất, quên mật khẩu qua Supabase Auth
 * (06, Mục 5.1 — F01, F02). Chủ: A.
 *
 * Lớp hiện thực THẬT: [AuthRepositoryImpl] (Supabase). Bản debug có thể thay bằng đăng nhập giả
 * (`src/debug/.../fakedata/`) khi `USE_FAKE_DATA=true` — code dùng interface này không phải sửa gì.
 *
 * KHÔNG tự xóa Room khi đăng xuất — việc đó thuộc luồng đồng bộ (06, Mục 8.3).
 * Giai đoạn sau thêm: 2FA TOTP (`verifyMfa`, `setMfaEnabled`).
 */
interface IAuthRepository {

    /** Theo dõi trạng thái phiên (phát ngay giá trị hiện tại). */
    fun observeSession(): Flow<AuthState>

    /**
     * Ảnh đại diện của tài khoản đăng nhập Google / Facebook (`user_metadata.avatar_url` hoặc `picture` do Supabase lưu);
     * đăng nhập email hoặc chưa đăng nhập ⇒ `null`. Chỉ hiển thị, không lưu Room / không đồng bộ.
     */
    fun observeAccountPhotoUrl(): Flow<String?> = flowOf(null)

    /** Đăng nhập email + mật khẩu. @return user đã đăng nhập. */
    suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn>

    /**
     * Đăng nhập Google: hộp chọn tài khoản ⇒ ID token ⇒ Supabase.
     * [activity] chỉ dùng để hiện hộp chọn (Credential Manager bắt buộc), không giữ lại.
     */
    suspend fun signInWithGoogle(activity: Activity): AppResult<AuthState.LoggedIn>

    /**
     * Đăng nhập Facebook: mở trình duyệt. Trả `Success` khi đã mở; phiên tới SAU qua deep link
     * ([handleDeeplink]) ⇒ [observeSession] phát `LoggedIn`.
     */
    suspend fun signInWithFacebook(): AppResult<Unit>

    /**
     * Đăng ký tài khoản mới. [displayName] lưu vào user metadata ⇒ trigger server ghi `users.display_name`.
     * @return `true` nếu cần mở email xác nhận trước khi đăng nhập (tùy cấu hình project Supabase).
     */
    suspend fun signUp(email: String, password: String, displayName: String): AppResult<Boolean>

    /** Gửi email đặt lại mật khẩu chứa mã OTP 6 số (template Reset Password dùng `{{ .Token }}`). */
    suspend fun sendPasswordReset(email: String): AppResult<Unit>

    /**
     * Xác thực mã OTP đặt lại mật khẩu ⇒ có phiên đăng nhập ([observeSession] phát `LoggedIn`)
     * và bật cờ để mở màn Đặt mật khẩu mới ([consumePasswordRecovery]).
     */
    suspend fun verifyRecoveryOtp(email: String, code: String): AppResult<Unit>

    /** `true` (rồi tự tắt) nếu đang chờ mở màn Đặt mật khẩu mới — sau khi xác thực mã hoặc mở link recovery. */
    fun consumePasswordRecovery(): Boolean

    /** Đổi mật khẩu của phiên hiện tại (sau khi mở liên kết đặt lại mật khẩu). */
    suspend fun updatePassword(newPassword: String): AppResult<Unit>

    /**
     * Nhận deep link `aistudymentor://login-callback` (Facebook, xác nhận email, đặt lại mật khẩu).
     * @return loại liên kết đã nhận.
     */
    fun handleDeeplink(intent: Intent): AuthDeeplink

    /** Xác minh mật khẩu hiện tại khi cập nhật bằng phiên đang đăng nhập. */
    suspend fun changePassword(userUid: String, current: String, new: String): AppResult<Unit> =
        AppResult.Error(com.aistudymentor.utils.AppConstants.ErrorCode.UNAUTHORIZED, "Phiên hiện tại chưa hỗ trợ đổi mật khẩu.")

    /** Đăng xuất khỏi Supabase (không xóa dữ liệu Room). */
    suspend fun signOut(): AppResult<Unit>
}

/** Kết quả [IAuthRepository.handleDeeplink]. */
sealed interface AuthDeeplink {
    /** Không phải deep link đăng nhập. */
    data object None : AuthDeeplink
    /** Đăng nhập (Facebook, xác nhận email) — phiên tới qua `observeSession()`. */
    data object SignIn : AuthDeeplink
    /** Mở từ email đặt lại mật khẩu ⇒ hiện màn Đặt mật khẩu mới. */
    data object PasswordRecovery : AuthDeeplink
    /** Supabase trả lỗi (vd Facebook không cấp email, người dùng hủy) ⇒ báo cho người dùng. */
    data class Error(val message: String) : AuthDeeplink
}
