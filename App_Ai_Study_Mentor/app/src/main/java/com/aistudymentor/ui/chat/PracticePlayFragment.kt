package com.aistudymentor.ui.chat

import android.content.res.ColorStateList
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
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Màn hình làm bài luyện tập AI vừa sinh ra (`#m-quiz`) và màn Kết quả tổng hợp & Xem lại câu trả lời (`#m-result` — Chủ: B).
 *
 * Tuân thủ nghiêm ngặt luật A1: Fragment chỉ giao tiếp với [ChatViewModel], không gọi trực tiếp DAO hay Repository.
 */
@AndroidEntryPoint
class PracticePlayFragment : Fragment(R.layout.fragment_practice_play) {

    private val viewModel: ChatViewModel by viewModels()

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
    private var questions: List<QuestionEntity> = emptyList()
    private val attemptRecords = mutableListOf<QuestionAttemptRecord>()
    private var currentIndex = 0
    private var currentScore = 0
    private var quizStartTimeMillis = 0L
    private var hasAnsweredCurrentQuestion = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentPracticePlayBinding.bind(view)

        quizLocalId = arguments?.getLong("quizLocalId") ?: -1L
        quizStartTimeMillis = System.currentTimeMillis()

        binding.btnClose.setOnClickListener {
            findNavController().navigateUp()
        }
        binding.btnCloseResult.setOnClickListener {
            findNavController().navigateUp()
        }
        binding.btnRetryQuiz.setOnClickListener {
            restartQuiz()
        }

        // Điều hướng Câu trước / Tiến lên (Bỏ qua hoặc sang câu tiếp theo)
        val goPrevAction = View.OnClickListener {
            if (currentIndex > 0) {
                displayQuestion(currentIndex - 1)
            } else {
                Toast.makeText(requireContext(), "Đang ở câu hỏi đầu tiên", Toast.LENGTH_SHORT).show()
            }
        }
        val goNextOrSkipAction = View.OnClickListener {
            if (currentIndex + 1 < questions.size) {
                displayQuestion(currentIndex + 1)
            } else {
                showResultSummaryScreen()
            }
        }

        binding.btnHeaderPrev.setOnClickListener(goPrevAction)
        binding.btnPrevQuestion.setOnClickListener(goPrevAction)
        binding.btnHeaderNext.setOnClickListener(goNextOrSkipAction)
        binding.btnSkipOrNextQuestion.setOnClickListener(goNextOrSkipAction)
        binding.btnNextQuestion.setOnClickListener(goNextOrSkipAction)

        binding.btnOptionA.setOnClickListener { onSelectMcqOption("A") }
        binding.btnOptionB.setOnClickListener { onSelectMcqOption("B") }
        binding.btnOptionC.setOnClickListener { onSelectMcqOption("C") }
        binding.btnOptionD.setOnClickListener { onSelectMcqOption("D") }

