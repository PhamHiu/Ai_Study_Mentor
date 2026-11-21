package com.aistudymentor

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.AuthDeeplink
import com.aistudymentor.usecase.auth.ConsumePasswordRecoveryUseCase
import com.aistudymentor.usecase.auth.GetStartDestinationUseCase
import com.aistudymentor.usecase.auth.HandleAuthDeeplinkUseCase
import com.aistudymentor.usecase.auth.StartDestination
import com.aistudymentor.ui.auth.SplashTimeline
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import com.aistudymentor.usecase.gamification.GetEquippedThemeUseCase
import com.aistudymentor.usecase.gamification.GetAchievementsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.retryWhen
import com.aistudymentor.utils.RewardTheme
import javax.inject.Inject

/**
 * ViewModel của MainActivity — chọn màn hình đầu và theo dõi phiên đăng nhập (06, Mục 7.2):
 * mở app luôn chạy splash động [SplashTimeline.LEAVE_MS] rồi mới chuyển:
 * chưa đăng nhập ⇒ Đăng nhập · chưa có cấp học ⇒ ProfileSetup · còn lại ⇒ Home.
 * Phiên hết hạn / đăng xuất ⇒ phát LOGIN ⇒ MainActivity xóa back stack, về Đăng nhập.
 * Nhận deep link đăng nhập (Facebook, xác nhận email, đặt lại mật khẩu); link mang lỗi ⇒ [deeplinkError].
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    getStartDestinationUseCase: GetStartDestinationUseCase,
    private val handleAuthDeeplinkUseCase: HandleAuthDeeplinkUseCase,
    private val consumePasswordRecoveryUseCase: ConsumePasswordRecoveryUseCase,
    getEquippedTheme: GetEquippedThemeUseCase,
    getAchievements: GetAchievementsUseCase
) : ViewModel() {

    /** `null` khi chưa biết (đang khôi phục phiên) ⇒ MainActivity giữ splash. */
    val destination: StateFlow<StartDestination?> =
        getStartDestinationUseCase().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _splashDone = MutableStateFlow(false)
    /**
     * `true` khi splash động đã chạy đủ [SplashTimeline.LEAVE_MS] kể từ [startSplashTimer] — đếm trong ViewModel
     * nên xoay máy không đếm lại. MainActivity chỉ rời splash khi [splashDone] VÀ đã biết [destination].
     */
    val splashDone: StateFlow<Boolean> = _splashDone.asStateFlow()
    private var splashTimer: Job? = null

    /**
     * Bắt đầu đếm [SplashTimeline.LEAVE_MS] khi màn splash THẬT SỰ được dựng (sau khi đã đọc theme) — không đếm từ
     * lúc tạo ViewModel, vì giao diện có thể dựng trễ cả giây ⇒ cắt mất cảnh cửa đóng. Gọi nhiều lần chỉ đếm 1 lần.
     */
    fun startSplashTimer() {
        if (splashTimer != null) return
        splashTimer = viewModelScope.launch {
            delay(SplashTimeline.LEAVE_MS)
            _splashDone.value = true
        }
    }

    /** D/F35: preference theo tài khoản, được đọc ngoài main thread. null giữ splash khi chưa sẵn sàng. */
    val theme: StateFlow<RewardTheme?> = getEquippedTheme().map { it as RewardTheme? }
        .catch { emit(RewardTheme.DEFAULT) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // D/F36: theo dõi các sự kiện học trên Room suốt phiên Activity, kể cả khi chưa mở Reward.
    // Chỉ trao sau khi đủ điều kiện; lỗi DB/Outbox chờ thử lại, không ảnh hưởng Auth/Chat/Game.
    private val achievementMaintenance = getAchievements().retryWhen { cause, _ ->
        if (cause is CancellationException) false else { delay(5_000); true }
    }.launchIn(viewModelScope)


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
