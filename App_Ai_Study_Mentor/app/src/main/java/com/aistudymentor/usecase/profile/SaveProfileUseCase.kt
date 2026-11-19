package com.aistudymentor.usecase.profile

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.IAccountRepository
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppResult
import javax.inject.Inject

/**
 * Lưu hồ sơ học tập (F03–F05; 06, Mục 5.2).
 *
 * Luật nghiệp vụ: bắt buộc chọn cấp học hợp lệ và ít nhất 1 môn hợp lệ (prototype v4.3 — chủ dự án duyệt);
 * chỉ giữ môn / phong cách hợp lệ; tên hiển thị cắt khoảng trắng
 * (rỗng ⇒ `null`). Lưu Room trước, backup sau (Repository lo Outbox).
 */
class SaveProfileUseCase @Inject constructor(
    private val accountRepository: IAccountRepository
) {
    suspend operator fun invoke(
        displayName: String?,
        educationLevel: String?,
        subjects: List<String>,
        explanationStyle: String?
    ): AppResult<ProfileEntity> {
        if (educationLevel !in AppConstants.EducationLevel.ALL) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Vui lòng chọn cấp học")
        }
        val validSubjects = subjects.filter { it in AppConstants.Subject.ALL }.distinct()
        if (validSubjects.isEmpty()) {
            return AppResult.Error(AppConstants.ErrorCode.VALIDATION, "Vui lòng chọn ít nhất 1 môn")
        }
        return accountRepository.saveProfile(
            displayName = displayName?.trim()?.takeIf { it.isNotEmpty() },
            educationLevel = educationLevel!!,
            subjects = validSubjects,
            explanationStyle = explanationStyle?.takeIf { it in AppConstants.ExplanationStyle.ALL }
        )
    }
}
