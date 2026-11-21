package com.aistudymentor.data.remote.dto.record

import kotlinx.serialization.Serializable

/**
 * [Bước 1 — DTO] Phần `data` của loại `profile` khi backup / tải về (05, Mục 5.3; S0.2).
 * Tên và field GIỐNG HỆT `DTOs/Records/ProfileDto.cs` của server. `uid` = id Supabase Auth của user.
 */
@Serializable
data class ProfileDto(
    val displayName: String? = null,
    /** `AppConstants.EducationLevel`: THCS | THPT | DAIHOC */
    val educationLevel: String? = null,
    /** `AppConstants.ExplanationStyle` */
    val explanationStyle: String? = null,
    val subjects: List<String> = emptyList(),
    val urlAvt: String? = null,
    /** App tính (`LevelCalculator`), server lưu nguyên. */
    val level: Int = 1,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    /** ISO 8601 UTC */
    val updatedAt: String,
    /** Server sở hữu: chỉ có khi pull; app gửi lên thì server bỏ qua. */
    val email: String? = null,
    /** Server sở hữu: `SUM(xp_ledger)`, chỉ có khi pull. */
    val totalXp: Long? = null
)