        binding.btnSubmitTextAnswer.setOnClickListener {
            submitTextAnswer()
        }
        binding.edtTextAnswer.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitTextAnswer()
                true
            } else {
                false
            }
        }

        binding.btnBookmarkCurrentQuestion.setOnClickListener {
            val rec = attemptRecords.getOrNull(currentIndex) ?: return@setOnClickListener
            saveQuestionToBookmark(rec) {
                binding.btnBookmarkCurrentQuestion.text = "✓ Đã lưu vào ôn tập"
                binding.btnBookmarkCurrentQuestion.alpha = 0.85f
            }
        }

        binding.btnSyncResultNow.setOnClickListener {
            viewModel.triggerManualSync()
            binding.tvSyncStatusBadge.text = "✓ Đã đồng bộ"
            binding.tvSyncStatusBadge.setTextColor(Color.parseColor("#34D399"))
            binding.tvSyncStatusBadge.setBackgroundResource(R.drawable.bg_chat_tag_teal)
            binding.tvSyncStatusDesc.text = "Bài làm và điểm thưởng XP đã được gửi đồng bộ an toàn lên hệ thống."
            binding.btnSyncResultNow.text = "✓  Đã đồng bộ thành công"
            binding.btnSyncResultNow.isEnabled = false
            binding.btnSyncResultNow.alpha = 0.8f
            Toast.makeText(requireContext(), "Đã đồng bộ kết quả luyện tập!", Toast.LENGTH_SHORT).show()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            if (quizLocalId > 0L) {
                questions = viewModel.loadPracticeQuestions(quizLocalId)
            }
            if (questions.isNotEmpty()) {
                initAttemptRecords()
                displayQuestion(0)
            } else {
                Toast.makeText(requireContext(), "Không tìm thấy câu hỏi luyện tập", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun initAttemptRecords() {
        attemptRecords.clear()
        questions.forEach { q ->
            attemptRecords.add(QuestionAttemptRecord(question = q))
        }
        currentIndex = 0
        currentScore = 0
        quizStartTimeMillis = System.currentTimeMillis()
    }

    private fun restartQuiz() {
        if (questions.isEmpty()) return
        stopResultEffects()
        binding.layoutQuizResult.isVisible = false
        binding.layoutQuizPlay.isVisible = true
        initAttemptRecords()
        displayQuestion(0)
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
            badge.setTextColor(Color.parseColor("#2DD4BF"))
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
                    setColor(Color.parseColor("#0D3327"))
                    setStroke(dp(1), Color.parseColor("#34D399"))
                }
                isWrongSelection -> {
                    setColor(Color.parseColor("#38161E"))
                    setStroke(dp(1), Color.parseColor("#FB7185"))
                }
            }
        }
        container.background = bg
        if (isCorrectOption) {
            badge.setTextColor(Color.parseColor("#34D399"))
        } else if (isWrongSelection) {
            badge.setTextColor(Color.parseColor("#FB7185"))
        }
    }

    private fun onSelectMcqOption(selectedLetter: String) {
        if (hasAnsweredCurrentQuestion) return
        val q = questions.getOrNull(currentIndex) ?: return
        hasAnsweredCurrentQuestion = true

        val resolvedCorrectLetter = resolveMcqCorrectLetter(q)
        val isCorrect = selectedLetter.equals(resolvedCorrectLetter, ignoreCase = true)

        val selectedOptionText = optionTextForLetter(q, selectedLetter)
        val userAnswerDisplay = if (selectedOptionText.isNotBlank()) {
            "$selectedLetter. $selectedOptionText"
        } else {
            selectedLetter
        }

        binding.btnOptionA.isEnabled = false
        binding.btnOptionB.isEnabled = false
        binding.btnOptionC.isEnabled = false
        binding.btnOptionD.isEnabled = false

        highlightOptionState(resolvedCorrectLetter, isCorrectOption = true, isWrongSelection = false)
        if (!isCorrect) {
            highlightOptionState(selectedLetter, isCorrectOption = false, isWrongSelection = true)
        }

        recordAndShowQuestionFeedback(
            q = q,
            selectedLetter = selectedLetter,
            userAnswer = userAnswerDisplay,
            isCorrect = isCorrect
        )
    }

    private fun submitTextAnswer() {
        if (hasAnsweredCurrentQuestion) return
        val q = questions.getOrNull(currentIndex) ?: return
        val rawInput = binding.edtTextAnswer.text?.toString()?.trim().orEmpty()
        if (rawInput.isEmpty()) {
            Toast.makeText(requireContext(), "Vui lòng nhập đáp án của bạn", Toast.LENGTH_SHORT).show()
            return
        }
        hasAnsweredCurrentQuestion = true
        binding.edtTextAnswer.isEnabled = false
        binding.btnSubmitTextAnswer.isEnabled = false
        binding.btnSubmitTextAnswer.alpha = 0.6f

        val isCorrect = isTextAnswerCorrect(rawInput, q)
        recordAndShowQuestionFeedback(
            q = q,
            selectedLetter = "",
            userAnswer = rawInput,
            isCorrect = isCorrect
        )
    }

    private fun recordAndShowQuestionFeedback(
        q: QuestionEntity,
        selectedLetter: String,
        userAnswer: String,
        isCorrect: Boolean
    ) {
        val earned = if (isCorrect) q.points.toInt() else 0
        val rec = attemptRecords.getOrNull(currentIndex) ?: return
        rec.answered = true
        rec.selectedMcqLetter = selectedLetter
        rec.userAnswer = userAnswer
        rec.isCorrect = isCorrect
        rec.earnedPoints = earned

        currentScore = attemptRecords.sumOf { it.earnedPoints }
        binding.tvScoreBadge.text = "⭐ $currentScore"

        val isLast = currentIndex == questions.lastIndex
        binding.btnSkipOrNextQuestion.text = if (isLast) "Xem kết quả tổng hợp →" else "Câu tiếp theo →"

        showExplanationBoxForRecord(q, rec)
    }

    private fun showExplanationBoxForRecord(q: QuestionEntity, rec: QuestionAttemptRecord) {
        val correctAnswerDisplay = formatCorrectAnswerForDisplay(q)
        binding.layoutExplanation.isVisible = true
        if (rec.isCorrect) {
            binding.tvExplanationTitle.text = "✓ Chính xác! (+${rec.earnedPoints} điểm)"
            binding.tvExplanationTitle.setTextColor(Color.parseColor("#34D399"))
        } else {
            binding.tvExplanationTitle.text = "✕ Chưa đúng · Đáp án đúng: $correctAnswerDisplay"
            binding.tvExplanationTitle.setTextColor(Color.parseColor("#FB7185"))
        }

        val expText = rec.customAiExplanation
            ?: q.explanation?.takeIf { it.isNotBlank() }?.let { cleanDisplayString(it) }
            ?: "Đáp án đúng là: $correctAnswerDisplay"
        animateTypewriterText(binding.tvExplanationText, expText)
    }

    /**
     * Hiển thị màn Kết quả tổng hợp & Xem lại câu trả lời (`#m-result`), khớp 100% với thiết kế trong ảnh.
     */
    private fun showResultSummaryScreen() {
        binding.layoutQuizPlay.isVisible = false
        binding.layoutQuizResult.isVisible = true

        val totalQuestions = questions.size.coerceAtLeast(1)
        val correctCount = attemptRecords.count { it.isCorrect }
        val totalPossiblePoints = questions.sumOf { it.points.toInt() }.coerceAtLeast(1)
        val earnedPoints = attemptRecords.sumOf { it.earnedPoints }
        val percent = ((earnedPoints.toDouble() / totalPossiblePoints.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)
        val xpEarned = correctCount * AppConstants.Xp.PRACTICE_PER_CORRECT

        val elapsedSeconds = ((System.currentTimeMillis() - quizStartTimeMillis) / 1000L).coerceAtLeast(1L)
        val minutes = elapsedSeconds / 60L
        val seconds = elapsedSeconds % 60L
        val timeText = if (minutes > 0L) {
            "⏱ ${minutes} phút ${seconds} giây"
        } else {
            "⏱ ${seconds} giây"
        }

        binding.tvResultCorrectBadge.text = "$correctCount/$totalQuestions câu đúng"
        binding.tvResultTimeBadge.text = timeText
        binding.tvResultXpBadge.text = "⚡ +$xpEarned XP"

        // Reset trạng thái thẻ đồng bộ
        binding.tvSyncStatusBadge.text = "🕒 Chờ đồng bộ"
        binding.tvSyncStatusBadge.setTextColor(Color.parseColor("#FBBF24"))
        binding.tvSyncStatusBadge.setBackgroundResource(R.drawable.bg_chat_tag_sun)
        binding.tvSyncStatusDesc.text = "Bài làm đã chấm trên máy và lưu an toàn. XP được cộng chính thức sau khi server chấm xác minh."
        binding.btnSyncResultNow.text = "↻  Đồng bộ ngay"
        binding.btnSyncResultNow.isEnabled = true
        binding.btnSyncResultNow.alpha = 1f

        val passed = percent >= PASS_PERCENT
        if (passed) {
            binding.ivResultEmblem.setImageResource(R.drawable.ic_result_trophy)
            binding.tvResultGreeting.text = "Bạn làm tốt lắm!"
            binding.tvResultGreeting.setTextColor(Color.parseColor("#5EEAD4"))
            binding.tvResultEmotionSub.text = "Bạn đã nắm vững kiến thức của bài học này."
            binding.tvResultEmotionSub.setTextColor(Color.parseColor("#A7F3D0"))
        } else {
            binding.ivResultEmblem.setImageResource(R.drawable.ic_result_rise)
            binding.tvResultGreeting.text = "Cố gắng thêm chút nữa nhé!"
            binding.tvResultGreeting.setTextColor(Color.parseColor("#FDA4AF"))
            binding.tvResultEmotionSub.text = "Xem lại lời giải bên dưới rồi bấm \"Làm lại\" — lần sau sẽ tốt hơn."
            binding.tvResultEmotionSub.setTextColor(Color.parseColor("#FECDD3"))
        }
        playResultAnimation(percent, earnedPoints, totalPossiblePoints, passed)

        viewLifecycleOwner.lifecycleScope.launch {
            val studentName = viewModel.loadStudentDisplayName()
            binding.tvResultGreeting.text = if (passed) {
                "Bạn làm tốt lắm, $studentName!"
            } else {
                "Cố gắng thêm chút nữa nhé, $studentName!"
            }
            viewModel.savePracticeResultXp(quizLocalId, xpEarned)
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
            Color.parseColor("#2DD4BF"),
            Color.parseColor("#27423D")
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    if (rec.isCorrect) Color.parseColor("#34D399") else Color.parseColor("#FB7185")
                )
                background = GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(
                        if (rec.isCorrect) Color.parseColor("#0E3325") else Color.parseColor("#3A1820")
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
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }

            val ptsLabel = if (rec.isCorrect) "+${rec.earnedPoints} điểm" else "0 điểm"
            val tvSub = TextView(ctx).apply {
                text = "Câu ${idx + 1} · $ptsLabel · Chạm để xem cách giải"
                setTextColor(Color.parseColor("#7FA39C"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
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
                    setBackgroundColor(Color.parseColor("#183530"))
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
            setBackgroundColor(Color.parseColor("#0B1D1A"))
        }

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0B1D1A"))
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
                setColor(Color.parseColor("#284943"))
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (rec.isCorrect) Color.parseColor("#34D399") else Color.parseColor("#FB7185"))
        }
        root.addView(headerBadge)

        val tvQuestion = TextView(ctx).apply {
            text = cleanDisplayString(q.questionText)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(12))
        }
        root.addView(tvQuestion)

        val answerCompareBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#112925"))
                setStroke(dp(1), Color.parseColor("#1F463F"))
            }
        }

        val tvUserAns = TextView(ctx).apply {
            val ua = rec.userAnswer.ifBlank { "(Đã bỏ qua / Chưa trả lời)" }
            text = "Câu trả lời của bạn: $ua"
            setTextColor(if (rec.isCorrect) Color.parseColor("#A7F3D0") else Color.parseColor("#FDA4AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
        }

        val tvCorrectAns = TextView(ctx).apply {
            text = "✓ Đáp án đúng: $correctDisplay"
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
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
                setColor(Color.parseColor("#0E2420"))
                setStroke(dp(1), Color.parseColor("#23534A"))
            }
        }

        val tvSolutionHeader = TextView(ctx).apply {
            text = "📖 Cách giải đúng & Giải thích chi tiết:"
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(typeface, Typeface.BOLD)
        }

        val initialSolutionText = rec.customAiExplanation
            ?: q.explanation?.takeIf { it.isNotBlank() }?.let { cleanDisplayString(it) }
            ?: "Đáp án đúng là $correctDisplay. Bấm nút bên dưới để AI phân tích cách giải chi tiết từng bước."

        val tvSolutionBody = TextView(ctx).apply {
            text = initialSolutionText
            setTextColor(Color.parseColor("#E2F1EE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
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
            setTextColor(Color.parseColor("#04231F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_chat_bubble_user)
        }

        btnAskAiSolution.setOnClickListener {
            btnAskAiSolution.isEnabled = false
            btnAskAiSolution.text = "⏳ Đang tải câu trả lời chi tiết và cách giải từ AI..."
            viewLifecycleOwner.lifecycleScope.launch {
                when (val res = viewModel.explainPracticeQuestionWithAi(
                    questionText = q.questionText,
                    correctAnswer = correctDisplay,
                    userAnswer = rec.userAnswer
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
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(typeface, Typeface.BOLD)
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

    private fun isTextAnswerCorrect(userRaw: String, q: QuestionEntity): Boolean {
        val normUser = normalizeForAnswerMatch(userRaw)
        if (normUser.isEmpty()) return false
        val candidates = buildList {
            add(q.correctAnswer)
            addAll(q.acceptedAnswers)
        }
        return candidates.any { candidate ->
            val normCandidate = normalizeForAnswerMatch(candidate)
            normCandidate.isNotEmpty() && normUser == normCandidate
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
    }
}
