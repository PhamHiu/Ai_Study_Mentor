package com.aistudymentor.ui.notification

import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.repository.INotificationRepository
import com.aistudymentor.usecase.notification.MarkNotificationReadUseCase
import com.aistudymentor.usecase.notification.ObserveNotificationsUseCase
import com.aistudymentor.utils.AppResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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

/** A4-M4 — màn thông báo: hiện danh sách (rỗng ⇒ trạng thái trống); chạm thông báo chưa đọc ⇒ đánh dấu đã đọc. */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = mockk<INotificationRepository>()
    private fun n(uid: String, read: Boolean = false) = NotificationEntity(uid = uid, type = "system", title = "T", body = "B",
        isRead = read, sentAt = 1, createdAt = 1)

    @Before fun setUp() { Dispatchers.setMain(dispatcher); coEvery { repo.markRead(any()) } returns AppResult.Success(Unit) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm() = NotificationViewModel(ObserveNotificationsUseCase(repo), MarkNotificationReadUseCase(repo))

    @Test fun t14b_danhSach_VaTrangThaiTrong() = runTest(dispatcher) {
        every { repo.observeNotifications() } returns flowOf(listOf(n("a"), n("b", read = true)))
        val model = vm()
        backgroundScope.launch { model.state.collect { } }
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), (model.state.value as NotificationViewModel.State.Ready).items.map { it.uid })

        every { repo.observeNotifications() } returns flowOf(emptyList())
        val empty = vm()
        backgroundScope.launch { empty.state.collect { } }
        advanceUntilIdle()
        assertTrue(empty.state.value is NotificationViewModel.State.Empty)
    }

    @Test fun t13_chamChuaDoc_GoiMarkRead_DaDocThiKhong() = runTest(dispatcher) {
        every { repo.observeNotifications() } returns flowOf(emptyList())
        val model = vm()

        model.onClick(n("a"))
        model.onClick(n("b", read = true))
        advanceUntilIdle()

        coVerify(exactly = 1) { repo.markRead("a") }
        coVerify(exactly = 0) { repo.markRead("b") }
    }
}
