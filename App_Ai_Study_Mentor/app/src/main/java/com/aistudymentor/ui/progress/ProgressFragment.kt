package com.aistudymentor.ui.progress

import android.os.Bundle
import com.aistudymentor.ui.common.installPullToRefresh
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentProgressBinding
import com.aistudymentor.databinding.ItemProgressSubjectBinding
import com.aistudymentor.ui.history.historySubjectLabel
import com.aistudymentor.usecase.progress.ProgressPeriod
import com.aistudymentor.usecase.progress.ProgressSummary
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.utils.AppConstants
import io.noties.markwon.Markwon
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import dagger.hilt.android.AndroidEntryPoint
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Số liệu Room offline; thẻ nhận xét F32 chỉ gọi AI khi bấm nút, theo prototype m-progress. */
@AndroidEntryPoint
class ProgressFragment : Fragment(R.layout.fragment_progress) {
    private val viewModel: ProgressViewModel by viewModels()
    private var _binding: FragmentProgressBinding? = null
    private val binding get() = _binding!!
    private val locale = Locale.forLanguageTag("vi-VN")
    private val numbers = NumberFormat.getIntegerInstance(locale)
    private val percentages = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
    private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val shortDate = DateTimeFormatter.ofPattern("dd/MM")
    private lateinit var insightMarkdown: Markwon

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val views = FragmentProgressBinding.bind(view)
        _binding = views
        installPullToRefresh(views.scrollContent)                            // vuốt xuống ⇒ đồng bộ
        insightMarkdown = Markwon.create(requireContext())
        views.periodGroup.check(periodId(viewModel.period))
        views.periodGroup.setOnCheckedChangeListener { _, id ->
            viewModel.selectPeriod(when (id) {
                R.id.btnMonth -> ProgressPeriod.MONTH
                R.id.btnAll -> ProgressPeriod.ALL
                else -> ProgressPeriod.WEEK
            })
        }
        views.chartGroup.setOnCheckedChangeListener { _, id ->
            viewModel.selectChart(when (id) {
                R.id.chartSubjects -> 1
                R.id.chartTypes -> 2
                else -> 0
            })
        }
        collectWhenStarted(viewModel.chartPage) { page ->
            views.chartGroup.check(when (page) { 1 -> R.id.chartSubjects; 2 -> R.id.chartTypes; else -> R.id.chartActivity })
            views.activityPanel.isVisible = page == 0
            views.subjectsPanel.isVisible = page == 1
            views.typesPanel.isVisible = page == 2
        }
        views.insightPanel.btnMore.setOnClickListener {
            viewModel.toggleInsightExpanded()
            renderInsight(viewModel.insightState.value)
        }
        fun showOverviewDetails() {
            views.overviewDetails.isVisible = viewModel.overviewExpanded
            views.btnOverviewDetails.setText(if (viewModel.overviewExpanded) R.string.d_v5_less else R.string.d_v5_details)
        }
        views.btnOverviewDetails.setOnClickListener {
            viewModel.toggleOverviewExpanded()
            showOverviewDetails()
        }
        showOverviewDetails()
        val savedY = viewModel.scrollY
        var restoring = true
        var leaving = false
        views.btnRewards.setOnClickListener {
            viewModel.saveScrollPosition(views.scrollContent.scrollY)
            leaving = true // BottomNav ẩn có thể làm ScrollView co vị trí trước onPause.
            findNavController().navigate(R.id.rewardFragment)
        }
        views.cardRewards.setOnClickListener { views.btnRewards.performClick() }
        views.insightPanel.btnGenerate.setOnClickListener { viewModel.generateInsight() }
        views.insightPanel.btnRetryCache.setOnClickListener { viewModel.retryInsightCache() }
        views.insightPanel.btnCreatePractice.setOnClickListener {
            val topic = viewModel.insightState.value.report?.suggestedTopic ?: return@setOnClickListener
            if (leaving) return@setOnClickListener
            viewModel.saveScrollPosition(views.scrollContent.scrollY)
            leaving = true
            findNavController().navigate(R.id.gameListFragment, Bundle().apply {
                putString(AppConstants.NavArgs.SUGGESTED_GAME_TOPIC, topic)
            })
        }
        collectWhenStarted(viewModel.insightState, ::renderInsight)
        views.scrollContent.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
            if (!restoring && !leaving && isResumed) viewModel.saveScrollPosition(y)
        })
        collectWhenStarted(viewModel.uiState) { state ->
            val visibleState = if (state is UiState.Success && state.data.isEmpty) UiState.Empty else state
            renderState(visibleState, views.scrollContent, views.stateLoading, views.stateEmpty, views.stateError,
                emptyMessage = getString(R.string.progress_empty), onRetry = viewModel::retry)
            if (state is UiState.Success) {
                render(state.data)
                if (restoring) views.scrollContent.post {
                    if (_binding === views && restoring) {
                        views.scrollContent.scrollTo(0, savedY)
                        restoring = false
                    }
                }
            }
        }
    }

    private fun render(summary: ProgressSummary) = with(binding) {
        periodGroup.check(periodId(summary.period))
        tvPeriod.text = if (summary.window.fromMillis == null) getString(R.string.progress_all_dates)
            else getString(R.string.progress_date_range,
                DateUtils.toVnDate(summary.window.fromMillis).format(dateFormat),
                DateUtils.toVnDate(summary.window.untilMillis!!).minusDays(1).format(dateFormat))
        insightPanel.tvScope.text = getString(R.string.progress_insight_scope, tvPeriod.text)
        val stats = summary.statistics
        tvQuestions.text = numbers.format(stats.totalQuestions)
        tvAccuracy.text = summary.accuracyPercent?.let { getString(R.string.progress_percentage, percentages.format(it)) }
            ?: getString(R.string.state_empty)
        tvAnswerCounts.text = getString(R.string.d_first_answer_counts,
            numbers.format(stats.correctAnswers), numbers.format(stats.totalAnswers))
        tvAttempts.text = getString(R.string.d_completed_attempts_value, numbers.format(stats.completedAttempts))
        tvPeriodXp.text = numbers.format(stats.totalXp)
        tvPeriodXpTitle.setText(when (summary.period) {
            ProgressPeriod.WEEK -> R.string.d_v5_xp
            ProgressPeriod.MONTH -> R.string.d_v5_xp
            ProgressPeriod.ALL -> R.string.d_v5_xp
        })
        renderComparison(summary)
        fun duration(millis: Long): String {
            val seconds = millis / 1000
            return if (seconds in 1..59) getString(R.string.d_short_seconds, numbers.format(seconds))
                else if (seconds < 3600) getString(R.string.d_v5_minutes, numbers.format(seconds / 60))
                else getString(R.string.d_short_duration, numbers.format(seconds / 3600),
                    numbers.format(seconds % 3600 / 60))
        }
        tvReviewTime.text = duration(stats.answerReviewTimeMillis)
        tvRetakeTime.text = getString(R.string.d_retake_time_value, duration(stats.reviewTimeMillis))
        typeRows.removeAllViews()
        val byType = stats.questionTypeAccuracy.associateBy { it.questionType }
        val types = listOf(
            AppConstants.QuestionType.MULTIPLE_CHOICE to R.string.d_type_choice,
            AppConstants.QuestionType.FILL_BLANK to R.string.d_type_fill,
            AppConstants.QuestionType.SHORT_ANSWER to R.string.d_type_short
        )
        for ((type, label) in types) {
            val data = byType[type]
            val total = data?.totalAnswers ?: 0
            val correct = data?.correctAnswers ?: 0
            val percent = if (total > 0) 100.0 * correct / total else null
            val row = ItemProgressSubjectBinding.inflate(layoutInflater, typeRows, false)
            row.tvSubject.text = getString(label)
            row.tvSubjectCount.text = percent?.let { getString(R.string.progress_percentage, percentages.format(it)) } ?: "—"
            row.progressSubject.setProgressCompat(percent?.toInt()?.coerceIn(0, 100) ?: 0, false)
            row.root.contentDescription = getString(R.string.d_accuracy_row,
                row.tvSubject.text, correct, total, row.tvSubjectCount.text)
            typeRows.addView(row.root)
        }
        renderDaily(summary)
        subjectRows.removeAllViews()
        tvSubjectsEmpty.isVisible = stats.subjectCounts.isEmpty()
        val maximum = stats.subjectCounts.maxOfOrNull { it.questionCount } ?: 0
        stats.subjectCounts.forEachIndexed { index, subject ->
            val row = ItemProgressSubjectBinding.inflate(layoutInflater, subjectRows, false)
            row.tvSubject.text = requireContext().historySubjectLabel(subject.subject?.takeIf { it.isNotBlank() })
            row.tvSubjectCount.text = numbers.format(subject.questionCount)
            row.root.contentDescription = getString(R.string.progress_subject_count, row.tvSubject.text,
                numbers.format(subject.questionCount))
            val barColor = when (index % 3) { 1 -> R.color.sun; 2 -> R.color.coral; else -> R.color.teal }
            row.progressSubject.setIndicatorColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), barColor))
            row.progressSubject.setProgressCompat(
                if (maximum == 0L) 0 else (subject.questionCount.toDouble() * 100 / maximum).toInt(), false)
            subjectRows.addView(row.root)
        }
    }

    private fun renderComparison(summary: ProgressSummary) = with(binding) {
        val show = summary.period != ProgressPeriod.ALL
        tvQuestionDelta.isVisible = show
        tvAccuracyDelta.isVisible = show
        tvXpDelta.isVisible = show
        tvComparisonScope.setText(when (summary.period) {
            ProgressPeriod.WEEK -> R.string.d_compare_week_scope
            ProgressPeriod.MONTH -> R.string.d_compare_month_scope
            ProgressPeriod.ALL -> R.string.d_compare_all_scope
        })
        if (!show) return@with
        val reference = getString(if (summary.period == ProgressPeriod.WEEK)
            R.string.d_previous_week else R.string.d_previous_month)
        fun color(view: android.widget.TextView, direction: Int?) {
            val resource = when {
                direction != null && direction > 0 -> R.color.ok
                direction != null && direction < 0 -> R.color.warn
                else -> R.color.ink_3
            }
            view.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), resource))
        }
        fun count(view: android.widget.TextView, delta: Long?, xp: Boolean) {
            color(view, delta?.compareTo(0L))
            view.text = when {
                delta == null -> getString(R.string.d_no_baseline)
                delta == 0L -> getString(R.string.d_delta_unchanged, reference)
                else -> getString(if (xp) R.string.d_delta_xp else R.string.d_delta_count,
                    if (delta > 0) "↑" else "↓", numbers.format(kotlin.math.abs(delta)), reference)
            }
        }
        count(tvQuestionDelta, summary.questionDelta, false)
        count(tvXpDelta, summary.xpDelta, true)
        val accuracy = summary.accuracyDelta
        color(tvAccuracyDelta, accuracy?.compareTo(0.0))
        tvAccuracyDelta.text = when {
            summary.baseline == null -> getString(R.string.d_no_baseline)
            accuracy == null -> getString(R.string.d_accuracy_no_baseline)
            accuracy == 0.0 -> getString(R.string.d_delta_unchanged, reference)
            else -> getString(R.string.d_delta_accuracy, if (accuracy > 0) "↑" else "↓",
                if (kotlin.math.abs(accuracy) < 0.1) getString(R.string.d_delta_tiny)
                else percentages.format(kotlin.math.abs(accuracy)), reference)
        }
    }

    private fun renderInsight(state: InsightPanelState) = with(binding.insightPanel) {
        val report = state.report
        val expanded = viewModel.insightExpanded
        extraInsight.isVisible = expanded
        tvSummary.maxLines = if (expanded) Int.MAX_VALUE else 3
        tvSummary.ellipsize = if (expanded) null else android.text.TextUtils.TruncateAt.END
        btnMore.isVisible = report != null
        btnMore.setText(if (expanded) R.string.d_v5_less else R.string.d_v5_more)
        androidx.core.view.ViewCompat.setStateDescription(btnMore,
            getString(if (expanded) R.string.d_v5_insight_expanded else R.string.d_v5_insight_collapsed))
        btnGenerate.isVisible = report == null || expanded
        tvIntro.isVisible = report == null && state.error == null
        loadingRow.isVisible = state.loading || state.cacheLoading
        tvLoadingMessage.setText(if (state.cacheLoading) R.string.d_insight_cache_loading else R.string.progress_insight_loading)
        tvCacheError.isVisible = state.cacheError != null || state.unsaved
        tvCacheError.text = state.cacheError ?: if (state.unsaved) getString(R.string.d_insight_unsaved) else ""
        btnRetryCache.isVisible = state.cacheError != null || state.unsaved
        btnRetryCache.setText(if (state.unsaved) R.string.d_insight_retry_save else R.string.d_insight_retry_load)
        content.isVisible = report != null
        tvStale.isVisible = state.stale
        tvError.isVisible = state.error != null
        tvError.text = state.error?.let {
            when (it.code) {
                AppConstants.ErrorCode.NETWORK -> getString(R.string.progress_insight_offline)
                AppConstants.ErrorCode.QUOTA_EXCEEDED -> getString(R.string.progress_insight_quota)
                AppConstants.ErrorCode.NO_DATA, AppConstants.ErrorCode.VALIDATION -> it.message
                else -> getString(R.string.progress_insight_unavailable)
            }
        }.orEmpty()
        tvUpdated.isVisible = report != null
        if (report != null) {
            tvUpdated.text = if (DateUtils.toVnDate(report.generatedAt) == DateUtils.toVnDate(System.currentTimeMillis()))
                getString(R.string.progress_insight_today)
            else getString(R.string.progress_insight_updated, DateUtils.toVnDate(report.generatedAt).format(shortDate))
            tvUpdated.contentDescription = getString(R.string.progress_insight_updated, DateUtils.formatVn(report.generatedAt))
            insightMarkdown.setMarkdown(tvSummary, report.content.summary)
            fun section(label: View, text: android.widget.TextView, values: List<String>) {
                label.isVisible = values.isNotEmpty()
                text.isVisible = values.isNotEmpty()
                insightMarkdown.setMarkdown(text, values.joinToString("\n\n") { "• $it" })
            }
            section(tvStrengthsLabel, tvStrengths, report.content.strengths)
            section(tvWeakAreasLabel, tvWeakAreas, report.content.weakAreas)
            section(tvRecommendationsLabel, tvRecommendations, report.content.recommendations)
        }
        btnGenerate.isEnabled = state.canGenerate
        btnGenerate.text = getString(when {
            state.error != null -> R.string.progress_insight_retry
            report != null -> R.string.progress_insight_refresh
            else -> R.string.progress_insight_generate
        })
        btnCreatePractice.isVisible = report?.suggestedTopic != null
        btnCreatePractice.isEnabled = !state.loading
    }

    private fun renderDaily(summary: ProgressSummary) = with(binding) {
        val byDate = summary.statistics.dailyActivity.associate { LocalDate.parse(it.date) to it.questionCount }
        val dates = if (summary.period == ProgressPeriod.ALL) byDate.keys.sorted() else {
            val first = DateUtils.toVnDate(summary.window.fromMillis!!)
            val until = DateUtils.toVnDate(summary.window.untilMillis!!)
            generateSequence(first) { it.plusDays(1) }.takeWhile { it < until }.toList()
        }
        val axisDate = if (dates.map { it.year }.distinct().size > 1) dateFormat else shortDate
        val weekdays = resources.getStringArray(R.array.d_weekdays)
        val labels = dates.map {
            if (summary.period == ProgressPeriod.WEEK) weekdays[it.dayOfWeek.value - 1] else it.format(axisDate)
        }
        tvDailyHint.isVisible = dates.size > 10
        val counts = dates.map { byDate[it] ?: 0 }
        val color = com.aistudymentor.utils.ThemeColors.getColor(requireContext(), R.color.ink_2)
        val caption = android.widget.TextView(requireContext()).apply {
            setTextAppearance(R.style.TextAppearance_PartD_Caption)
        }
        // MPAndroidChart nhận dp; đổi từ kích thước caption đã áp dụng fontScale của hệ thống.
        val captionDp = caption.textSize / resources.displayMetrics.density
        val dataSet = BarDataSet(counts.mapIndexed { i, count -> BarEntry(i.toFloat(), count.toFloat()) },
            getString(R.string.progress_questions)).apply {
            colors = dates.map { date -> com.aistudymentor.utils.ThemeColors.getColor(requireContext(),
                if (date == DateUtils.toVnDate(System.currentTimeMillis())) R.color.coral else R.color.teal) }
            valueTextColor = color
            valueTextSize = captionDp
            valueTypeface = caption.typeface
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = numbers.format(value.toLong())
            }
        }
        chartQuestions.apply {
            description.isEnabled = false
            legend.isEnabled = false
            axisRight.isEnabled = false
            axisLeft.isEnabled = false
            axisLeft.apply {
                axisMinimum = 0f
                granularity = 1f
                textColor = color
                axisMaximum = maxOf(1f, (counts.maxOrNull() ?: 0).toFloat() * 1.25f)
            }
            xAxis.apply {
                setDrawAxisLine(false)
                textSize = captionDp
                typeface = caption.typeface
                position = XAxis.XAxisPosition.BOTTOM
                granularity = 1f
                textColor = color
                setDrawGridLines(false)
                valueFormatter = IndexAxisValueFormatter(labels)
            }
            setScaleEnabled(false)
            setPinchZoom(false)
            setHighlightPerTapEnabled(false)
            setNoDataText(getString(R.string.progress_subject_empty))
            setFitBars(true)
            data = BarData(dataSet).apply { barWidth = 0.6f }
            // Bỏ zoom/drag của kỳ trước trước khi đặt giới hạn mới.
            fitScreen()
            if (dates.size > 10) {
                setVisibleXRangeMaximum(10f)
                val lastActive = dates.indexOfLast { it in byDate }.coerceAtLeast(0)
                moveViewToX((lastActive - 9).coerceAtLeast(0).toFloat() - 0.3f)
            }
            contentDescription = getString(R.string.progress_daily_title)
            invalidate()
        }
        androidx.core.content.res.ResourcesCompat.getFont(requireContext(), R.font.be_vietnam_pro_regular,
            object : androidx.core.content.res.ResourcesCompat.FontCallback() {
                override fun onFontRetrieved(typeface: android.graphics.Typeface) {
                    dataSet.valueTypeface = typeface
                    chartQuestions.xAxis.typeface = typeface
                    chartQuestions.invalidate()
                }
                override fun onFontRetrievalFailed(reason: Int) = Unit
            }, null)
        // Giá trị dạng chữ để đọc bằng TalkBack và không phụ thuộc thao tác trên biểu đồ.
        chartQuestions.contentDescription = if (dates.isEmpty()) getString(R.string.progress_subject_empty) else
            dates.indices.joinToString("; ") { i ->
                getString(R.string.progress_day_count, dates[i].format(dateFormat), numbers.format(counts[i]))
            }
    }

    private fun periodId(period: ProgressPeriod) = when (period) {
        ProgressPeriod.WEEK -> R.id.btnWeek
        ProgressPeriod.MONTH -> R.id.btnMonth
        ProgressPeriod.ALL -> R.id.btnAll
    }

    override fun onDestroyView() {
        binding.chartQuestions.clear()
        _binding = null
        super.onDestroyView()
    }
}
