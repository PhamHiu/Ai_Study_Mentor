package com.aistudymentor.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.aistudymentor.data.local.entity.ProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * Truy vấn bảng `users` (1 dòng). Ai được dùng (luật A3): chỉ Repository.
 *
 * File có nhiều người thêm hàm (09, Mục 2): mỗi người chỉ THÊM hàm vào khối của mình,
 * không sửa hàm có sẵn của người khác.
 */
@Dao
interface ProfileDao {

    // ── A: hồ sơ ─────────────────────────────────────────────────────────

    /** Theo dõi hồ sơ; phát `null` khi chưa có (chưa đăng nhập / vừa xóa dữ liệu). */
    @Query("SELECT * FROM users LIMIT 1")
    fun observe(): Flow<ProfileEntity?>

    /** Đọc hồ sơ 1 lần. */
    @Query("SELECT * FROM users LIMIT 1")
    suspend fun get(): ProfileEntity?

    /**
     * Thêm hồ sơ. Đã có dòng cùng `user_uid` thì BỎ QUA (không ghi đè dữ liệu đang có).
     * @return rowId mới, hoặc -1 nếu đã tồn tại.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(profile: ProfileEntity): Long

    /** Ghi đè toàn bộ dòng theo `user_uid`. Nhớ tăng `rowVersion` trước khi gọi. */
    @Update
    suspend fun update(profile: ProfileEntity)

    // ── D: XP · level · streak — D thêm hàm ở đây (vd updateXp(total, level, streak…)) ──
}
