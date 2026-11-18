package com.aistudymentor.utils

/** Mã phần thưởng có palette đóng gói trong app. DEFAULT giữ giao diện prototype và chế độ sáng/tối hệ thống. */
enum class RewardTheme(val rewardValue: String) {
    DEFAULT("default"), OCEAN("theme_ocean"), GALAXY("theme_galaxy");

    companion object {
        fun fromRewardValue(value: String?): RewardTheme? =
            entries.firstOrNull { it != DEFAULT && it.rewardValue == value }
    }
}
