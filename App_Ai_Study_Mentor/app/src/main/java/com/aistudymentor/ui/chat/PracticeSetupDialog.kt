package com.aistudymentor.ui.chat

import android.graphics.Color
import com.aistudymentor.utils.Pal
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.aistudymentor.R
import com.aistudymentor.databinding.DialogPracticeSetupBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.DifficultyStyle
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * BottomSheet cấu hình tạo bài luyện tập từ hội thoại (`11 · Tạo luyện tập từ hội thoại` — `#m-practice-sheet` trong `prototype/index.html`; Chủ: B).
 *
 * - Chủ đề TỰ ĐIỀN từ hội thoại nhưng người dùng xóa / sửa được theo ý muốn.
 * - Số câu và tổng điểm của từng độ khó cập nhật NGAY khi đổi số câu hoặc độ khó.
 *
 * Chỉ hiển thị + trả lựa chọn qua [onStartPractice]; việc tạo câu hỏi do `ChatViewModel` làm (luật A1).
 */
class PracticeSetupDialog : BottomSheetDialogFragment() {

    private var _binding: DialogPracticeSetupBinding? = null
    private val binding get() = _binding!!

    private var selectedCount = DEFAULT_COUNT
    private val selectedDifficulties = linkedSetOf(AppConstants.Difficulty.MEDIUM)
    private val selectedTypes = mutableSetOf(AppConstants.QuestionType.MULTIPLE_CHOICE)

    /** Bấm "Tạo câu luyện tập": số câu · độ khó (nối bằng dấu phẩy) · loại câu hỏi · chủ đề người dùng chốt. */
    var onStartPractice: ((questionCount: Int, difficulty: String, questionTypes: List<String>, topic: String, focus: String?) -> Unit)? = null

    /** Nạp chip trọng tâm do AI rút từ hội thoại (chạy nền khi mở hộp; lỗi / offline ⇒ rỗng, vẫn dùng được ô gõ tay). */
    var focusLoader: (suspend () -> List<String>)? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = DialogPracticeSetupBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Chủ đề: tự điền từ hội thoại, sửa được
        val rawTopic = arguments?.getString(ARG_TOPIC).orEmpty().trim()
        if (savedInstanceState == null && rawTopic !in PLACEHOLDER_TOPICS) {
            binding.edtPracticeTopic.setText(rawTopic)
            binding.edtPracticeTopic.setSelection(binding.edtPracticeTopic.text?.length ?: 0)
        }
        binding.btnClearTopic.isVisible = !binding.edtPracticeTopic.text.isNullOrBlank()
        binding.edtPracticeTopic.doAfterTextChanged { text ->
            binding.btnClearTopic.isVisible = !text.isNullOrBlank()
            if (!text.isNullOrBlank()) binding.tvTopicError.isVisible = false
        }
        binding.btnClearTopic.setOnClickListener {
            binding.edtPracticeTopic.text?.clear()
            binding.edtPracticeTopic.requestFocus()
        }

        loadFocusChips()

        // Stepper - / + (1..20)
        binding.btnDecreaseCount.setOnClickListener { changeCount(-1) }
        binding.btnIncreaseCount.setOnClickListener { changeCount(+1) }

        // Độ khó (cho phép chọn nhiều độ khó cùng lúc, mặc định Trung bình)
        binding.btnDiffEasy.setOnClickListener { toggleDifficulty(AppConstants.Difficulty.EASY) }
        binding.btnDiffMedium.setOnClickListener { toggleDifficulty(AppConstants.Difficulty.MEDIUM) }
        binding.btnDiffHard.setOnClickListener { toggleDifficulty(AppConstants.Difficulty.HARD) }

        // Loại câu hỏi (3 chips tương tác)
        updateQuestionTypeChips()
        binding.chipTypeMcq.setOnClickListener { toggleQuestionType(AppConstants.QuestionType.MULTIPLE_CHOICE) }
        binding.chipTypeFill.setOnClickListener { toggleQuestionType(AppConstants.QuestionType.FILL_BLANK) }
        binding.chipTypeShort.setOnClickListener { toggleQuestionType(AppConstants.QuestionType.SHORT_ANSWER) }

        refreshSummary(animate = false)

