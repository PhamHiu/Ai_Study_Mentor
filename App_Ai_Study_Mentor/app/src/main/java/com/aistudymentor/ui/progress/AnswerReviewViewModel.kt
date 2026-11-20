package com.aistudymentor.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.data.repository.AnswerReviewContext
import com.aistudymentor.usecase.progress.OpenAnswerReviewUseCase
import com.aistudymentor.usecase.progress.RecordAnswerReviewUseCase
import com.aistudymentor.utils.AnswerReviewSlice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import javax.inject.Inject

/** D/F31: dùng riêng trong hai màn đọc; không thay logic ChatViewModel của B. */
@HiltViewModel
class AnswerReviewViewModel @Inject constructor(
    private val openReview: OpenAnswerReviewUseCase,
    private val recordReview: RecordAnswerReviewUseCase
) : ViewModel() {
    private val openedAt = System.currentTimeMillis()
    private var requestedId: Long? = null
    private var context: AnswerReviewContext? = null
    private val openFailed = MutableStateFlow(false)
    private var loadJob: Job? = null
    val saveFailed = combine(openFailed, recordReview.saveFailed) { read, write -> read || write }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun open(conversationId: Long) {
        if (conversationId <= 0 || requestedId == conversationId) return
        requestedId = conversationId
        context = null
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            while (requestedId == conversationId) {
                try {
                    val result = openReview(conversationId, openedAt)
                    if (requestedId == conversationId) context = result
                    openFailed.value = false
                    break
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) {
                    openFailed.value = true
                    delay(5_000)
                }
            }
        }
    }

    fun accepts(uid: String) = context?.messageUids?.contains(uid) == true
    fun record(slices: List<AnswerReviewSlice>) {
        val current = context ?: return
        slices.filter { it.messageUid in current.messageUids }.forEach { recordReview(current.ownerUid, it) }
    }
}
