package com.aistudymentor.utils

/**
 * Avatar đóng gói trong app; URI dùng tên tài nguyên ổn định, không dùng số R.drawable.
 * url_avt hiện có (06, Mục 6.1) lưu URI này. Không coi URL tùy ý là phần thưởng đã sở hữu.
 */
enum class RewardAvatar(val rewardValue: String, private val drawableName: String) {
    OWL("avatar_owl", "ic_d_owl"),
    ASTRONAUT("avatar_astronaut", "ic_d_astronaut");

    val uri: String get() = "android.resource://com.aistudymentor/drawable/$drawableName"

    companion object {
        fun fromValue(value: String?): RewardAvatar? = entries.firstOrNull { it.rewardValue == value }
        fun fromUri(uri: String?): RewardAvatar? = entries.firstOrNull { it.uri == uri }
    }
}
