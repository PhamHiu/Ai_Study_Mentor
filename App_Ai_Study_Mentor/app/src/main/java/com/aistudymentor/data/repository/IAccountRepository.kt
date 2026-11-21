package com.aistudymentor.data.repository

import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Hồ sơ của user trong Room (06, Mục 5.1 — `IAccountRepository`, F03–F05). Chủ sở hữu: A.
 */
interface IAccountRepository {

    /** Theo dõi hồ sơ hiện tại; `null` khi chưa có. */
    fun observeProfile(): Flow<ProfileEntity?>

    /**
     * Bảo đảm Room có hồ sơ của [userUid]: chưa có thì tạo mới, có rồi thì giữ nguyên.
     * Gọi ngay sau khi đăng nhập (09, Mục 4.2 — chưa có server nên app tự tạo hồ sơ; giai đoạn
     * Đồng bộ sẽ tải hồ sơ từ server trước).
     * @return hồ sơ hiện có trong Room.
     */
    suspend fun ensureLocalProfile(userUid: String, email: String, displayName: String? = null): ProfileEntity

    /**
     * Lưu thay đổi hồ sơ (F03–F05): ghi Room với `row_version + 1` và xếp Outbox `profile`
     * trong CÙNG 1 transaction, rồi hẹn đồng bộ (06, Mục 6.1, luật A4).
     */
    suspend fun saveProfile(
        displayName: String?,
        educationLevel: String,
        subjects: List<String>,
        explanationStyle: String?
    ): AppResult<ProfileEntity>
}
