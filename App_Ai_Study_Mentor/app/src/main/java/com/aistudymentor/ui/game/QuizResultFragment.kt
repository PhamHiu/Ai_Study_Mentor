package com.aistudymentor.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.navigation.navOptions
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.databinding.FragmentQuizResultBinding
import com.aistudymentor.databinding.ItemResultSummaryBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.QuizGrader
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.renderState
import com.aistudymentor.utils.showToast
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint

/**
 * [Bước 10 — Fragment] Kết quả màn chơi (F27, F23, F33; prototype "Kết quả & đồng bộ bài làm"). Chủ: C.
 *
 * Bố cục: thẻ điểm gọn → danh sách THẺ từng câu (lọc Tất cả / Sai / Đúng / Đã lưu) → 2 nút ghim đáy.
 * Mỗi thẻ (gọn): nút Lưu ở góc trên phải (thêm vào bộ ôn tập) · nút Xem chi tiết (hoặc bấm cả thẻ)
 * ⇒ thẻ mở rộng tại chỗ, hiện câu trả lời giống màn làm bài; bấm lại ⇒ thu gọn.
 *
 * Giai đoạn 1 (09, Mục 4.2): ẨN trạng thái đồng bộ / "Đồng bộ ngay" và thẻ "Còn X XP lên cấp" (dữ liệu của D).
 * Điểm và XP do máy chấm là kết quả chính thức (không chờ server).
 */
@AndroidEntryPoint
class QuizResultFragment : Fragment(R.layout.fragment_quiz_result) {

    private val viewModel: QuizResultViewModel by viewModels()
    private var _binding: FragmentQuizResultBinding? = null
    private val binding get() = _binding!!

    private enum class Filter { ALL, WRONG, CORRECT, SAVED }

    private var filter = Filter.ALL
    private val adapter = SummaryAdapter(
        onToggleSave = { item -> viewModel.toggleRemember(item.question.localId, item.answer?.needRemember != true) }
    )

    /** Toàn bộ câu (đúng thứ tự đề) — lọc lại tại chỗ khi đổi bộ lọc / Room đổi. */
    private var allItems: List<SummaryItem> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentQuizResultBinding.bind(view)
        filter = savedInstanceState?.getString(STATE_FILTER)?.let { runCatching { Filter.valueOf(it) }.getOrNull() } ?: Filter.ALL
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.rvSummary.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSummary.adapter = adapter
        binding.tvFilterAll.setOnClickListener { setFilter(Filter.ALL) }
        binding.tvFilterWrong.setOnClickListener { setFilter(Filter.WRONG) }
        binding.tvFilterCorrect.setOnClickListener { setFilter(Filter.CORRECT) }
        binding.tvFilterSaved.setOnClickListener { setFilter(Filter.SAVED) }

        collectWhenStarted(viewModel.uiState) { state ->
            renderState(
                state, binding.layoutContent, binding.stateLoading, binding.stateEmpty, binding.stateError,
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

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_FILTER, filter.name)
    }

