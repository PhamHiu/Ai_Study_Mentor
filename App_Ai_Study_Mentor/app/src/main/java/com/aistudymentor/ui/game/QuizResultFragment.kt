package com.aistudymentor.ui.game

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.databinding.FragmentQuizResultBinding
import com.aistudymentor.databinding.ItemResultAnswerBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.roundToInt

/**
 * [Bước 10 — Fragment] Kết quả màn chơi (F27, F23, F33; prototype "Kết quả & đồng bộ bài làm"). Chủ: C.
 *
 * Giai đoạn 1 (09, Mục 4.2): ẨN trạng thái đồng bộ / "Đồng bộ ngay" và thẻ "Còn X XP lên cấp" (dữ liệu của D).
 * Điểm và XP do máy chấm là kết quả chính thức (không chờ server).
 */
@AndroidEntryPoint
class QuizResultFragment : Fragment(R.layout.fragment_quiz_result) {

    private val viewModel: QuizResultViewModel by viewModels()
    private var _binding: FragmentQuizResultBinding? = null
    private val binding get() = _binding!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentQuizResultBinding.bind(view)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        collectWhenStarted(viewModel.uiState) { state ->
            renderState(
                state, binding.scrollContent, binding.stateLoading, binding.stateEmpty, binding.stateError,
                onRetry = { findNavController().navigateUp() }
            )
            if (state is UiState.Success) render(state.data)
        }
        collectWhenStarted(viewModel.message) { showToast(it) }
        binding.btnRetryXp.setOnClickListener { viewModel.retryXp() }
        collectWhenStarted(viewModel.retryingXp) { retrying ->
            binding.btnRetryXp.isEnabled = !retrying
            binding.btnRetryXp.setText(if (retrying) R.string.result_xp_retrying else R.string.result_xp_retry)
        }
    }

    private fun render(ui: QuizResultUi) {
        val context = requireContext()
        val detail = ui.detail
        val attempt = detail.attempt
        val game = detail.game

        // Tiêu đề: "Kết quả Màn 2" · "Phương trình bậc hai · Trung bình"
        val stageName = when (game.gameMode) {
            GameMode.STANDARD -> getString(R.string.result_stage_name, ui.stageIndex + 1)
            GameMode.EXAM -> getString(R.string.game_filter_exam)
            else -> getString(R.string.game_filter_practice)
        }
        binding.toolbar.title = getString(R.string.result_title, stageName)
        binding.toolbar.subtitle = listOfNotNull(game.topic, GameUi.difficultyLabel(context, detail.quiz.difficultyQuizzes)).joinToString(" · ")

        // Tổng kết
        val score = attempt.score ?: 0.0
        val total = detail.quiz.totalPoints
        val percent = if (total > 0) (score / total * 100).roundToInt() else 0
        binding.progressRing.setProgressCompat(percent, false)
        binding.tvPercent.text = "$percent%"
        binding.tvScore.text = "${GameUi.points(score)}/${GameUi.points(total)} đ"
        binding.tvHeadline.text = getString(
            when {
                percent >= 80 -> R.string.result_great
                percent >= 50 -> R.string.result_good
                else -> R.string.result_try_again
            }
        )

        val answers = detail.answers.associateBy { it.questionLocalId }
        val correct = detail.questions.count { answers[it.localId]?.isCorrect == true }
        binding.tvCorrectTag.text = getString(R.string.result_correct_count, correct, detail.questions.size)
        GameUi.styleTag(binding.tvCorrectTag, R.color.game_ok_soft, R.color.game_ok)

        val seconds = ((attempt.completedAt ?: attempt.startedAt) - attempt.startedAt).coerceAtLeast(0) / 1000
        binding.tvDurationTag.text = getString(R.string.result_duration, (seconds / 60).toInt(), (seconds % 60).toInt())
        GameUi.styleTag(binding.tvDurationTag, R.color.game_surface_2, R.color.game_teal_strong, R.drawable.ic_game_timer)

        binding.layoutXpPending.isVisible = attempt.status == AppConstants.AttemptStatus.DONE && attempt.xpEarned == null
        val xp = attempt.xpEarned ?: 0
        binding.tvXpTag.isVisible = xp > 0
        binding.tvXpTag.text = getString(R.string.game_xp_plus, xp)
        GameUi.styleTag(binding.tvXpTag, R.color.game_sun_soft, R.color.game_sun_strong, R.drawable.ic_game_zap)

        // Xem lại từng câu (Exam: đáp án lần đầu được hiện ở đây)
        binding.layoutAnswers.removeAllViews()
        detail.questions.forEachIndexed { i, question ->
            val row = ItemResultAnswerBinding.inflate(LayoutInflater.from(context), binding.layoutAnswers, false)
            val answer = answers[question.localId]
            val ok = answer?.isCorrect == true
            row.imgResult.setImageResource(if (ok) R.drawable.ic_game_check else R.drawable.ic_game_close)
            row.imgResult.backgroundTintList = ColorStateList.valueOf(GameUi.color(context, if (ok) R.color.game_ok_soft else R.color.game_coral_soft))
            row.imgResult.imageTintList = ColorStateList.valueOf(GameUi.color(context, if (ok) R.color.game_ok else R.color.game_coral_strong))
            row.tvQuestion.text = QuizTextRenderer.render(context, question.questionText)
            row.tvLine.text = getString(
                R.string.result_answer_line, i + 1,
                if (ok) "+${GameUi.points(answer?.pointsEarned ?: 0.0)}" else "0"
            )
            row.tvYourAnswer.text = QuizTextRenderer.render(
                context,
                answer?.selectedAnswer?.let { getString(R.string.result_your_answer, displayAnswer(question, it)) }
                    ?: getString(R.string.result_no_answer)
            )
            row.tvCorrectAnswer.isVisible = !ok
            row.tvCorrectAnswer.text = QuizTextRenderer.render(context, getString(R.string.quiz_correct_answer, displayAnswer(question, question.correctAnswer)))
            row.tvExplanation.isVisible = !question.explanation.isNullOrBlank()
            row.tvExplanation.text = QuizTextRenderer.render(context, getString(R.string.quiz_explanation, question.explanation.orEmpty()))
            row.switchRemember.isChecked = answer?.needRemember == true
            row.switchRemember.setOnCheckedChangeListener { _, checked -> viewModel.toggleRemember(question.localId, checked) }
            binding.layoutAnswers.addView(row.root)
        }

        // Nút: làm lại · màn tiếp theo / về danh sách
        binding.btnRetake.text = getString(if (attempt.isXpRewarded) R.string.result_retake_xp else R.string.result_retake)
        binding.btnRetake.setOnClickListener { openQuiz(detail.quiz.localId) }
        val next = ui.nextQuizLocalId
        binding.btnNextStage.text = getString(if (next != null) R.string.result_next_stage else R.string.result_back_to_games)
        binding.btnNextStage.setOnClickListener {
            if (next != null) openQuiz(next)
            else if (!findNavController().popBackStack(R.id.gameListFragment, false)) findNavController().navigateUp()
        }
    }

    /** Trắc nghiệm hiện "B. nội dung lựa chọn"; dạng chữ giữ nguyên. */
    private fun displayAnswer(question: QuestionEntity, value: String): String {
        if (question.questionType != QuestionType.MULTIPLE_CHOICE) return value
        val letter = value.trim().uppercase()
        val options = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
        val text = options.getOrNull(listOf("A", "B", "C", "D").indexOf(letter))
        return if (text.isNullOrBlank()) value else "$letter. $text"
    }

    /** Vào làm bài (làm lại / màn kế) — bỏ màn Kết quả khỏi back stack. */
    private fun openQuiz(quizLocalId: Long) {
        findNavController().navigate(
            R.id.quizPlayFragment,
            bundleOf(AppConstants.NavArgs.QUIZ_ID to quizLocalId),
            navOptions { popUpTo(R.id.quizResultFragment) { inclusive = true } }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
