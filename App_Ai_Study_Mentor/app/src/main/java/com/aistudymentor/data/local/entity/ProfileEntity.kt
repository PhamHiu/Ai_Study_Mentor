package com.aistudymentor.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Bảng `users` — hồ sơ + số liệu gamification của user ĐANG ĐĂNG NHẬP. Luôn chỉ có 1 dòng
 * (06, Mục 6.1 — bảng `users`). Chủ sở hữu: A.
 *
 * Ai đọc / ghi (qua Repository):
 * - A (`IAccountRepository`): field hồ sơ — cấp học, môn, phong cách giải thích.
 * - B (`IAiRepository`): ĐỌC cấp học + phong cách để dựng prompt.
 * - D (`IGamificationRepository`): GHI `total_xp`, `level`, streak.
 * - D (`IRewardAvatarRepository`): chỉ GHI `url_avt` khi dùng avatar đã nhận / trở về mặc định.
 *
 * Mỗi lần sửa: tăng [rowVersion] + `outboxDao.enqueue(PROFILE, userUid, rowVersion)` trong cùng transaction.
 */
@Entity(tableName = "users")
data class ProfileEntity(
    /** id Supabase Auth của user — cũng là `uid` khi đồng bộ loại `profile`. */
    @PrimaryKey @ColumnInfo(name = "user_uid") val userUid: String,

    val email: String,

    @ColumnInfo(name = "display_name") val displayName: String? = null,

    /** `THCS` | `THPT` | `DAIHOC` (F03). `null` ⇒ chưa onboarding ⇒ mở màn ProfileSetup. */
    @ColumnInfo(name = "education_level") val educationLevel: String? = null,

    /** Phong cách giải thích AI dùng (F05). */
    @ColumnInfo(name = "explanation_style") val explanationStyle: String? = null,

    /** Môn quan tâm (F04), vd `["MATH","PHYSICS"]` — lưu JSON qua `Converters`. */
    val subjects: List<String> = emptyList(),

    /** Ảnh đại diện (F35); avatar đóng gói lưu URI android.resource theo RewardAvatar, mặc định null. */
    @ColumnInfo(name = "url_avt") val urlAvt: String? = null,

    /** Tổng XP (F33) = SUM(xp_ledger.xp_amount) — D tính lại mỗi lần cộng XP. */
    @ColumnInfo(name = "total_xp") val totalXp: Long = 0,

    /** Cấp hiện tại (F34) = LevelCalculator(total_xp). */
    val level: Int = 1,

    @ColumnInfo(name = "current_streak") val currentStreak: Int = 0,

    @ColumnInfo(name = "longest_streak") val longestStreak: Int = 0,

    /** Thời điểm cập nhật gần nhất (epoch millis UTC). */
    @ColumnInfo(name = "updated_at") val updatedAt: Long,

    /** Số phiên bản: bắt đầu 1, +1 mỗi lần sửa (quy ước R11) — server dựa vào để biết bản nào mới hơn. */
    @ColumnInfo(name = "row_version") val rowVersion: Int = 1
)
