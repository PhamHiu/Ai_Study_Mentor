package com.aistudymentor.ui.game

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.databinding.DialogResultAnswersBinding
import com.aistudymentor.databinding.ItemResultAnswerBinding
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.QuizGrader
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint

/**
 * Popup "Xem lại câu trả lời" của màn Kết quả (F27, F23). Chủ: C.
 * Dùng chung [QuizResultViewModel] với [QuizResultFragment] ⇒ bấm "Lưu" (cần ghi nhớ) thì Room đổi, popup tự cập nhật.
 *
 * Mỗi câu tô màu GIỐNG màn làm bài ([GameUi.styleOption]):
 * - trắc nghiệm: 4 nút A–D — đáp án đúng xanh ✓, lựa chọn sai của người làm đỏ ✗;
 * - dạng chữ: ô câu trả lời của người làm — đúng xanh ✓, sai đỏ ✗ (bỏ trống ⇒ "Chưa trả lời");
 * - thẻ giải thích: xanh nếu người làm đúng, đỏ nếu sai / bỏ trống.
 */
@AndroidEntryPoint
class ResultAnswersSheet : BottomSheetDialogFragment() {

    private val viewModel: QuizResultViewModel by viewModels(ownerProducer = { requireParentFragment() })
    private var _binding: DialogResultAnswersBinding? = null
    private val binding get() = _binding!!

    /** Thẻ đã vẽ, theo thứ tự câu ⇒ Room đổi (bật "Cần ghi nhớ") thì vẽ lại tại chỗ, không nhảy về đầu danh sách. */
    private val rows = mutableListOf<ItemResultAnswerBinding>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogResultAnswersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
        binding.btnClose.setOnClickListener { dismiss() }

        collectWhenStarted(viewModel.uiState) { state ->
            if (state is UiState.Success) render(state.data.detail.questions, state.data.detail.answers)
        }
    }

    private fun render(questions: List<QuestionEntity>, answerList: List<QuizAnswerEntity>) {
        val answers = answerList.associateBy { it.questionLocalId }
        if (rows.size != questions.size) {
            rows.clear()
            binding.layoutAnswers.removeAllViews()
            questions.forEach { _ ->
                val row = ItemResultAnswerBinding.inflate(layoutInflater, binding.layoutAnswers, false)
                rows += row
                binding.layoutAnswers.addView(row.root)
            }
        }
        questions.forEachIndexed { i, question ->
            val row = rows[i]
            val answer = answers[question.localId]
            renderRow(row, i, question, answer)
            val saved = answer?.needRemember == true
            renderSaveButton(row, saved)
            row.btnSave.setOnClickListener { viewModel.toggleRemember(question.localId, !saved) }
        }
    }

    private fun renderRow(row: ItemResultAnswerBinding, index: Int, question: QuestionEntity, answer: QuizAnswerEntity?) {
        val context = requireContext()
        val ok = answer?.isCorrect == true
        val picked = answer?.selectedAnswer?.trim()?.takeIf { it.isNotEmpty() }

        row.tvLine.text = getString(R.string.result_answer_line, index + 1, if (ok) "+${GameUi.points(answer?.pointsEarned ?: 0.0)}" else "0")
        row.tvLine.setTextColor(GameUi.color(context, if (ok) R.color.game_ok else R.color.game_bad))
        row.tvQuestion.text = QuizTextRenderer.render(context, question.questionText)

        val isChoice = question.questionType == QuestionType.MULTIPLE_CHOICE
        row.layoutOptions.isVisible = isChoice
        row.btnYourAnswer.isVisible = !isChoice
        if (isChoice) {
            val texts = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
            val correct = QuizGrader.correctLetter(question)
            val pickedLetter = picked?.uppercase()
            listOf(row.btnOptionA, row.btnOptionB, row.btnOptionC, row.btnOptionD).forEachIndexed { i, button ->
                val letter = LETTERS[i]
                button.isVisible = !texts[i].isNullOrBlank()
                button.text = QuizTextRenderer.renderOption(context, letter, texts[i])
                GameUi.styleOption(
                    button,
                    when (letter) {
                        correct -> GameUi.OPTION_CORRECT
                        pickedLetter -> GameUi.OPTION_WRONG
                        else -> null
                    }
                )
            }
        } else {
            row.btnYourAnswer.text = QuizTextRenderer.render(
                context,
                picked?.let { getString(R.string.result_your_answer, it) } ?: getString(R.string.result_no_answer)
            )
            GameUi.styleOption(row.btnYourAnswer, if (ok) GameUi.OPTION_CORRECT else GameUi.OPTION_WRONG)
        }

        // Thẻ phản hồi: giống renderFeedback ở màn làm bài
        row.cardFeedback.setCardBackgroundColor(GameUi.color(context, if (ok) R.color.game_ok_soft else R.color.game_bad_soft))
        row.imgFeedback.setImageResource(if (ok) R.drawable.ic_game_check else R.drawable.ic_game_close)
        row.imgFeedback.imageTintList = ColorStateList.valueOf(GameUi.color(context, if (ok) R.color.game_ok else R.color.game_bad))
        row.tvFeedbackTitle.text = when {
            ok -> getString(R.string.quiz_correct, GameUi.points(answer?.pointsEarned ?: 0.0))
            picked == null -> getString(R.string.result_no_answer)
            else -> getString(R.string.quiz_wrong)
        }
        row.tvCorrectAnswer.isVisible = !ok
        row.tvCorrectAnswer.text = QuizTextRenderer.render(context, getString(R.string.quiz_correct_answer, displayAnswer(question, question.correctAnswer)))
        row.tvExplanation.isVisible = !question.explanation.isNullOrBlank()
        row.tvExplanation.text = QuizTextRenderer.render(context, getString(R.string.quiz_explanation, question.explanation.orEmpty()))
    }

    /** Nút Lưu kiểu bookmark: chưa lưu ⇒ viền + chữ "Lưu" màu xám; đã lưu ⇒ bookmark đặc + "Đã lưu" màu xanh. */
    private fun renderSaveButton(row: ItemResultAnswerBinding, saved: Boolean) {
        val context = requireContext()
        val tint = ColorStateList.valueOf(
            if (saved) GameUi.color(context, R.color.game_teal_strong)
            else MaterialColors.getColor(row.btnSave, com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
        row.btnSave.setText(if (saved) R.string.result_saved else R.string.result_save)
        row.btnSave.setIconResource(if (saved) R.drawable.ic_chat_bookmark_filled else R.drawable.ic_game_bookmark)
        row.btnSave.iconTint = tint
        row.btnSave.setTextColor(tint)
    }

    /** Trắc nghiệm hiện "B. nội dung lựa chọn"; dạng chữ giữ nguyên. */
    private fun displayAnswer(question: QuestionEntity, value: String): String {
        if (question.questionType != QuestionType.MULTIPLE_CHOICE) return value
        val letter = value.trim().uppercase()
        val options = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
        val text = options.getOrNull(LETTERS.indexOf(letter))
        return if (text.isNullOrBlank()) value else "$letter. $text"
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rows.clear()
        _binding = null
    }

    companion object {
        const val TAG = "ResultAnswersSheet"
        private val LETTERS = listOf("A", "B", "C", "D")
    }
}
