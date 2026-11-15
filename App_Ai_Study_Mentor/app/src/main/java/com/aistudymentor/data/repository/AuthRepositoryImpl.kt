package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

/**
 * Đăng nhập THẬT qua Supabase Auth (supabase-kt). Phiên được lưu mã hóa bởi `SecureSessionManager`
 * và supabase-kt tự làm mới token trước khi hết hạn.
 *
 * Mọi lỗi được đổi thành [AppResult.Error] — không ném exception lên UseCase / ViewModel (luật A5).
 */
class AuthRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient
) : IAuthRepository {

    override fun observeSession(): Flow<AuthState> =
        supabase.auth.sessionStatus
            .map { status ->
                when (status) {
                    is SessionStatus.Initializing -> AuthState.Loading
                    is SessionStatus.Authenticated -> status.session.user
                        ?.let { AuthState.LoggedIn(it.id, it.email.orEmpty()) }
                        ?: AuthState.LoggedOut
                    // Hết phiên / làm mới thất bại ⇒ về màn đăng nhập, GIỮ Room (06, Mục 8.3)
                    is SessionStatus.NotAuthenticated, is SessionStatus.RefreshFailure -> AuthState.LoggedOut
                }
            }
            .distinctUntilChanged()

    override suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn> = call {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        val user = checkNotNull(supabase.auth.currentUserOrNull()) { "Không lấy được thông tin tài khoản" }
        AuthState.LoggedIn(user.id, user.email ?: email)
    }

    override suspend fun signUp(email: String, password: String): AppResult<Unit> = call {
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
        }
        Unit
    }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> = call {
        supabase.auth.resetPasswordForEmail(email)
    }

    override suspend fun signOut(): AppResult<Unit> = call { supabase.auth.signOut() }

    /** Chạy 1 lệnh gọi Supabase và đổi lỗi thành thông báo tiếng Việt dễ hiểu. */
    private suspend fun <T> call(block: suspend () -> T): AppResult<T> =
        try {
            AppResult.Success(block())
        } catch (e: AuthRestException) {
            // Lỗi do Supabase trả về: sai mật khẩu, email đã tồn tại, mật khẩu yếu…
            AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, e.errorDescription.ifBlank { "Email hoặc mật khẩu không đúng" })
        } catch (e: IOException) {
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Có lỗi xảy ra, vui lòng thử lại")
        }
}
