package com.aistudymentor.ui.gamification

import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.config.LevelRewardDto
import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.aistudymentor.usecase.gamification.RewardAvailability
import com.aistudymentor.usecase.gamification.RewardItem
import com.aistudymentor.utils.Achievement
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

class AchievementAdapterTest {
    @Test fun recyclingBetweenLockedEarnedAndLevelRewardsClearsControls() = onMain {
        val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext,
            R.style.Theme_App_Ai_Study_Mentor_Galaxy)
        val parent = FrameLayout(context)
        fun adapter() = RewardAdapter({ error("Không nhận thưởng khi bind") },
            { error("Không dùng avatar khi bind") }, { error("Không dùng theme khi bind") })
        val locked = AchievementDto(3601, "badge_streak_7", "Chuỗi 7 ngày", "Có XP 7 ngày", 6, 7, null)
        val first = adapter().apply { submitRewards(emptyList(), listOf(locked)) }
        val holder = first.onCreateViewHolder(parent, 0) as RewardAdapter.CardHolder
        first.onBindViewHolder(holder, 1)
        assertEquals(View.VISIBLE, holder.binding.progressAchievement.visibility)
        assertEquals(View.GONE, holder.binding.btnClaim.visibility)
        assertEquals(View.GONE, holder.binding.btnUse.visibility)
        assertTrue(holder.binding.root.isClickable)
        assertEquals(context.getString(R.string.d_badge_locked), holder.binding.tvStatus.text.toString())

        val earned = adapter().apply { submitRewards(emptyList(),
            listOf(locked.copy(progress = 7, earnedAt = "2026-11-18T06:00:00Z"))) }
        earned.onBindViewHolder(holder, 1)
        assertEquals(context.getString(R.string.d_badge_earned), holder.binding.tvStatus.text.toString())
        assertEquals(100, holder.binding.progressAchievement.progress)
        assertEquals(1f, holder.binding.root.alpha, 0.001f)

        val level = adapter().apply { submitRewards(listOf(RewardRow(
            RewardItem(LevelRewardDto(1, 2, "Cú mèo", rewardType = "avatar", rewardValue = "avatar_owl"),
                RewardAvailability.AVAILABLE), claiming = false))) }
        level.onBindViewHolder(holder, 1)
        assertEquals(View.GONE, holder.binding.progressAchievement.visibility)
        assertEquals(View.GONE, holder.binding.tvAchievementProgress.visibility)
        assertEquals(View.VISIBLE, holder.binding.btnClaim.visibility)
        assertFalse(holder.binding.root.isClickable)
        assertEquals(context.getString(R.string.d_reward_level, 2), holder.binding.tvRequirement.text.toString())
    }

    @Test fun badgeSectionCountsPersistedAchievementsAndKeepsLegacyBadge() = onMain {
        val context = ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().targetContext,
            R.style.Theme_App_Ai_Study_Mentor)
        val adapter = RewardAdapter({}, {}, {})
        val badges = Achievement.entries.map {
            AchievementDto(it.defaultRewardId, it.rewardValue, it.title, it.condition,
                if (it == Achievement.PERFECT) it.target else 0, it.target,
                if (it == Achievement.PERFECT) "2026-11-18T06:00:00Z" else null)
        }
        adapter.submitRewards(listOf(RewardRow(RewardItem(
            LevelRewardDto(3, 4, "Chăm chỉ", rewardType = "badge", rewardValue = "badge_diligent"),
            RewardAvailability.CLAIMED), false)), badges)
        val holder = adapter.onCreateViewHolder(FrameLayout(context), 1) as RewardAdapter.SectionHolder
        adapter.onBindViewHolder(holder, 0)
        assertEquals(context.getString(R.string.d_badge_section_count, 2, 7), holder.title.text.toString())
        assertEquals(8, adapter.itemCount)
    }

    private fun onMain(block: () -> Unit) {
        val task = FutureTask<Unit> { block(); Unit }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        task.get()
    }
}
