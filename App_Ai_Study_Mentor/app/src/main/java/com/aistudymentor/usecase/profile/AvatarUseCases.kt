package com.aistudymentor.usecase.profile

import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ICustomAvatarRepository
import com.aistudymentor.data.repository.IRewardAvatarRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.RewardAvatar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/** Ảnh đại diện cần vẽ ở Home / Cá nhân. */
sealed interface AvatarImage {
    /** Ảnh người dùng tự chọn từ máy (tệp trong bộ nhớ app). */
    data class Custom(val path: String) : AvatarImage
    /** Avatar phần thưởng đang dùng (F35). */
    data class Reward(val avatar: RewardAvatar) : AvatarImage
    /** Ảnh tài khoản Google / Facebook. */
    data class Photo(val url: String) : AvatarImage
    /** Mặc định cho tài khoản email: hình người trắng ("khách"). */
    data object Default : AvatarImage
}

/** Thứ tự: ảnh tự chọn > avatar phần thưởng > ảnh tài khoản mạng xã hội > hình người mặc định. */
class ObserveAvatarImageUseCase @Inject constructor(
    private val accountRepository: IAccountRepository,
    private val customAvatarRepository: ICustomAvatarRepository,
    private val authRepository: IAuthRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<AvatarImage> = accountRepository.observeProfile().flatMapLatest { profile ->
        val custom = profile?.userUid?.let(customAvatarRepository::observe) ?: flowOf(null)
        combine(custom, authRepository.observeAccountPhotoUrl()) { path, photo ->
            path?.let(AvatarImage::Custom)
                ?: RewardAvatar.fromUri(profile?.urlAvt)?.let(AvatarImage::Reward)
                ?: photo?.let(AvatarImage::Photo)
                ?: AvatarImage.Default
        }
    }.distinctUntilChanged()
}

/** "Chọn ảnh từ máy": lưu ảnh riêng cho tài khoản đang đăng nhập (chỉ trên máy này). */
class SetCustomAvatarUseCase @Inject constructor(
    private val accountRepository: IAccountRepository,
    private val customAvatarRepository: ICustomAvatarRepository
) {
    suspend operator fun invoke(uri: String): AppResult<Unit> {
        val uid = accountRepository.observeProfile().first()?.userUid
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ trên máy.")
        return customAvatarRepository.save(uid, uri)
    }
}

/** "Dùng ảnh mặc định": bỏ ảnh tự chọn + bỏ avatar phần thưởng ⇒ về ảnh mạng xã hội hoặc hình người. */
class ResetAvatarUseCase @Inject constructor(
    private val accountRepository: IAccountRepository,
    private val customAvatarRepository: ICustomAvatarRepository,
    private val rewardAvatarRepository: IRewardAvatarRepository
) {
    suspend operator fun invoke(): AppResult<Unit> {
        val profile = accountRepository.observeProfile().first()
            ?: return AppResult.Error(AppConstants.ErrorCode.NO_DATA, "Chưa có hồ sơ trên máy.")
        customAvatarRepository.clear(profile.userUid)
        return if (profile.urlAvt != null) rewardAvatarRepository.equipAvatar(null) else AppResult.Success(Unit)
    }
}
