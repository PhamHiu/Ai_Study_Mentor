package com.aistudymentor.testing

import android.app.Activity
import android.content.Intent
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * [IAuthRepository] giả cho integration / E2E test (không gọi mạng). Test đặt sẵn kết quả từng lệnh
 * và đọc lại các lệnh đã được gọi. Gắn vào Hilt bằng `@UninstallModules(AuthModule::class)` + `@BindValue`.
 */
class TestAuthRepository(initial: AuthState = AuthState.LoggedOut) : IAuthRepository {

    val session = MutableStateFlow(initial)
    val calls = mutableListOf<String>()

    var signInResult: AppResult<AuthState.LoggedIn> = AppResult.Success(LOGGED_IN)
    var signUpResult: AppResult<Boolean> = AppResult.Success(false)
    var resetResult: AppResult<Unit> = AppResult.Success(Unit)
    var verifyResult: AppResult<Unit> = AppResult.Success(Unit)
    var updateResult: AppResult<Unit> = AppResult.Success(Unit)
    var pendingRecovery = false

    override fun observeSession(): Flow<AuthState> = session

    override suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn> {
        calls += "signIn:$email"
        return signInResult.also { if (it is AppResult.Success) session.value = it.data }
    }

    override suspend fun signInWithGoogle(activity: Activity): AppResult<AuthState.LoggedIn> {
        calls += "google"
        return signInResult.also { if (it is AppResult.Success) session.value = it.data }
    }

    override suspend fun signInWithFacebook(): AppResult<Unit> {
        calls += "facebook"
        return AppResult.Success(Unit)
    }

    override suspend fun signUp(email: String, password: String, displayName: String): AppResult<Boolean> {
        calls += "signUp:$email"
        return signUpResult.also { if (it is AppResult.Success && !it.data) session.value = LOGGED_IN }
    }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> {
        calls += "reset:$email"
        return resetResult
    }

    override suspend fun verifyRecoveryOtp(email: String, code: String): AppResult<Unit> {
        calls += "verify:$code"
        return verifyResult.also {
            if (it is AppResult.Success) { pendingRecovery = true; session.value = LOGGED_IN }
        }
    }

    override fun consumePasswordRecovery(): Boolean = pendingRecovery.also { pendingRecovery = false }

    override suspend fun updatePassword(newPassword: String): AppResult<Unit> {
        calls += "update"
        return updateResult
    }

    override fun handleDeeplink(intent: Intent): AuthDeeplink = AuthDeeplink.None

    override suspend fun signOut(): AppResult<Unit> {
        session.value = AuthState.LoggedOut
        return AppResult.Success(Unit)
    }

    companion object {
        val LOGGED_IN = AuthState.LoggedIn("00000000-0000-0000-0000-0000000000aa", "test@example.com")
    }
}
