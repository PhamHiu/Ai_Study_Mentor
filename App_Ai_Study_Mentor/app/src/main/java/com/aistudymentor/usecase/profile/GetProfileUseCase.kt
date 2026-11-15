package com.aistudymentor.usecase.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.IAccountRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * Trả `Flow` hồ sơ từ Room (06, Mục 5.2 — `profile/`). Màn hình tự cập nhật khi hồ sơ đổi
 * (vd D cộng XP ⇒ Home thấy XP mới ngay).
 */
class GetProfileUseCase @Inject constructor(
    private val accountRepository: IAccountRepository
) {
    operator fun invoke(): Flow<ProfileEntity?> = accountRepository.observeProfile()
}
