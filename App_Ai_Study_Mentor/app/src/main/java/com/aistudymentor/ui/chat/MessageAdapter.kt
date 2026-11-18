package com.aistudymentor.ui.chat

import coil3.load
import coil3.request.error
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.databinding.ItemMessageAiBinding
import com.aistudymentor.databinding.ItemMessageUserBinding
import com.aistudymentor.usecase.chat.ImproveAnswerUseCase
import com.aistudymentor.utils.AppConstants
import io.noties.markwon.Markwon
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Adapter hiển thị danh sách tin nhắn trong `ChatFragment` (`10 · Hội thoại & câu trả lời AI` — `#m-chat` trong `prototype/index.html`; Chủ: B).
 */
class MessageAdapter(
    private val markwon: Markwon,
    private val onBookmarkClick: (messageLocalId: Long) -> Unit,
    private val onImproveClick: (messageLocalId: Long, mode: String) -> Unit,
    private val onReportClick: (messageLocalId: Long) -> Unit,
    private val onRetryClick: (messageLocalId: Long) -> Unit,
    private val onOpenSavedClick: () -> Unit = {},
    private val onOpenGameClick: () -> Unit = {},
    private val onAttachmentClick: ((MessageEntity) -> Unit)? = null
) : ListAdapter<MessageEntity, RecyclerView.ViewHolder>(DiffCallback) {

    // D/F33: bản đọc ledger riêng, không gắn XP dự kiến vào MessageEntity.
    private var xpByMessageUid: Map<String, Long> = emptyMap()
    private val xpPayload = Any()

    /** Chỉ cập nhật nhãn XP để không chạy lại hiệu ứng nội dung hoặc làm mất vị trí đọc. */
    fun submitXp(xp: Map<String, Long>) {
        val next = xp.filterValues { it > 0 }.mapKeys { it.key.lowercase(Locale.ROOT) }
        val previous = xpByMessageUid
        if (previous == next) return
        xpByMessageUid = next
        currentList.forEachIndexed { index, item ->
            val uid = item.uid.lowercase(Locale.ROOT)
            if (item.sender == ChatRepositoryImpl.SENDER_AI && previous[uid] != next[uid]) {
                notifyItemChanged(index, xpPayload)
            }
        }
    }

    /** Tin nhắn đang chờ AI soạn "Giải thích thêm" (hiện hộp ở trạng thái đang soạn). */
    private val pendingExtraIds = mutableSetOf<Long>()
    /** Tin nhắn đã có "Giải thích thêm" nhưng người dùng thu gọn. */
    private val collapsedExtraIds = mutableSetOf<Long>()
    /** Nội dung đã hiển thị lần trước — để biết lời giải / phần giải thích thêm vừa thay đổi mà chạy hiệu ứng. */
    private val lastStepsHash = mutableMapOf<Long, Int>()
    private val lastExtraText = mutableMapOf<Long, String>()
    private val animatedAiSignatures = mutableSetOf<String>()
    /** Tin nhắn đã chạy hiệu ứng xuất hiện (mỗi tin chỉ 1 lần). */
    private val enteredIds = mutableSetOf<Long>()

    /** Bong bóng mới trượt nhẹ lên + hiện dần (người dùng từ phải, AI từ trái). */
    private fun playEnterAnimation(view: android.view.View, fromRight: Boolean) {
        val d = view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = 18f * d
        view.translationX = (if (fromRight) 10f else -10f) * d
        view.animate().alpha(1f).translationY(0f).translationX(0f)
            .setDuration(340L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f))
            .start()
    }

    /**
     * Gọi khi ViewModel xử lý xong 1 yêu cầu (thành công hoặc lỗi): bỏ trạng thái "đang soạn" của các hộp
     * Giải thích thêm còn treo (vd AI lỗi ⇒ hộp không kẹt mãi ở "Đang soạn…").
     */
    fun onImproveFinished() {
        if (pendingExtraIds.isEmpty()) return
        val ids = pendingExtraIds.toSet()
        pendingExtraIds.clear()
        currentList.forEachIndexed { index, msg -> if (msg.localId in ids) notifyItemChanged(index) }
    }

    override fun getItemViewType(position: Int): Int {
        val item = getItem(position)
        return if (item.sender == ChatRepositoryImpl.SENDER_AI) VIEW_TYPE_AI else VIEW_TYPE_USER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_AI) {
            AiMessageViewHolder(ItemMessageAiBinding.inflate(inflater, parent, false))
        } else {
            UserMessageViewHolder(ItemMessageUserBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is UserMessageViewHolder -> holder.bind(item)
            is AiMessageViewHolder -> holder.bind(item)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (holder is AiMessageViewHolder && payloads.isNotEmpty() && payloads.all { it === xpPayload }) {
            holder.bindXp(getItem(position))
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        // View tái sử dụng giữa lúc đang chạy hiệu ứng xuất hiện ⇒ trả về trạng thái hiển thị bình thường
        holder.itemView.animate().cancel()
        holder.itemView.alpha = 1f
        holder.itemView.translationX = 0f
        holder.itemView.translationY = 0f
        if (holder is AiMessageViewHolder) {
            holder.cancelTypewriter()
        } else if (holder is UserMessageViewHolder) {
            holder.clearAttachment()
        }
    }

    inner class UserMessageViewHolder(
        private val binding: ItemMessageUserBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun clearAttachment() { binding.ivUserAttachment.load(null) }

        fun bind(item: MessageEntity) {
            clearAttachment()
            val content = item.content

            // 1. Trường hợp tin nhắn bị chặn từ ngữ tục tĩu / chửi bậy (#m-guard)
            if (content.startsWith(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)) {
                val masked = content.removePrefix(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)
                    .ifBlank { "••••• •••• ••••••• •••" }
                binding.layoutUserBubble.isVisible = true
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.text = masked
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#04201D"))
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    binding.layoutUserBubble.setRenderEffect(
                        android.graphics.RenderEffect.createBlurEffect(
                            10f,
                            10f,
                            android.graphics.Shader.TileMode.DECAL
                        )
                    )
                }
                binding.layoutUserBubble.alpha = 0.85f
                binding.tvUserContent.setShadowLayer(8f, 0f, 0f, com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#04201D"))
                binding.cardUserImage.isVisible = false
                binding.layoutPdfBadge.isVisible = false
                binding.layoutUserMetaRow.isVisible = false
                binding.layoutBlockedCard.isVisible = true
                binding.layoutRateLimitCard.isVisible = false
                binding.layoutQuotaCard.isVisible = false
                return
            }

            // 2. Trường hợp gửi quá nhanh / spam (#m-guard)
            if (content.startsWith(ChatRepositoryImpl.RATE_LIMIT_MESSAGE_PREFIX)) {
                val sec = content.removePrefix(ChatRepositoryImpl.RATE_LIMIT_MESSAGE_PREFIX)
                    .trim()
                    .toIntOrNull() ?: 20
                binding.layoutUserBubble.isVisible = false
                binding.layoutUserMetaRow.isVisible = false
                binding.layoutBlockedCard.isVisible = false
                binding.layoutRateLimitCard.isVisible = true
                binding.tvRateLimitBody.text = "Chờ $sec giây rồi gửi tiếp để hệ thống xử lý ổn định."
                binding.layoutQuotaCard.isVisible = false
                return
            }

            // 3. Trường hợp hết lượt hỏi hôm nay (#m-guard)
            if (content.startsWith(ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX)) {
                val maxQuota = content.removePrefix(ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX)
                    .trim()
                    .toIntOrNull() ?: AppConstants.Defaults.CHAT_PER_DAY
                binding.layoutUserBubble.isVisible = false
                binding.layoutUserMetaRow.isVisible = false
                binding.layoutBlockedCard.isVisible = false
                binding.layoutRateLimitCard.isVisible = false
                binding.layoutQuotaCard.isVisible = true
                binding.tvQuotaCardTitle.text = "Đã dùng hết $maxQuota/$maxQuota câu hỏi hôm nay"
                binding.btnQuotaSaved.setOnClickListener { onOpenSavedClick() }
                binding.btnQuotaGame.setOnClickListener { onOpenGameClick() }
                return
            }

            // 4. Tin nhắn câu hỏi hợp lệ bình thường
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                binding.layoutUserBubble.setRenderEffect(null)
            }
            binding.layoutUserBubble.alpha = 1.0f
            binding.tvUserContent.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            binding.layoutUserBubble.isVisible = true
            binding.layoutUserMetaRow.isVisible = true
            binding.layoutBlockedCard.isVisible = false
            binding.layoutRateLimitCard.isVisible = false
            binding.layoutQuotaCard.isVisible = false

            binding.tvUserContent.text = content

            val isPendingOffline = item.requestState == AppConstants.RequestState.RECEIVED
            val isFailed = item.requestState == AppConstants.RequestState.FAILED

            if (isPendingOffline || isFailed) {
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user_pending)
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#E2F1EE"))
            } else {
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#04201D"))
            }

            // D: dùng chung trình xem với Lịch sử/Ôn tập, truyền UID; không truyền đường dẫn tùy ý.
            binding.cardUserImage.setOnClickListener { onAttachmentClick?.invoke(item) }
            binding.layoutPdfBadge.setOnClickListener { onAttachmentClick?.invoke(item) }
            binding.cardUserImage.contentDescription = binding.root.context.getString(R.string.d_attachment_open)
            binding.layoutPdfBadge.contentDescription = binding.root.context.getString(R.string.d_attachment_open)
            // Hiển thị tệp đính kèm (ảnh JPG/PNG hoặc PDF)
            val attachmentPath = item.localAttachmentUri ?: item.imageUrl
            if (!attachmentPath.isNullOrBlank()) {
                val isPdf = attachmentPath.lowercase(Locale.ROOT).endsWith(".pdf")
                if (isPdf) {
                    binding.cardUserImage.isVisible = false
                    binding.layoutPdfBadge.isVisible = true
                    val fileName = File(attachmentPath).name.ifBlank { "Tài liệu đề bài.pdf" }
                    binding.tvPdfBadgeName.text = "📄 $fileName"
                } else {
                    binding.layoutPdfBadge.isVisible = false
                    binding.cardUserImage.isVisible = true
                    // Giải mã thumbnail bằng Coil trên IO, có giới hạn; không tải Storage/HTTP.
                    val local = item.localAttachmentUri?.takeIf {
                        it.startsWith(File(binding.root.context.filesDir, "attachments").path + File.separator)
                    }?.let(::File)
                    binding.ivUserAttachment.load(local) {
                        size(720)
                        error(R.drawable.ic_chat_file)
                    }
                }
            } else {
                binding.cardUserImage.isVisible = false
                binding.layoutPdfBadge.isVisible = false
            }

            val timeText = formatTime(item.createdAt).ifBlank { "09:12" }
            val statusLabel = when (item.requestState) {
                AppConstants.RequestState.RECEIVED -> "🕒 Sẽ gửi khi có mạng"
                AppConstants.RequestState.PROCESSING -> "Đang phân tích câu hỏi…"
                AppConstants.RequestState.FAILED -> "Chưa gửi được"
                else -> "✓ Đã đồng bộ"
            }
            binding.tvUserMeta.text = if (isPendingOffline) statusLabel else "$timeText · $statusLabel"
            binding.tvUserMeta.setTextColor(
                when (item.requestState) {
                    AppConstants.RequestState.RECEIVED -> com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#FBBF24")
                    AppConstants.RequestState.FAILED -> com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#F87171")
                    else -> com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#6F8C87")
                }
            )

            binding.btnUserRetry.isVisible = isFailed || isPendingOffline
            binding.btnUserRetry.text = if (isPendingOffline) "Gửi ngay" else "Thử lại"
            binding.btnUserRetry.setOnClickListener {
                onRetryClick(item.localId)
            }
        }
    }

    inner class AiMessageViewHolder(
        private val binding: ItemMessageAiBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private val streamHandler = Handler(Looper.getMainLooper())

        fun cancelTypewriter() {
            streamHandler.removeCallbacksAndMessages(null)
            extraPulse?.cancel()
        }

        fun bindXp(item: MessageEntity) {
            val amount = xpByMessageUid[item.uid.lowercase(Locale.ROOT)] ?: 0L
            binding.layoutAiXpBadge.isVisible = amount > 0
            binding.tvAiXpBadge.text = if (amount > 0)
                binding.root.context.getString(R.string.d_chat_xp_badge, amount) else ""
            binding.tvAiXpBadge.contentDescription = if (amount > 0)
                binding.root.context.getString(R.string.d_chat_xp_received_description, amount) else null
        }

        fun bind(item: MessageEntity) {
            cancelTypewriter()
            bindXp(item)
            val parsed = ChatRepositoryImpl.parseStructuredAiMessage(item.content)

            binding.tvAiSubjectTag.text = displaySubjectName(parsed.subject)
            binding.tvAiDifficultyTag.text = "Độ khó: ${displayDifficultyName(parsed.difficulty)}"
            binding.tvAiTopicTag.text = deriveTopicBadge(parsed.summary, parsed.stepsMarkdown)

            // Chỉ chạy hiệu ứng gõ chữ khi câu trả lời MỚI hoặc LỜI GIẢI vừa đổi ("Ngắn gọn hơn").
            // Đổi bookmark / thêm "Giải thích thêm" không làm cả câu trả lời gõ lại từ đầu.
            val stepsHash = parsed.stepsMarkdown.hashCode()
            val prevStepsHash = lastStepsHash.put(item.localId, stepsHash)
            val stepsRewritten = prevStepsHash != null && prevStepsHash != stepsHash
            val isFreshAiReply = (System.currentTimeMillis() - item.createdAt) < 25_000L
            val signature = "${item.localId}_$stepsHash"
            val shouldAnimateTypewriter = (isFreshAiReply || stepsRewritten) && animatedAiSignatures.add(signature)

            val conceptFormatted = formatBulletLines(parsed.keyConcept)
            val mistakeFormatted = formatBulletLines(parsed.commonMistake)

            if (shouldAnimateTypewriter) {
                bindStructuredStepsStreaming(
                    markdownText = parsed.stepsMarkdown,
                    conceptText = conceptFormatted,
                    mistakeText = mistakeFormatted
                )
            } else {
                bindStructuredSteps(parsed.stepsMarkdown)
                binding.layoutConceptBox.isVisible = conceptFormatted.isNotBlank()
                binding.tvConceptContent.text = conceptFormatted
                binding.layoutMistakeBox.isVisible = mistakeFormatted.isNotBlank()
                binding.tvMistakeContent.text = mistakeFormatted
            }

            bindExtraExplain(item.localId, parsed.extraExplain)

            if (item.bookmark) {
                binding.btnMsgBookmark.text = "Đã lưu"
                binding.btnMsgBookmark.setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#FCD34D"))
                binding.ivMsgBookmark.setImageResource(R.drawable.ic_chat_bookmark_filled)
                binding.layoutBtnBookmark.setBackgroundResource(R.drawable.bg_chat_action_btn_on)
            } else {
                binding.btnMsgBookmark.text = "Lưu"
                binding.btnMsgBookmark.setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#A2BCB7"))
                binding.ivMsgBookmark.setImageResource(R.drawable.ic_chat_bookmark)
                binding.layoutBtnBookmark.setBackgroundResource(R.drawable.bg_chat_action_btn)
            }

            binding.layoutBtnBookmark.setOnClickListener {
                onBookmarkClick(item.localId)
            }
            binding.layoutBtnMoreDetail.setOnClickListener {
                val id = item.localId
                when {
                    id in pendingExtraIds -> Unit                                  // đang soạn — bỏ qua bấm thừa
                    parsed.extraExplain.isNotBlank() -> {                           // đã có ⇒ thu gọn / mở lại
                        if (!collapsedExtraIds.remove(id)) collapsedExtraIds.add(id)
                        bindExtraExplain(id, parsed.extraExplain)
                    }
                    else -> {                                                       // chưa có ⇒ nhờ AI soạn
                        pendingExtraIds.add(id)
                        bindExtraExplain(id, parsed.extraExplain)
                        onImproveClick(id, ImproveAnswerUseCase.MODE_MORE_DETAIL)
                    }
                }
            }
            binding.layoutBtnShorter.setOnClickListener {
                onImproveClick(item.localId, ImproveAnswerUseCase.MODE_SHORTER)
            }
            binding.layoutBtnReport.setOnClickListener {
                onReportClick(item.localId)
            }
        }

        private var extraPulse: android.animation.ObjectAnimator? = null

        /**
         * Hộp "Giải thích thêm": đang soạn ⇒ tiêu đề nhấp nháy · có nội dung ⇒ hiện (trượt + mờ dần khi vừa về) ·
         * người dùng thu gọn ⇒ ẩn. Nhãn nút đổi theo trạng thái.
         */
        private fun bindExtraExplain(messageId: Long, extraText: String) {
            if (extraText.isNotBlank()) pendingExtraIds.remove(messageId)
            val loading = messageId in pendingExtraIds
            val hasExtra = extraText.isNotBlank()
            val collapsed = messageId in collapsedExtraIds
            val prevExtra = lastExtraText.put(messageId, extraText)
            val justArrived = hasExtra && prevExtra != null && prevExtra != extraText

            extraPulse?.cancel()
            binding.tvExtraExplainTitle.alpha = 1f
            val box = binding.layoutExtraExplainBox
            box.isVisible = loading || (hasExtra && !collapsed)

            if (loading) {
                binding.tvExtraExplainTitle.text = "Đang soạn giải thích thêm…"
                binding.tvExtraExplainContent.isVisible = false
                extraPulse = android.animation.ObjectAnimator.ofFloat(binding.tvExtraExplainTitle, "alpha", 1f, 0.35f).apply {
                    duration = 650
                    repeatMode = android.animation.ValueAnimator.REVERSE
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
            } else if (hasExtra) {
                binding.tvExtraExplainTitle.text = "Giải thích thêm"
                binding.tvExtraExplainContent.isVisible = true
                markwon.setMarkdown(
                    binding.tvExtraExplainContent,
                    com.aistudymentor.utils.MathText.toReadable(extraText)
                )
                if (justArrived && box.isVisible) {
                    box.alpha = 0f
                    box.translationY = 16f
                    box.animate().alpha(1f).translationY(0f).setDuration(320)
                        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                }
            }

            binding.btnMsgMoreDetail.text = when {
                loading -> "Đang soạn…"
                hasExtra && collapsed -> "Xem giải thích"
                hasExtra -> "Ẩn giải thích"
                else -> binding.root.context.getString(R.string.chat_action_more_detail)
            }
        }

        private fun bindStructuredSteps(markdownText: String) {
            val cleanedText = stripMarkdownNoise(markdownText)
            val lines = cleanedText.lines().map { it.trim() }.filter { it.isNotBlank() }
            val stepRegex = Regex("^(?:\\*\\*)?Bước\\s*(\\d+)[:.]?(?:\\*\\*)?\\s*(.+)$", RegexOption.IGNORE_CASE)

            val introLines = mutableListOf<String>()
            val steps = mutableListOf<Pair<String, String>>()
            val outroLines = mutableListOf<String>()

            for (line in lines) {
                val match = stepRegex.find(line)
                if (match != null) {
                    steps.add(match.groupValues[1] to stripMarkdownNoise(match.groupValues[2].trim()))
                } else if (steps.isEmpty()) {
                    introLines.add(stripMarkdownNoise(line))
                } else {
                    outroLines.add(stripMarkdownNoise(line))
                }
            }

            if (steps.isNotEmpty()) {
                val introText = introLines.joinToString("\n")
                binding.tvAiIntro.isVisible = introText.isNotBlank()
                if (introText.isNotBlank()) {
                    binding.tvAiIntro.text = styleSectionHeadings(introText, com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))
                }

                binding.layoutStepsList.isVisible = true
                binding.layoutStepsList.removeAllViews()
                val ctx = binding.root.context
                val density = ctx.resources.displayMetrics.density

                steps.forEachIndexed { idx, (numStr, bodyStr) ->
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.TOP
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (idx > 0) topMargin = (12 * density).toInt()
                        }
                    }

                    val badge = TextView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            (24 * density).toInt(),
                            (24 * density).toInt()
                        ).apply {
                            marginEnd = (10 * density).toInt()
                        }
                        setBackgroundResource(R.drawable.bg_chat_step_num)
                        gravity = Gravity.CENTER
                        text = numStr
                        setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTypeface(typeface, Typeface.BOLD)
                    }

                    val stepBody = TextView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                        setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#E2F1EE"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        setLineSpacing((5 * density), 1f)
                        text = bodyStr
                    }

                    row.addView(badge)
                    row.addView(stepBody)
                    binding.layoutStepsList.addView(row)
                }

                val outroText = outroLines.joinToString("\n\n")
                binding.tvAiStepsMarkdown.isVisible = outroText.isNotBlank()
                if (outroText.isNotBlank()) {
                    binding.tvAiStepsMarkdown.text = styleSectionHeadings(outroText, com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))
                }
            } else {
                binding.tvAiIntro.isVisible = false
                binding.layoutStepsList.isVisible = false
                binding.tvAiStepsMarkdown.isVisible = true
                binding.tvAiStepsMarkdown.text = styleSectionHeadings(cleanedText, com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))
            }
        }

        /**
         * Hiệu ứng gõ chữ từ từ (Typewriter / Streaming) cho câu trả lời mới của AI:
         * Viết lần lượt từ đầu đến cuối để người dùng vừa đọc vừa tự vuốt xuống theo ý muốn.
         */
        private fun bindStructuredStepsStreaming(
            markdownText: String,
            conceptText: String,
            mistakeText: String
        ) {
            val cleanedText = stripMarkdownNoise(markdownText)
            val lines = cleanedText.lines().map { it.trim() }.filter { it.isNotBlank() }
            val stepRegex = Regex("^(?:\\*\\*)?Bước\\s*(\\d+)[:.]?(?:\\*\\*)?\\s*(.+)$", RegexOption.IGNORE_CASE)

            val introLines = mutableListOf<String>()
            val steps = mutableListOf<Pair<String, String>>()
            val outroLines = mutableListOf<String>()

            for (line in lines) {
                val match = stepRegex.find(line)
                if (match != null) {
                    steps.add(match.groupValues[1] to stripMarkdownNoise(match.groupValues[2].trim()))
                } else if (steps.isEmpty()) {
                    introLines.add(stripMarkdownNoise(line))
                } else {
                    outroLines.add(stripMarkdownNoise(line))
                }
            }

            // Ban đầu ẩn các hộp phía dưới để hiện lần lượt từ trên xuống dưới khi gõ xong
            binding.layoutConceptBox.isVisible = false
            binding.layoutMistakeBox.isVisible = false

            val segments = mutableListOf<Pair<TextView, String>>()

            if (steps.isNotEmpty()) {
                val introText = introLines.joinToString("\n")
                binding.tvAiIntro.isVisible = introText.isNotBlank()
                binding.tvAiIntro.text = ""
                if (introText.isNotBlank()) {
                    segments.add(binding.tvAiIntro to introText)
                }

                binding.layoutStepsList.isVisible = true
                binding.layoutStepsList.removeAllViews()
                val ctx = binding.root.context
                val density = ctx.resources.displayMetrics.density

                steps.forEachIndexed { idx, (numStr, bodyStr) ->
                    val row = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.TOP
                        isVisible = false
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            if (idx > 0) topMargin = (12 * density).toInt()
                        }
                    }

                    val badge = TextView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            (24 * density).toInt(),
                            (24 * density).toInt()
                        ).apply {
                            marginEnd = (10 * density).toInt()
                        }
                        setBackgroundResource(R.drawable.bg_chat_step_num)
                        gravity = Gravity.CENTER
                        text = numStr
                        setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTypeface(typeface, Typeface.BOLD)
                    }

                    val stepBody = TextView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                        setTextColor(com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#E2F1EE"))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        setLineSpacing((5 * density), 1f)
                        text = ""
                    }

                    row.addView(badge)
                    row.addView(stepBody)
                    binding.layoutStepsList.addView(row)
                    segments.add(stepBody to bodyStr)
                }

                val outroText = outroLines.joinToString("\n\n")
                binding.tvAiStepsMarkdown.isVisible = false
                binding.tvAiStepsMarkdown.text = ""
                if (outroText.isNotBlank()) {
                    segments.add(binding.tvAiStepsMarkdown to outroText)
                }
            } else {
                binding.tvAiIntro.isVisible = false
                binding.layoutStepsList.isVisible = false
                binding.tvAiStepsMarkdown.isVisible = true
                binding.tvAiStepsMarkdown.text = ""
                if (cleanedText.isNotBlank()) {
                    segments.add(binding.tvAiStepsMarkdown to cleanedText)
                }
            }

            if (conceptText.isNotBlank()) {
                binding.tvConceptContent.text = ""
                segments.add(binding.tvConceptContent to conceptText)
            }
            if (mistakeText.isNotBlank()) {
                binding.tvMistakeContent.text = ""
                segments.add(binding.tvMistakeContent to mistakeText)
            }

            runTypewriterQueue(segments, 0)
        }

        private fun runTypewriterQueue(
            segments: List<Pair<TextView, String>>,
            segmentIndex: Int
        ) {
            if (segmentIndex >= segments.size) return
            val (targetView, fullText) = segments[segmentIndex]

            // Bật hiển thị container tương ứng khi bắt đầu gõ tới phần đó
            targetView.isVisible = true
            (targetView.parent as? android.view.View)?.isVisible = true

            val words = fullText.split(Regex("(?<=\\s)"))
            val totalWords = words.size
            if (totalWords == 0) {
                runTypewriterQueue(segments, segmentIndex + 1)
                return
            }

            val wordsPerTick = when {
                totalWords > 120 -> 3
                totalWords > 50 -> 2
                else -> 1
            }
            val tickDelayMs = 26L
            var currentWordIndex = 0
            val builder = StringBuilder()

            val runnable = object : Runnable {
                override fun run() {
                    val end = (currentWordIndex + wordsPerTick).coerceAtMost(totalWords)
                    while (currentWordIndex < end) {
                        builder.append(words[currentWordIndex])
                        currentWordIndex++
                    }
                    targetView.text = styleSectionHeadings(builder.toString(), com.aistudymentor.utils.ThemeColors.parseColor(binding.root.context, "#5EEAD4"))

                    if (currentWordIndex < totalWords) {
                        streamHandler.postDelayed(this, tickDelayMs)
                    } else {
                        streamHandler.postDelayed(
                            { runTypewriterQueue(segments, segmentIndex + 1) },
                            60L
                        )
                    }
                }
            }
            streamHandler.post(runnable)
        }
    }

    companion object {
        private const val VIEW_TYPE_USER = 1
        private const val VIEW_TYPE_AI = 2
        /** Chỉ tin nhắn vừa tạo trong khoảng này mới chạy hiệu ứng xuất hiện (mở lại hội thoại cũ thì không). */
        private const val ENTER_ANIM_WINDOW_MS = 4_000L

        private val HEADING_COLOR = Color.parseColor("#5EEAD4")
        private val HEADING_LINE = Regex("^[^.!?]{2,60}:$")
        private val LEAD_LABEL = Regex("^(Kết luận|Đáp án|Đáp số|Ý nghĩa|Lưu ý|Hình minh họa)\\s*:", RegexOption.IGNORE_CASE)

        /**
         * Tô đậm màu teal các dòng tiêu đề đoạn (dòng ngắn kết thúc bằng ":" — phong cách "Chi tiết")
         * và nhãn đầu dòng "Kết luận:", "Đáp án:"… để lời giải dễ đọc. Giữ nguyên bảng màu của app.
         */
        fun styleSectionHeadings(text: String, headingColor: Int = HEADING_COLOR): CharSequence {
            val out = android.text.SpannableStringBuilder(text)
            var start = 0
            for (line in text.split('\n')) {
                val trimmed = line.trim()
                val headingEnd = when {
                    HEADING_LINE.matches(trimmed) -> line.length
                    else -> LEAD_LABEL.find(trimmed)?.let { m -> line.indexOf(trimmed) + m.range.last + 1 } ?: 0
                }
                if (headingEnd > 0) {
                    val s = start
                    val e = start + headingEnd
                    out.setSpan(android.text.style.StyleSpan(Typeface.BOLD), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    out.setSpan(android.text.style.ForegroundColorSpan(headingColor), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                start += line.length + 1
            }
            return out
        }

        private object DiffCallback : DiffUtil.ItemCallback<MessageEntity>() {
            override fun areItemsTheSame(oldItem: MessageEntity, newItem: MessageEntity): Boolean =
                oldItem.localId == newItem.localId

            override fun areContentsTheSame(oldItem: MessageEntity, newItem: MessageEntity): Boolean =
                oldItem == newItem
        }

        private fun formatTime(epochMillis: Long): String {
            return try {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMillis))
            } catch (_: Exception) {
                "09:12"
            }
        }

        private fun stripMarkdownNoise(raw: String): String {
            return com.aistudymentor.utils.MathText.toReadable(raw)
                .replace(Regex("```[a-zA-Z]*"), "")
                .replace("```", "")
                .replace(Regex("(?m)^\\s*#+\\s*"), "")
                .replace(Regex("#{2,}"), "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(Regex("(?m)^\\s*(?:---|\\*\\*\\*|___)\\s*$"), "")
                .replace(Regex("(?m)^[ \\t]*[-*][ \\t]+"), "• ")
                .trim()
        }

        private fun formatBulletLines(raw: String): String {
            return stripMarkdownNoise(raw)
                .lines()
                .map { line ->
                    line.replace("💡", "")
                        .replace("⚠️", "")
                        .replace("✨", "")
                        .trim()
                        .removePrefix("•")
                        .removePrefix("-")
                        .removePrefix("*")
                        .trim()
                }
                .filter { it.isNotBlank() }
                .joinToString("\n") { line -> "• $line" }
        }

        private fun deriveTopicBadge(summary: String, stepsMarkdown: String): String {
            val cleanSummary = summary.removePrefix("Đề bài:").trim()
            if (cleanSummary.isNotBlank() && cleanSummary.length <= 32) {
                return cleanSummary
            }
            val combined = "$summary $stepsMarkdown".lowercase(Locale.ROOT)
            return when {
                combined.contains("bậc hai") || combined.contains("x²") || combined.contains("x^2") -> "Phương trình bậc hai"
                combined.contains("pytago") -> "Định lý Pytago"
                combined.contains("newton") -> "Định luật Newton"
                combined.contains("used to") -> "Cấu trúc used to"
                combined.contains("quang hợp") || combined.contains("lá cây") || combined.contains("diệp lục") -> "Quang hợp & Diệp lục"
                cleanSummary.isNotBlank() -> cleanSummary.take(28) + "…"
                else -> "Kiến thức trọng tâm"
            }
        }

        fun displaySubjectName(codeOrLabel: String): String = when (codeOrLabel.uppercase(Locale.ROOT)) {
            AppConstants.Subject.MATH -> "Toán"
            AppConstants.Subject.PHYSICS -> "Vật lý"
            AppConstants.Subject.CHEMISTRY -> "Hóa học"
            AppConstants.Subject.BIOLOGY -> "Sinh học"
            AppConstants.Subject.LITERATURE -> "Ngữ văn"
            AppConstants.Subject.ENGLISH -> "Tiếng Anh"
            AppConstants.Subject.HISTORY -> "Lịch sử"
            AppConstants.Subject.GEOGRAPHY -> "Địa lý"
            AppConstants.Subject.CIVICS -> "GDCD / GDKT&PL"
            AppConstants.Subject.INFORMATICS -> "Tin học"
            AppConstants.Subject.TECHNOLOGY -> "Công nghệ"
            AppConstants.Subject.OTHER -> "Môn khác"
            // Môn đại học / chuyên ngành AI tự ghi (vd "Kinh tế vi mô") — hiển thị nguyên văn, không ép về Toán
            else -> codeOrLabel.trim().ifBlank { "Chưa xác định" }
        }

        fun displayDifficultyName(codeOrLabel: String): String = when (codeOrLabel.uppercase(Locale.ROOT)) {
            AppConstants.Difficulty.EASY -> "Dễ"
            AppConstants.Difficulty.MEDIUM -> "Trung bình"
            AppConstants.Difficulty.HARD -> "Khó"
            AppConstants.Difficulty.MIXED -> "Hỗn hợp"
            else -> codeOrLabel.ifBlank { "Dễ" }
        }
    }
}