        // Nút Tạo câu luyện tập
        binding.btnStartPractice.setOnClickListener {
            val topic = binding.edtPracticeTopic.text?.toString()?.trim().orEmpty()
            if (topic.isBlank()) {
                binding.tvTopicError.isVisible = true
                binding.layoutTopicBox.animate().translationX(12f).setDuration(50).withEndAction {
                    binding.layoutTopicBox.animate().translationX(0f).setDuration(120)
                        .setInterpolator(OvershootInterpolator(4f)).start()
                }.start()
                return@setOnClickListener
            }
            dismissAllowingStateLoss()
            val focus = binding.edtPracticeFocus.text?.toString()?.trim()?.takeIf { it.isNotBlank() }
            onStartPractice?.invoke(selectedCount, selectedDifficulties.joinToString(","), selectedTypes.toList(), topic, focus)
        }

        binding.btnCancelPractice.setOnClickListener {
            dismissAllowingStateLoss()
        }
    }

    private fun changeCount(delta: Int) {
        val next = (selectedCount + delta).coerceIn(MIN_COUNT, MAX_COUNT)
        if (next == selectedCount) return
        selectedCount = next
        refreshSummary(animate = true)
    }

    private fun toggleDifficulty(diff: String) {
        if (selectedDifficulties.contains(diff)) {
            if (selectedDifficulties.size > 1) selectedDifficulties.remove(diff)
        } else {
            selectedDifficulties.add(diff)
        }
        refreshSummary(animate = true)
    }

    /**
     * Cập nhật số câu, điểm từng độ khó, tổng điểm, XP và nút tạo.
     * Số câu chia đều cho các độ khó đã chọn theo thứ tự Dễ → Trung bình → Khó (khớp cách AiRepositoryImpl gán độ khó).
     */
    private fun refreshSummary(animate: Boolean) {
        val split = splitCountByDifficulty(selectedCount, selectedDifficulties)
        val totalPoints = split.entries.sumOf { (diff, n) -> n * pointsOf(diff) }

        bindDifficultyBox(AppConstants.Difficulty.EASY, binding.btnDiffEasy, binding.tvDiffEasyTitle, binding.tvDiffEasySub, split, animate)
        bindDifficultyBox(AppConstants.Difficulty.MEDIUM, binding.btnDiffMedium, binding.tvDiffMediumTitle, binding.tvDiffMediumSub, split, animate)
        bindDifficultyBox(AppConstants.Difficulty.HARD, binding.btnDiffHard, binding.tvDiffHardTitle, binding.tvDiffHardSub, split, animate)

        binding.tvCountDisplay.text = "$selectedCount câu"
        if (animate) bump(binding.tvCountDisplay)

        val maxXp = selectedCount * AppConstants.Xp.PRACTICE_PER_CORRECT
        binding.tvPracticeXpHint.text = "Tổng $totalPoints điểm · +${AppConstants.Xp.PRACTICE_PER_CORRECT} XP mỗi câu đúng lần đầu (tối đa $maxXp XP)"
        binding.btnStartPractice.text = "Tạo $selectedCount câu luyện tập"
        binding.btnDecreaseCount.alpha = if (selectedCount > MIN_COUNT) 1f else 0.4f
        binding.btnIncreaseCount.alpha = if (selectedCount < MAX_COUNT) 1f else 0.4f
    }

    /** Chip "Bạn muốn luyện gì?": chạm chip ⇒ điền vào ô trọng tâm (chạm lại ⇒ bỏ chọn); vẫn tự gõ được. */
    private fun loadFocusChips() {
        val loader = focusLoader ?: return
        binding.tvFocusLoading.isVisible = true
        viewLifecycleOwner.lifecycleScope.launch {
            val items = runCatching { loader() }.getOrDefault(emptyList())
            val b = _binding ?: return@launch
            b.tvFocusLoading.isVisible = false
            if (items.isEmpty()) return@launch
            b.scrollFocusChips.isVisible = true
            val d = resources.displayMetrics.density
            items.forEach { label ->
                val chip = TextView(requireContext()).apply {
                    text = label
                    setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
                    setTextColor(Pal.INK)
                    setBackgroundResource(R.drawable.bg_chat_quick_chip)
                    setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = (8 * d).toInt() }
                    setOnClickListener {
                        val current = b.edtPracticeFocus.text?.toString()?.trim().orEmpty()
                        b.edtPracticeFocus.setText(if (current == label) "" else label)
                        b.edtPracticeFocus.setSelection(b.edtPracticeFocus.text?.length ?: 0)
                    }
                }
                b.layoutFocusChips.addView(chip)
            }
        }
    }

    private fun bindDifficultyBox(
        diff: String,
        box: View,
        title: TextView,
        sub: TextView,
        split: Map<String, Int>,
        animate: Boolean
    ) {
        val selected = diff in selectedDifficulties
        // Dễ = xanh · Trung bình = vàng · Khó = đỏ khi được chọn (xem DifficultyStyle).
        val palette = DifficultyStyle.paletteFor(diff)
        val density = resources.displayMetrics.density
        box.background = DifficultyStyle.background(diff, density, 16f, selected)
        title.setTextColor(if (selected) palette.text else com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.ink))

        val perQuestion = pointsOf(diff)
        val newText = if (selected) {
            val n = split[diff] ?: 0
            "$n câu · ${n * perQuestion} đ"
        } else {
            "$perQuestion đ/câu"
        }
        if (sub.text.toString() != newText) {
            sub.text = newText
            if (animate && selected) bump(sub)
        }
        sub.setTextColor(if (selected) palette.text else com.aistudymentor.utils.ThemeColors.getColor(requireContext(), com.aistudymentor.R.color.ink_2))
    }

    /** Hiệu ứng "nảy" nhẹ khi con số thay đổi. */
    private fun bump(view: View) {
        view.animate().cancel()
        view.scaleX = 1.18f
        view.scaleY = 1.18f
        view.animate().scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(OvershootInterpolator(3f)).start()
    }

    private fun toggleQuestionType(type: String) {
        if (selectedTypes.contains(type)) {
            if (selectedTypes.size > 1) selectedTypes.remove(type)
        } else {
            selectedTypes.add(type)
        }
        updateQuestionTypeChips()
    }

    private fun updateQuestionTypeChips() {
        val mcqOn = selectedTypes.contains(AppConstants.QuestionType.MULTIPLE_CHOICE)
        binding.chipTypeMcq.setBackgroundResource(
            if (mcqOn) R.drawable.bg_chat_chip_selected else R.drawable.bg_chat_chip_unselected
        )
        binding.chipTypeMcq.setTextColor(Color.parseColor(if (mcqOn) "#0B7A70" else "#47645F"))

        val fillOn = selectedTypes.contains(AppConstants.QuestionType.FILL_BLANK)
        binding.chipTypeFill.setBackgroundResource(
            if (fillOn) R.drawable.bg_chat_chip_selected else R.drawable.bg_chat_chip_unselected
        )
        binding.chipTypeFill.setTextColor(Color.parseColor(if (fillOn) "#0B7A70" else "#47645F"))

        val shortOn = selectedTypes.contains(AppConstants.QuestionType.SHORT_ANSWER)
        binding.chipTypeShort.setBackgroundResource(
            if (shortOn) R.drawable.bg_chat_chip_selected else R.drawable.bg_chat_chip_unselected
        )
        binding.chipTypeShort.setTextColor(Color.parseColor(if (shortOn) "#0B7A70" else "#47645F"))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "PracticeSetupDialog"
        private const val ARG_TOPIC = "arg_topic"
        private const val ARG_SUBJECT = "arg_subject"
        private const val DEFAULT_COUNT = 10
        private const val MIN_COUNT = 1
        private const val MAX_COUNT = AppConstants.Defaults.MAX_QUESTIONS

        /** Tiêu đề mặc định của hội thoại — không phải chủ đề thật nên không tự điền. */
        private val PLACEHOLDER_TOPICS = setOf("", "Câu hỏi mới", "Hội thoại mới", "Câu hỏi từ ảnh/PDF")

        /** Điểm mỗi câu theo độ khó (06, Mục 6.1 — bảng `questions.points`: EASY 10 · MEDIUM 20 · HARD 30). */
        fun pointsOf(difficulty: String): Int = when (difficulty) {
            AppConstants.Difficulty.HARD -> 30
            AppConstants.Difficulty.MEDIUM -> 20
            else -> 10
        }

        /** Chia [count] câu đều cho các độ khó đã chọn; câu dư dồn cho độ khó đứng trước (Dễ → TB → Khó). */
        fun splitCountByDifficulty(count: Int, difficulties: Set<String>): Map<String, Int> {
            val ordered = listOf(AppConstants.Difficulty.EASY, AppConstants.Difficulty.MEDIUM, AppConstants.Difficulty.HARD)
                .filter { it in difficulties }
            if (ordered.isEmpty()) return emptyMap()
            val base = count / ordered.size
            val remainder = count % ordered.size
            return ordered.mapIndexed { i, d -> d to (base + if (i < remainder) 1 else 0) }.toMap()
        }

        fun newInstance(topic: String?, subject: String?): PracticeSetupDialog =
            PracticeSetupDialog().apply {
                arguments = bundleOf(
                    ARG_TOPIC to topic.orEmpty(),
                    ARG_SUBJECT to subject.orEmpty()
                )
            }
    }
}
