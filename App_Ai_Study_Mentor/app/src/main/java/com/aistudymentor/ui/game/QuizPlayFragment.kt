package com.aistudymentor.ui.game

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.databinding.FragmentQuizPlayBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.QuizGrader
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint

/**
 * [Bước 10 — Fragment] Làm bài 1 màn (F24–F27; prototype "Làm bài & phản hồi tức thì" + "Bài kiểm tra Exam có giờ").
 * Chủ: C. Chỉ hiển thị + chuyển thao tác cho [QuizPlayViewModel]; chấm điểm nằm ở UseCase.
 */
@AndroidEntryPoint
class QuizPlayFragment : Fragment(R.layout.fragment_quiz_play) {

    private val viewModel: QuizPlayViewModel by viewModels()
    private var _binding: FragmentQuizPlayBinding? = null
    private val binding get() = _binding!!

    private var submitConfirmation: AlertDialog? = null

    /** Câu đang hiện trong ô nhập — chỉ đặt lại chữ khi đổi câu (tránh nhảy con trỏ khi đang gõ). */
    private var shownQuestionId: Long? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentQuizPlayBinding.bind(view)
        shownQuestionId = null

        binding.cardExamNav.setOnClickListener {
            if (childFragmentManager.findFragmentByTag(ExamNavSheet.TAG) == null) {
                ExamNavSheet().show(childFragmentManager, ExamNavSheet.TAG)
            }
        }

