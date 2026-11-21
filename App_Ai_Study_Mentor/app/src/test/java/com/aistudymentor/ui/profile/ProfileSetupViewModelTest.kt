package com.aistudymentor.ui.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.usecase.profile.LoadSetupProfileUseCase
import com.aistudymentor.usecase.profile.SaveProfileUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import io.mockk.coEvery
import io.mockk.coVerify

import io.mockk.mockk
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

/** Module 06 — ProfileSetupViewModel (wizard): điều kiện qua bước, nhảy bước, lùi bước, điền sẵn, lưu đúng mã. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileSetupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val save = mockk<SaveProfileUseCase>()
    private fun vm() = ProfileSetupViewModel(mockk<LoadSetupProfileUseCase> { coEvery { this@mockk.invoke() } returns ProfileEntity(userUid = "u", email = "e", updatedAt = 0) }, save)

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun retryRestoresExistingSelectionsAfterReadFailure() = runTest(dispatcher) {
        val load = mockk<LoadSetupProfileUseCase>()
        coEvery { load() } throws IllegalStateException()
        val vm = ProfileSetupViewModel(load, save)
        runCurrent()
        assertEquals(ProfileSetupViewModel.LoadState.FAILED, vm.loadState.value)
        coEvery { load() } returns ProfileEntity(userUid = "u", email = "e", educationLevel = "THPT", updatedAt = 0)
        vm.retryLoad()
        runCurrent()
        assertEquals(ProfileSetupViewModel.LoadState.READY, vm.loadState.value)
        assertEquals("THPT", vm.form.value.level)
    }

    @Test fun cannotPassStep1WithoutLevel() {
        val vm = vm()
        vm.next()
        assertEquals(0, vm.step.value)
        vm.selectLevel(AppConstants.EducationLevel.THPT)
        vm.next()
        assertEquals(1, vm.step.value)
    }

    @Test fun cannotPassStep2WithoutSubject() {
        val vm = vm()
        vm.selectLevel(AppConstants.EducationLevel.THCS); vm.next()
        vm.next()
        assertEquals(1, vm.step.value)
        vm.toggleSubject(AppConstants.Subject.MATH); vm.next()
        assertEquals(2, vm.step.value)
        vm.toggleSubject(AppConstants.Subject.MATH)                // bỏ chọn ⇒ bước 2 lại chưa đủ
        assertFalse(vm.isStepComplete(1))
    }

    @Test fun firstTime_cannotJumpAhead_editing_canJumpAnywhere() {
        val vm = vm()
        vm.goTo(2)
        assertEquals(0, vm.step.value)                             // lần đầu: phải đi tuần tự
        vm.prefill(ProfileEntity(userUid = "u", email = "a@b.vn", educationLevel = "THPT",
            subjects = listOf("MATH"), explanationStyle = "concise", updatedAt = 0))
        vm.goTo(2)
        assertEquals(2, vm.step.value)                             // sửa hồ sơ: nhảy bước nào cũng được
        vm.goTo(0)
        assertEquals(0, vm.step.value)
    }

    @Test fun prevStopsAtFirstStep() {
        val vm = vm()
        assertFalse(vm.prev())
        vm.selectLevel("THCS"); vm.next()
        assertTrue(vm.prev())
        assertEquals(0, vm.step.value)
    }

    @Test fun prefillOnlyOnce() {
        val vm = vm()
        vm.prefill(ProfileEntity(userUid = "u", email = "e", displayName = "Minh", educationLevel = "THCS", updatedAt = 0))
        vm.selectLevel("THPT")
        vm.prefill(ProfileEntity(userUid = "u", email = "e", displayName = "Minh", educationLevel = "THCS", updatedAt = 0))
        assertEquals("THPT", vm.form.value.level)
        assertEquals("Minh", vm.form.value.displayName)          // tên cũ được giữ để lưu lại (không có ô nhập)
    }

    @Test fun finish_savesSelectedCodes() = runTest(dispatcher) {
        coEvery { save(any(), any(), any(), any()) } returns AppResult.Success(mockk())
        val vm = vm()
        vm.prefill(ProfileEntity(userUid = "u", email = "e", displayName = "Minh", updatedAt = 0))
        vm.selectLevel("DAIHOC"); vm.toggleSubject("MATH"); vm.toggleSubject("OTHER")
        vm.selectStyle(AppConstants.ExplanationStyle.EXAMPLE)
        vm.finish(); runCurrent()
        coVerify { save("Minh", "DAIHOC", match { it.toSet() == setOf("MATH", "OTHER") }, "example") }
        assertEquals(UiState.Success(Unit), vm.uiState.value)
    }
}

/** Module 06 — SaveProfileUseCase: bắt buộc cấp học và ≥ 1 môn hợp lệ. */
class SaveProfileUseCaseTest {

    private val repo = mockk<IAccountRepository>()
    private val useCase = SaveProfileUseCase(repo)

    @Test fun missingLevel() = runTest {
        assertEquals("Vui lòng chọn cấp học", (useCase(null, null, listOf("MATH"), null) as AppResult.Error).message)
    }

    @Test fun noValidSubject() = runTest {
        assertEquals("Vui lòng chọn ít nhất 1 môn", (useCase(null, "THCS", listOf("LẠ"), null) as AppResult.Error).message)
        assertEquals("Vui lòng chọn ít nhất 1 môn", (useCase(null, "THCS", emptyList(), null) as AppResult.Error).message)
    }

    @Test fun validProfile_savesCleanValues() = runTest {
        coEvery { repo.saveProfile(any(), any(), any(), any()) } returns AppResult.Success(mockk())
        useCase("  Minh ", "THPT", listOf("MATH", "MATH", "LẠ"), "lạ")
        coVerify { repo.saveProfile("Minh", "THPT", listOf("MATH"), null) }
    }
}
