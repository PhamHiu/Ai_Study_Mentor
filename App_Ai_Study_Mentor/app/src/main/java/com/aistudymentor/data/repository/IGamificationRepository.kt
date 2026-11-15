package com.aistudymentor.data.repository

import com.aistudymentor.utils.AppResult

/**
 * XP, level, streak, phần thưởng (06, Mục 5.1). CHỦ: D.
 *
 * ⚠ BẢN TẠM DO C VIẾT — chỉ có hàm C cần (theo `09`, Mục 3: D chốt chữ ký `addXp`, người khác dùng bản giả khi chờ).
 * Khi D đẩy `IGamificationRepository` thật lên: GIỮ bản của D, chỉ cần có hàm [addXp] đúng chữ ký dưới đây
 * (hoặc báo C sửa chỗ gọi trong `SubmitQuizUseCase`).
 */
interface IGamificationRepository {

    /**
     * Cộng XP: ghi `xp_ledger`, cập nhật `total_xp` / `level` / streak, mở reward, ghi Outbox (D lo).
     *
     * @param sourceType `AppConstants.XpSource.*` (C dùng `quiz`, `practice`, `retake`)
     * @param sourceRefUid `uid` của bản ghi sinh ra XP (C truyền `quiz_attempts.uid`)
     * @param amount số XP (> 0)
     * @return số XP đã cộng
     */
    suspend fun addXp(sourceType: String, sourceRefUid: String, amount: Int): AppResult<Int>
}
