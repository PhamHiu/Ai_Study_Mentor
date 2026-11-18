package com.aistudymentor.usecase.gamification

import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.utils.RewardAvatar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

data class EquippedAvatar(val avatar: RewardAvatar? = null, val canReset: Boolean = false)

/** Room là nguồn lựa chọn; tự cập nhật giữa Home/Reward và sau khi tạo lại ứng dụng. */
class GetEquippedAvatarUseCase @Inject constructor(private val repository: IAccountRepository) {
    operator fun invoke(): Flow<EquippedAvatar> = repository.observeProfile().map {
        EquippedAvatar(RewardAvatar.fromUri(it?.urlAvt), it?.urlAvt != null)
    }.distinctUntilChanged()
}
