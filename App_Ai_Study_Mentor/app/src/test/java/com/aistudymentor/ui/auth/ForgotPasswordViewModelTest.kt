package com.aistudymentor.ui.auth

import com.aistudymentor.usecase.auth.ResetPasswordUseCase
import com.aistudymentor.usecase.auth.VerifyRecoveryOtpUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Module 04/05 — ForgotPasswordViewModel: gửi mã, đồng hồ 60 giây gửi lại, xác thực OTP, quay về bước email. */
@OptIn(ExperimentalCoroutinesApi::class)
class ForgotPasswordViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val reset = mockk<ResetPasswordUseCase>()
    private val verify = mockk<VerifyRecoveryOtpUseCase>()
    private val vm by lazy { ForgotPasswordViewModel(reset, verify) }

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { reset(any()) } returns AppResult.Success(Unit)
    }
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun sendSuccess_showsCodeStep_withTrimmedEmail_andStarts60sCountdown() = runTest(dispatcher) {
        vm.send("  b@x.vn "); runCurrent()
        assertEquals(UiState.Success("b@x.vn"), vm.uiState.value)
        assertEquals(60, vm.resendSecondsLeft.value)
        advanceTimeBy(30_000); runCurrent()
        assertEquals(30, vm.resendSecondsLeft.value)
    }

    @Test fun countdownReachesZero_thenResendIsAllowed_andRestartsAt60() = runTest(dispatcher) {
        vm.send("b@x.vn"); runCurrent()
        advanceTimeBy(60_001); runCurrent()
        assertEquals(0, vm.resendSecondsLeft.value)
        vm.send("b@x.vn"); runCurrent()
        coVerify(exactly = 2) { reset(any()) }
        assertEquals(60, vm.resendSecondsLeft.value)
    }

    @Test fun resendDuringCountdown_isIgnored() = runTest(dispatcher) {
        vm.send("b@x.vn"); runCurrent()
        advanceTimeBy(10_000); runCurrent()
        vm.send("b@x.vn"); runCurrent()
        coVerify(exactly = 1) { reset(any()) }
    }

    @Test fun sendError_staysOnEmailStep_noCountdown() = runTest(dispatcher) {
        coEvery { reset(any()) } returns AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Email không hợp lệ")
        vm.send("abc"); runCurrent()
        assertEquals("Email không hợp lệ", (vm.uiState.value as UiState.Error).message)
        assertEquals(0, vm.resendSecondsLeft.value)
    }

    @Test fun verifyBeforeSend_isIgnored() = runTest(dispatcher) {
        vm.verify("123456"); runCurrent()
        coVerify(exactly = 0) { verify(any(), any()) }
        assertEquals(UiState.Idle, vm.verifyState.value)
    }

    @Test fun verifySuccessAndError() = runTest(dispatcher) {
        vm.send("b@x.vn"); runCurrent()
        coEvery { verify("b@x.vn", "000000") } returns AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Mã không đúng hoặc đã hết hạn")
        vm.verify("000000"); runCurrent()
        assertEquals("Mã không đúng hoặc đã hết hạn", (vm.verifyState.value as UiState.Error).message)
        coEvery { verify("b@x.vn", "123456") } returns AppResult.Success(Unit)
        vm.verify("123456"); runCurrent()
        assertEquals(UiState.Success(Unit), vm.verifyState.value)
    }

    @Test fun backToEmail_resetsStateAndStopsCountdown() = runTest(dispatcher) {
        vm.send("b@x.vn"); runCurrent()
        vm.backToEmail(); runCurrent()
        assertEquals(UiState.Idle, vm.uiState.value)
        assertEquals(UiState.Idle, vm.verifyState.value)
        assertEquals(0, vm.resendSecondsLeft.value)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(0, vm.resendSecondsLeft.value)            // đồng hồ cũ đã dừng
    }
}
