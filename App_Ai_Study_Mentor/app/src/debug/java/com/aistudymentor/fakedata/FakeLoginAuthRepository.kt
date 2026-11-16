package com.aistudymentor.fakedata

import android.app.Activity
import android.content.Intent
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ĐĂNG NHẬP GIẢ (chỉ bản debug, `USE_FAKE_DATA=true`): luôn báo đăng nhập thành công bằng [FakeAccount].
 *
 * - Mở app: đã đăng nhập sẵn — trước khi báo "đã đăng nhập" sẽ bơm dữ liệu giả vào Room (nếu Room còn trống),
 *   nên màn hình đầu tiên đã có dữ liệu.
 * - Màn Login: nhập email / mật khẩu bất kỳ ⇒ thành công.
 * - Đăng xuất: về trạng thái chưa đăng nhập (dữ liệu Room giữ nguyên).
 *
 * Phần còn lại của app (UseCase, Repository, Dao, màn hình) KHÔNG biết đây là bản giả — dùng chung [IAuthRepository].
 */
@Singleton
class FakeLoginAuthRepository @Inject constructor(
    private val seeder: FakeDataSeeder
) : IAuthRepository {

    private val loggedIn = AuthState.LoggedIn(FakeAccount.USER_UID, FakeAccount.EMAIL)
    private val session = MutableStateFlow<AuthState>(loggedIn)

    override fun observeSession(): Flow<AuthState> = flow {
        seeder.seedIfEmpty()            // dữ liệu giả có sẵn trước khi app chọn màn đầu
        emitAll(session)
    }

    override suspend fun signIn(email: String, password: String): AppResult<AuthState.LoggedIn> {
        seeder.seedIfEmpty()
        session.value = loggedIn
        return AppResult.Success(loggedIn)
    }

    override suspend fun signInWithGoogle(activity: Activity): AppResult<AuthState.LoggedIn> = signIn("", "")

    override suspend fun signInWithFacebook(): AppResult<Unit> {
        signIn("", "")
        return AppResult.Success(Unit)
    }

    /** Giả lập project không bật "Confirm email" ⇒ đăng nhập luôn. */
    override suspend fun signUp(email: String, password: String, displayName: String): AppResult<Boolean> {
        signIn(email, password)
        return AppResult.Success(false)
    }

    override suspend fun sendPasswordReset(email: String): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun verifyRecoveryOtp(email: String, code: String): AppResult<Unit> = AppResult.Success(Unit)

    override fun consumePasswordRecovery(): Boolean = false

    override suspend fun updatePassword(newPassword: String): AppResult<Unit> = AppResult.Success(Unit)

    override fun handleDeeplink(intent: Intent): AuthDeeplink = AuthDeeplink.None

    override suspend fun signOut(): AppResult<Unit> {
        session.value = AuthState.LoggedOut
        return AppResult.Success(Unit)
    }
}
