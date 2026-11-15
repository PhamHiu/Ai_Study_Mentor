package com.aistudymentor.data.remote.integration

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.aistudymentor.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lấy Google ID token bằng Credential Manager (hộp chọn tài khoản Google của hệ thống).
 * Token này đưa cho Supabase (`signInWith(IDToken)`) — app không tự xử lý tài khoản Google.
 *
 * Cần [Activity] vì Credential Manager phải hiện hộp chọn trên 1 màn hình; chỉ dùng trong lời gọi, không giữ lại.
 * Lỗi (người dùng hủy, chưa cấu hình Client ID…) ném exception — `AuthRepositoryImpl` đổi thành `AppResult`.
 */
@Singleton
class GoogleSignInClient @Inject constructor() {

    /** ID token + nonce gốc (Supabase kiểm nonce đã băm trong token khớp nonce gốc). */
    data class Result(val idToken: String, val rawNonce: String)

    suspend fun getIdToken(activity: Activity): Result {
        check(BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) { "Chưa cấu hình GOOGLE_WEB_CLIENT_ID trong local.properties" }
        val rawNonce = UUID.randomUUID().toString()
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
            .setFilterByAuthorizedAccounts(false)       // hiện mọi tài khoản Google trên máy
            .setNonce(sha256(rawNonce))
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        return Result(GoogleIdTokenCredential.createFrom(credential.data).idToken, rawNonce)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}
