package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.flow.Flow

/**
 * Ảnh đại diện người dùng tự chọn từ máy (màn Cá nhân). Chủ: A.
 *
 * CHỈ lưu trên máy này, theo `userUid` (đổi tài khoản không lẫn ảnh): ảnh được thu nhỏ rồi chép vào bộ nhớ riêng của app.
 * Không ghi `users.url_avt`, không đồng bộ lên server ⇒ đổi máy / cài lại thì về ảnh mặc định.
 */
interface ICustomAvatarRepository {
    /** Đường dẫn tệp ảnh đang dùng; `null` = chưa chọn ảnh riêng. */
    fun observe(userUid: String): Flow<String?>

    /** Đọc ảnh từ [uri] (Photo Picker), thu nhỏ, xoay đúng chiều, lưu thay ảnh cũ. */
    suspend fun save(userUid: String, uri: String): AppResult<Unit>

    /** Bỏ ảnh riêng (xóa tệp). */
    suspend fun clear(userUid: String)
}
