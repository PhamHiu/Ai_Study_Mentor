package com.aistudymentor.ui.auth

import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.usecase.auth.EvaluatePasswordUseCase
import com.aistudymentor.usecase.auth.GetSessionEmailUseCase
import com.aistudymentor.usecase.auth.UpdatePasswordUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Module 05.1 — UpdatePasswordViewModel: nút lưu bật khi đủ mạnh VÀ khớp; gợi ý chưa khớp; email phiên. */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdatePasswordViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val update = mockk<UpdatePasswordUseCase>()
    private val session = mockk<GetSessionEmailUseCase>()

    private fun vm() = UpdatePasswordViewModel(update, EvaluatePasswordUseCase(), session)

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { session() } returns "b@x.vn"
    }
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun weakButMatching_cannotSave() {
        val vm = vm()
        vm.onPasswordChanged("abc"); vm.onConfirmChanged("abc")
        assertFalse(vm.canSave.value)
        assertFalse(vm.mismatch.value)
    }

    @Test fun strongButMismatch_cannotSave_andShowsHint() {
        val vm = vm()
        vm.onPasswordChanged("123a123@"); vm.onConfirmChanged("123a123")
        assertFalse(vm.canSave.value)
        assertTrue(vm.mismatch.value)
    }

    @Test fun strongAndMatching_canSave() {
        val vm = vm()
        vm.onConfirmChanged("123a123@"); vm.onPasswordChanged("123a123@")     // gõ ô nào trước cũng được
        assertTrue(vm.canSave.value)
        assertFalse(vm.mismatch.value)
    }

    @Test fun emptyConfirm_noHint() {
        val vm = vm()
        vm.onPasswordChanged("123a123@")
        assertFalse(vm.mismatch.value)
        assertFalse(vm.canSave.value)
    }

    @Test fun emailOfSessionIsLoaded() = runTest(dispatcher) {
        val vm = vm(); runCurrent()
        assertEquals("b@x.vn", vm.email.value)
    }

    @Test fun noSession_emailIsNull() = runTest(dispatcher) {
        coEvery { session() } returns null
        val vm = vm(); runCurrent()
        assertNull(vm.email.value)
    }

    @Test fun saveSuccessAndError() = runTest(dispatcher) {
        val vm = vm()
        coEvery { update("123a123@", "123a123@") } returns AppResult.Success(Unit)
        vm.save("123a123@", "123a123@"); runCurrent()
        assertEquals(UiState.Success(Unit), vm.uiState.value)
        coEvery { update(any(), any()) } returns AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Mật khẩu mới phải khác mật khẩu cũ")
        val vm2 = vm()
        vm2.save("123@123a", "123@123a"); runCurrent()
        assertEquals("Mật khẩu mới phải khác mật khẩu cũ", (vm2.uiState.value as UiState.Error).message)
    }
}

/** Module 05.1 — GetSessionEmailUseCase: đọc email từ phiên, bỏ qua trạng thái đang khôi phục. */
class GetSessionEmailUseCaseTest {

    private fun useCase(vararg states: AuthState) =
        GetSessionEmailUseCase(mockk<IAuthRepository> { every { observeSession() } returns flowOf(*states) })

    @Test fun skipsLoading_returnsEmail() = runTest {
        assertEquals("b@x.vn", useCase(AuthState.Loading, AuthState.LoggedIn("u", "b@x.vn"))())
    }

    @Test fun loggedOut_isNull() = runTest { assertNull(useCase(AuthState.LoggedOut)()) }

    @Test fun blankEmail_isNull() = runTest { assertNull(useCase(AuthState.LoggedIn("u", " "))()) }
}
