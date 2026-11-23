package com.aistudymentor.ui.gamification

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.aistudymentor.utils.AppConstants
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.remote.dto.gamification.XpStatusDto
import com.aistudymentor.databinding.ItemRewardHeaderBinding
import com.aistudymentor.ui.common.showAvatar
import com.aistudymentor.usecase.gamification.RewardAvailability
import com.aistudymentor.utils.LevelCalculator
import java.text.NumberFormat
import java.util.Locale

/** Header là một item để XP và danh sách cùng cuộn được khi xoay máy hoặc dùng chữ lớn. */
class RewardHeaderAdapter(private val resetAvatar: () -> Unit, private val resetTheme: () -> Unit) : RecyclerView.Adapter<RewardHeaderAdapter.Holder>() {
    private data class Header(val xp: XpStatusDto, val available: Int, val claimed: Int, val empty: Boolean,
        val equipped: com.aistudymentor.usecase.gamification.EquippedAvatar,
        val avatarImage: com.aistudymentor.usecase.profile.AvatarImage, val equipping: Boolean,
        val theme: com.aistudymentor.utils.RewardTheme, val changingTheme: Boolean)
    private var header: Header? = null
    private val numbers = NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN"))
    class Holder(val binding: ItemRewardHeaderBinding) : RecyclerView.ViewHolder(binding.root) {
        /** Màu tô gốc của icon avatar trong layout (ảnh thật thì không tô). */
        val avatarTint: android.content.res.ColorStateList? = binding.imgAvatar.imageTintList
    }

    fun submitContent(content: RewardContent) {
        val next = Header(content.xp,
            content.rewards.count { it.availability == RewardAvailability.AVAILABLE },
            content.rewards.count { it.availability == RewardAvailability.CLAIMED }, content.rewards.isEmpty(),
            content.equipped, content.avatarImage, content.equipping, content.theme, content.changingTheme)
        if (next != header) { header = next; notifyItemChanged(0) }
    }

    override fun getItemCount() = 1
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemRewardHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.binding) {
        val data = header ?: return@with
        val context = root.context
        val xp = data.xp
        // Cùng ảnh đại diện đang dùng ở Home / Cá nhân (ảnh tự chọn, ảnh mạng xã hội, avatar phần thưởng, hình người)
        imgAvatar.showAvatar(data.avatarImage, (16 * context.resources.displayMetrics.density).toInt(), holder.avatarTint)
        btnResetAvatar.isVisible = data.equipped.canReset
        btnResetAvatar.isEnabled = !data.equipping && !data.changingTheme
        btnResetTheme.isVisible = data.theme != com.aistudymentor.utils.RewardTheme.DEFAULT
        btnResetTheme.isEnabled = !data.equipping && !data.changingTheme
        btnResetTheme.setOnClickListener { resetTheme() }
        btnResetAvatar.setOnClickListener { resetAvatar() }
        val progress = LevelCalculator.Progress(xp.level, xp.currentLevelMinXp, xp.nextLevelMinXp)
        tvLevel.text = context.getString(R.string.home_level, numbers.format(xp.level))
        tvNextLevel.text = progress.remainingToNext(xp.totalXp)?.let {
            context.getString(R.string.home_next_level, numbers.format(it), numbers.format(xp.level + 1))
        } ?: context.getString(R.string.home_max_level)
        tvTotalXp.text = context.getString(R.string.d_v5_xp_value, numbers.format(xp.totalXp))
        tvMinXp.text = context.getString(R.string.d_level_bound, numbers.format(xp.level),
            numbers.format(xp.currentLevelMinXp))
        tvMaxXp.text = xp.nextLevelMinXp?.let {
            context.getString(R.string.d_level_bound, numbers.format(xp.level + 1), numbers.format(it))
        }.orEmpty()
        tvMaxXp.isVisible = xp.nextLevelMinXp != null
        progressXp.setProgressCompat(progress.progressPercent(xp.totalXp), false)
        progressXp.contentDescription = tvNextLevel.text
        tvCounts.text = context.getString(R.string.reward_counts, data.available, data.claimed)
        tvCatalogEmpty.isVisible = data.empty
        if (xpSources.childCount == 0) {
            val sources = listOf(
                R.string.d_xp_chat to context.getString(R.string.d_xp_amount, AppConstants.Xp.CHAT),
                R.string.d_xp_practice to context.getString(R.string.d_xp_amount, AppConstants.Xp.PRACTICE_PER_CORRECT),
                R.string.d_xp_standard to context.getString(R.string.d_xp_stage_default),
                R.string.d_xp_exam to context.getString(R.string.d_xp_exam_default),
                R.string.d_xp_review to context.getString(R.string.d_xp_daily, AppConstants.Xp.REVIEW),
                R.string.d_xp_retake to context.getString(R.string.d_xp_daily, AppConstants.Xp.RETAKE)
            )
            val density = context.resources.displayMetrics.density
            val icons = listOf(R.drawable.ic_game_message, R.drawable.ic_chat_target,
                R.drawable.ic_game_layers, R.drawable.ic_game_timer, R.drawable.ic_chat_bookmark,
                R.drawable.ic_game_repeat)
            for ((index, source) in sources.withIndex()) {
                val (label, value) = source
                val line = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, (9 * density).toInt(), 0, (9 * density).toInt())
                }
                line.addView(ImageView(context).apply {
                    setImageResource(icons[index])
                    imageTintList = android.content.res.ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context, R.color.teal_strong))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 10 * density
                        setColor(com.aistudymentor.utils.ThemeColors.getColor(context, R.color.teal_soft))
                    }
                    val padding = (7 * density).toInt()
                    setPadding(padding, padding, padding, padding)
                    importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams((32 * density).toInt(), (32 * density).toInt()).apply {
                    marginEnd = (10 * density).toInt()
                })
                line.addView(TextView(context).apply {
                    setText(label)
                    setTextAppearance(R.style.TextAppearance_PartD_Small)
                    setTextColor(com.aistudymentor.utils.ThemeColors.getColor(context, R.color.ink_2))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                line.addView(TextView(context).apply {
                    text = value
                    setTextAppearance(R.style.TextAppearance_PartD_Small)
                    setTextColor(com.aistudymentor.utils.ThemeColors.getColor(context, R.color.sun_strong))
                    gravity = android.view.Gravity.END
                    setPadding((8 * density).toInt(), 0, 0, 0)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                xpSources.addView(line)
            }
        }
    }
}
