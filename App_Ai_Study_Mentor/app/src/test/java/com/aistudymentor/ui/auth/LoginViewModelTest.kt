package com.aistudymentor.ui.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.usecase.auth.LoginUseCase
import com.aistudymentor.usecase.auth.LoginWithFacebookUseCase
import com.aistudymentor.usecase.auth.LoginWithGoogleUseCase
import com.aistudymentor.usecase.auth.ValidateLoginFormUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.LoginFormValidator.Field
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Module 02 — LoginViewModel: kiểm tra theo ô trước khi gọi Supabase; luồng UseCase giữ như cũ. */
@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val login = mockk<LoginUseCase>()
    private val google = mockk<LoginWithGoogleUseCase>()
    private val facebook = mockk<LoginWithFacebookUseCase>()
    private val vm by lazy { LoginViewModel(login, google, facebook, ValidateLoginFormUseCase()) }
    private val ok = AppResult.Success(AuthState.LoggedIn("u1", "a@b.vn"))

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun emptyEmail_showsEmailError_andDoesNotCallSupabase() = runTest(dispatcher) {
        vm.login("", "123@123a"); runCurrent()
        assertEquals(Field.EMAIL, vm.fieldError.value?.field)
        assertEquals("Vui lòng nhập email.", vm.fieldError.value?.message)
        coVerify(exactly = 0) { login(any(), any()) }
    }

    @Test fun invalidEmail_showsFormatError() = runTest(dispatcher) {
        vm.login("abc", "x"); runCurrent()
        assertEquals("Email chưa đúng định dạng.", vm.fieldError.value?.message)
        coVerify(exactly = 0) { login(any(), any()) }
    }

    @Test fun emptyPassword_showsPasswordError() = runTest(dispatcher) {
        vm.login("a@b.vn", ""); runCurrent()
        assertEquals(Field.PASSWORD, vm.fieldError.value?.field)
        coVerify(exactly = 0) { login(any(), any()) }
    }

    @Test fun validForm_callsUseCase_andSucceeds() = runTest(dispatcher) {
        coEvery { login("a@b.vn", "123@123a") } returns ok
        vm.login("a@b.vn", "123@123a"); runCurrent()
        assertNull(vm.fieldError.value)
        assertTrue(vm.uiState.value is UiState.Success)
    }

    @Test fun serverError_isShownAsUiError() = runTest(dispatcher) {
        coEvery { login(any(), any()) } returns AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Sai email hoặc mật khẩu")
        vm.login("a@b.vn", "sai"); runCurrent()
        assertEquals("Sai email hoặc mật khẩu", (vm.uiState.value as UiState.Error).message)
    }

    @Test fun editingTheWrongField_clearsItsError() = runTest(dispatcher) {
        vm.login("", ""); runCurrent()
        vm.onFieldEdited(Field.PASSWORD)
        assertEquals(Field.EMAIL, vm.fieldError.value?.field)      // sửa ô khác không bỏ lỗi
        vm.onFieldEdited(Field.EMAIL)
        assertNull(vm.fieldError.value)
    }

    @Test fun cancelledGoogleLogin_returnsToIdle() = runTest(dispatcher) {
        coEvery { google(any()) } returns AppResult.Error(AppConstants.ErrorCode.CANCELLED, "")
        vm.loginWithGoogle(mockk()); runCurrent()
        assertEquals(UiState.Idle, vm.uiState.value)
    }

    @Test fun doubleTap_callsUseCaseOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<AppResult<AuthState.LoggedIn>>()
        coEvery { login(any(), any()) } coAnswers { gate.await() }
        vm.login("a@b.vn", "123@123a"); runCurrent()
        vm.login("a@b.vn", "123@123a"); runCurrent()
        gate.complete(ok); runCurrent()
        coVerify(exactly = 1) { login(any(), any()) }
    }
}
