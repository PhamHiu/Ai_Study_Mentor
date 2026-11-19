package com.aistudymentor.ui.auth

import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
import com.aistudymentor.usecase.auth.RegisterUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Module 03 — RegisterViewModel (không đổi logic): độ mạnh theo từng ký tự, kết quả đăng ký, chặn bấm 2 lần. */
@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val register = mockk<RegisterUseCase>()
    private val vm by lazy { RegisterViewModel(register, EvaluatePasswordUseCase()) }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun strengthFollowsTyping() {
        assertEquals(0, vm.strength.value.score)
        vm.onPasswordChanged("123@123a")                // 8 ký tự + số + đặc biệt, chưa in hoa
        assertEquals(3, vm.strength.value.score)
        assertTrue(vm.strength.value.isAcceptable)
        vm.onPasswordChanged("abc")
        assertFalse(vm.strength.value.isAcceptable)
    }

    @Test fun mustConfirmEmail_isSuccessTrue() = runTest(dispatcher) {
        coEvery { register(any(), any(), any(), any(), any()) } returns AppResult.Success(true)
        vm.register("Minh", "b@x.vn", "123@123a", "123@123a", true); runCurrent()
        assertEquals(UiState.Success(true), vm.uiState.value)
    }

    @Test fun loggedInRightAway_isSuccessFalse() = runTest(dispatcher) {
        coEvery { register(any(), any(), any(), any(), any()) } returns AppResult.Success(false)
        vm.register("Minh", "b@x.vn", "123@123a", "123@123a", true); runCurrent()
        assertEquals(UiState.Success(false), vm.uiState.value)
    }

    @Test fun validationErrorFromUseCase_isShown() = runTest(dispatcher) {
        coEvery { register(any(), any(), any(), any(), any()) } returns
            AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Mật khẩu nhập lại chưa khớp")
        vm.register("Minh", "b@x.vn", "123@123a", "khac", true); runCurrent()
        assertEquals("Mật khẩu nhập lại chưa khớp", (vm.uiState.value as UiState.Error).message)
    }

    @Test fun doubleTap_registersOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<AppResult<Boolean>>()
        coEvery { register(any(), any(), any(), any(), any()) } coAnswers { gate.await() }
        vm.register("Minh", "b@x.vn", "123@123a", "123@123a", true); runCurrent()
        vm.register("Minh", "b@x.vn", "123@123a", "123@123a", true); runCurrent()
        gate.complete(AppResult.Success(true)); runCurrent()
        coVerify(exactly = 1) { register(any(), any(), any(), any(), any()) }
    }
}