    private fun render(ui: QuizResultUi) {
        val context = requireContext()
        val detail = ui.detail
        val attempt = detail.attempt
        val game = detail.game

        // Tiêu đề thanh trên: "Kết quả Màn 2"; tên quiz nằm trong khung tổng kết
        val stageName = when (game.gameMode) {
            GameMode.STANDARD -> getString(R.string.result_stage_name, ui.stageIndex + 1)
            GameMode.EXAM -> getString(R.string.game_filter_exam)
            else -> getString(R.string.game_filter_practice)
        }
        binding.toolbar.title = getString(R.string.result_title, stageName)
        binding.toolbar.subtitle = null
        binding.tvQuizName.text = game.topic

        // Tổng kết
        // Điểm tạm ẩn ⇒ hiện số câu đúng / tổng số câu (điểm vẫn lưu trong attempt.score)
        val answers = detail.answers.associateBy { it.questionLocalId }
        val correct = detail.questions.count { answers[it.localId]?.isCorrect == true }
        val totalQuestions = detail.questions.size
        val percent = if (totalQuestions > 0) correct * 100 / totalQuestions else 0
        binding.progressRing.setProgressCompat(percent, false)
        binding.tvPercent.text = "$percent%"
        binding.tvScore.text = "$correct/$totalQuestions"
        binding.tvHeadline.text = getString(
            when {
                percent >= 80 -> R.string.result_great
                percent >= 50 -> R.string.result_good
                else -> R.string.result_try_again
            }
        )

        // Nhãn mức độ (số câu đúng đã hiện trong vòng tròn)
        binding.tvDifficultyTag.text = GameUi.difficultyLabel(context, detail.quiz.difficultyQuizzes)
        val (diffSoft, diffStrong) = GameUi.difficultyColors(detail.quiz.difficultyQuizzes)
        GameUi.styleTag(binding.tvDifficultyTag, diffSoft, diffStrong)

        val rawSeconds = ((attempt.completedAt ?: attempt.startedAt) - attempt.startedAt).coerceAtLeast(0) / 1000
        val durationSeconds = if (detail.quiz.timeLimitMinutes != null) {
            val maxExamSeconds = (detail.quiz.timeLimitMinutes * 60L).coerceAtLeast(60L)
            rawSeconds.coerceAtMost(maxExamSeconds)
        } else {
            val reasonableCapSeconds = (detail.questions.size * 180L).coerceAtLeast(300L)
            if (rawSeconds > 7200L) reasonableCapSeconds else rawSeconds
        }
        binding.tvDurationTag.text = GameUi.formatDuration(durationSeconds)
        GameUi.styleTag(binding.tvDurationTag, R.color.game_surface_2, R.color.game_teal_strong, R.drawable.ic_game_timer)

        binding.layoutXpPending.isVisible = attempt.status == AppConstants.AttemptStatus.DONE && attempt.xpEarned == null
        val xp = attempt.xpEarned ?: 0
        binding.tvXpTag.isVisible = true                                     // luôn hiện, không có XP ⇒ "+0 XP"
        binding.tvXpTag.text = getString(R.string.game_xp_plus, xp)
        GameUi.styleTag(binding.tvXpTag, R.color.game_sun_soft, R.color.game_sun_strong, R.drawable.ic_game_zap)

        // Danh sách tóm tắt từng câu (Exam: đáp án lần đầu được hiện ở đây)
        allItems = detail.questions.mapIndexed { i, q -> SummaryItem(i, q, answers[q.localId]) }
        renderList()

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

    private fun setFilter(value: Filter) {
        if (filter == value) return
        filter = value
        renderList()
        binding.rvSummary.scrollToPosition(0)
    }

    private fun renderList() {
        val wrong = allItems.count { it.answer?.isCorrect != true }
        val saved = allItems.count { it.answer?.needRemember == true }
        renderFilterTag(binding.tvFilterAll, getString(R.string.result_filter_all, allItems.size), filter == Filter.ALL)
        renderFilterTag(binding.tvFilterWrong, getString(R.string.result_filter_wrong, wrong), filter == Filter.WRONG)
        renderFilterTag(binding.tvFilterCorrect, getString(R.string.result_filter_correct, allItems.size - wrong), filter == Filter.CORRECT)
        renderFilterTag(binding.tvFilterSaved, getString(R.string.result_filter_saved, saved), filter == Filter.SAVED)

        val shown = allItems.filter {
            when (filter) {
                Filter.ALL -> true
                Filter.WRONG -> it.answer?.isCorrect != true
                Filter.CORRECT -> it.answer?.isCorrect == true
                Filter.SAVED -> it.answer?.needRemember == true
            }
        }
        adapter.submit(shown)
        binding.tvFilterEmpty.isVisible = shown.isEmpty()
    }

    /** Bộ lọc dùng nhãn bo tròn sẵn có: đang chọn ⇒ nền xanh ngọc chữ trắng; còn lại ⇒ nền nhạt chữ xanh. */
    private fun renderFilterTag(view: TextView, text: String, selected: Boolean) {
        view.text = text
        if (selected) GameUi.styleTag(view, R.color.game_teal, R.color.game_on_teal)
        else GameUi.styleTag(view, R.color.game_surface_2, R.color.game_teal_strong)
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
        binding.rvSummary.adapter = null
        super.onDestroyView()
        _binding = null
    }

    /** 1 câu trong danh sách tóm tắt; [position] = thứ tự trong đề (0 …). */
    private data class SummaryItem(val position: Int, val question: QuestionEntity, val answer: QuizAnswerEntity?)

    private class SummaryAdapter(
        private val onToggleSave: (SummaryItem) -> Unit
    ) : RecyclerView.Adapter<SummaryAdapter.Holder>() {

        var items: List<SummaryItem> = emptyList()
            private set

        /** localId các câu đang mở rộng — giữ nguyên khi đổi bộ lọc / Room cập nhật (vd bấm Lưu). */
        private val expanded = mutableSetOf<Long>()

        fun submit(list: List<SummaryItem>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemResultSummaryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = items[position]
            holder.bind(item, item.question.localId in expanded)
            val toggle = View.OnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return@OnClickListener
                val id = items[pos].question.localId
                if (!expanded.remove(id)) expanded.add(id)
                notifyItemChanged(pos)
            }
            holder.itemView.setOnClickListener(toggle)
            holder.detailButton.setOnClickListener(toggle)
            holder.saveButton.setOnClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) onToggleSave(items[pos])
            }
        }

        class Holder(private val b: ItemResultSummaryBinding) : RecyclerView.ViewHolder(b.root) {
            val detailButton get() = b.btnDetail
            val saveButton get() = b.btnSave

            fun bind(item: SummaryItem, isExpanded: Boolean) {
                val context = b.root.context
                val question = item.question
                val answer = item.answer
                val ok = answer?.isCorrect == true
                val picked = answer?.selectedAnswer?.trim()?.takeIf { it.isNotEmpty() }
                val isChoice = question.questionType == QuestionType.MULTIPLE_CHOICE
                val correctText = if (isChoice) QuizGrader.correctLetter(question) ?: question.correctAnswer else question.correctAnswer
                val pickedText = if (isChoice) picked?.uppercase() else picked

                // Vòng số câu: xanh = đúng, đỏ = sai hoặc bỏ trống
                val (fill, fg) = if (ok) {
                    GameUi.color(context, R.color.game_ok_soft) to GameUi.color(context, R.color.game_ok)
                } else {
                    GameUi.color(context, R.color.game_bad_soft) to GameUi.color(context, R.color.game_bad)
                }
                b.tvNumber.text = (item.position + 1).toString()
                b.tvNumber.backgroundTintList = android.content.res.ColorStateList.valueOf(fill)
                b.tvNumber.setTextColor(fg)

                b.tvQuestion.text = QuizTextRenderer.render(context, question.questionText.replace(WHITESPACE, " "), boldLabels = false)
                // Tóm tắt 2 phần, cách nhau bằng khoảng trắng: phần của người làm (đúng xanh · sai / bỏ trống đỏ) + đáp án đúng (xanh)
                val green = GameUi.color(context, R.color.game_ok)
                val red = GameUi.color(context, R.color.game_bad)
                fun part(text: String, color: Int): CharSequence = android.text.SpannableStringBuilder(
                    QuizTextRenderer.render(context, text.replace(WHITESPACE, " "), boldLabels = false)
                ).apply { setSpan(android.text.style.ForegroundColorSpan(color), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                b.tvSummary.text = android.text.SpannableStringBuilder().apply {
                    when {
                        ok -> append(part(context.getString(R.string.result_summary_you, pickedText.orEmpty()), green))
                            .append("   ").append(part(context.getString(R.string.result_summary_right), green))
                        pickedText != null -> append(part(context.getString(R.string.result_summary_you, pickedText), red))
                            .append("   ").append(part(context.getString(R.string.result_summary_answer, correctText), green))
                        else -> append(part(context.getString(R.string.result_summary_blank), red))
                            .append("   ").append(part(context.getString(R.string.result_summary_answer, correctText), green))
                    }
                }

                // Nút Lưu chỉ có icon bookmark — giống popup chi tiết: chưa lưu viền xám, đã lưu đặc xanh
                val saved = answer?.needRemember == true
                val tint = android.content.res.ColorStateList.valueOf(
                    if (saved) GameUi.color(context, R.color.game_teal_strong)
                    else MaterialColors.getColor(b.btnSave, com.google.android.material.R.attr.colorOnSurfaceVariant)
                )
                b.btnSave.contentDescription = context.getString(if (saved) R.string.result_saved else R.string.result_save)
                b.btnSave.setIconResource(if (saved) R.drawable.ic_chat_bookmark_filled else R.drawable.ic_game_bookmark)
                b.btnSave.iconTint = tint

                // Mở rộng: hiện đủ câu hỏi + câu trả lời; nút đổi "Xem chi tiết" ⇄ "Thu gọn", mũi tên xuống ⇄ lên
                b.tvQuestion.maxLines = if (isExpanded) Int.MAX_VALUE else 2
                b.layoutDetail.isVisible = isExpanded
                b.btnDetail.setText(if (isExpanded) R.string.result_collapse else R.string.result_view_detail)
                b.btnDetail.setIconResource(if (isExpanded) R.drawable.ic_game_collapse else R.drawable.ic_game_expand)
                if (isExpanded) renderDetail(question, answer, ok, picked, isChoice)
            }

            /** Câu trả lời GIỐNG màn làm bài: trắc nghiệm 4 nút A–D (đúng xanh ✓, chọn sai đỏ ✗) / dạng chữ ô trả lời; khung đáp án + giải thích. */
            private fun renderDetail(question: QuestionEntity, answer: QuizAnswerEntity?, ok: Boolean, picked: String?, isChoice: Boolean) {
                val context = b.root.context
                b.layoutOptions.isVisible = isChoice
                b.btnYourAnswer.isVisible = !isChoice
                if (isChoice) {
                    val texts = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
                    val correct = QuizGrader.correctLetter(question)
                    val pickedLetter = picked?.uppercase()
                    listOf(b.btnOptionA, b.btnOptionB, b.btnOptionC, b.btnOptionD).forEachIndexed { i, button ->
                        val letter = LETTERS[i]
                        button.isVisible = !texts[i].isNullOrBlank()
                        button.text = QuizTextRenderer.renderOption(context, letter, texts[i])
                        allowWrap(button)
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
                    b.btnYourAnswer.text = QuizTextRenderer.render(
                        context,
                        picked?.let { context.getString(R.string.result_your_answer, it) } ?: context.getString(R.string.result_no_answer)
                    )
                    allowWrap(b.btnYourAnswer)
                    GameUi.styleOption(b.btnYourAnswer, if (ok) GameUi.OPTION_CORRECT else GameUi.OPTION_WRONG)
                }

                b.cardFeedback.setCardBackgroundColor(GameUi.color(context, if (ok) R.color.game_ok_soft else R.color.game_bad_soft))
                b.imgFeedback.setImageResource(if (ok) R.drawable.ic_game_check else R.drawable.ic_game_close)
                b.imgFeedback.imageTintList = android.content.res.ColorStateList.valueOf(
                    GameUi.color(context, if (ok) R.color.game_ok else R.color.game_bad)
                )
                b.tvFeedbackTitle.text = when {
                    ok -> context.getString(R.string.quiz_correct)
                    picked == null -> context.getString(R.string.result_no_answer)
                    else -> context.getString(R.string.quiz_wrong)
                }
                b.tvCorrectAnswer.isVisible = !ok
                b.tvCorrectAnswer.text = QuizTextRenderer.render(
                    context, context.getString(R.string.quiz_correct_answer, displayAnswer(question, question.correctAnswer))
                )
                b.tvExplanation.isVisible = !question.explanation.isNullOrBlank()
                b.tvExplanation.text = QuizTextRenderer.render(context, context.getString(R.string.quiz_explanation, question.explanation.orEmpty()))
            }

            /** Lựa chọn dài tự xuống dòng (style Widget.Game.Option mặc định 1 dòng ⇒ bị cắt "…"). */
            private fun allowWrap(button: com.google.android.material.button.MaterialButton) {
                button.isSingleLine = false
                button.setHorizontallyScrolling(false)
                button.maxLines = 8
                button.ellipsize = null
            }

            /** Trắc nghiệm hiện "B. nội dung lựa chọn"; dạng chữ giữ nguyên. */
            private fun displayAnswer(question: QuestionEntity, value: String): String {
                if (question.questionType != QuestionType.MULTIPLE_CHOICE) return value
                val letter = value.trim().uppercase()
                val options = listOf(question.optionA, question.optionB, question.optionC, question.optionD)
                val text = options.getOrNull(LETTERS.indexOf(letter))
                return if (text.isNullOrBlank()) value else "$letter. $text"
            }
        }
    }

    companion object {
        private const val STATE_FILTER = "result_filter"
        private val WHITESPACE = Regex("\\s+")
        private val LETTERS = listOf("A", "B", "C", "D")
    }
}
