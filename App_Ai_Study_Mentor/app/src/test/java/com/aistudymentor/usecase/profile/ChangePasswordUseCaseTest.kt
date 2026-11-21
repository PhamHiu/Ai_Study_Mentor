package com.aistudymentor.usecase.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangePasswordUseCaseTest {

    private val auth = mockk<IAuthRepository>()
    private val account = mockk<IAccountRepository> {
        every { observeProfile() } returns flowOf(ProfileEntity(userUid = "u1", email = "a@b.vn", updatedAt = 0))
    }
    private val useCase = ChangePasswordUseCase(auth, account)

    private suspend fun errorOf(current: String, new: String, confirm: String): AppResult.Error =
        useCase(current, new, confirm) as AppResult.Error

    @Test fun validatesBeforeCallingServer() = runTest {
        assertEquals("Vui lòng nhập mật khẩu hiện tại", errorOf("", STRONG, STRONG).message)
        assertEquals("Mật khẩu mới chưa đủ mạnh", errorOf("Old#1234", "abc", "abc").message)
        assertEquals("Mật khẩu nhập lại không khớp", errorOf("Old#1234", STRONG, "$STRONG!").message)
        assertEquals("Mật khẩu mới phải khác mật khẩu hiện tại", errorOf(STRONG, STRONG, STRONG).message)
        coVerify(exactly = 0) { auth.signIn(any(), any()) }
        coVerify(exactly = 0) { auth.changePassword(any(), any(), any()) }
    }

    @Test fun preservesAuthenticationError() = runTest {
        val error = AppResult.Error(AppConstants.ErrorCode.UNAUTHORIZED, "Thao tác quá nhiều lần")
        coEvery { auth.changePassword("u1", "Old#1234", STRONG) } returns error
        assertEquals(error, errorOf("Old#1234", STRONG, STRONG))
        coVerify(exactly = 0) { auth.signIn(any(), any()) }
    }

    @Test fun networkErrorDoesNotTriggerSignIn() = runTest {
        val error = AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        coEvery { auth.changePassword("u1", "Old#1234", STRONG) } returns error
        assertEquals(error, errorOf("Old#1234", STRONG, STRONG))
        coVerify(exactly = 0) { auth.signIn(any(), any()) }
    }

    @Test fun changesPasswordForProfileOwner() = runTest {
        coEvery { auth.changePassword("u1", "Old#1234", STRONG) } returns AppResult.Success(Unit)
        assertTrue(useCase("Old#1234", STRONG, STRONG) is AppResult.Success)
    }

    private companion object {
        const val STRONG = "Moi#2026abc"
    }
}
