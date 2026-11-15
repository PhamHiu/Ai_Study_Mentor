package com.aistudymentor.usecase.game

import com.aistudymentor.data.repository.IConfigRepository
import com.aistudymentor.utils.AppConstants.ConfigKey
import javax.inject.Inject

/** Cấu hình dùng ở popup tạo game: số câu tối đa, phút / câu của Exam, XP từng màn (Admin đổi được — G4). */
data class GameSettings(
    val maxQuestions: Int,
    val examMinutesPerQuestion: Int,
    /** XP hoàn thành: [màn 1, màn 2, màn 3, Exam]. */
    val stageRewards: List<Int>
)

/** Đọc [GameSettings] từ `app_settings` (chưa có server ⇒ giá trị mặc định). */
class GetGameSettingsUseCase @Inject constructor(
    private val configRepository: IConfigRepository
) {
    suspend operator fun invoke(): GameSettings {
        val rewards = configRepository.getIntList(ConfigKey.XP_STAGE_REWARD)
        return GameSettings(
            maxQuestions = configRepository.getInt(ConfigKey.GAME_MAX_QUESTIONS),
            examMinutesPerQuestion = configRepository.getInt(ConfigKey.GAME_EXAM_MINUTES_PER_QUESTION),
            stageRewards = List(STAGE_REWARD_SLOTS) { GameRules.stageReward(rewards, it) }
        )
    }

    private companion object {
        /** [màn 1, màn 2, màn 3, Exam] */
        const val STAGE_REWARD_SLOTS = 4
    }
}
