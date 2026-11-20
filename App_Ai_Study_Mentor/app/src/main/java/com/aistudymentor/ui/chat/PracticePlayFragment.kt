package com.aistudymentor.ui.chat

import android.content.res.ColorStateList
import com.aistudymentor.utils.Pal
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.databinding.FragmentPracticePlayBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import com.aistudymentor.ui.history.applyHistoryBottomInset
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Màn hình làm bài luyện tập AI vừa sinh ra (`#m-quiz`) và màn Kết quả tổng hợp & Xem lại câu trả lời (`#m-result` — Chủ: B).
 *
 * Tuân thủ nghiêm ngặt luật A1: Fragment chỉ giao tiếp với [PracticePlayViewModel], không gọi trực tiếp DAO hay Repository.
 */
@AndroidEntryPoint
class PracticePlayFragment : Fragment(R.layout.fragment_practice_play) {

    private val viewModel: PracticePlayViewModel by viewModels()

    private var _binding: FragmentPracticePlayBinding? = null
    /** Animator lặp của màn Kết quả (viền xoay, quầng sáng, vòng điểm) — hủy khi làm lại / rời màn. */
    private val resultAnimators = mutableListOf<android.animation.Animator>()
    private val binding get() = _binding!!
    private val typewriterHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private data class QuestionAttemptRecord(
        val question: QuestionEntity,
        var answered: Boolean = false,
        var selectedMcqLetter: String = "",
        var userAnswer: String = "",
        var isCorrect: Boolean = false,
        var earnedPoints: Int = 0,
        var customAiExplanation: String? = null,
        var isBookmarkedForReview: Boolean = false
    )