        binding.btnExit.setOnClickListener { saveDraft(); findNavController().navigateUp() }
        options().forEachIndexed { i, button -> button.setOnClickListener { viewModel.choose(LETTERS[i]) } }
        binding.btnCheck.setOnClickListener { viewModel.submitText(binding.edtAnswer.text?.toString().orEmpty()) }
        binding.edtAnswer.doAfterTextChanged { viewModel.onDraftChanged(it?.toString().orEmpty()) }
        binding.edtAnswer.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                viewModel.submitText(binding.edtAnswer.text?.toString().orEmpty()); true
            } else false
        }
        binding.btnRemember.setOnClickListener { viewModel.toggleRemember() }
        binding.btnNext.setOnClickListener { viewModel.next() }
        binding.btnFlag.setOnClickListener { viewModel.toggleFlag() }
        binding.btnPrev.setOnClickListener { saveDraft(); viewModel.previous() }
        binding.btnNextQuestion.setOnClickListener { saveDraft(); viewModel.goTo(currentIndex() + 1) }
        binding.btnSubmit.setOnClickListener {
            val draft = if (binding.layoutTextAnswer.isVisible) binding.edtAnswer.text?.toString() else null
            viewModel.requestSubmit(draft)
        }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            saveDraft()
            findNavController().navigateUp()
        }

        collectWhenStarted(viewModel.uiState) { state ->
            renderState(
                state, binding.scrollContent, binding.stateLoading, binding.stateEmpty, binding.stateError,
                onRetry = viewModel::load
            )
            val ui = (state as? UiState.Success)?.data
            // Mọi chế độ (Exam · Standard · Practice) dùng chung thanh nút dưới: Câu trước · Câu sau · Nộp bài
            binding.layoutExamActions.isVisible = ui != null
            if (ui != null) render(ui)
        }
        collectWhenStarted(viewModel.events) { event ->
            when (event) {
                is QuizPlayEvent.Message -> showToast(event.text)
                is QuizPlayEvent.ConfirmSubmit -> confirmSubmit(event)
                is QuizPlayEvent.ShowResult -> {
                    dismissSubmitConfirmation()
                    findNavController().navigate(
                        R.id.quizResultFragment,
                        bundleOf(AppConstants.NavArgs.ATTEMPT_LOCAL_ID to event.attemptLocalId),
                        navOptions { popUpTo(R.id.quizPlayFragment) { inclusive = true } }
                    )
                }
            }
        }
    }

    private fun render(ui: QuizPlayUi) {
        if (ui.submitting) dismissSubmitConfirmation()
        val context = requireContext()
        val question = ui.question
        val total = ui.questions.size
        val timed = ui.isTimed

        // ── Thanh trên ──
        binding.tvCounter.text = getString(R.string.quiz_question_counter, ui.index + 1, total)
        binding.tvStageLabel.text = when (ui.content.game.gameMode) {
            GameMode.STANDARD -> getString(
                R.string.quiz_stage_label, ui.content.stageIndex + 1, GameUi.difficultyLabel(context, ui.content.quiz.difficultyQuizzes)
            )
            GameMode.EXAM -> getString(R.string.quiz_exam_label, total)
            else -> getString(R.string.quiz_practice_label, total)
        }
        val done = ui.answeredCount
        binding.progressQuiz.setProgressCompat(if (total > 0) done * 100 / total else 0, true)

        binding.tvScoreTag.isVisible = !timed
        binding.tvScoreTag.text = GameUi.points(ui.score)
        GameUi.styleTag(binding.tvScoreTag, R.color.game_sun_soft, R.color.game_sun_strong, R.drawable.ic_game_star)

        binding.tvTimer.isVisible = timed
        binding.tvTimer.text = GameUi.clock(ui.remainingSeconds ?: 0)
        val urgent = (ui.remainingSeconds ?: Long.MAX_VALUE) < 60
        GameUi.styleTag(
            binding.tvTimer,
            if (urgent) R.color.game_coral_soft else R.color.game_teal_soft,
            if (urgent) R.color.game_coral_strong else R.color.game_teal_strong,
            R.drawable.ic_game_timer
        )

        // ── Thanh "Đã làm x/y · Câu n/y" (bấm ⇒ popup bảng số câu ExamNavSheet) — giống nhau ở mọi chế độ ──
        binding.cardExamNav.isVisible = true
        val progress = getString(R.string.quiz_exam_progress, ui.answeredCount, total)
        binding.tvExamProgress.text =
            if (ui.flagged.isEmpty()) progress else getString(R.string.quiz_exam_flagged_count, progress, ui.flagged.size)
        binding.tvExamNavCurrent.text = getString(R.string.quiz_exam_nav_current, ui.index + 1, total)

        // ── Câu hỏi ──
        if (timed) {
            binding.tvQuestionTag.text = getString(
                R.string.quiz_exam_question_tag, ui.index + 1,
                GameUi.difficultyLabel(context, question.difficultyQuestions), GameUi.points(question.points)
            )
            val (soft, strong) = GameUi.difficultyColors(question.difficultyQuestions)
            GameUi.styleTag(binding.tvQuestionTag, soft, strong)
        } else {
            binding.tvQuestionTag.text = GameUi.typeLabel(context, question.questionType)
            GameUi.styleTag(binding.tvQuestionTag, R.color.game_teal_soft, R.color.game_teal_strong)
        }
        binding.tvPointsLabel.isVisible = !timed
        binding.tvPointsLabel.text = getString(R.string.quiz_points_label, GameUi.points(question.points))
        binding.btnFlag.isVisible = timed
        binding.btnFlag.text = getString(if (question.localId in ui.flagged) R.string.quiz_flagged else R.string.quiz_flag)
        binding.tvQuestion.text = QuizTextRenderer.render(context, question.questionText)

        // ── Trả lời ──
        val isChoice = question.questionType == QuestionType.MULTIPLE_CHOICE
        binding.layoutOptions.isVisible = isChoice
        binding.layoutTextAnswer.isVisible = !isChoice
        if (isChoice) renderOptions(ui) else renderTextAnswer(ui)

        // ── Phản hồi ngay (Standard / Practice) ──
        renderFeedback(ui)
        binding.btnNext.isVisible = false   // "Câu tiếp theo" cũ ⇒ thay bằng thanh nút dưới giống Exam

        // Chỉ Exam hiện ghi chú (đáp án hiện sau khi nộp); bỏ nhãn "Chấm ngay trên máy" ở Standard / Practice
        binding.tvNote.isVisible = timed
        if (timed) {
            binding.tvNote.setText(R.string.quiz_exam_note)
            binding.tvNote.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_game_info, 0, 0, 0)
        }

        // ── Nút dưới (mọi chế độ) ──
        binding.btnPrev.isEnabled = ui.index > 0
        binding.btnNextQuestion.isEnabled = !ui.isLast
        binding.btnSubmit.isEnabled = !ui.submitting
    }

    private fun renderOptions(ui: QuizPlayUi) {
        val context = requireContext()
        val question = ui.question
        val texts = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
        val picked = ui.currentAnswer?.selectedAnswer?.trim()?.uppercase()
        val correct = QuizGrader.correctLetter(question)

        options().forEachIndexed { i, button ->
            val text = texts[i]
            button.isVisible = !text.isNullOrBlank()
            button.text = QuizTextRenderer.renderOption(context, LETTERS[i], text)
            button.isClickable = !ui.revealed && !ui.submitting

            // Chỉ lộ đáp án đúng khi đã trả lời ở chế độ phản hồi ngay (Exam: chỉ tô lựa chọn đang chọn)
            val style = when {
                ui.revealed && LETTERS[i] == correct -> GameUi.OPTION_CORRECT
                ui.revealed && LETTERS[i] == picked -> GameUi.OPTION_WRONG
                !ui.revealed && LETTERS[i] == picked -> GameUi.OPTION_PICKED
                else -> null
            }
            GameUi.styleOption(button, style)
        }
    }

    private fun renderTextAnswer(ui: QuizPlayUi) {
        val question = ui.question
        if (shownQuestionId != question.localId) {
            shownQuestionId = question.localId
            binding.edtAnswer.setText(ui.currentAnswer?.selectedAnswer.orEmpty())
        }
        binding.tilAnswer.hint = getString(
            if (question.questionType == QuestionType.FILL_BLANK) R.string.quiz_answer_hint_fill else R.string.quiz_answer_hint_short
        )
        binding.tilAnswer.setStartIconDrawable(
            if (question.questionType == QuestionType.FILL_BLANK) R.drawable.ic_game_edit else R.drawable.ic_game_message
        )
        binding.edtAnswer.isEnabled = !ui.revealed && !ui.submitting
        binding.btnCheck.isVisible = !ui.revealed && !ui.isTimed   // Exam: tự lưu khi chuyển câu / nộp bài ⇒ không cần nút "Lưu câu tr
        binding.btnCheck.isEnabled = !ui.submitting
        binding.btnCheck.text = getString(if (ui.isTimed) R.string.quiz_save_answer else R.string.quiz_check_answer)
    }

    private fun renderFeedback(ui: QuizPlayUi) {
        val context = requireContext()
        val answer = ui.currentAnswer
        binding.cardFeedback.isVisible = ui.revealed && answer != null
        if (!ui.revealed || answer == null) return

        val question = ui.question
        val ok = answer.isCorrect
        binding.cardFeedback.setCardBackgroundColor(GameUi.color(context, if (ok) R.color.game_ok_soft else R.color.game_bad_soft))
        binding.imgFeedback.setImageResource(if (ok) R.drawable.ic_game_check else R.drawable.ic_game_close)
        binding.imgFeedback.imageTintList = ColorStateList.valueOf(GameUi.color(context, if (ok) R.color.game_ok else R.color.game_bad))
        binding.tvFeedbackTitle.text = if (ok) getString(R.string.quiz_correct, GameUi.points(answer.pointsEarned)) else getString(R.string.quiz_wrong)

        binding.tvCorrectAnswer.isVisible = !ok
        binding.tvCorrectAnswer.text = QuizTextRenderer.render(context, getString(R.string.quiz_correct_answer, correctAnswerText(question)))
        binding.tvExplanation.isVisible = !question.explanation.isNullOrBlank()
        binding.tvExplanation.text = QuizTextRenderer.render(context, getString(R.string.quiz_explanation, question.explanation.orEmpty()))
        binding.btnRemember.text = getString(if (answer.needRemember) R.string.quiz_remembered else R.string.quiz_remember)
    }

    /** Đáp án đúng để hiển thị: trắc nghiệm "B. nội dung", dạng chữ là đáp án chuẩn. */
    private fun correctAnswerText(question: QuestionEntity): String {
        if (question.questionType != QuestionType.MULTIPLE_CHOICE) return question.correctAnswer
        val letter = QuizGrader.correctLetter(question) ?: return question.correctAnswer
        val text = listOf(question.optionA, question.optionB, question.optionC, question.optionD).getOrNull(LETTERS.indexOf(letter))
        return if (text.isNullOrBlank()) letter else "$letter. $text"
    }

    private fun confirmSubmit(event: QuizPlayEvent.ConfirmSubmit) {
        val ui = (viewModel.uiState.value as? UiState.Success)?.data ?: return
        // Sự kiện có thể còn trong Channel khi bộ đếm đã bắt đầu tự nộp.
        if (_binding == null || ui.submitting || submitConfirmation?.isShowing == true) return
        val draft = if (binding.layoutTextAnswer.isVisible) binding.edtAnswer.text?.toString() else null
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.quiz_submit_confirm_title, event.unanswered))
            .setMessage(
                event.remainingSeconds?.let { getString(R.string.quiz_submit_confirm_desc, GameUi.clock(it)) }
                    ?: getString(R.string.quiz_submit_confirm_desc_untimed)
            )
            .setPositiveButton(R.string.quiz_submit) { _, _ -> viewModel.submit(draftText = draft) }
            .setNegativeButton(R.string.quiz_keep_going, null)
            .create()
        submitConfirmation = dialog
        dialog.setOnDismissListener {
            if (submitConfirmation === dialog) submitConfirmation = null
        }
        dialog.show()
    }

    private fun dismissSubmitConfirmation() {
        val dialog = submitConfirmation
        submitConfirmation = null
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
    }

    /** Bấm 1 số trong popup [ExamNavSheet]: lưu câu đang gõ rồi chuyển câu. */
    fun jumpTo(index: Int) {
        saveDraft()
        viewModel.goTo(index)
    }

    /** Exam: lưu câu dạng chữ đang gõ trước khi rời câu. */
    private fun saveDraft() {
        val b = _binding ?: return
        if (b.layoutTextAnswer.isVisible) viewModel.saveDraft(b.edtAnswer.text?.toString().orEmpty())
    }

    private fun currentIndex(): Int = (viewModel.uiState.value as? UiState.Success)?.data?.index ?: 0

    private fun options(): List<MaterialButton> =
        listOf(binding.btnOptionA, binding.btnOptionB, binding.btnOptionC, binding.btnOptionD)

    /** Exam: ra màn hình chính / tắt màn hình ⇒ lưu câu đang gõ (hệ thống có thể đóng app khi chạy nền). */
    override fun onStop() {
        if ((viewModel.uiState.value as? UiState.Success)?.data?.isTimed == true) saveDraft()
        super.onStop()
    }

    override fun onDestroyView() {
        dismissSubmitConfirmation()
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val LETTERS = listOf("A", "B", "C", "D")
    }
}
