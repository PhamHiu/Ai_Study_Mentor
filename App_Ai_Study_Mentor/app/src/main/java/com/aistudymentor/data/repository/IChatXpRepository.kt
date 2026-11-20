package com.aistudymentor.data.repository

import kotlinx.coroutines.flow.Flow

/** Điểm đọc D/F33 cho Chat; không thay hợp đồng cộng XP của B/C. */
interface IChatXpRepository {
    /**
     * XP CHAT dương đã commit cho từng UID câu trả lời AI trong hội thoại.
     * Khóa UID viết thường; giá trị là tổng ledger, không phải mức thưởng dự kiến.
     * Đọc toàn lịch sử, không lọc theo hôm nay; thiếu ledger/profile trả map rỗng.
     * Theo dõi thay đổi messages/users/xp_ledger. Không ghi dữ liệu hoặc gọi mạng.
     */
    fun observeMessageXp(conversationLocalId: Long): Flow<Map<String, Long>>
}
