package com.aistudymentor.ui.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.progress.GetInsightsUseCase
import com.aistudymentor.usecase.progress.GetProgressSummaryUseCase
import com.aistudymentor.usecase.progress.ProgressInsight
import com.aistudymentor.usecase.progress.ProgressPeriod
import com.aistudymentor.usecase.progress.ProgressSummary
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

data class InsightPanelState(
    val report: ProgressInsight? = null,
    val loading: Boolean = false,
    val error: AppResult.Error? = null,
    val stale: Boolean = false,
    val canGenerate: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    getProgressSummary: GetProgressSummaryUseCase,
    private val getInsights: GetInsightsUseCase
) : ViewModel() {
    private val selected = savedState.getStateFlow("progress_period", ProgressPeriod.WEEK.name)
    private val reload = MutableStateFlow(0)
    val period: ProgressPeriod get() = ProgressPeriod.entries.firstOrNull { it.name == selected.value } ?: ProgressPeriod.WEEK

    val uiState: StateFlow<UiState<ProgressSummary>> = combine(selected, reload) { name, _ ->
        ProgressPeriod.entries.firstOrNull { it.name == name } ?: ProgressPeriod.WEEK
    }.flatMapLatest { period ->
        flow<UiState<ProgressSummary>> {
            emit(UiState.Loading)
            emitAll(getProgressSummary(period).map { UiState.Success(it) })
        }.catch { emit(UiState.Error("Không thể đọc tiến độ học tập. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    private val lastReport = MutableStateFlow(savedState.get<String>(INSIGHT_KEY)?.let {
        runCatching { AppJson.decodeFromString<ProgressInsight>(it) }.getOrNull()
    })
    private val request = MutableStateFlow<AppResult.Error?>(null)
    private val loading = MutableStateFlow(false)
    private var insightJob: Job? = null
    private var generation = 0L

    val insightState = combine(uiState, lastReport, loading, request) { state, cached, busy, failure ->
        val summary = (state as? UiState.Success)?.data
        val report = cached?.takeIf { summary != null && it.isFor(summary) }
        InsightPanelState(report, busy, failure,
            stale = report != null && summary != null && report.isStale(summary),
            canGenerate = summary != null && summary.hasCurrentActivity && !busy)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightPanelState())

    fun generateInsight() {
        val summary = (uiState.value as? UiState.Success)?.data ?: return
        if (loading.value || !summary.hasCurrentActivity || summary.period != period) return
        val token = ++generation
        val selectedPeriod = period
        request.value = null
        loading.value = true // chặn nhấn liên tiếp ngay trước khi coroutine bắt đầu
        insightJob = viewModelScope.launch {
            try {
                val result = getInsights(selectedPeriod)
                ensureActive()
                if (token != generation || selectedPeriod != period) return@launch
                when (result) {
                    is AppResult.Success -> {
                        savedState[INSIGHT_KEY] = AppJson.encodeToString(result.data)
                        lastReport.value = result.data
                    }
                    is AppResult.Error -> request.value = result
                }
            } catch (e: CancellationException) { throw e }
            finally { if (token == generation) loading.value = false }
        }
    }

    fun selectPeriod(value: ProgressPeriod) {
        if (period == value) return
        generation++
        insightJob?.cancel()
        loading.value = false
        request.value = null
        savedState["progress_period"] = value.name
    }

    fun retry() { reload.value++ }
    val scrollY: Int get() = savedState["progress_scroll_y"] ?: 0
    fun saveScrollPosition(value: Int) { savedState["progress_scroll_y"] = value.coerceAtLeast(0) }

    private companion object { const val INSIGHT_KEY = "progress_insight_v1" }
}
