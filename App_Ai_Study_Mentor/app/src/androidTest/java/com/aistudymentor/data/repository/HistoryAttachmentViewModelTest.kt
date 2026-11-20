package com.aistudymentor.data.repository

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.remote.dto.history.HistoryAttachmentPage
import com.aistudymentor.ui.history.HistoryAttachmentViewModel
import com.aistudymentor.usecase.history.ReadHistoryAttachmentUseCase
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Test
import org.junit.Assert.*

class HistoryAttachmentViewModelTest {
    private val calls = mutableListOf<Int>()
    private var failNext = false
    private val repository = object : IHistoryAttachmentRepository {
        override suspend fun read(messageUid: String, pageIndex: Int, maxEdge: Int, thumbnail: Boolean): AppResult<HistoryAttachmentPage> {
            calls += pageIndex
            if (failNext) {
                failNext = false
                return AppResult.Error("NO_DATA", "Tệp tạm thời không đọc được")
            }
            return AppResult.Success(HistoryAttachmentPage("de.pdf","application/pdf",null, pageIndex.coerceIn(0,2),3))
        }
    }
    private suspend fun vm(state: SavedStateHandle) = withContext(Dispatchers.Main) {
        HistoryAttachmentViewModel(state, ReadHistoryAttachmentUseCase(repository))
    }
    private suspend fun page(vm: HistoryAttachmentViewModel, index: Int) = withTimeout(5000) {
        vm.state.first { (it as? UiState.Success)?.data?.pageIndex == index }
    }
    private suspend fun close(vm: HistoryAttachmentViewModel) = withContext(Dispatchers.Main) { vm.viewModelScope.cancel() }

    @Test fun savedPageRestoresInNewViewModelAndBoundariesDoNotLoadAgain(): Unit = runBlocking {
        val state = SavedStateHandle(mapOf("attachment_message_uid" to "test-uid"))
        val first = vm(state)
        try {
            page(first,0)
            withContext(Dispatchers.Main) { first.move(-1); first.move(1) }
            page(first,1)
            withContext(Dispatchers.Main) { first.move(1) }
            page(first,2)
            withContext(Dispatchers.Main) { first.move(1) }
            assertEquals(listOf(0,1,2), calls)
        } finally { close(first) }
        val second = vm(state)
        try { page(second,2); assertEquals(listOf(0,1,2,2), calls) }
        finally { close(second) }
    }

    @Test fun failedNextPageRetryKeepsRequestedPage(): Unit = runBlocking {
        val vm = vm(SavedStateHandle(mapOf("attachment_message_uid" to "test-uid")))
        try {
            page(vm,0)
            failNext = true
            withContext(Dispatchers.Main) { vm.move(1) }
            withTimeout(5000) { vm.state.first { it is UiState.Error } }
            withContext(Dispatchers.Main) { vm.retry() }
            page(vm,1)
            assertEquals(listOf(0,1,1), calls)
        } finally { close(vm) }
    }

    @Test fun badArgumentsDoNotReadRepository(): Unit = runBlocking {
        val useCase = ReadHistoryAttachmentUseCase(repository)
        assertEquals(AppConstants.ErrorCode.VALIDATION, (useCase("") as AppResult.Error).code)
        assertEquals(AppConstants.ErrorCode.VALIDATION, (useCase("test", -1) as AppResult.Error).code)
        assertTrue(calls.isEmpty())
    }
}
