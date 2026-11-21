package com.aistudymentor

import com.aistudymentor.ui.auth.SplashTimeline
import com.aistudymentor.usecase.auth.ConsumePasswordRecoveryUseCase
import com.aistudymentor.usecase.auth.GetStartDestinationUseCase
import com.aistudymentor.usecase.auth.HandleAuthDeeplinkUseCase
import com.aistudymentor.usecase.auth.StartDestination
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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

/** Module 01 — MainViewModel: splash chạy đủ 4 giây, màn đích vẫn do GetStartDestinationUseCase quyết định. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val destinations = MutableStateFlow<StartDestination?>(null)

    private fun viewModel() = MainViewModel(
        mockk<GetStartDestinationUseCase> { every { this@mockk.invoke() } returns destinations.filterNotNull() },
        mockk<HandleAuthDeeplinkUseCase>(relaxed = true),
        mockk<ConsumePasswordRecoveryUseCase>(relaxed = true),
        mockk<com.aistudymentor.usecase.gamification.GetEquippedThemeUseCase> {
            every { this@mockk.invoke() } returns kotlinx.coroutines.flow.flowOf(com.aistudymentor.utils.RewardTheme.DEFAULT)
        },
        mockk<com.aistudymentor.usecase.gamification.GetAchievementsUseCase> {
            every { this@mockk.invoke() } returns kotlinx.coroutines.flow.emptyFlow()
        }
    )

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun splashIsNotDoneBeforeLeaveTime() = runTest(dispatcher) {
        val vm = viewModel()
        vm.startSplashTimer()
        advanceTimeBy(SplashTimeline.LEAVE_MS - 1); runCurrent()
        assertFalse(vm.splashDone.value)
    }

    @Test fun splashIsDoneAfterLeaveTime() = runTest(dispatcher) {
        val vm = viewModel()
        vm.startSplashTimer()
        advanceTimeBy(SplashTimeline.LEAVE_MS + 1); runCurrent()
        assertTrue(vm.splashDone.value)
    }

    @Test fun splashTimerStartsOnlyWhenSplashIsShown() = runTest(dispatcher) {
        val vm = viewModel()
        advanceTimeBy(SplashTimeline.LEAVE_MS + 1); runCurrent()
        assertFalse(vm.splashDone.value)        // giao diện splash chưa dựng ⇒ chưa đếm
        vm.startSplashTimer()
        advanceTimeBy(SplashTimeline.LEAVE_MS + 1); runCurrent()
        assertTrue(vm.splashDone.value)
    }

    @Test fun startingSplashTimerTwiceCountsOnce() = runTest(dispatcher) {
        val vm = viewModel()
        vm.startSplashTimer()
        advanceTimeBy(SplashTimeline.LEAVE_MS - 100); runCurrent()
        vm.startSplashTimer()                   // dựng lại giao diện (xoay máy) không đếm lại từ đầu
        advanceTimeBy(101); runCurrent()
        assertTrue(vm.splashDone.value)
    }

    @Test fun destinationComesFromUseCaseIndependentlyOfSplash() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()
        assertNull(vm.destination.value)
        destinations.value = StartDestination.LOGIN
        runCurrent()
        assertEquals(StartDestination.LOGIN, vm.destination.value)
        assertFalse(vm.splashDone.value)        // biết đích sớm vẫn phải chờ hết splash
        destinations.value = StartDestination.HOME
        runCurrent()
        assertEquals(StartDestination.HOME, vm.destination.value)
    }
}
