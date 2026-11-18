package com.aistudymentor

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.usecase.auth.ConsumePasswordRecoveryUseCase
import com.aistudymentor.usecase.auth.GetStartDestinationUseCase
import com.aistudymentor.usecase.auth.HandleAuthDeeplinkUseCase
import com.aistudymentor.usecase.auth.StartDestination
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import com.aistudymentor.usecase.gamification.GetAchievementsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.retryWhen

/**
 * ViewModel của MainActivity — chọn màn hình đầu và theo dõi phiên đăng nhập (06, Mục 7.2):
 * chưa đăng nhập ⇒ Chào mừng · chưa có cấp học ⇒ ProfileSetup · còn lại ⇒ Home.
 * Phiên hết hạn / đăng xuất ⇒ phát LOGIN ⇒ MainActivity xóa back stack, về Chào mừng.
 * Nhận deep link đăng nhập (Facebook, xác nhận email, đặt lại mật khẩu); link mang lỗi ⇒ [deeplinkError].
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    getStartDestinationUseCase: GetStartDestinationUseCase,
    private val handleAuthDeeplinkUseCase: HandleAuthDeeplinkUseCase,
    private val consumePasswordRecoveryUseCase: ConsumePasswordRecoveryUseCase,
    getAchievements: GetAchievementsUseCase
) : ViewModel() {

    // F36: tự ghi nhận trong phiên Activity, không phụ thuộc việc mở màn phần thưởng.
    private val achievementMaintenance = getAchievements().retryWhen { cause, _ ->
        if (cause is CancellationException) false else { delay(5_000); true }
    }.launchIn(viewModelScope)

    /** `null` khi chưa biết (đang khôi phục phiên) ⇒ MainActivity giữ splash. */
    val destination: StateFlow<StartDestination?> =
        getStartDestinationUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Màn đã điều hướng tới gần nhất — sống qua xoay màn hình, để MainActivity không điều hướng lại
     * (vd đang ở màn Phản hồi, xoay máy thì không bị đẩy về Home).
     */
    var handledDestination: StartDestination? = null

    /**
     * `true` (một lần) nếu cần mở màn Đặt mật khẩu mới — đã xác thực mã OTP hoặc mở link recovery.
     * Cờ nằm ở repository (@Singleton) nên sống qua xoay màn hình.
     */
    fun consumePasswordRecovery(): Boolean = consumePasswordRecoveryUseCase()

    /** Chuyển deep link cho Supabase; link mang lỗi ⇒ [deeplinkError]. */
    fun handleDeeplink(intent: Intent) {
        val result = handleAuthDeeplinkUseCase(intent)
        if (result is AuthDeeplink.Error) _deeplinkError.tryEmit(result.message)
    }

    private val _deeplinkError = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** Lỗi đăng nhập từ deep link (Facebook / email) — MainActivity hiện cho người dùng. */
    val deeplinkError: SharedFlow<String> = _deeplinkError.asSharedFlow()
}
