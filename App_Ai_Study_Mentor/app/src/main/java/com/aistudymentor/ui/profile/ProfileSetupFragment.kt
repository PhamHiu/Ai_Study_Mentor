package com.aistudymentor.ui.profile

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentProfileSetupBinding
import com.aistudymentor.databinding.ItemAuLevelOptionBinding
import com.aistudymentor.ui.auth.AuthBackgroundLayouts
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint

/**
 * Màn Thiết lập hồ sơ (F03–F05 — prototype v4.3 m-setup): wizard 3 bước (cấp học · môn · phong cách).
 * Chỉ hiển thị + chuyển thao tác cho [ProfileSetupViewModel]; mã gửi đi lưu ở `tag` của từng lựa chọn.
 * Mở từ tab Hồ sơ (có màn trước) ⇒ điền sẵn, bấm chấm tiến độ để nhảy bước; lưu xong quay lại.
 */
@AndroidEntryPoint
class ProfileSetupFragment : Fragment(R.layout.fragment_profile_setup) {

    private val viewModel: ProfileSetupViewModel by viewModels()
    private var _binding: FragmentProfileSetupBinding? = null
    private val binding get() = _binding!!
    private val levelViews = mutableMapOf<String, ItemAuLevelOptionBinding>()

    /** Back hệ thống ở bước 2–3 ⇒ lùi 1 bước; ở bước 1 ⇒ hành vi mặc định. */
    private val backToPrevStep = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { viewModel.prev() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileSetupBinding.bind(view)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToPrevStep)

        addLevelOptions()
        addSubjectChips()
        binding.levelOptions.isEnabled = false
        levelViews.values.forEach { it.root.isEnabled = false }
        styleButtons.forEach { (code, v) -> v().setOnClickListener { viewModel.selectStyle(code) } }
        listOf(binding.dot0, binding.dot1, binding.dot2).forEachIndexed { i, dot -> dot.setOnClickListener { viewModel.goTo(i) } }

        binding.btnBack.setOnClickListener { if (!viewModel.prev()) findNavController().navigateUp() }
        binding.btnSave.setOnClickListener {
            when {
                viewModel.loadState.value == ProfileSetupViewModel.LoadState.FAILED -> viewModel.retryLoad()
                viewModel.step.value < ProfileSetupViewModel.LAST_STEP -> viewModel.next()
                else -> viewModel.finish()
            }
        }

