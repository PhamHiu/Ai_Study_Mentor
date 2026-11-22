package com.aistudymentor.usecase.auth

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.data.repository.ISyncRepository
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A3b-M3 — đăng nhập / mở app (11 Mục 3.3, GHI NHỚ #4): hồ sơ máy chưa đủ ⇒ `loadAfterLogin` trước khi quyết định màn; luôn `requestSync`. */
class GetStartDestinationSyncTest {
    private val auth = mockk<IAuthRepository>(relaxed = true)
    private val account = mockk<IAccountRepository>()
    private val sync = mockk<ISyncRepository>(relaxed = true)
    private val useCase = GetStartDestinationUseCase(auth, account, sync)
    private val empty = ProfileEntity(userUid = "u1", email = "a@b.c", updatedAt = 0)
    private val full = empty.copy(educationLevel = "THPT")

    @Before fun setUp() {
        every { auth.observeSession() } returns flowOf(AuthState.LoggedIn("u1", "a@b.c"))
        coEvery { sync.loadAfterLogin() } returns AppResult.Success(Unit)
    }

    @Test fun t35_mayMoiHoSoTrong_TaiHoSoServerTruoc_RoiVaoHome() = runTest {
        coEvery { account.ensureLocalProfile("u1", "a@b.c", null) } returns empty
        every { account.observeProfile() } returns flowOf(full)              // sau loadAfterLogin: hồ sơ server đã về Room

        assertEquals(StartDestination.HOME, useCase().first())

        coVerifyOrder {
            sync.prepareForUser("u1")
            account.ensureLocalProfile("u1", "a@b.c", null)
            sync.loadAfterLogin()
            sync.requestSync()
        }
    }

    @Test fun t36_matMangLucDangNhap_VanVaoDuoc() = runTest {
        coEvery { account.ensureLocalProfile(any(), any(), any()) } returns empty
        every { account.observeProfile() } returns flowOf(empty)
        coEvery { sync.loadAfterLogin() } returns AppResult.Error(ErrorCode.NETWORK, "offline")

        assertEquals(StartDestination.PROFILE_SETUP, useCase().first())
        verify { sync.requestSync() }
    }

    @Test fun t37_biKhoaLucDangNhap_DangXuat() = runTest {
        coEvery { account.ensureLocalProfile(any(), any(), any()) } returns empty
        every { account.observeProfile() } returns flowOf(empty)
        coEvery { sync.loadAfterLogin() } returns AppResult.Error(ErrorCode.ACCOUNT_LOCKED, "khóa")

        assertEquals(StartDestination.LOGIN, useCase().first())
        coVerify { auth.signOut() }
    }

    @Test fun t38_moAppHoSoDaDu_KhongChoMang_RequestSync1Lan() = runTest {
        coEvery { account.ensureLocalProfile(any(), any(), any()) } returns full
        every { account.observeProfile() } returns flowOf(full)

        assertEquals(StartDestination.HOME, useCase().first())

        coVerify(exactly = 0) { sync.loadAfterLogin() }
        verify(exactly = 1) { sync.requestSync() }
    }
}
