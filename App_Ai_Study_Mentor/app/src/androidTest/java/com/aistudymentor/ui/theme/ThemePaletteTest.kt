package com.aistudymentor.ui.theme

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.R
import com.aistudymentor.utils.RewardTheme
import com.aistudymentor.utils.ThemeColors
import java.util.concurrent.FutureTask
import org.junit.Assert.*
import org.junit.Test

class ThemePaletteTest {
    @Test fun defaultUsesV5ResourcesAndPreservesChatColorsInBothModes() {
        for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val context = themed(RewardTheme.DEFAULT, night)
            assertEquals(0xFFCCFBF1.toInt(), ThemeColors.shimmerColor(context))
            for (id in listOf(R.color.bg, R.color.surface, R.color.surface_2, R.color.surface_3, R.color.line, R.color.ink, R.color.ink_2, R.color.ink_3, R.color.teal, R.color.teal_strong, R.color.teal_soft, R.color.on_teal, R.color.history_info, R.color.history_info_soft, R.color.d_avatar_ink, R.color.game_teal, R.color.game_teal_strong, R.color.game_teal_soft, R.color.game_on_teal, R.color.game_line, R.color.game_surface_2)) {
                assertEquals(ContextCompat.getColor(context, id), ThemeColors.getColor(context, id))
            }
            for (hex in listOf("#162926", "#123E39", "#2DD4BF", "#11201E", "#25413D", "#99E3DA", "#99F6E4", "#1A2DD4BF", "#002DD4BF", "#552DD4BF", "#5EEAD4", "#152B27", "#14B8A6", "#0B7A70", "#E2F1EE", "#A2BCB7", "#6F8C87", "#04201D", "#262DD4BF", "#0F2E2B", "#1D3430", "#6B8580", "#0A1514", "#091815", "#A0B0AD", "#16302B", "#7FA39C", "#9BB8B2", "#5E7E78", "#04231F", "#6B8A84", "#8FB3AC", "#0B1D1A", "#183530", "#284943", "#112925", "#0E2420", "#0D9488")) {
                assertEquals(hex, Color.parseColor(hex), ThemeColors.parseColor(context, hex))
            }
        }
    }

    @Test fun customPalettesHaveLegibleTextAndChangePrimaryWithoutChangingStatusColors() {
        for (theme in listOf(RewardTheme.OCEAN, RewardTheme.GALAXY)) {
            for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
                val context = themed(theme, night)
                assertNotEquals(ContextCompat.getColor(context, R.color.teal), ThemeColors.getColor(context, R.color.teal))
                val material = context.obtainStyledAttributes(intArrayOf(androidx.appcompat.R.attr.colorPrimary))
                try {
                    assertEquals(ThemeColors.getColor(context, R.color.teal), material.getColor(0, Color.TRANSPARENT))
                } finally { material.recycle() }
                for (pair in listOf(R.color.on_teal to R.color.teal, R.color.ink to R.color.bg,
                    R.color.ink_2 to R.color.surface)) {
                    assertTrue("$theme / $night / $pair", ColorUtils.calculateContrast(
                        ThemeColors.getColor(context, pair.first), ThemeColors.getColor(context, pair.second)) >= 4.5)
                }
                assertTrue(ColorUtils.calculateContrast(ThemeColors.parseColor(context, "#04201D"),
                    ThemeColors.parseColor(context, "#2DD4BF")) >= 4.5)
                assertEquals(ContextCompat.getColor(context, R.color.bad), ThemeColors.getColor(context, R.color.bad))
                assertEquals(Color.parseColor("#34D399"), ThemeColors.parseColor(context, "#34D399"))
            }
        }
    }

    @Test fun layoutsSelectorsAndDrawablesResolveForEveryThemeAndMode() = onMain {
        for (theme in RewardTheme.entries) {
            for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
                val context = themed(theme, night)
                val inflater = LayoutInflater.from(context)
                val home = inflater.inflate(R.layout.fragment_home, null, false)
                assertEquals(ThemeColors.getColor(context, R.color.surface), (home.background as ColorDrawable).color)
                for (layout in listOf(R.layout.fragment_history, R.layout.fragment_progress,
                    R.layout.item_reward_header, R.layout.item_reward, R.layout.fragment_chat,
                    R.layout.fragment_practice_play, R.layout.dialog_create_game,
                    R.layout.dialog_history_attachment, R.layout.item_history_message)) {
                    assertNotNull(inflater.inflate(layout, null, false))
                }
                for (id in listOf(R.drawable.bg_d_xp, R.drawable.bg_chat_bubble_user,
                    R.drawable.bg_chat_card, R.drawable.bg_d_avatar)) {
                    assertNotNull(ContextCompat.getDrawable(context, id))
                }
                assertNotNull(ContextCompat.getColorStateList(context, R.color.selector_button_primary))
            }
        }
    }

    @Test fun v5DefaultTextAndPrimaryMeetAaInBothModes() {
        for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val context = themed(RewardTheme.DEFAULT, night)
            if (night == Configuration.UI_MODE_NIGHT_NO) {
                assertEquals(Color.parseColor("#0B786F"), ThemeColors.getColor(context, R.color.teal))
                assertEquals(Color.parseColor("#F7FBFA"), ThemeColors.getColor(context, R.color.bg))
                assertEquals(Color.parseColor("#526D74"), ThemeColors.getColor(context, R.color.ink_2))
                assertEquals(Color.parseColor("#617A80"), ThemeColors.getColor(context, R.color.ink_3))
            }
            for ((text, background) in listOf(R.color.on_teal to R.color.teal,
                R.color.ink_2 to R.color.surface, R.color.ink_3 to R.color.surface)) {
                assertTrue("V5 / $night / $text", ColorUtils.calculateContrast(
                    ThemeColors.getColor(context, text), ThemeColors.getColor(context, background)) >= 4.5)
            }
        }
    }

    private fun themed(theme: RewardTheme, night: Int): ContextThemeWrapper {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(app.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        return ContextThemeWrapper(app.createConfigurationContext(config), theme.styleRes)
    }

    private fun onMain(block: () -> Unit) {
        val task = FutureTask<Unit> { block(); Unit }
        InstrumentationRegistry.getInstrumentation().runOnMainSync(task)
        task.get()
    }
}
