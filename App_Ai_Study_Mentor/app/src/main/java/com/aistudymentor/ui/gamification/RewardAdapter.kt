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

data class RewardRow(val item: RewardItem, val claiming: Boolean)
sealed interface RewardCell {
    data class Section(val type: String, val title: Int) : RewardCell
    data class Entry(val row: RewardRow) : RewardCell
}

/** Các section chiếm cả hàng; các reward giữ ID/trạng thái thật từ Room. */
class RewardAdapter(private val claim: (Long) -> Unit) :
    ListAdapter<RewardCell, RecyclerView.ViewHolder>(DIFF) {
    init { stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY }
    class CardHolder(val binding: ItemRewardBinding) : RecyclerView.ViewHolder(binding.root)
    class SectionHolder(val title: TextView) : RecyclerView.ViewHolder(title)

    fun submitRewards(rows: List<RewardRow>) {
        val known = listOf("avatar", "theme", "badge")
        val types = known + rows.map { it.item.reward.rewardType }.filter { it !in known }.distinct()
        submitList(buildList {
            for (type in types) {
                val group = rows.filter { it.item.reward.rewardType == type }
                if (group.isEmpty()) continue
                val label = when (type) {
                    "avatar" -> R.string.d_reward_avatars
                    "theme" -> R.string.reward_type_theme
                    "badge" -> R.string.reward_type_badge
                    else -> R.string.reward_type_other
                }
                add(RewardCell.Section(type, label))
                addAll(group.map { RewardCell.Entry(it) })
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
            holder.title.setText(cell.title)
            return
        }
        val row = (cell as RewardCell.Entry).row
        with((holder as CardHolder).binding) {
            val reward = row.item.reward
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
            imgReward.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(context, foreground))
            imgReward.background = android.graphics.drawable.GradientDrawable().apply {
                shape = if (reward.rewardType == "theme") android.graphics.drawable.GradientDrawable.RECTANGLE
                    else android.graphics.drawable.GradientDrawable.OVAL
                cornerRadius = 12 * root.resources.displayMetrics.density
                setColor(ContextCompat.getColor(context, background))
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
            tvStatus.setTextColor(ContextCompat.getColor(context, color))
            tvStatus.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, surface))
            btnClaim.isVisible = row.item.availability == RewardAvailability.AVAILABLE
            btnClaim.isEnabled = !row.claiming
            btnClaim.setText(if (row.claiming) R.string.reward_claiming else R.string.d_claim)
            btnClaim.setOnClickListener { claim(reward.rewardId) }
            // Mô tả đầy đủ vẫn đọc được dù thẻ lưới chỉ hiện tên/cấp/trạng thái.
            root.contentDescription = listOfNotNull(reward.rewardName, tvRequirement.text,
                reward.description, context.getString(label)).joinToString(". ")
        }
    }
    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<RewardCell>() {
            override fun areItemsTheSame(a: RewardCell, b: RewardCell): Boolean = when {
                a is RewardCell.Section && b is RewardCell.Section -> a.type == b.type
                a is RewardCell.Entry && b is RewardCell.Entry -> a.row.item.reward.rewardId == b.row.item.reward.rewardId
                else -> false
            }
            override fun areContentsTheSame(a: RewardCell, b: RewardCell) = a == b
        }
    }
}
