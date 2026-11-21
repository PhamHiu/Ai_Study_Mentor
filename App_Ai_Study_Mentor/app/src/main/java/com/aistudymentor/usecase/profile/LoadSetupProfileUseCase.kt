package com.aistudymentor.usecase.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class LoadSetupProfileUseCase @Inject constructor(
    private val accounts: IAccountRepository,
    private val auth: IAuthRepository
) {
    suspend operator fun invoke(): ProfileEntity {
        val session = auth.observeSession().first { it !is AuthState.Loading }
        check(session is AuthState.LoggedIn)
        val profile = accounts.observeProfile().first()
            ?: accounts.ensureLocalProfile(session.userUid, session.email, session.displayName)
        check(profile.userUid == session.userUid)
        return profile
    }
}
