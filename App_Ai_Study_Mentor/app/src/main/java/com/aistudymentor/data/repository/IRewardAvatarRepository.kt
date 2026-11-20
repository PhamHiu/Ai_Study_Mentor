package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppResult

/** Điểm mở rộng F35 của D, không thay hợp đồng XP đang được B/C sử dụng. */
interface IRewardAvatarRepository {
    /**
     * Dùng avatar đã CLAIMED; null là trở về avatar mặc định.
     * Repository kiểm loại/value và quyền sở hữu trong transaction, chỉ sửa users.url_avt,
     * updated_at, row_version và Outbox profile. Gọi lại cùng lựa chọn không tạo phiên bản mới.
     * Không nhận thưởng hộ, không cộng XP, không thay avatar khi lỗi.
     */
    suspend fun equipAvatar(rewardId: Long?): AppResult<Unit>
}
