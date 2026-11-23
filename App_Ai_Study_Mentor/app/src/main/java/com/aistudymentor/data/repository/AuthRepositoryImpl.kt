package com.aistudymentor.data.repository

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.aistudymentor.data.remote.integration.GoogleSignInClient
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Facebook
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import javax.inject.Inject

/**
 * Đăng nhập THẬT qua Supabase Auth (supabase-kt). Phiên được lưu mã hóa bởi `SecureSessionManager`
 * và supabase-kt tự làm mới token trước khi hết hạn.
 *
 * Mọi lỗi được đổi thành [AppResult.Error] — không ném exception lên UseCase / ViewModel (luật A5).
 */
class AuthRepositoryImpl @Inject constructor(
    private val supabase: SupabaseClient,
    private val googleSignInClient: GoogleSignInClient
) : IAuthRepository {

    override fun observeSession(): Flow<AuthState> =
        supabase.auth.sessionStatus
            .map { status ->
                when (status) {
                    is SessionStatus.Initializing -> AuthState.Loading
                    is SessionStatus.Authenticated -> status.session.user
                        ?.let { AuthState.LoggedIn(it.id, it.email.orEmpty(),
                            (it.userMetadata?.get("display_name") as? kotlinx.serialization.json.JsonPrimitive)?.content) }
                        ?: AuthState.LoggedOut
                    // Hết phiên / làm mới thất bại ⇒ về màn đăng nhập, GIỮ Room (06, Mục 8.3)
                    is SessionStatus.NotAuthenticated, is SessionStatus.RefreshFailure -> AuthState.LoggedOut
                }
            }
            .distinctUntilChanged()

    override fun observeAccountPhotoUrl(): Flow<String?> =
        supabase.auth.sessionStatus
            .map { status ->
                val meta = (status as? SessionStatus.Authenticated)?.session?.user?.userMetadata
                listOf("avatar_url", "picture").firstNotNullOfOrNull { key ->
                    (meta?.get(key) as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.startsWith("https://") }
                }
            }
            .distinctUntilChanged()

    override suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn> = call {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        currentUser(fallbackEmail = email)
    }

    override suspend fun signInWithGoogle(activity: Activity): AppResult<AuthState.LoggedIn> = call {
        val google = googleSignInClient.getIdToken(activity)
        supabase.auth.signInWith(IDToken) {
            idToken = google.idToken
            provider = Google
            nonce = google.rawNonce
        }
        currentUser(fallbackEmail = "")
    }

    override suspend fun signInWithFacebook(): AppResult<Unit> = call {
        supabase.auth.signInWith(Facebook)        // mở trình duyệt; phiên về qua handleDeeplink
    }

    override suspend fun signUp(email: String, password: String, displayName: String): AppResult<Boolean> = call {
        supabase.auth.signUpWith(Email, redirectUrl = REDIRECT_URL) {
            this.email = email
            this.password = password
            data = buildJsonObject { put("display_name", displayName) }
        }
        // Project bật "Confirm email" ⇒ chưa có phiên, phải mở email xác nhận
        supabase.auth.currentSessionOrNull() == null
    }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> = call {
        supabase.auth.resetPasswordForEmail(email, redirectUrl = REDIRECT_URL)
    }

    /** Đang chờ mở màn Đặt mật khẩu mới (repository là @Singleton ⇒ cờ dùng chung cả app). */
    @Volatile private var pendingPasswordRecovery = false

    override suspend fun verifyRecoveryOtp(email: String, code: String): AppResult<Unit> {
        // Bật cờ TRƯỚC: verifyEmailOtp nhập phiên ⇒ MainActivity có thể điều hướng ngay khi phiên tới
        pendingPasswordRecovery = true
        return call { supabase.auth.verifyEmailOtp(type = OtpType.Email.RECOVERY, email = email, token = code); Unit }
            .also { if (it is AppResult.Error) pendingPasswordRecovery = false }
    }

    override fun consumePasswordRecovery(): Boolean =
        pendingPasswordRecovery.also { pendingPasswordRecovery = false }

    override suspend fun updatePassword(newPassword: String): AppResult<Unit> = call {
        supabase.auth.updateUser { password = newPassword }
        Unit
    }

    override suspend fun changePassword(userUid: String, current: String, new: String): AppResult<Unit> {
        if (supabase.auth.currentUserOrNull()?.id != userUid) {
            return AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, "Phiên đã thay đổi, vui lòng đăng nhập lại.")
        }
        return call {
            supabase.auth.updateUser {
                currentPassword = current
                password = new
            }
            Unit
        }
    }

    override fun handleDeeplink(intent: Intent): AuthDeeplink {
        val uri = intent.data ?: return AuthDeeplink.None
        if (uri.scheme != DEEPLINK_SCHEME || uri.host != DEEPLINK_HOST) return AuthDeeplink.None
        // Lỗi nằm ở fragment (#error=…) hoặc query (?error=…) tùy bước Supabase gặp lỗi
        val params = (uri.fragment.orEmpty() + "&" + uri.encodedQuery.orEmpty()).split("&")
            .mapNotNull { it.split("=", limit = 2).takeIf { kv -> kv.size == 2 } }
            .associate { (k, v) -> k to Uri.decode(v.replace("+", " ")) }
        params["error"]?.let { error ->
            Log.w(TAG, "Deep link đăng nhập lỗi: $error / ${params["error_code"]} / ${params["error_description"]}")
            return AuthDeeplink.Error(deeplinkErrorMessage(params["error_code"], params["error_description"]))
        }
        supabase.handleDeeplinks(intent)          // tự nhập phiên ⇒ observeSession() phát LoggedIn
        // Luồng IMPLICIT: Supabase gắn "type=recovery" vào fragment khi mở từ email đặt lại mật khẩu
        if (params["type"] != "recovery") return AuthDeeplink.SignIn
        pendingPasswordRecovery = true
        return AuthDeeplink.PasswordRecovery
    }

    /** Lỗi trong deep link ⇒ câu tiếng Việt. */
    private fun deeplinkErrorMessage(code: String?, description: String?): String = when {
        description?.contains("email", ignoreCase = true) == true && description.contains("provider", ignoreCase = true) ->
            "Tài khoản Facebook/Google không cung cấp email. Hãy cấp quyền email hoặc dùng cách đăng nhập khác."
        code == "otp_expired" -> "Liên kết đã hết hạn, vui lòng gửi lại"
        code == "access_denied" || description?.contains("denied", ignoreCase = true) == true -> "Bạn đã hủy đăng nhập"
        else -> "Đăng nhập không thành công" + (description?.let { ": $it" } ?: "")
    }

    override suspend fun signOut(): AppResult<Unit> = call { supabase.auth.signOut() }

    /** Lỗi Supabase thường gặp ⇒ câu tiếng Việt; lỗi lạ thì giữ mô tả gốc. */
    private fun vietnameseMessage(e: AuthRestException): String = when (e.errorCode) {
        AuthErrorCode.InvalidCredentials -> "Email hoặc mật khẩu không đúng"
        AuthErrorCode.EmailNotConfirmed -> "Email chưa được xác nhận. Hãy mở liên kết trong email để kích hoạt tài khoản"
        AuthErrorCode.UserAlreadyExists, AuthErrorCode.EmailExists -> "Email này đã được đăng ký"
        AuthErrorCode.WeakPassword -> "Mật khẩu chưa đủ mạnh"
        AuthErrorCode.SamePassword -> "Mật khẩu mới phải khác mật khẩu cũ"
        AuthErrorCode.OtpExpired -> "Mã không đúng hoặc đã hết hạn"
        AuthErrorCode.UserBanned -> "Tài khoản đã bị khóa. Vui lòng liên hệ quản trị viên."
        AuthErrorCode.OverRequestRateLimit, AuthErrorCode.OverEmailSendRateLimit -> "Bạn thao tác quá nhiều lần, vui lòng thử lại sau ít phút"
        AuthErrorCode.EmailAddressNotAuthorized -> "Hệ thống chưa gửi được email tới địa chỉ này"
        AuthErrorCode.ProviderDisabled, AuthErrorCode.OauthProviderNotSupported -> "Phương thức đăng nhập này chưa được bật"
        AuthErrorCode.SessionExpired, AuthErrorCode.SessionNotFound -> "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
        else -> e.errorDescription.ifBlank { "Có lỗi xảy ra, vui lòng thử lại" }
    }

    private fun currentUser(fallbackEmail: String): AuthState.LoggedIn {
        val user = checkNotNull(supabase.auth.currentUserOrNull()) { "Không lấy được thông tin tài khoản" }
        return AuthState.LoggedIn(user.id, user.email ?: fallbackEmail)
    }

    /** Chạy 1 lệnh gọi Supabase và đổi lỗi thành thông báo tiếng Việt dễ hiểu. */
    private suspend fun <T> call(block: suspend () -> T): AppResult<T> =
        try {
            AppResult.Success(block())
        } catch (e: AuthRestException) {
            // Lỗi do Supabase trả về: sai mật khẩu, email đã tồn tại, mật khẩu yếu…
            AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, vietnameseMessage(e))
        } catch (e: GetCredentialCancellationException) {
            AppResult.Error(AppConstants.ErrorCode.CANCELLED, "")
        } catch (e: NoCredentialException) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Máy chưa có tài khoản Google nào")
        } catch (e: IOException) {
            AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        } catch (e: Exception) {
            AppResult.Error(AppConstants.ErrorCode.UNKNOWN, "Có lỗi xảy ra, vui lòng thử lại")
        }

    companion object {
        /** Deep link nhận kết quả Facebook / xác nhận email / đặt lại mật khẩu — khai báo ở AndroidManifest + Supabase › URL Configuration. */
        const val DEEPLINK_SCHEME = "aistudymentor"
        const val DEEPLINK_HOST = "login-callback"
        const val REDIRECT_URL = "$DEEPLINK_SCHEME://$DEEPLINK_HOST"
        private const val TAG = "AuthRepository"
    }
}
