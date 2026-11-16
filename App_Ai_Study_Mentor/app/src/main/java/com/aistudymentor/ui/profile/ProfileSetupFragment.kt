package com.aistudymentor.ui.profile

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentProfileSetupBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.UiState
import com.aistudymentor.utils.collectWhenStarted
import com.google.android.material.chip.Chip
import dagger.hilt.android.AndroidEntryPoint

/**
 * Màn Thiết lập hồ sơ (F03–F05): cấp học (bắt buộc), môn quan tâm, phong cách giải thích, tên hiển thị.
 * Chip được sinh từ `AppConstants` — mã gửi đi lưu ở `tag` của Chip.
 */
@AndroidEntryPoint
class ProfileSetupFragment : Fragment(R.layout.fragment_profile_setup) {

    private val viewModel: ProfileSetupViewModel by viewModels()
    private var _binding: FragmentProfileSetupBinding? = null
    private val binding get() = _binding!!
    private var formFilled = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentProfileSetupBinding.bind(view)

        addChips(binding.chipGroupLevel, AppConstants.EducationLevel.ALL, levelLabels)
        addChips(binding.chipGroupSubjects, AppConstants.Subject.ALL, subjectLabels)
        addChips(binding.chipGroupStyle, AppConstants.ExplanationStyle.ALL, styleLabels)

        binding.btnSave.setOnClickListener {
            viewModel.save(
                displayName = binding.edtDisplayName.text?.toString().orEmpty(),
                educationLevel = checkedTags(binding.chipGroupLevel).firstOrNull(),
                subjects = checkedTags(binding.chipGroupSubjects),
                explanationStyle = checkedTags(binding.chipGroupStyle).firstOrNull()
            )
        }

        collectWhenStarted(viewModel.profile) { profile ->
            // Điền sẵn form 1 lần (khi sửa hồ sơ đã có)
            if (profile != null && !formFilled) {
                formFilled = true
                binding.edtDisplayName.setText(profile.displayName)
                checkChips(binding.chipGroupLevel, listOfNotNull(profile.educationLevel))
                checkChips(binding.chipGroupSubjects, profile.subjects)
                checkChips(binding.chipGroupStyle, listOfNotNull(profile.explanationStyle))
            }
        }
        collectWhenStarted(viewModel.uiState) { state ->
            binding.progressBar.isVisible = state is UiState.Loading
            binding.btnSave.isEnabled = state !is UiState.Loading
            binding.tvError.isVisible = state is UiState.Error
            binding.tvError.text = (state as? UiState.Error)?.message
            // Mở từ tab Hồ sơ (có màn trước) ⇒ lưu xong quay lại. Lần đầu: MainViewModel tự chuyển sang Home.
            if (state is UiState.Success && findNavController().previousBackStackEntry != null) findNavController().navigateUp()
        }
    }

    private fun addChips(group: com.google.android.material.chip.ChipGroup, codes: List<String>, labels: Map<String, Int>) {
        if (group.childCount > 0) return
        codes.forEach { code ->
            group.addView(Chip(requireContext(), null, com.google.android.material.R.attr.chipStyle).apply {
                text = getString(labels.getValue(code))
                tag = code
                isCheckable = true
                id = View.generateViewId()
            })
        }
    }

    private fun checkedTags(group: com.google.android.material.chip.ChipGroup): List<String> =
        group.checkedChipIds.mapNotNull { group.findViewById<Chip>(it)?.tag as? String }

    private fun checkChips(group: com.google.android.material.chip.ChipGroup, codes: List<String>) {
        for (i in 0 until group.childCount) (group.getChildAt(i) as? Chip)?.let { it.isChecked = it.tag in codes }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val levelLabels = mapOf(
            AppConstants.EducationLevel.THCS to R.string.level_thcs,
            AppConstants.EducationLevel.THPT to R.string.level_thpt,
            AppConstants.EducationLevel.DAIHOC to R.string.level_daihoc
        )
        val subjectLabels = mapOf(
            AppConstants.Subject.MATH to R.string.subject_math, AppConstants.Subject.PHYSICS to R.string.subject_physics,
            AppConstants.Subject.CHEMISTRY to R.string.subject_chemistry, AppConstants.Subject.BIOLOGY to R.string.subject_biology,
            AppConstants.Subject.LITERATURE to R.string.subject_literature, AppConstants.Subject.ENGLISH to R.string.subject_english,
            AppConstants.Subject.HISTORY to R.string.subject_history, AppConstants.Subject.GEOGRAPHY to R.string.subject_geography,
            AppConstants.Subject.CIVICS to R.string.subject_civics, AppConstants.Subject.INFORMATICS to R.string.subject_informatics,
            AppConstants.Subject.TECHNOLOGY to R.string.subject_technology, AppConstants.Subject.OTHER to R.string.subject_other
        )
        val styleLabels = mapOf(
            AppConstants.ExplanationStyle.CONCISE to R.string.style_concise,
            AppConstants.ExplanationStyle.STEP_BY_STEP to R.string.style_step_by_step,
            AppConstants.ExplanationStyle.EXAMPLE to R.string.style_example
        )
    }
}
