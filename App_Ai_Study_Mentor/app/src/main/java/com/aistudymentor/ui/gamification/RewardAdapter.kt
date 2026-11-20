package com.aistudymentor.ui.gamification

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.databinding.ItemRewardBinding
import com.aistudymentor.usecase.gamification.RewardAvailability
import com.aistudymentor.usecase.gamification.RewardItem
import com.aistudymentor.utils.RewardAvatar
import com.aistudymentor.utils.Achievement
import com.aistudymentor.utils.DateUtils
import com.aistudymentor.data.remote.dto.gamification.AchievementDto
import com.google.android.material.dialog.MaterialAlertDialogBuilder

data class RewardRow(val item: RewardItem, val claiming: Boolean,
    val equipped: Boolean = false, val equipping: Boolean = false)
sealed interface RewardCell {
    data class Section(val type: String, val title: Int, val earnedCount: Int? = null, val total: Int = 0) : RewardCell
    data class Entry(val row: RewardRow) : RewardCell
    data class Badge(val item: AchievementDto) : RewardCell
}

/** Các section chiếm cả hàng; các reward giữ ID/trạng thái thật từ Room. */
class RewardAdapter(private val claim: (Long) -> Unit, private val equip: (Long) -> Unit,
    private val useTheme: (Long) -> Unit) :
    ListAdapter<RewardCell, RecyclerView.ViewHolder>(DIFF) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    class CardHolder(val binding: ItemRewardBinding) : RecyclerView.ViewHolder(binding.root)
    class SectionHolder(val title: TextView) : RecyclerView.ViewHolder(title)

    fun submitRewards(rows: List<RewardRow>, achievements: List<AchievementDto> = emptyList()) {
        val known = listOf("avatar", "theme", "badge")
        val types = known + rows.map { it.item.reward.rewardType }.filter { it !in known }.distinct()
        submitList(buildList {
            for (type in types) {
                val group = rows.filter { it.item.reward.rewardType == type }
                if (group.isEmpty() && !(type == "badge" && achievements.isNotEmpty())) continue
                val label = when (type) {
                    "avatar" -> R.string.d_reward_avatars
                    "theme" -> R.string.reward_type_theme
                    "badge" -> R.string.reward_type_badge
                    else -> R.string.reward_type_other
                }
                val earned = if (type == "badge") achievements.count { it.earned } +
                    group.count { it.item.availability == RewardAvailability.CLAIMED } else null
                add(RewardCell.Section(type, label, earned, achievements.size + group.size))
                addAll(group.map { RewardCell.Entry(it) })
                if (type == "badge") addAll(achievements.map { RewardCell.Badge(it) })
            }
        })
    }

    fun isSection(position: Int) = currentList.getOrNull(position) is RewardCell.Section
    override fun getItemViewType(position: Int) = if (isSection(position)) 1 else 0
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 1) SectionHolder(inflater.inflate(R.layout.item_reward_section, parent, false) as TextView)
        else CardHolder(ItemRewardBinding.inflate(inflater, parent, false))
    }
    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val cell = getItem(position)
        if (holder is SectionHolder && cell is RewardCell.Section) {
            holder.title.text = if (cell.earnedCount != null) holder.title.context.getString(
                R.string.d_badge_section_count, cell.earnedCount, cell.total) else holder.title.context.getString(cell.title)
            return
        }
        if (cell is RewardCell.Badge) {
            bindAchievement((holder as CardHolder).binding, cell.item)
            return
        }
        val row = (cell as RewardCell.Entry).row
        with((holder as CardHolder).binding) {
            val reward = row.item.reward
            root.setOnClickListener(null)
            root.isClickable = false
            root.isFocusable = false
            progressAchievement.isVisible = false
            tvAchievementProgress.isVisible = false
            tvRequirement.maxLines = Int.MAX_VALUE
            tvRequirement.ellipsize = null
            val context = root.context
            val icon = when (reward.rewardValue) {
                "avatar_owl" -> R.drawable.ic_d_owl
                "avatar_astronaut" -> R.drawable.ic_d_astronaut
                else -> when (reward.rewardType) {
                    "avatar" -> R.drawable.ic_user
                    "theme" -> R.drawable.ic_game_layers
                    else -> R.drawable.ic_game_star
                }
            }
            val (foreground, background) = when (reward.rewardType) {
                "badge" -> R.color.sun_strong to R.color.sun_soft
                "theme" -> R.color.history_info to R.color.history_info_soft
                else -> R.color.teal_strong to R.color.teal_soft
            }
            imgReward.setImageResource(icon)
            imgReward.imageTintList = ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context, foreground))
            imgReward.background = android.graphics.drawable.GradientDrawable().apply {
                shape = if (reward.rewardType == "theme") android.graphics.drawable.GradientDrawable.RECTANGLE
                    else android.graphics.drawable.GradientDrawable.OVAL
                cornerRadius = 12 * root.resources.displayMetrics.density
                setColor(com.aistudymentor.utils.ThemeColors.getColor(context, background))
                if (reward.rewardType == "theme") {
                    colors = if (reward.rewardValue == "theme_galaxy")
                        intArrayOf(0xFF312E81.toInt(), 0xFF7C3AED.toInt())
                    else intArrayOf(0xFF38BDF8.toInt(), 0xFF0D9488.toInt())
                    orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
                }
            }
            if (reward.rewardType == "theme") imgReward.imageTintList =
                ColorStateList.valueOf(android.graphics.Color.WHITE)
            tvName.text = reward.rewardName
            tvRequirement.text = context.getString(R.string.d_reward_level, reward.levelRequired)
            val locked = row.item.availability == RewardAvailability.LOCKED
            imgLocked.isVisible = locked
            root.alpha = if (locked) 0.55f else 1f
            val (label, color, surface) = when (row.item.availability) {
                RewardAvailability.LOCKED -> Triple(R.string.reward_locked, R.color.ink_2, R.color.surface_2)
                RewardAvailability.AVAILABLE -> Triple(R.string.reward_available, R.color.sun_strong, R.color.sun_soft)
                RewardAvailability.CLAIMED -> Triple(R.string.reward_claimed, R.color.ok, R.color.ok_soft)
            }
            tvStatus.setText(label)
            tvStatus.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(context, color))
            tvStatus.backgroundTintList = ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context, surface))
            btnClaim.isVisible = row.item.availability == RewardAvailability.AVAILABLE
            btnClaim.isEnabled = !row.claiming
            btnClaim.setText(if (row.claiming) R.string.reward_claiming else R.string.d_claim)
            btnClaim.setOnClickListener { claim(reward.rewardId) }
            val usable = row.item.availability == RewardAvailability.CLAIMED &&
                when (reward.rewardType) {
                    "avatar" -> RewardAvatar.fromValue(reward.rewardValue) != null
                    "theme" -> com.aistudymentor.utils.RewardTheme.fromRewardValue(reward.rewardValue) != null
                    else -> false
                }
            btnUse.isVisible = usable
            btnUse.isEnabled = usable && !row.equipped && !row.equipping
            btnUse.setText(when {
                row.equipped -> R.string.d_avatar_equipped
                row.equipping -> R.string.d_avatar_equipping
                else -> R.string.d_avatar_use
            })
            btnUse.setOnClickListener {
                if (reward.rewardType == "theme") useTheme(reward.rewardId) else equip(reward.rewardId)
            }
            // Mô tả đầy đủ vẫn đọc được dù thẻ lưới chỉ hiện tên/cấp/trạng thái.
            root.contentDescription = listOfNotNull(reward.rewardName, tvRequirement.text,
                reward.description, context.getString(label),
                if (row.equipped) context.getString(R.string.d_avatar_equipped) else null).joinToString(". ")
        }
    }
    private fun bindAchievement(binding: ItemRewardBinding, item: AchievementDto) = with(binding) {
        val context = root.context
        val rule = Achievement.fromRewardValue(item.code)
        val icon = when (rule) {
            Achievement.STREAK_7 -> R.drawable.ic_flame
            Achievement.QUESTIONS_100 -> R.drawable.ic_game_message
            Achievement.PERFECT -> R.drawable.ic_game_star
            Achievement.MATH_MASTER -> R.drawable.ic_result_trophy
            Achievement.NIGHT_OWL -> R.drawable.ic_d_moon
            Achievement.EXPLORER -> R.drawable.ic_d_globe
            null -> R.drawable.ic_d_award
        }
        val (foreground, background) = when (rule) {
            Achievement.STREAK_7, Achievement.EXPLORER -> R.color.sun_strong to R.color.sun_soft
            Achievement.PERFECT -> R.color.coral_strong to R.color.coral_soft
            Achievement.MATH_MASTER -> R.color.history_info to R.color.history_info_soft
            else -> R.color.teal_strong to R.color.teal_soft
        }
        imgReward.setImageResource(icon)
        imgReward.imageTintList = ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context, foreground))
        imgReward.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(com.aistudymentor.utils.ThemeColors.getColor(context, background))
        }
        tvName.text = item.name
        tvRequirement.setText(when (rule) {
            Achievement.STREAK_7 -> R.string.d_badge_goal_streak
            Achievement.QUESTIONS_100 -> R.string.d_badge_goal_questions
            Achievement.PERFECT -> R.string.d_badge_goal_perfect
            Achievement.MATH_MASTER -> R.string.d_badge_goal_math
            Achievement.NIGHT_OWL -> R.string.d_badge_goal_night
            Achievement.EXPLORER -> R.string.d_badge_goal_subjects
            null -> R.string.d_badge_goal_unknown
        })
        tvRequirement.maxLines = 2
        tvRequirement.ellipsize = android.text.TextUtils.TruncateAt.END
        tvDescription.isVisible = false
        imgLocked.isVisible = !item.earned
        root.alpha = if (item.earned) 1f else 0.55f
        val progress = context.getString(R.string.d_badge_progress, item.progress, item.target)
        progressAchievement.isVisible = true
        progressAchievement.setProgressCompat(if (item.target <= 0) 0 else
            (item.progress.toDouble() / item.target * 100).toInt().coerceIn(0, 100), false)
        progressAchievement.contentDescription = progress
        tvAchievementProgress.isVisible = true
        tvAchievementProgress.text = progress
        val label = if (item.earned) R.string.d_badge_earned else R.string.d_badge_locked
        tvStatus.setText(label)
        tvStatus.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(context,
            if (item.earned) R.color.ok else R.color.ink_2))
        tvStatus.backgroundTintList = ColorStateList.valueOf(com.aistudymentor.utils.ThemeColors.getColor(context,
            if (item.earned) R.color.ok_soft else R.color.surface_2))
        btnClaim.isVisible = false
        btnClaim.setOnClickListener(null)
        btnUse.isVisible = false
        btnUse.setOnClickListener(null)
        root.contentDescription = listOf(item.name, item.condition, progress, context.getString(label)).joinToString(". ")
        root.isClickable = true
        root.isFocusable = true
        root.setOnClickListener {
            val earnedDate = item.earnedAt?.let { iso ->
                runCatching { DateUtils.formatVn(DateUtils.parseIso(iso)) }.getOrNull()
            }
            val message = listOfNotNull(item.condition, progress,
                earnedDate?.let { context.getString(R.string.d_badge_earned_on, it) }).joinToString("\n\n")
            MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_PartD_Dialog).setTitle(item.name).setMessage(message)
                .setPositiveButton(android.R.string.ok, null).show()
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<RewardCell>() {
            override fun areItemsTheSame(a: RewardCell, b: RewardCell): Boolean = when {
                a is RewardCell.Section && b is RewardCell.Section -> a.type == b.type
                a is RewardCell.Entry && b is RewardCell.Entry -> a.row.item.reward.rewardId == b.row.item.reward.rewardId
                a is RewardCell.Badge && b is RewardCell.Badge -> a.item.rewardId == b.item.rewardId
                else -> false
            }
            override fun areContentsTheSame(a: RewardCell, b: RewardCell) = a == b
        }
    }
}
