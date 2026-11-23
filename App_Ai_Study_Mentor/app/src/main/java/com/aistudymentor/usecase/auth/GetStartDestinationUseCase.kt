package com.aistudymentor.usecase.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Màn hình app phải mở (06, Mục 7.2). */
enum class StartDestination { LOGIN, PROFILE_SETUP, HOME }

/**
 * Quyết định màn hình đầu và theo dõi thay đổi về sau (06, Mục 7.2):
 * - Chưa đăng nhập / hết phiên ⇒ [StartDestination.LOGIN]
 * - Đã đăng nhập nhưng hồ sơ chưa có cấp học ⇒ [StartDestination.PROFILE_SETUP]
 * - Còn lại ⇒ [StartDestination.HOME]
 *
 * Bỏ qua trạng thái `Loading` (đang khôi phục phiên) — MainActivity giữ splash tới khi có kết quả.
 * Đã đăng nhập (email, Google, Facebook hoặc khôi phục phiên) ⇒ chuẩn bị Room cho đúng user
 * (đổi user ⇒ xóa dữ liệu cũ — 11, Mục 3.3) rồi bảo đảm Room có hồ sơ.
 * Hồ sơ máy chưa có cấp học (máy mới / cài lại) ⇒ `loadAfterLogin()` (cấu hình + hồ sơ server) TRƯỚC khi quyết định màn;
 * mất mạng vẫn vào app, bị khóa ⇒ đăng xuất (giữ Room). Luôn `requestSync()` để khôi phục / backup phần còn lại ở nền (GHI NHỚ #4).
 */
class GetStartDestinationUseCase @Inject constructor(
    private val authRepository: IAuthRepository,
    private val accountRepository: IAccountRepository,
    private val syncRepository: ISyncRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<StartDestination> =
        authRepository.observeSession()
            .filter { it !is AuthState.Loading }
            .flatMapLatest { session ->
                when (session) {
                    is AuthState.LoggedIn -> flow {
                        syncRepository.prepareForUser(session.userUid)
                        val local = accountRepository.ensureLocalProfile(session.userUid, session.email, session.displayName)
                        if (local.educationLevel == null) {
                            val loaded = syncRepository.loadAfterLogin()
                            if (loaded is AppResult.Error && loaded.code == AppConstants.ErrorCode.ACCOUNT_LOCKED) {
                                authRepository.signOut()
                                emit(StartDestination.LOGIN)
                                return@flow
                            }
                        }
                        syncRepository.requestSync()
                        emitAll(accountRepository.observeProfile().map { profile ->
                            if (profile?.educationLevel == null) StartDestination.PROFILE_SETUP else StartDestination.HOME
                        })
                    }
                    else -> flowOf(StartDestination.LOGIN)
                }
            }
            .distinctUntilChanged()
}
