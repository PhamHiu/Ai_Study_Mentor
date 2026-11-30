package com.aistudymentor.ui.gamification

import com.aistudymentor.data.remote.dto.gamification.LeaderboardDto
import com.aistudymentor.data.repository.IGamificationRepository
import com.aistudymentor.usecase.gamification.GetLeaderboardUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** F37 — màn bảng xếp hạng: có dữ liệu ⇒ Success; tuần trống ⇒ Empty; mất mạng ⇒ Error, Thử lại gọi lại server. */
@OptIn(ExperimentalCoroutinesApi::class)
class LeaderboardViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = mockk<IGamificationRepository>()

    private fun entry(uid: String, rank: Int, xp: Long) = LeaderboardDto.EntryDto(uid, "User $uid", null, rank, xp, 3)
    private fun board(entries: List<LeaderboardDto.EntryDto>, me: LeaderboardDto.EntryDto?) =
        LeaderboardDto("2026-11-29T17:00:00Z", "2026-12-06T17:00:00Z", entries, me)

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm() = LeaderboardViewModel(GetLeaderboardUseCase(repo))

    @Test fun coDuLieu_hienTop_vaHangCuaToi() = runTest(dispatcher) {
        val me = entry("me", 57, 10)
        val data = board(listOf(entry("a", 1, 300), entry("b", 2, 200)), me)
        coEvery { repo.getLeaderboard() } returns AppResult.Success(data)
        val vm = vm()
        assertEquals(UiState.Loading, vm.uiState.value)
        advanceUntilIdle()
        assertEquals(UiState.Success(data), vm.uiState.value)
    }

    @Test fun tuanChuaCoAi_trangThaiTrong() = runTest(dispatcher) {
        coEvery { repo.getLeaderboard() } returns AppResult.Success(board(emptyList(), null))
        val vm = vm()
        advanceUntilIdle()
        assertEquals(UiState.Empty, vm.uiState.value)
    }

    @Test fun chiCoHangCuaToi_vanHien() = runTest(dispatcher) {
        val data = board(emptyList(), entry("me", 1, 0))
        coEvery { repo.getLeaderboard() } returns AppResult.Success(data)
        val vm = vm()
        advanceUntilIdle()
        assertEquals(UiState.Success(data), vm.uiState.value)
    }

    @Test fun matMang_baoLoi_thuLaiGoiLaiServer() = runTest(dispatcher) {
        coEvery { repo.getLeaderboard() } returns AppResult.Error(AppConstants.ErrorCode.NETWORK, "Không có kết nối mạng")
        val vm = vm()
        advanceUntilIdle()
        assertEquals(UiState.Error("Không có kết nối mạng"), vm.uiState.value)

        val data = board(listOf(entry("a", 1, 50)), null)
        coEvery { repo.getLeaderboard() } returns AppResult.Success(data)
        vm.retry()
        assertTrue(vm.uiState.value is UiState.Loading)
        advanceUntilIdle()
        assertEquals(UiState.Success(data), vm.uiState.value)
        coVerify(exactly = 2) { repo.getLeaderboard() }
    }
}
