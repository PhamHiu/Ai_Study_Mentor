package com.aistudymentor.ui.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aistudymentor.usecase.progress.*
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString

data class InsightPanelState(
    val report: ProgressInsight? = null,
    val loading: Boolean = false,
    val error: AppResult.Error? = null,
    val stale: Boolean = false,
    val canGenerate: Boolean = false,
    val cacheLoading: Boolean = false,
    val cacheError: String? = null,
    val unsaved: Boolean = false
)

private data class CacheLoad(
    val ready: Boolean = false, val ownerUid: String? = null,
    val report: ProgressInsight? = null, val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProgressViewModel private constructor(
    private val savedState: SavedStateHandle,
    getProgressSummary: GetProgressSummaryUseCase,
    private val getInsights: GetInsightsUseCase,
    private val observeSaved: ObserveSavedInsightsUseCase?,
    private val saveInsights: SaveInsightsUseCase?,
    private val persistentCache: Boolean
) : ViewModel() {
    @Inject constructor(savedState: SavedStateHandle, summary: GetProgressSummaryUseCase,
        insights: GetInsightsUseCase, observe: ObserveSavedInsightsUseCase, save: SaveInsightsUseCase
    ) : this(savedState, summary, insights, observe, save, true)

    /** Constructor cũ chỉ cho test điều phối không có hạ tầng cache; DI thật luôn cung cấp Room. */
    internal constructor(savedState: SavedStateHandle, summary: GetProgressSummaryUseCase, insights: GetInsightsUseCase
    ) : this(savedState, summary, insights, null, null, false)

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

    private val lastReport = MutableStateFlow(if (!persistentCache) savedState.get<String>(INSIGHT_KEY)?.let {
        runCatching { AppJson.decodeFromString<ProgressInsight>(it) }.getOrNull()
    } else null)
    private val request = MutableStateFlow<AppResult.Error?>(null)
    private val loading = MutableStateFlow(false)
    private val reloadCache = MutableStateFlow(0)
    private var insightJob: Job? = null
    private var saveJob: Job? = null
    private var generation = 0L

    private val stored = if (observeSaved == null) MutableStateFlow(CacheLoad(ready = true)) else combine(
        uiState.map { (it as? UiState.Success)?.data }
            .distinctUntilChanged { old, new -> old?.period == new?.period && old?.window == new?.window },
        reloadCache
    ) { summary, _ -> summary }.flatMapLatest { summary ->
        if (summary == null) flowOf(CacheLoad())
        else observeSaved(summary).map { CacheLoad(true, it.ownerUid, it.report) }
            .onStart { emit(CacheLoad()) }
            .catch { emit(CacheLoad(error = "Chưa tải được nhận xét đã lưu. Vui lòng thử lại.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CacheLoad())

    val insightState = combine(uiState, lastReport, loading, request, stored) { state, memory, busy, failure, cached ->
        val summary = (state as? UiState.Success)?.data
        fun allowed(report: ProgressInsight?) = report?.takeIf {
            summary != null && it.isFor(summary) &&
                (observeSaved == null || (cached.ready && cached.ownerUid != null && it.ownerUid == cached.ownerUid))
        }
        val latest = allowed(memory)
        val disk = allowed(cached.report)
        val report = if (latest != null && (disk == null || latest.generatedAt >= disk.generatedAt)) latest else disk
        InsightPanelState(report, busy, failure,
            stale = report != null && summary != null && report.isStale(summary),
            canGenerate = summary != null && summary.hasCurrentActivity && !busy &&
                (observeSaved == null || (cached.ready && cached.ownerUid != null)),
            cacheLoading = observeSaved != null && !cached.ready && cached.error == null && summary != null,
            cacheError = cached.error,
            unsaved = observeSaved != null && report != null && !report.savedLocally)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightPanelState())

    fun generateInsight() {
        val summary = (uiState.value as? UiState.Success)?.data ?: return
        if (loading.value || !summary.hasCurrentActivity || summary.period != period ||
            (observeSaved != null && (!stored.value.ready || stored.value.ownerUid == null))) return
        val token = ++generation
        val selectedPeriod = period
        request.value = null
        loading.value = true
        insightJob = viewModelScope.launch {
            try {
                val result = getInsights(selectedPeriod)
                ensureActive()
                if (token != generation || selectedPeriod != period) return@launch
                when (result) {
                    is AppResult.Success -> {
                        if (observeSaved == null) savedState[INSIGHT_KEY] = AppJson.encodeToString(result.data)
                        lastReport.value = result.data
                    }
                    is AppResult.Error -> request.value = result
                }
            } catch (e: CancellationException) { throw e }
            finally { if (token == generation) loading.value = false }
        }
    }

    /** Thử lưu lại không gọi AI hoặc tiêu thêm hạn mức. Lỗi tải cache thì chỉ đọc lại Room. */
    fun retryInsightCache() {
        val report = insightState.value.report
        if (report == null || report.savedLocally || saveInsights == null) {
            reloadCache.value++
            return
        }
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            when (saveInsights(report)) {
                is AppResult.Success -> if (lastReport.value == report)
                    lastReport.value = report.copy(savedLocally = true)
                is AppResult.Error -> Unit // Giữ cảnh báo chưa lưu và nội dung đang xem.
            }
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

    // V5: trạng thái trình bày độc lập với dữ liệu và các yêu cầu AI.
    val chartPage: StateFlow<Int> = savedState.getStateFlow("progress_chart_page", 0)
    fun selectChart(page: Int) { savedState["progress_chart_page"] = page.coerceIn(0, 2) }
    val overviewExpanded: Boolean get() = savedState["progress_overview_expanded"] ?: false
    fun toggleOverviewExpanded() { savedState["progress_overview_expanded"] = !overviewExpanded }
    val insightExpanded: Boolean get() = savedState["progress_insight_expanded"] ?: false
    fun toggleInsightExpanded() { savedState["progress_insight_expanded"] = !insightExpanded }

    fun retry() { reload.value++; reloadCache.value++ }
    val scrollY: Int get() = savedState["progress_scroll_y"] ?: 0
    fun saveScrollPosition(value: Int) { savedState["progress_scroll_y"] = value.coerceAtLeast(0) }

    private companion object { const val INSIGHT_KEY = "progress_insight_v1" }
}