    private var quizLocalId: Long = -1L
    // Chủ đề bộ đề — truyền xuống phần giải thích để AI neo đúng môn (không đoán nhầm từ câu hỏi ngắn).
    private var quizTitle: String? = null
    private var questions: List<QuestionEntity> = emptyList()
    private val attemptRecords = mutableListOf<QuestionAttemptRecord>()
    private var currentIndex = 0
    private var currentScore = 0
    private var quizStartTimeMillis = 0L
    private var hasAnsweredCurrentQuestion = false
    private var renderedAttemptId: Long? = null
    private var renderedResultAttemptId: Long? = null
    // Khóa chống chạy lại hiệu ứng gõ chữ khi StateFlow phát lại nhiều lần cho CÙNG 1 câu + nội dung
    // (trả lời ⇒ busy=true ⇒ refresh ⇒ busy=false ⇒ observeAttempt đều phát lại ⇒ gây giật/“load lại 2 lần”).
    private var animatedExplanationKey: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val views = FragmentPracticePlayBinding.bind(view)
        _binding = views
        view.applyHistoryBottomInset()
        views.stateLoading.root.setBackgroundColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), R.color.bg))
        views.stateEmpty.root.setBackgroundColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), R.color.bg))
        views.stateError.root.setBackgroundColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), R.color.bg))
        views.btnClose.setOnClickListener { findNavController().navigateUp() }
        views.btnCloseResult.setOnClickListener { findNavController().navigateUp() }
        views.btnRetryQuiz.setOnClickListener { viewModel.restart() }
        val previous = View.OnClickListener { viewModel.previous() }
        val next = View.OnClickListener { viewModel.next() }
        views.btnHeaderPrev.setOnClickListener(previous)
        views.btnPrevQuestion.setOnClickListener(previous)
        views.btnHeaderNext.setOnClickListener(next)
        views.btnSkipOrNextQuestion.setOnClickListener(next)
        views.btnNextQuestion.setOnClickListener(next)
        views.btnOptionA.setOnClickListener { onSelectMcqOption("A") }
        views.btnOptionB.setOnClickListener { onSelectMcqOption("B") }
        views.btnOptionC.setOnClickListener { onSelectMcqOption("C") }
        views.btnOptionD.setOnClickListener { onSelectMcqOption("D") }
        views.btnSubmitTextAnswer.setOnClickListener { submitTextAnswer() }
        views.edtTextAnswer.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) { submitTextAnswer(); true } else false
        }
        views.btnBookmarkCurrentQuestion.setOnClickListener {
            val rec = attemptRecords.getOrNull(currentIndex) ?: return@setOnClickListener
            saveQuestionToBookmark(rec) {
                if (_binding === views) {
                    views.btnBookmarkCurrentQuestion.text = "✓ Đã lưu vào ôn tập"
                    views.btnBookmarkCurrentQuestion.alpha = 0.85f
                }
            }
        }
        views.btnRetryXp.setOnClickListener { viewModel.retryXp() }
        collectWhenStarted(viewModel.uiState) { state ->
            renderState(state, views.layoutQuizPlay, views.stateLoading, views.stateEmpty, views.stateError,
                emptyMessage = getString(R.string.practice_missing), onRetry = { viewModel.load() })
            if (state is UiState.Success) renderSession(state.data)
            else views.layoutQuizResult.isVisible = false
        }
        collectWhenStarted(viewModel.message) { showToast(it) }
    }

    private fun renderSession(ui: PracticeSession) {
        val oldRecords = if (renderedAttemptId == ui.attempt.localId) attemptRecords.associateBy { it.question.localId }
            else emptyMap()
        // Bài làm mới ⇒ cho phép hiệu ứng gõ chữ chạy lại từ đầu.
        if (renderedAttemptId != ui.attempt.localId) animatedExplanationKey = null
        renderedAttemptId = ui.attempt.localId
        questions = ui.content.questions
        quizLocalId = ui.content.quiz.localId
        quizTitle = ui.content.quiz.title
        quizStartTimeMillis = ui.attempt.startedAt
        currentScore = ui.score.toInt()
        currentIndex = ui.index
        attemptRecords.clear()
        questions.forEach { question ->
            val answer = ui.answers[question.localId]
            val selected = answer?.selectedAnswer.orEmpty()
            val letter = selected.takeIf { isMultipleChoiceQuestion(question) }.orEmpty()
            val display = if (letter.isNotBlank()) {
                val option = optionTextForLetter(question, letter)
                if (option.isBlank()) letter else "$letter. $option"
            } else selected
            attemptRecords.add(QuestionAttemptRecord(question, selected.isNotBlank(), letter, display,
                answer?.isCorrect == true, answer?.pointsEarned?.toInt() ?: 0,
                oldRecords[question.localId]?.customAiExplanation,
                answer?.needRemember == true || oldRecords[question.localId]?.isBookmarkedForReview == true))
        }
        binding.btnRetryQuiz.isEnabled = !ui.busy
        if (ui.done) showResultSummaryScreen(ui) else {
            if (renderedResultAttemptId != null) stopResultEffects()
            renderedResultAttemptId = null
            binding.layoutQuizResult.isVisible = false
            binding.layoutQuizPlay.isVisible = true
            displayQuestion(ui.index)
            if (ui.busy) listOf(binding.btnOptionA, binding.btnOptionB, binding.btnOptionC,
                binding.btnOptionD, binding.btnSubmitTextAnswer, binding.edtTextAnswer).forEach { it.isEnabled = false }
        }
        listOf(binding.btnHeaderPrev, binding.btnHeaderNext, binding.btnPrevQuestion,
            binding.btnSkipOrNextQuestion, binding.btnNextQuestion).forEach { it.isEnabled = !ui.busy }
    }

    private fun displayQuestion(index: Int) {
        if (index !in questions.indices) return
        currentIndex = index
        val q = questions[index]
        val rec = attemptRecords.getOrNull(index)
        hasAnsweredCurrentQuestion = rec?.answered == true

        binding.tvQuestionProgress.text = "Câu ${index + 1}/${questions.size}"
        binding.progressBar.progress = ((index + 1) * 100) / questions.size
        binding.tvScoreBadge.text = "⭐ $currentScore"

        // Cập nhật trạng thái nút Mũi tên Quay lại / Tiến lên
        val canGoPrev = index > 0
        binding.btnHeaderPrev.alpha = if (canGoPrev) 1f else 0.35f
        binding.btnPrevQuestion.alpha = if (canGoPrev) 1f else 0.4f
        binding.btnPrevQuestion.isEnabled = canGoPrev

        val isLast = index == questions.lastIndex
        binding.btnSkipOrNextQuestion.text = when {
            isLast -> "Xem kết quả tổng hợp →"
            hasAnsweredCurrentQuestion -> "Câu tiếp theo →"
            else -> "Bỏ qua / Câu tiếp →"
        }
        binding.btnNextQuestion.text = if (isLast) {
            "Xem kết quả tổng hợp →"
        } else {
            "Câu tiếp theo →"
        }

        val isMcq = isMultipleChoiceQuestion(q)
        binding.tvQuestionType.text = when {
            isMcq -> "Trắc nghiệm"
            q.questionType.equals(AppConstants.QuestionType.FILL_BLANK, ignoreCase = true) -> "Điền chỗ trống"
            else -> "Trả lời ngắn"
        }
        binding.tvQuestionPoints.text = "${q.points.toInt()} điểm"
        binding.tvQuestionText.text = cleanDisplayString(q.questionText)

        if (isMcq) {
            binding.layoutOptions.isVisible = true
            binding.layoutTextInputAnswer.isVisible = false

            binding.tvOptionA.text = cleanDisplayString(q.optionA?.takeIf { it.isNotBlank() } ?: "Phương án A")
            binding.tvOptionB.text = cleanDisplayString(q.optionB?.takeIf { it.isNotBlank() } ?: "Phương án B")
            binding.tvOptionC.text = cleanDisplayString(q.optionC?.takeIf { it.isNotBlank() } ?: "Phương án C")
            binding.tvOptionD.text = cleanDisplayString(q.optionD?.takeIf { it.isNotBlank() } ?: "Phương án D")

            resetOptionStyles()
            val canAnswerNow = !hasAnsweredCurrentQuestion
            binding.btnOptionA.isEnabled = canAnswerNow
            binding.btnOptionB.isEnabled = canAnswerNow
            binding.btnOptionC.isEnabled = canAnswerNow
            binding.btnOptionD.isEnabled = canAnswerNow

            if (hasAnsweredCurrentQuestion && rec != null) {
                val correctLetter = resolveMcqCorrectLetter(q)
                highlightOptionState(correctLetter, isCorrectOption = true, isWrongSelection = false)
                if (!rec.isCorrect && rec.selectedMcqLetter.isNotBlank()) {
                    highlightOptionState(rec.selectedMcqLetter, isCorrectOption = false, isWrongSelection = true)
                }
            }
        } else {
            binding.layoutOptions.isVisible = false
            binding.layoutTextInputAnswer.isVisible = true
            if (hasAnsweredCurrentQuestion && rec != null) {
                binding.edtTextAnswer.setText(rec.userAnswer)
                binding.edtTextAnswer.isEnabled = false
                binding.btnSubmitTextAnswer.isEnabled = false
                binding.btnSubmitTextAnswer.alpha = 0.6f
            } else {
                binding.edtTextAnswer.setText("")
                binding.edtTextAnswer.isEnabled = true
                binding.btnSubmitTextAnswer.isEnabled = true
                binding.btnSubmitTextAnswer.alpha = 1f
            }
        }

        if (hasAnsweredCurrentQuestion && rec != null) {
            showExplanationBoxForRecord(q, rec)
        } else {
            binding.layoutExplanation.isVisible = false
        }

        if (rec?.isBookmarkedForReview == true) {
            binding.btnBookmarkCurrentQuestion.text = "✓ Đã lưu vào ôn tập"
        } else {
            binding.btnBookmarkCurrentQuestion.text = "🔖 Lưu câu khó"
        }
        binding.btnBookmarkCurrentQuestion.alpha = 1f
    }

    private fun isMultipleChoiceQuestion(q: QuestionEntity): Boolean {
        if (!q.questionType.equals(AppConstants.QuestionType.MULTIPLE_CHOICE, ignoreCase = true)) {
            return false
        }
        return !q.optionA.isNullOrBlank() || !q.optionB.isNullOrBlank()
    }

    private fun resetOptionStyles() {
        val options = listOf(
            binding.btnOptionA to binding.tvBadgeA,
            binding.btnOptionB to binding.tvBadgeB,
            binding.btnOptionC to binding.tvBadgeC,
            binding.btnOptionD to binding.tvBadgeD
        )
        options.forEach { (container, badge) ->
            container.setBackgroundResource(R.drawable.bg_chat_card_ai)
            badge.setBackgroundResource(R.drawable.bg_chat_tag_teal)
            badge.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal))
        }
    }

    private fun highlightOptionState(letter: String, isCorrectOption: Boolean, isWrongSelection: Boolean) {
        val (container, badge) = when (letter.uppercase(Locale.ROOT)) {
            "A" -> binding.btnOptionA to binding.tvBadgeA
            "B" -> binding.btnOptionB to binding.tvBadgeB
            "C" -> binding.btnOptionC to binding.tvBadgeC
            "D" -> binding.btnOptionD to binding.tvBadgeD
            else -> return
        }
        val bg = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            when {
                isCorrectOption -> {
                    setColor(Color.parseColor("#DCFCE7"))
                    setStroke(dp(1), Pal.OK)
                }
                isWrongSelection -> {
                    setColor(Color.parseColor("#FFE4E8"))
                    setStroke(dp(1), Pal.CORAL)
                }
            }
        }
        container.background = bg
        if (isCorrectOption) {
            badge.setTextColor(Pal.OK)
        } else if (isWrongSelection) {
            badge.setTextColor(Pal.CORAL)
        }
    }

    private fun onSelectMcqOption(selectedLetter: String) { viewModel.answer(selectedLetter) }

    private fun submitTextAnswer() {
        viewModel.answer(binding.edtTextAnswer.text?.toString().orEmpty())
    }

    private fun showExplanationBoxForRecord(q: QuestionEntity, rec: QuestionAttemptRecord) {
        val correctAnswerDisplay = formatCorrectAnswerForDisplay(q)
        binding.layoutExplanation.isVisible = true
        if (rec.isCorrect) {
            binding.tvExplanationTitle.text = "✓ Chính xác! (+${rec.earnedPoints} điểm)"
            binding.tvExplanationTitle.setTextColor(Pal.OK)
        } else {
            binding.tvExplanationTitle.text = "✕ Chưa đúng · Đáp án đúng: $correctAnswerDisplay"
            binding.tvExplanationTitle.setTextColor(Pal.CORAL)
        }

        val expText = rec.customAiExplanation
            ?: q.explanation?.takeIf { it.isNotBlank() }?.let { cleanDisplayString(it) }
            ?: "Đáp án đúng là: $correctAnswerDisplay"
        // Chỉ chạy hiệu ứng gõ chữ MỘT LẦN cho mỗi (câu + nội dung). Các lần StateFlow phát lại sau đó
        // chỉ gán thẳng văn bản ⇒ hết giật/khựng, không “phát lại 2 lần”.
        val animKey = "${q.localId}|${expText.hashCode()}"
        if (animatedExplanationKey == animKey) {
            typewriterHandler.removeCallbacksAndMessages(binding.tvExplanationText)
            binding.tvExplanationText.text = expText
        } else {
            animatedExplanationKey = animKey
            animateTypewriterText(binding.tvExplanationText, expText)
        }
    }

    /**
     * Hiển thị màn Kết quả tổng hợp & Xem lại câu trả lời (`#m-result`), khớp 100% với thiết kế trong ảnh.
     */
    private fun showResultSummaryScreen(ui: PracticeSession) {
        binding.layoutQuizPlay.isVisible = false
        binding.layoutQuizResult.isVisible = true

        val totalQuestions = questions.size.coerceAtLeast(1)
        val correctCount = attemptRecords.count { it.isCorrect }
        val totalPossiblePoints = questions.sumOf { it.points.toInt() }.coerceAtLeast(1)
        val earnedPoints = attemptRecords.sumOf { it.earnedPoints }
        val percent = ((earnedPoints.toDouble() / totalPossiblePoints.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)
        val xpEarned = ui.attempt.xpEarned ?: 0

        val elapsedSeconds = (((ui.attempt.completedAt ?: quizStartTimeMillis) - quizStartTimeMillis) / 1000L).coerceAtLeast(0L)
        val minutes = elapsedSeconds / 60L
        val seconds = elapsedSeconds % 60L
        val timeText = if (minutes > 0L) {
            "⏱ ${minutes} phút ${seconds} giây"
        } else {
            "⏱ ${seconds} giây"
        }

        binding.tvResultCorrectBadge.text = "$correctCount/$totalQuestions câu đúng"
        binding.tvResultTimeBadge.text = timeText
        binding.tvResultXpBadge.text = when {
            ui.xpPending -> getString(R.string.practice_xp_pending)
            xpEarned == 0 -> getString(R.string.practice_xp_zero)
            else -> getString(R.string.practice_xp_received, xpEarned)
        }

        binding.tvSaveStatusBadge.text = getString(R.string.practice_saved)
        binding.tvSaveStatusBadge.setTextColor(Pal.OK)
        binding.tvSaveStatusBadge.setBackgroundResource(R.drawable.bg_chat_tag_teal)
        binding.tvSaveStatusDesc.text = getString(
            if (ui.xpPending) R.string.practice_xp_retry_note else R.string.practice_saved_note)
        binding.btnRetryXp.isVisible = ui.xpPending
        binding.btnRetryXp.isEnabled = !ui.busy

        val passed = percent >= PASS_PERCENT
        if (passed) {
            binding.ivResultEmblem.setImageResource(R.drawable.ic_result_trophy)
            binding.tvResultGreeting.text = "Bạn làm tốt lắm!"
            binding.tvResultGreeting.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal_strong))
            binding.tvResultEmotionSub.text = "Bạn đã nắm vững kiến thức của bài học này."
            binding.tvResultEmotionSub.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal_strong))
        } else {
            binding.ivResultEmblem.setImageResource(R.drawable.ic_result_rise)
            binding.tvResultGreeting.text = "Cố gắng thêm chút nữa nhé!"
            binding.tvResultGreeting.setTextColor(Pal.CORAL_STRONG)
            binding.tvResultEmotionSub.text = "Xem lại lời giải bên dưới rồi bấm \"Làm lại\" — lần sau sẽ tốt hơn."
            binding.tvResultEmotionSub.setTextColor(Color.parseColor("#9F1239"))
        }
        val firstRender = renderedResultAttemptId != ui.attempt.localId
        if (firstRender) {
            renderedResultAttemptId = ui.attempt.localId
            playResultAnimation(percent, earnedPoints, totalPossiblePoints, passed)
        }

        if (firstRender) viewLifecycleOwner.lifecycleScope.launch {
            val views = binding
            val studentName = viewModel.loadStudentDisplayName()
            if (_binding !== views) return@launch
            views.tvResultGreeting.text = if (passed) {
                "Bạn làm tốt lắm, $studentName!"
            } else {
                "Cố gắng thêm chút nữa nhé, $studentName!"
            }
        }

        populateReviewList()
    }

    /**
     * Hiệu ứng màn Kết quả (`#m-result`):
     * 1. Huy hiệu bật lên kiểu lò xo, viền sáng xoay chậm, quầng sáng "thở".
     * 2. Vòng điểm chạy từ 0 tới kết quả, phần trăm và điểm đếm tăng dần.
     * 3. Đạt ⇒ pháo hoa (FireworksView) · chưa đạt ⇒ đốm sáng bay lên nhẹ nhàng (động viên).
     */
    /** Dừng mọi hiệu ứng màn Kết quả (pháo hoa, animator lặp). */
    private fun stopResultEffects() {
        resultAnimators.forEach { it.cancel() }
        resultAnimators.clear()
        _binding?.fireworksView?.stop()
    }

    private fun playResultAnimation(percent: Int, earnedPoints: Int, totalPoints: Int, passed: Boolean) {
        resultAnimators.forEach { it.cancel() }
        resultAnimators.clear()

        // 1. Huy hiệu
        val emblem = binding.layoutResultEmblem
        emblem.scaleX = 0.2f
        emblem.scaleY = 0.2f
        emblem.alpha = 0f
        emblem.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setStartDelay(120L).setDuration(560L)
            .setInterpolator(android.view.animation.OvershootInterpolator(2.2f))
            .start()
        resultAnimators += android.animation.ObjectAnimator.ofFloat(binding.viewEmblemRing, View.ROTATION, 0f, 360f).apply {
            duration = 6_000L
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
            start()
        }
        resultAnimators += android.animation.ObjectAnimator.ofPropertyValuesHolder(
            binding.viewEmblemGlow,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 0.85f, 1.12f),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.85f, 1.12f),
            android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 0.55f, 1f)
        ).apply {
            duration = 1_400L
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            start()
        }

        // 2. Vòng điểm + số đếm tăng dần
        binding.progressResultRing.max = 1000
        resultAnimators += android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_300L
            startDelay = 250L
            interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { anim ->
                if (_binding == null) return@addUpdateListener
                val f = anim.animatedValue as Float
                binding.progressResultRing.progress = (percent * 10 * f).roundToInt()
                binding.tvResultPercent.text = "${(percent * f).roundToInt()}%"
                binding.tvResultPoints.text = "${(earnedPoints * f).roundToInt()}/$totalPoints đ"
            }
            start()
        }

        // 3. Pháo hoa / đốm sáng động viên — bắt đầu khi vòng điểm gần chạy xong
        binding.fireworksView.postDelayed({
            if (_binding == null) return@postDelayed
            binding.fireworksView.play(
                if (passed) FireworksView.Mode.CELEBRATE else FireworksView.Mode.ENCOURAGE,
                durationMs = if (passed) 3_400L else 1_600L
            )
        }, 650L)
    }

    /**
     * Dựng danh sách "Xem lại câu trả lời" giống y hệt ảnh:
     * - Icon xanh `✓` hoặc đỏ `✕`
     * - Đề bài rút gọn + `"Câu X · +Y điểm"` (hoặc `"0 điểm"`)
     * - Nút gạt Switch bên phải để thêm/lưu vào bộ ôn tập
     * - Chạm vào dòng câu hỏi để mở bảng Xem chi tiết đáp án đúng, xin AI giải thích lại từng bước và lưu câu trả lời khó.
     */
    private fun populateReviewList() {
        val container = binding.containerReviewItems
        container.removeAllViews()
        val ctx = requireContext()

        val thumbStates = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked)
        )
        val thumbColors = intArrayOf(
            Color.WHITE,
            Color.WHITE
        )
        val trackColors = intArrayOf(
            com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal),
            Color.parseColor("#D7E7E3")
        )

        attemptRecords.forEachIndexed { idx, rec ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                isClickable = true
                isFocusable = true
            }

            // 1. Icon ✓ / ✕ bên trái
            val statusIcon = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                gravity = Gravity.CENTER
                text = if (rec.isCorrect) "✓" else "✕"
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body_Bold)
                setTextColor(
                    if (rec.isCorrect) Pal.OK else Pal.CORAL
                )
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(
                        if (rec.isCorrect) Color.parseColor("#DCFCE7") else Color.parseColor("#FFE4E8")
                    )
                }
            }

            // 2. Cột giữa: Nội dung câu hỏi + Câu X · +Y điểm
            val textCol = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(12)
                    marginEnd = dp(10)
                }
            }

            val tvTitle = TextView(ctx).apply {
                text = cleanDisplayString(rec.question.questionText)
                setTextColor(Pal.INK)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val ptsLabel = if (rec.isCorrect) "+${rec.earnedPoints} điểm" else "0 điểm"
            val tvSub = TextView(ctx).apply {
                text = "Câu ${idx + 1} · $ptsLabel · Chạm để xem cách giải"
                setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.ink_3))
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Caption)
                setPadding(0, dp(3), 0, 0)
            }

            textCol.addView(tvTitle)
            textCol.addView(tvSub)

            // 3. Switch bật/tắt lưu vào bộ ôn tập bên phải
            val reviewSwitch = SwitchCompat(ctx).apply {
                isChecked = rec.isBookmarkedForReview
                thumbTintList = ColorStateList(thumbStates, thumbColors)
                trackTintList = ColorStateList(thumbStates, trackColors)
                setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked && !rec.isBookmarkedForReview) {
                        saveQuestionToBookmark(rec) {
                            rec.isBookmarkedForReview = true
                        }
                    } else {
                        rec.isBookmarkedForReview = isChecked
                    }
                }
            }

            row.setOnClickListener {
                showQuestionDetailBottomSheet(idx, rec, reviewSwitch)
            }

            row.addView(statusIcon)
            row.addView(textCol)
            row.addView(reviewSwitch)
            container.addView(row)

            if (idx < attemptRecords.lastIndex) {
                val divider = View(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(1)
                    ).apply {
                        marginStart = dp(14)
                        marginEnd = dp(14)
                    }
                    setBackgroundColor(Color.parseColor("#E3EFEC"))
                }
                container.addView(divider)
            }
        }
    }

    /**
     * Khi bấm vào bất kỳ câu hỏi nào trong danh sách "Xem lại câu trả lời":
     * Mở BottomSheet hiển thị:
     * - Câu hỏi đầy đủ & câu trả lời của học sinh
     * - Đáp án đúng & Cách giải đúng hiện tại
     * - Nút "✨ Xin lại câu trả lời đúng & cách giải từ AI"
     * - Nút "🔖 Lưu lại câu trả lời khó vào bộ ôn tập"
     */
    private fun showQuestionDetailBottomSheet(
        questionIndex: Int,
        rec: QuestionAttemptRecord,
        rowSwitch: SwitchCompat
    ) {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val q = rec.question
        val correctDisplay = formatCorrectAnswerForDisplay(q)

        val scroll = ScrollView(ctx).apply {
            isFillViewport = true
            setBackgroundColor(Color.parseColor("#FFFFFF"))
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFFFFF"))
                cornerRadii = floatArrayOf(
                    dp(22).toFloat(), dp(22).toFloat(),
                    dp(22).toFloat(), dp(22).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }

        val handle = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(Color.parseColor("#D7E7E3"))
            }
        }
        root.addView(handle)

        val headerBadge = TextView(ctx).apply {
            val statusLabel = if (rec.isCorrect) {
                "✓ Câu ${questionIndex + 1} · Trả lời đúng (+${rec.earnedPoints} điểm)"
            } else {
                "✕ Câu ${questionIndex + 1} · Trả lời sai / Bỏ qua (0 điểm)"
            }
            text = statusLabel
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Caption_Bold)
            setTextColor(if (rec.isCorrect) Pal.OK else Pal.CORAL)
        }
        root.addView(headerBadge)

        val tvQuestion = TextView(ctx).apply {
            text = cleanDisplayString(q.questionText)
            setTextColor(Pal.INK)
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body_Bold)
            setPadding(0, dp(10), 0, dp(12))
        }
        root.addView(tvQuestion)

        val answerCompareBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#EEF6F4"))
                setStroke(dp(1), Color.parseColor("#D7E7E3"))
            }
        }

        val tvUserAns = TextView(ctx).apply {
            val ua = rec.userAnswer.ifBlank { "(Đã bỏ qua / Chưa trả lời)" }
            text = "Câu trả lời của bạn: $ua"
            setTextColor(if (rec.isCorrect) com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal_strong) else Pal.CORAL_STRONG)
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
        }

        val tvCorrectAns = TextView(ctx).apply {
            text = "✓ Đáp án đúng: $correctDisplay"
            setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal))
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
            setPadding(0, dp(6), 0, 0)
        }

        answerCompareBox.addView(tvUserAns)
        answerCompareBox.addView(tvCorrectAns)
        root.addView(answerCompareBox)

        val solutionBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#EEF6F4"))
                setStroke(dp(1), Color.parseColor("#D7E7E3"))
            }
        }

        val tvSolutionHeader = TextView(ctx).apply {
            text = "📖 Cách giải đúng & Giải thích chi tiết:"
            setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal))
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
        }

        val initialSolutionText = rec.customAiExplanation
            ?: q.explanation?.takeIf { it.isNotBlank() }?.let { cleanDisplayString(it) }
            ?: "Đáp án đúng là $correctDisplay. Bấm nút bên dưới để AI phân tích cách giải chi tiết từng bước."

        val tvSolutionBody = TextView(ctx).apply {
            text = initialSolutionText
            setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.ink))
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(0, dp(6), 0, 0)
        }

        solutionBox.addView(tvSolutionHeader)
        solutionBox.addView(tvSolutionBody)
        root.addView(solutionBox)

        val btnAskAiSolution = TextView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply {
                topMargin = dp(14)
            }
            gravity = Gravity.CENTER
            text = "✨ Xem lại câu trả lời chi tiết và cách giải từ AI"
            setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal_strong))
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
            setBackgroundResource(R.drawable.bg_chat_bubble_user)
        }

        btnAskAiSolution.setOnClickListener {
            btnAskAiSolution.isEnabled = false
            btnAskAiSolution.text = "⏳ Đang tải câu trả lời chi tiết và cách giải từ AI..."
            viewLifecycleOwner.lifecycleScope.launch {
                when (val res = viewModel.explainPracticeQuestionWithAi(
                    questionText = q.questionText,
                    correctAnswer = correctDisplay,
                    userAnswer = rec.userAnswer,
                    topic = quizTitle,
                    pregenExplanation = q.explanation
                )) {
                    is AppResult.Success -> {
                        val cleanedSolution = cleanDisplayString(res.data)
                        rec.customAiExplanation = cleanedSolution
                        animateTypewriterText(tvSolutionBody, cleanedSolution)
                        btnAskAiSolution.text = "✓ Đã hiển thị câu trả lời chi tiết và cách giải từ AI"
                        btnAskAiSolution.alpha = 0.85f
                    }
                    is AppResult.Error -> {
                        btnAskAiSolution.isEnabled = true
                        btnAskAiSolution.text = "✨ Xem lại câu trả lời chi tiết và cách giải từ AI"
                        Toast.makeText(ctx, res.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        root.addView(btnAskAiSolution)

        val btnSaveHard = TextView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(44)
            ).apply {
                topMargin = dp(10)
            }
            gravity = Gravity.CENTER
            text = if (rec.isBookmarkedForReview) {
                "✓ Đã lưu câu trả lời khó vào bộ ôn tập"
            } else {
                "🔖 Lưu lại câu trả lời khó vào bộ ôn tập"
            }
            setTextColor(com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.teal))
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
            setBackgroundResource(R.drawable.bg_chat_action_btn)
        }

        btnSaveHard.setOnClickListener {
            saveQuestionToBookmark(rec) {
                rec.isBookmarkedForReview = true
                rowSwitch.isChecked = true
                btnSaveHard.text = "✓ Đã lưu câu trả lời khó vào bộ ôn tập"
            }
        }
        root.addView(btnSaveHard)

        scroll.addView(root)
        dialog.setContentView(scroll)
        dialog.show()
    }

    private fun saveQuestionToBookmark(rec: QuestionAttemptRecord, onSaved: () -> Unit) {
        val q = rec.question
        val correctDisplay = formatCorrectAnswerForDisplay(q)
        val explanationToSave = rec.customAiExplanation
            ?: q.explanation?.takeIf { it.isNotBlank() }?.let { cleanDisplayString(it) }
            ?: "Đáp án đúng: $correctDisplay"

        viewLifecycleOwner.lifecycleScope.launch {
            when (val res = viewModel.saveDifficultQuestionToBookmark(
                questionLocalId = q.localId,
                questionText = cleanDisplayString(q.questionText),
                correctAnswer = correctDisplay,
                explanation = explanationToSave
            )) {
                is AppResult.Success -> {
                    rec.isBookmarkedForReview = true
                    onSaved()
                    Toast.makeText(
                        requireContext(),
                        "Đã lưu câu hỏi & cách giải vào bộ ôn tập (Ôn đã lưu)!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is AppResult.Error -> {
                    Toast.makeText(requireContext(), res.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun resolveMcqCorrectLetter(q: QuestionEntity): String {
        val raw = q.correctAnswer.trim()
        val upper = raw.uppercase(Locale.ROOT)
        if (upper in listOf("A", "B", "C", "D")) return upper

        val prefixMatch = Regex("^([ABCD])[.):\\s-]", RegexOption.IGNORE_CASE).find(raw)
        if (prefixMatch != null) {
            return prefixMatch.groupValues[1].uppercase(Locale.ROOT)
        }

        val normRaw = normalizeForAnswerMatch(raw)
        val pairs = listOf(
            "A" to q.optionA,
            "B" to q.optionB,
            "C" to q.optionC,
            "D" to q.optionD
        )
        for ((letter, optText) in pairs) {
            val normOpt = normalizeForAnswerMatch(optText.orEmpty())
            if (normOpt.isNotEmpty() && (normOpt == normRaw || normRaw.contains(normOpt) || normOpt.contains(normRaw))) {
                return letter
            }
        }
        return "A"
    }

    private fun optionTextForLetter(q: QuestionEntity, letter: String): String =
        when (letter.uppercase(Locale.ROOT)) {
            "A" -> cleanDisplayString(q.optionA.orEmpty())
            "B" -> cleanDisplayString(q.optionB.orEmpty())
            "C" -> cleanDisplayString(q.optionC.orEmpty())
            "D" -> cleanDisplayString(q.optionD.orEmpty())
            else -> ""
        }

    private fun formatCorrectAnswerForDisplay(q: QuestionEntity): String {
        return if (isMultipleChoiceQuestion(q)) {
            val letter = resolveMcqCorrectLetter(q)
            val optText = optionTextForLetter(q, letter)
            if (optText.isNotBlank()) "$letter. $optText" else letter
        } else {
            cleanDisplayString(q.correctAnswer)
        }
    }

    private fun normalizeForAnswerMatch(input: String): String {
        if (input.isBlank()) return ""
        val noDiacritics = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .replace("−", "-")
        return noDiacritics
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanDisplayString(raw: String): String {
        return raw
            // Khối hình minh họa của khung chat (ảnh, sơ đồ, đồ thị) không hiển thị được ở màn luyện tập ⇒ bỏ.
            .replace(MEDIA_BLOCK, "")
            .replace(Regex("```[a-zA-Z]*"), "")
            .replace("```", "")
            .replace(Regex("(?m)^\\s*#+\\s*"), "")
            .replace(Regex("#{2,}"), "")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()
    }

    /**
     * Hiệu ứng gõ chữ từ từ (Typewriter) cho lời giải chi tiết của AI ở màn luyện tập,
     * không tự động cuộn xuống cuối để người dùng chủ động đọc từ trên xuống và tự vuốt.
     */
    private fun animateTypewriterText(targetView: TextView, fullText: String) {
        typewriterHandler.removeCallbacksAndMessages(targetView)
        val words = fullText.split(Regex("(?<=\\s)"))
        val totalWords = words.size
        if (totalWords <= 1) {
            targetView.text = fullText
            return
        }
        val wordsPerTick = when {
            totalWords > 100 -> 3
            totalWords > 40 -> 2
            else -> 1
        }
        var idx = 0
        val sb = StringBuilder()
        targetView.text = ""

        val runnable = object : Runnable {
            override fun run() {
                val end = (idx + wordsPerTick).coerceAtMost(totalWords)
                while (idx < end) {
                    sb.append(words[idx])
                    idx++
                }
                targetView.text = sb.toString()
                if (idx < totalWords) {
                    typewriterHandler.postAtTime(this, targetView, android.os.SystemClock.uptimeMillis() + 26L)
                }
            }
        }
        typewriterHandler.postAtTime(runnable, targetView, android.os.SystemClock.uptimeMillis())
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    override fun onDestroyView() {
        typewriterHandler.removeCallbacksAndMessages(null)
        stopResultEffects()
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        /** Đạt từ 60% điểm trở lên ⇒ pháo hoa chúc mừng; thấp hơn ⇒ hiệu ứng động viên. */
        const val PASS_PERCENT = 60
        val MEDIA_BLOCK = Regex("<(photo|graph|diagram|image|genui)>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    }
}
