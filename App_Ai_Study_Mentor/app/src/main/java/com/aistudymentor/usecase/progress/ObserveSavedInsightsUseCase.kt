package com.aistudymentor.usecase.progress

import com.aistudymentor.data.repository.IProgressInsightRepository
import kotlinx.coroutines.flow.map
import javax.inject.Inject

data class SavedInsightState(val ownerUid: String?, val report: ProgressInsight?)
class ObserveSavedInsightsUseCase @Inject constructor(private val repository: IProgressInsightRepository) {
    operator fun invoke(summary: ProgressSummary) = repository.observe(
        summary.period.name, summary.window.fromMillis, summary.window.untilMillis
    ).map { SavedInsightState(it.ownerUid, it.report?.let { stored ->
        ProgressInsight(ProgressPeriod.valueOf(stored.period),
            ProgressWindow(stored.fromMillis, stored.untilMillis), stored.fingerprint,
            stored.content, stored.generatedAt, stored.ownerUid, true)
    }) }
}
