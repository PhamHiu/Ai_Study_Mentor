package com.aistudymentor.data.local.seed

import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.utils.Achievement

/** ID 3601–3606 dành cho danh mục F36 mặc định của app độc lập; server cần giữ hợp đồng này khi nối config. */
internal object DefaultAchievementCatalog {
    val entries: List<LevelRewardEntity> = Achievement.entries.map {
        // Cột level_required vẫn giữ schema cũ. Luồng level phải bỏ qua mã F36, chỉ điều kiện thành tích mới mở.
        LevelRewardEntity(it.defaultRewardId, 1, it.title, it.condition, "badge", it.rewardValue)
    }
}
