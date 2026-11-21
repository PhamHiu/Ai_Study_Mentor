package com.aistudymentor.ui.game

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.game.CreateGameRequestDto
import com.aistudymentor.databinding.DialogCreateGameBinding
import com.aistudymentor.usecase.game.GameSettings
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppConstants.Difficulty
import com.aistudymentor.utils.AppConstants.GameMode
import com.aistudymentor.utils.AppConstants.QuestionType
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint

/**
 * Popup "Tạo trò chơi mới" (F21, F22, F24–F26; prototype "Popup tạo trò chơi"). Chủ: C.
 * Dùng chung [GameListViewModel] với màn danh sách (06, Mục 7.1); tạo xong thì màn danh sách điều hướng.
 */
@AndroidEntryPoint
class CreateGameDialog : BottomSheetDialogFragment() {

    private val viewModel: GameListViewModel by viewModels(ownerProducer = { requireParentFragment() })
    private var _binding: DialogCreateGameBinding? = null
    private val binding get() = _binding!!

    /** Đang vẽ lại chip theo state ⇒ bỏ qua sự kiện chọn chip do code gây ra. */
    private var rendering = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = DialogCreateGameBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }

        if (savedInstanceState == null) {
            arguments?.getString(AppConstants.NavArgs.SUGGESTED_GAME_TOPIC)?.takeIf { it.isNotBlank() }?.let {
                binding.edtTopic.setText(it)
            }
        }
        binding.btnClose.setOnClickListener { dismiss() }
        binding.cardStandard.setOnClickListener { viewModel.setMode(GameMode.STANDARD) }
        binding.cardExam.setOnClickListener { viewModel.setMode(GameMode.EXAM) }
        binding.chipGroupType.setOnCheckedStateChangeListener { _, ids ->
            if (rendering) return@setOnCheckedStateChangeListener
            when (ids.firstOrNull()) {
                R.id.chipMixed -> viewModel.setQuestionType(CreateGameRequestDto.TYPE_MIXED)
                R.id.chipMultipleChoice -> viewModel.setQuestionType(QuestionType.MULTIPLE_CHOICE)
                R.id.chipFillBlank -> viewModel.setQuestionType(QuestionType.FILL_BLANK)
                R.id.chipShortAnswer -> viewModel.setQuestionType(QuestionType.SHORT_ANSWER)
            }
        }
        binding.btnCountMinus.setOnClickListener { viewModel.changeCount(-1) }
        binding.btnCountPlus.setOnClickListener { viewModel.changeCount(+1) }
        binding.btnMinutesMinus.setOnClickListener { viewModel.changeMinutes(-1) }
        binding.btnMinutesPlus.setOnClickListener { viewModel.changeMinutes(+1) }

        binding.edtCount.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            val num = text?.toString()?.toIntOrNull() ?: return@doAfterTextChanged
            if (num > 0) viewModel.setCount(num)
        }
        binding.edtCount.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && binding.edtCount.text.isNullOrBlank()) {
                viewModel.setCount(1)
            }
        }

        binding.edtMinutes.doAfterTextChanged { text ->
            if (rendering) return@doAfterTextChanged
            val num = text?.toString()?.toIntOrNull() ?: return@doAfterTextChanged
            if (num > 0) viewModel.setMinutes(num)
        }
        binding.edtMinutes.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus && binding.edtMinutes.text.isNullOrBlank()) {
                viewModel.setMinutes(1)
            }
        }

        binding.edtTopic.doAfterTextChanged { viewModel.clearCreateError() }

        binding.btnCreateGame.setOnClickListener {
            viewModel.create(binding.edtTopic.text?.toString().orEmpty())
        }

        collectWhenStarted(viewModel.form) { renderForm(it) }
        collectWhenStarted(viewModel.settings) { renderSettings(it) }
        collectWhenStarted(viewModel.isOnline) { renderCreateButton() }
        collectWhenStarted(viewModel.createState) { state ->
            val loading = state is UiState.Loading
            renderCreateButton()
            binding.layoutCreating.isVisible = loading
            isCancelable = !loading                            // đang tạo thì không cho đóng giữa chừng
            binding.tvError.isVisible = state is UiState.Error
            binding.tvError.text = (state as? UiState.Error)?.message
            if (state is UiState.Success) dismiss()            // màn danh sách tự mở game vừa tạo
        }
    }

    private fun renderForm(form: CreateGameForm) {
        rendering = true
        val exam = form.mode == GameMode.EXAM
        binding.cardStandard.isChecked = !exam
        binding.cardExam.isChecked = exam
        binding.cardStandard.strokeColor = GameUi.color(requireContext(), if (!exam) R.color.game_teal else R.color.game_line)
        binding.cardExam.strokeColor = GameUi.color(requireContext(), if (exam) R.color.game_teal else R.color.game_line)

        binding.chipMixed.isVisible = exam                     // "Trộn" chỉ có ở Exam
        binding.chipGroupType.check(
            when (form.questionType) {
                CreateGameRequestDto.TYPE_MIXED -> R.id.chipMixed
                QuestionType.FILL_BLANK -> R.id.chipFillBlank
                QuestionType.SHORT_ANSWER -> R.id.chipShortAnswer
                else -> R.id.chipMultipleChoice
            }
        )
        binding.layoutExam.isVisible = exam
        binding.cardStandardInfo.isVisible = !exam

        val countStr = form.questionCount.toString()
        if (binding.edtCount.text?.toString() != countStr) {
            binding.edtCount.setText(countStr)
            binding.edtCount.setSelection(countStr.length)
        }
        val minStr = form.minutes.toString()
        if (binding.edtMinutes.text?.toString() != minStr) {
            binding.edtMinutes.setText(minStr)
            binding.edtMinutes.setSelection(minStr.length)
        }
        rendering = false
    }

    /**
     * Nút "Tạo trò chơi": mất mạng ⇒ khóa nút và đổi chữ thành "Cần kết nối mạng để tạo game" (prototype);
     * đang tạo ⇒ khóa nút để không bấm 2 lần.
     */
    private fun renderCreateButton() {
        val context = requireContext()
        val online = viewModel.isOnline.value
        val loading = viewModel.createState.value is UiState.Loading
        val background = if (online) R.color.game_coral else R.color.game_surface_2
        val foreground = ColorStateList.valueOf(GameUi.color(context, if (online) R.color.game_on_coral else R.color.game_teal_strong))
        binding.btnCreateGame.apply {
            isEnabled = online && !loading
            setText(if (online) R.string.game_create_button else R.string.game_create_offline)
            setIconResource(if (online) R.drawable.ic_game_spark else R.drawable.ic_game_wifi_off)
            backgroundTintList = ColorStateList.valueOf(GameUi.color(context, background))
            setTextColor(foreground)
            iconTint = foreground
        }
        binding.tvCreateNote.isVisible = online
    }

    /** Chữ phụ thuộc cấu hình: số câu tối đa, XP từng màn. */
    private fun renderSettings(settings: GameSettings?) {
        val max = settings?.maxQuestions ?: AppConstants.Defaults.MAX_QUESTIONS
        val rewards = settings?.stageRewards ?: AppConstants.Defaults.STAGE_REWARD
        binding.tvExamDesc.text = getString(R.string.game_mode_exam_desc, max)
        binding.tvExamXp.text = getString(R.string.game_exam_info_xp, rewards.getOrElse(3) { 0 })

        binding.layoutStageRows.removeAllViews()
        listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD).forEachIndexed { i, difficulty ->
            binding.layoutStageRows.addView(stageRow(i, difficulty, rewards.getOrElse(i) { 0 }))
        }
    }

    /** 1 dòng "Màn 1 · Dễ | 10 câu · 10 đ/câu | 100 đ | +20 XP". */
    private fun stageRow(index: Int, difficulty: String, xp: Int): View {
        val context = requireContext()
        val pointsPerQuestion = (index + 1) * 10
        val density = resources.displayMetrics.density
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, if (index == 0) 0 else (8 * density).toInt(), 0, 0)
        }
        val (bg, fg) = GameUi.difficultyColors(difficulty)
        val tag = TextView(context, null, 0, R.style.Widget_Game_Tag).apply {
            text = getString(R.string.game_stage_row_label, index + 1, GameUi.difficultyLabel(context, difficulty))
            width = (118 * density).toInt()
            gravity = Gravity.CENTER
        }
        GameUi.styleTag(tag, bg, fg)
        row.addView(tag)
        row.addView(smallText(getString(R.string.game_stage_row_desc, pointsPerQuestion), weight = 1f, start = 10))
        row.addView(smallText(getString(R.string.game_stage_row_points, pointsPerQuestion * 10), bold = true, start = 6))
        row.addView(
            smallText(getString(R.string.game_xp_plus, xp), bold = true, start = 8).apply {
                setTextColor(GameUi.color(context, R.color.game_sun_strong))
            }
        )
        return row
    }

    private fun smallText(value: String, weight: Float = 0f, bold: Boolean = false, start: Int = 0): TextView {
        val density = resources.displayMetrics.density
        return TextView(requireContext()).apply {
            text = value
            textSize = 12f
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD) else alpha = 0.75f
            layoutParams = LinearLayout.LayoutParams(
                if (weight > 0f) 0 else ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                weight
            ).apply { marginStart = (start * density).toInt() }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "CreateGameDialog"
    }
}
