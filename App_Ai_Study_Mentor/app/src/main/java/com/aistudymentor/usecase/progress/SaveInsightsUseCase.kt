package com.aistudymentor.usecase.progress

import com.aistudymentor.data.repository.IProgressInsightRepository
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.AppConstants
import javax.inject.Inject

class SaveInsightsUseCase @Inject constructor(private val repository: IProgressInsightRepository) {
    suspend operator fun invoke(report: ProgressInsight): AppResult<Unit> =
        report.toStored()?.let { repository.save(it) }
            ?: AppResult.Error(AppConstants.ErrorCode.FORBIDDEN, "Không xác định được chủ nhận xét.")
}
