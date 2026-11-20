package com.aistudymentor.data.local.seed

import com.aistudymentor.data.local.entity.LevelRewardEntity

/**
 * Danh mục mặc định của giai đoạn app độc lập (09, 4.2), dùng cho mọi tài khoản.
 * Đây là cấu hình sản phẩm, không chứa hồ sơ, XP hoặc trạng thái nhận thưởng giả.
 * Giữ rewardId/value của các bản demo đã phát hành để không đổi ý nghĩa phần thưởng đã nhận.
 * Chỉ dùng khi bảng danh mục trống; cấu hình đang có luôn được giữ nguyên.
 */
internal object DefaultRewardCatalog {
    val entries: List<LevelRewardEntity> = listOf(
        LevelRewardEntity(1, 2, "Avatar Cú mèo", "Ảnh đại diện cú mèo chăm học", "avatar", "avatar_owl"),
        LevelRewardEntity(2, 3, "Theme Đại dương", "Giao diện màu xanh biển", "theme", "theme_ocean"),
        // Cơ chế hiện tại mở thưởng theo cấp; không ghi yêu cầu streak chưa được thực thi.
        LevelRewardEntity(3, 4, "Huy hiệu Chăm chỉ", "Đạt cấp 4 trong hành trình học tập", "badge", "badge_diligent"),
        LevelRewardEntity(4, 5, "Avatar Phi hành gia", null, "avatar", "avatar_astronaut"),
        LevelRewardEntity(5, 6, "Theme Thiên hà", null, "theme", "theme_galaxy")
    )
}