        collectWhenStarted(viewModel.loadState) { state ->
            val ready = state == ProfileSetupViewModel.LoadState.READY
            binding.levelOptions.isEnabled = ready
            levelViews.values.forEach { it.root.isEnabled = ready }
            renderStep(viewModel.step.value)
            renderStatus()
        }
        collectWhenStarted(viewModel.form) { renderForm(it) }
        collectWhenStarted(viewModel.step) { renderStep(it) }
        collectWhenStarted(viewModel.uiState) { state ->
            renderStatus()
            // Mở từ tab Hồ sơ (có màn trước) ⇒ lưu xong quay lại. Lần đầu: MainViewModel tự chuyển sang Home.
            if (state is UiState.Success && findNavController().previousBackStackEntry != null) findNavController().navigateUp()
        }
    }

    private fun addLevelOptions() {
        if (binding.levelOptions.childCount > 0) return
        levelTexts.forEach { (code, texts) ->
            val item = ItemAuLevelOptionBinding.inflate(LayoutInflater.from(requireContext()), binding.levelOptions, true)
            item.tvTitle.setText(texts.first)
            item.tvDesc.setText(texts.second)
            item.root.tag = code
            item.root.setOnClickListener { viewModel.selectLevel(code) }
            levelViews[code] = item
        }
    }

    private fun addSubjectChips() {
        if (binding.chipGroupSubjects.childCount > 0) return
        AppConstants.Subject.ALL.forEach { code ->
            binding.chipGroupSubjects.addView(Chip(requireContext(), null, 0).apply {
                setChipStyle()
                text = getString(subjectLabels.getValue(code))
                tag = code
                isCheckable = true
                id = View.generateViewId()
                setOnClickListener { viewModel.toggleSubject(code) }
            })
        }
    }

    private fun Chip.setChipStyle() {
        setChipDrawable(com.google.android.material.chip.ChipDrawable.createFromAttributes(
            context, null, 0, R.style.Widget_App_Auth_Chip))
        setTextAppearance(R.style.TextAppearance_App_Auth_Chip)     // 16sp, Be Vietnam Pro 600
        setTextColor(ContextCompat.getColorStateList(context, R.color.au_chip_text))
    }

    private fun renderForm(form: ProfileSetupViewModel.Form) {
        levelViews.forEach { (code, item) ->
            val selected = code == form.level
            item.root.isSelected = selected
            item.imgIcon.isSelected = selected
            item.tvTitle.isSelected = selected
            item.imgCheck.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }
        for (i in 0 until binding.chipGroupSubjects.childCount) {
            (binding.chipGroupSubjects.getChildAt(i) as? Chip)?.let { it.isChecked = it.tag in form.subjects }
        }
        binding.tvSubjectCount.text = getString(R.string.au_setup_subject_count, form.subjects.size)

        styleButtons.forEach { (code, v) -> v().isSelected = code == form.style }
        binding.tvStyleDesc.setText(styleTexts[form.style]?.first ?: R.string.au_style_none_desc)
        binding.groupPreview.isVisible = form.style != null
        styleTexts[form.style]?.let {
            binding.tvPreview.text = HtmlCompat.fromHtml(getString(it.second), HtmlCompat.FROM_HTML_MODE_LEGACY)
        }
        renderButton()
        renderDots(viewModel.step.value)
    }

    private fun renderStep(step: Int) {
        binding.stepLevel.isVisible = step == 0
        binding.stepSubjects.isVisible = step == 1
        binding.stepStyle.isVisible = step == 2
        binding.tvStepNo.text = getString(R.string.au_setup_step_no, step + 1)
        binding.btnSave.setText(when {
            viewModel.loadState.value == ProfileSetupViewModel.LoadState.FAILED -> R.string.state_retry
            step < ProfileSetupViewModel.LAST_STEP -> R.string.au_setup_next
            findNavController().previousBackStackEntry?.destination?.id == R.id.profileFragment -> R.string.pf_save_changes
            else -> R.string.au_setup_done
        })
        binding.authBg.show(AuthBackgroundLayouts.setupKey(step))
        backToPrevStep.isEnabled = step > 0
        renderButton()
        renderDots(step)
    }

    /** Chấm đã tới / đang ở ⇒ teal (prototype .au-steps i.on). */
    private fun renderDots(step: Int) {
        val on = ContextCompat.getColor(requireContext(), R.color.au_teal)
        val off = ContextCompat.getColor(requireContext(), R.color.au_track)
        listOf(binding.dot0, binding.dot1, binding.dot2).forEachIndexed { i, dot ->
            dot.backgroundTintList = ColorStateList.valueOf(if (i <= step) on else off)
        }
    }

    /** Nút đáy: tắt khi bước hiện tại chưa đủ (cấp học / ≥ 1 môn) hoặc đang lưu. */
    private fun renderButton() {
        binding.btnSave.isEnabled = when (viewModel.loadState.value) {
            ProfileSetupViewModel.LoadState.LOADING -> false
            ProfileSetupViewModel.LoadState.FAILED -> true
            ProfileSetupViewModel.LoadState.READY ->
                viewModel.isStepComplete(viewModel.step.value) && viewModel.uiState.value !is UiState.Loading
        }
    }

    private fun renderStatus() {
        val load = viewModel.loadState.value
        val save = viewModel.uiState.value
        binding.progressBar.isVisible = load == ProfileSetupViewModel.LoadState.LOADING || save is UiState.Loading
        val message = if (load == ProfileSetupViewModel.LoadState.FAILED) getString(R.string.pf_load_error)
            else (save as? UiState.Error)?.message
        binding.tvError.text = message
        binding.tvError.isVisible = message != null
        renderButton()
    }

    private val styleButtons get() = listOf(
        AppConstants.ExplanationStyle.CONCISE to { binding.segConcise },
        AppConstants.ExplanationStyle.EXAMPLE to { binding.segDetail },
        AppConstants.ExplanationStyle.STEP_BY_STEP to { binding.segStep }
    )

    override fun onDestroyView() {
        super.onDestroyView()
        levelViews.clear()
        _binding = null
    }

    private companion object {
        val levelTexts = linkedMapOf(
            AppConstants.EducationLevel.THCS to (R.string.au_level_thcs_title to R.string.au_level_thcs_desc),
            AppConstants.EducationLevel.THPT to (R.string.au_level_thpt_title to R.string.au_level_thpt_desc),
            AppConstants.EducationLevel.DAIHOC to (R.string.au_level_daihoc_title to R.string.au_level_daihoc_desc)
        )
        val subjectLabels = mapOf(
            AppConstants.Subject.MATH to R.string.subject_math, AppConstants.Subject.PHYSICS to R.string.subject_physics,
            AppConstants.Subject.CHEMISTRY to R.string.subject_chemistry, AppConstants.Subject.BIOLOGY to R.string.subject_biology,
            AppConstants.Subject.LITERATURE to R.string.subject_literature, AppConstants.Subject.ENGLISH to R.string.subject_english,
            AppConstants.Subject.HISTORY to R.string.subject_history, AppConstants.Subject.GEOGRAPHY to R.string.subject_geography,
            AppConstants.Subject.CIVICS to R.string.subject_civics, AppConstants.Subject.INFORMATICS to R.string.subject_informatics,
            AppConstants.Subject.TECHNOLOGY to R.string.subject_technology, AppConstants.Subject.OTHER to R.string.subject_other
        )
        /** Mã phong cách ⇒ (mô tả, nội dung xem trước). Mã lưu giữ nguyên: concise / example ("Chi tiết") / step_by_step. */
        val styleTexts = mapOf(
            AppConstants.ExplanationStyle.CONCISE to (R.string.au_style_concise_desc to R.string.au_preview_concise),
            AppConstants.ExplanationStyle.EXAMPLE to (R.string.au_style_detail_desc to R.string.au_preview_detail),
            AppConstants.ExplanationStyle.STEP_BY_STEP to (R.string.au_style_step_desc to R.string.au_preview_step)
        )
    }
}
