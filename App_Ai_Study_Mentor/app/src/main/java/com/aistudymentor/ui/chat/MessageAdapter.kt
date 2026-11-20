package com.aistudymentor.ui.chat

import android.graphics.BitmapFactory
import com.aistudymentor.utils.Pal
import coil3.request.error
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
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
import coil3.load
import coil3.network.httpHeaders
import coil3.request.crossfade
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.DifficultyStyle
import com.aistudymentor.utils.StepSplitter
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
    private val onSuggestedClick: (prompt: String) -> Unit = {},
    private val onAttachmentClick: ((MessageEntity) -> Unit)? = null
) : ListAdapter<MessageEntity, RecyclerView.ViewHolder>(DiffCallback) {

    /** Bộ dựng Generative UI (Markwon riêng có LaTeX + bảng); tạo 1 lần từ context lúc bind đầu tiên. */
    private var genUiRenderer: GenUiRenderer? = null

    /** (hộiThoạiId, thờiĐiểmTạo) ⇒ tin AI này vừa được nhận theo luồng (streaming) nên KHÔNG gõ chữ giả lần hai. */
    var wasStreamed: (conversationLocalId: Long, createdAt: Long) -> Boolean = { _, _ -> false }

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
    private val expandedNoteIds = mutableSetOf<Long>()
    /** Nội dung đã hiển thị lần trước — để biết lời giải / phần giải thích thêm vừa thay đổi mà chạy hiệu ứng. */
    private val lastStepsHash = mutableMapOf<Long, Int>()
    private val lastExtraText = mutableMapOf<Long, String>()
    private val animatedAiSignatures = mutableSetOf<String>()
    /** Tin nhắn đã chạy hiệu ứng xuất hiện (mỗi tin chỉ 1 lần). */
    private val enteredIds = mutableSetOf<Long>()
    /** Phong cách Từng bước: số bước đã lộ cho mỗi tin AI (mặc định 1); "Đã hiểu" tăng dần. */
    private val revealedSteps = mutableMapOf<Long, Int>()
    /** Số bước đã CHẠY hiệu ứng lộ ra cho mỗi tin — để bước mới trượt vào, bước cũ không nháy lại khi cuộn. */
    private val animatedReveal = mutableMapOf<Long, Int>()
    /** Giải thích sâu INLINE cho từng bước (id ⇒ bước 0-based ⇒ nội dung). */
    private val stepExplanations = mutableMapOf<Long, MutableMap<Int, String>>()
    /** Bước vừa bấm "Chưa hiểu" gần nhất — để gắn giải thích AI trả về đúng bước đó. */
    private val lastAskedStep = mutableMapOf<Long, Int>()
    /** Bước đang chờ AI giảng kỹ hơn (hiện dòng "đang giảng…"). */
    private val pendingStepExplain = mutableMapOf<Long, Int>()
    /** Nội dung giải thích đã gắn vào bước (tránh gắn lại khi tin rebind). */
    private val lastStepExtraConsumed = mutableMapOf<Long, String>()
    /** Tin từng bước đã bấm "Đã hiểu" ở bước CUỐI ⇒ hiện kết luận, ẩn câu hỏi. */
    private val finishedSteps = mutableSetOf<Long>()
    /** Tin hiển thị dạng từng bước ⇒ ẩn hộp "Giải thích thêm" chung (giải thích inline theo bước). */
    private val stepMessageIds = mutableSetOf<Long>()
    /** Số lần đã bấm "Chưa hiểu" cho từng bước (id ⇒ bước 0-based ⇒ số lần) — lần sau giảng sâu hơn. */
    private val stepExplainCount = mutableMapOf<Long, MutableMap<Int, Int>>()

    /** Cách hiển thị lời giải: chữ liền · đủ các bước (xem lại) · lộ dần từng bước có nút. */
    private enum class StepView { PLAIN, ALL_STEPS, INTERACTIVE }

    /** Bong bóng mới trượt nhẹ lên + hiện dần (người dùng từ phải, AI từ trái). Mỗi tin chỉ 1 lần, chỉ tin vừa tạo. */
    private fun maybePlayEnter(view: android.view.View, item: MessageEntity, fromRight: Boolean) {
        if (!enteredIds.add(item.localId)) return
        if (System.currentTimeMillis() - item.createdAt > ENTER_ANIM_WINDOW_MS) return
        val d = view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = 18f * d
        view.translationX = (if (fromRight) 10f else -10f) * d
        view.animate().alpha(1f).translationY(0f).translationX(0f)
            .setDuration(340L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f))
            .start()
    }

    /** Bước Từng bước vừa lộ ra: trượt lên + hiện dần. */
    private fun playStepReveal(view: android.view.View) {
        val d = view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = 16f * d
        view.animate().alpha(1f).translationY(0f)
            .setDuration(300L)
            .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
            .start()
    }

    /** Phản hồi khi chạm: thu nhỏ nhẹ rồi nảy lại (OvershootInterpolator). */
    private fun bounce(view: android.view.View) {
        view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80L)
            .withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(150L)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
            }.start()
    }

    /**
     * Gọi khi ViewModel xử lý xong 1 yêu cầu (thành công hoặc lỗi): bỏ trạng thái "đang soạn" của các hộp
     * Giải thích thêm còn treo (vd AI lỗi ⇒ hộp không kẹt mãi ở "Đang soạn…").
     */
    fun onImproveFinished() {
        val ids = (pendingExtraIds + pendingStepExplain.keys).toSet()
        if (ids.isEmpty()) return
        pendingExtraIds.clear()
        pendingStepExplain.clear()   // tắt dòng "đang giảng…" dù AI xong hay lỗi (giải thích đã gắn inline qua lastAskedStep)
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
        holder.itemView.scaleX = 1f
        holder.itemView.scaleY = 1f
        if (holder is AiMessageViewHolder) {
            holder.cancelTypewriter()
            holder.releaseGenUi()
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
            maybePlayEnter(binding.root, item, fromRight = true)

            // 1. Trường hợp tin nhắn bị chặn từ ngữ tục tĩu / chửi bậy (#m-guard)
            if (content.startsWith(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)) {
                val masked = content.removePrefix(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)
                    .ifBlank { "••••• •••• ••••••• •••" }
                binding.layoutUserBubble.isVisible = true
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.text = masked
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.on_teal))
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
                binding.tvUserContent.setShadowLayer(8f, 0f, 0f, com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.on_teal))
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
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink))
            } else {
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.on_teal))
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

            val timeText = formatTime(item.createdAt).ifBlank { "" }
            val statusLabel = when (item.requestState) {
                AppConstants.RequestState.RECEIVED -> "🕒 Sẽ gửi khi có mạng"
                AppConstants.RequestState.PROCESSING -> "Đang phân tích câu hỏi…"
                AppConstants.RequestState.FAILED -> "Chưa gửi được"
                else -> "✓ Đã đồng bộ"
            }
            binding.tvUserMeta.text = if (isPendingOffline) statusLabel else "$timeText · $statusLabel"
            binding.tvUserMeta.setTextColor(
                when (item.requestState) {
                    AppConstants.RequestState.RECEIVED -> Pal.SUN_STRONG
                    AppConstants.RequestState.FAILED -> Pal.BAD
                    else -> com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink_3)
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

        /** Hủy mọi WebView sơ đồ Mermaid (khối GenUI và hình xen giữa bài) khi view bị tái sử dụng (tránh rò rỉ). */
        fun releaseGenUi() {
            genUiRenderer?.destroyWebViews(binding.layoutGenUi)
            genUiRenderer?.destroyWebViews(binding.layoutStepsList)
        }

        /** Hình của tin đang bind (ảnh thật / đồ thị / sơ đồ / ảnh AI), đánh số theo dòng giữ chỗ trong lời giải. */
        private var media: List<com.aistudymentor.utils.AnswerMedia.Media> = emptyList()

        private fun renderer(): GenUiRenderer =
            genUiRenderer ?: GenUiRenderer(binding.root.context).also { genUiRenderer = it }

        private fun clearStepsList() {
            genUiRenderer?.destroyWebViews(binding.layoutStepsList)
            binding.layoutStepsList.removeAllViews()
        }

        /**
         * Thêm vào [container] lần lượt các đoạn chữ và hình của [text] (đã làm sạch, còn dòng giữ chỗ) đúng thứ tự AI viết.
         * [renderText] đặt chữ cho từng đoạn (chỉ số đoạn trong bài, nội dung) — vd. tô đậm tên bước ở đoạn đầu.
         */
        private fun addRichPieces(
            container: LinearLayout,
            text: String,
            renderText: (TextView, Int, String) -> Unit = { tv, _, t -> tv.text = styleSectionHeadings(t) }
        ) {
            val ctx = container.context
            val density = ctx.resources.displayMetrics.density
            com.aistudymentor.utils.AnswerMedia.pieces(text, media).forEachIndexed { i, piece ->
                val view = when (piece) {
                    is com.aistudymentor.utils.AnswerMedia.Piece.Text -> TextView(ctx).apply {
                        setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink))
                        setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body)
                        setLineSpacing(6 * density, 1f)
                        justify(this)
                        renderText(this, i, piece.text)
                    }
                    is com.aistudymentor.utils.AnswerMedia.Piece.Visual -> mediaView(ctx, piece.media) ?: return@forEachIndexed
                }
                view.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, view.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (container.childCount > 0) topMargin = ((if (piece is com.aistudymentor.utils.AnswerMedia.Piece.Visual) 12 else 8) * density).toInt()
                }
                container.addView(view)
            }
        }

        private fun mediaView(ctx: android.content.Context, item: com.aistudymentor.utils.AnswerMedia.Media): android.view.View? = when (item) {
            is com.aistudymentor.utils.AnswerMedia.Media.Photo -> photoView(ctx, item.card)
            is com.aistudymentor.utils.AnswerMedia.Media.Graph -> renderer().graphView(ctx, item.block)
            is com.aistudymentor.utils.AnswerMedia.Media.Diagram -> renderer().diagramView(ctx, item.code)
            is com.aistudymentor.utils.AnswerMedia.Media.Code -> AnswerTextStyle.codeCard(ctx, item)
            is com.aistudymentor.utils.AnswerMedia.Media.Table -> TextView(ctx).apply {
                setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink))
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body)
                markwon.setMarkdown(this, com.aistudymentor.utils.MathText.toReadable(item.markdown))
            }
            is com.aistudymentor.utils.AnswerMedia.Media.Image -> android.widget.ImageView(ctx).apply {
                adjustViewBounds = true
                maxHeight = (360 * ctx.resources.displayMetrics.density).toInt()
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = "Ảnh minh họa do AI tạo"
                load(item.url) { crossfade(320) }
            }
        }

        /** Ảnh thật từ Wikimedia Commons: ảnh + chú thích + dòng nguồn (chạm ⇒ mở trang gốc ghi công tác giả). Tải lỗi ⇒ ẩn cả khối. */
        private fun photoView(ctx: android.content.Context, photo: com.aistudymentor.utils.PhotoCard): android.view.View {
            val density = ctx.resources.displayMetrics.density
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val image = android.widget.ImageView(ctx).apply {
                adjustViewBounds = true
                maxHeight = (320 * density).toInt()
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = "Ảnh minh họa: ${photo.caption}"
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            image.load(photo.url) {
                crossfade(320)
                // Máy chủ ảnh Wikimedia chặn User-Agent mặc định của thư viện ⇒ gửi User-Agent của app.
                httpHeaders(
                    coil3.network.NetworkHeaders.Builder()
                        .set("User-Agent", com.aistudymentor.data.remote.integration.ai.WikimediaPhotoClient.USER_AGENT)
                        .build()
                )
                listener(onError = { _, result ->
                    android.util.Log.w("AnswerPhoto", "Tải ảnh lỗi ${photo.url}: ${result.throwable.message}")
                    box.isVisible = false
                })
            }
            val credit = listOf(photo.title, photo.artist, photo.license).filter { it.isNotBlank() }.joinToString(" · ")
            val caption = "Ảnh minh họa: ${photo.caption}"
            val source = "Nguồn: " + (if (credit.isBlank()) "" else "$credit · ") + "Wikimedia Commons"
            val captionView = TextView(ctx).apply {
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
                setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (6 * density).toInt()
                }
                text = android.text.SpannableStringBuilder("$caption\n$source").apply {
                    setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, caption.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(android.text.style.ForegroundColorSpan(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink_2)), caption.length, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(android.text.style.RelativeSizeSpan(0.88f), caption.length, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                if (photo.page.isNotBlank()) setOnClickListener { v ->
                    runCatching {
                        v.context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(photo.page)))
                    }
                }
            }
            box.addView(image)
            box.addView(captionView)
            return box
        }

        /** Dựng câu trả lời Generative UI vào container riêng, ẩn các khối của luồng cũ để không chồng nội dung. */
        private fun bindGenUi(response: com.aistudymentor.usecase.chat.genui.GenUiResponse) {
            binding.tvAiIntro.isVisible = false
            binding.layoutStepsList.isVisible = false
            clearStepsList()
            binding.tvAiStepsMarkdown.isVisible = false
            binding.layoutExtraExplainBox.isVisible = false
            binding.layoutQuickNotes.isVisible = false
            binding.layoutBtnMoreDetail.isVisible = false
            binding.layoutBtnShorter.isVisible = false

            val renderer = genUiRenderer ?: GenUiRenderer(binding.root.context).also { genUiRenderer = it }
            binding.layoutGenUi.isVisible = true
            renderer.render(binding.layoutGenUi, response) { onSuggestedClick(it) }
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
            // Tin AI đã hiện sống trong thẻ streaming ⇒ item chính thức xuất hiện LIỀN MẠCH, KHÔNG trượt lại
            // (nếu không sẽ trông như "load lại màn hình rồi hiển thị lại"). Tin chào hỏi/ảnh (không stream) vẫn trượt 1 lần.
            if (!wasStreamed(item.conversationLocalId, item.createdAt)) {
                maybePlayEnter(binding.root, item, fromRight = false)
            } else {
                enteredIds.add(item.localId)
            }
            val rawParsed = ChatRepositoryImpl.parseStructuredAiMessage(item.content)
            // Ảnh thật / đồ thị / sơ đồ / ảnh AI ⇒ thay bằng dòng giữ chỗ, lúc dựng đặt hình đúng đoạn AI viết.
            val extracted = com.aistudymentor.utils.AnswerMedia.extract(rawParsed.richSteps)
            media = extracted.media
            val parsed = rawParsed.copy(stepsMarkdown = extracted.text)

            // Generative UI: nếu tin chứa khối <genui>{…}</genui> hợp lệ ⇒ dựng bằng view gốc; ngược lại giữ nguyên luồng cũ.
            val genUi = com.aistudymentor.usecase.chat.genui.GenUiParser.parseFromMessage(item.content)
                ?.let { com.aistudymentor.usecase.chat.genui.GenUiSchemaValidator.validate(it) }

            binding.tvAiSubjectTag.text = displaySubjectName(parsed.subject)
            // Huy hiệu chỉ theo ledger ở bindXp(); không suy diễn XP từ chủ đề/nội dung câu trả lời.
            binding.tvAiDifficultyTag.text = "Độ khó: ${displayDifficultyName(parsed.difficulty)}"
            // Dễ xanh · Trung bình vàng · Khó đỏ
            DifficultyStyle.paletteFor(parsed.difficulty).let { palette ->
                binding.tvAiDifficultyTag.background =
                    DifficultyStyle.pillBackground(parsed.difficulty, binding.root.resources.displayMetrics.density)
                binding.tvAiDifficultyTag.setTextColor(palette.text)
            }
            binding.tvAiTopicTag.text = deriveTopicBadge(parsed.summary, rawParsed.stepsMarkdown)

            if (genUi != null) {
                bindGenUi(genUi)
            } else {
            genUiRenderer?.destroyWebViews(binding.layoutGenUi)
            binding.layoutGenUi.removeAllViews()
            binding.layoutGenUi.isVisible = false
            // Chỉ chạy hiệu ứng gõ chữ khi câu trả lời MỚI hoặc LỜI GIẢI vừa đổi ("Ngắn gọn hơn").
            // Đổi bookmark / thêm "Giải thích thêm" không làm cả câu trả lời gõ lại từ đầu.
            val stepsHash = parsed.stepsMarkdown.hashCode()
            val prevStepsHash = lastStepsHash.put(item.localId, stepsHash)
            val stepsRewritten = prevStepsHash != null && prevStepsHash != stepsHash
            val isFreshAiReply = (System.currentTimeMillis() - item.createdAt) < 25_000L &&
                !wasStreamed(item.conversationLocalId, item.createdAt)
            val signature = "${item.localId}_$stepsHash"
            val shouldAnimateTypewriter = (isFreshAiReply || stepsRewritten) && animatedAiSignatures.add(signature)

            val conceptFormatted = formatBulletLines(parsed.keyConcept)
            val mistakeFormatted = formatBulletLines(parsed.commonMistake)

            // Từng bước: tin AI MỚI NHẤT (hoặc tin đang học dở) lộ dần từng bước với nút Đã hiểu / Chưa hiểu;
            // tin Từng bước cũ hơn hiện đủ các bước để ôn lại, không bắt bấm lại từ đầu.
            val stepCount = if (parsed.stepMode) StepSplitter.split(stripMarkdownNoise(parsed.stepsMarkdown)).steps.size else 0
            val hasSteps = stepCount >= 2
            val isProgressiveSteps = hasSteps &&
                (item.localId in stepMessageIds || currentList.lastOrNull { it.sender == ChatRepositoryImpl.SENDER_AI }?.localId == item.localId)
            if (isProgressiveSteps) {
                // Phong cách Từng bước: hiện DẦN từng bước (không gõ cả loạt).
                stepMessageIds.add(item.localId)
                // Giải thích sâu AI vừa trả về ⇒ gắn INLINE vào đúng bước đã hỏi, không đổ vào hộp dưới.
                val askedStep = lastAskedStep[item.localId]
                if (askedStep != null && parsed.extraExplain.isNotBlank() &&
                    parsed.extraExplain != lastStepExtraConsumed[item.localId]) {
                    stepExplanations.getOrPut(item.localId) { mutableMapOf() }[askedStep] = parsed.extraExplain.trim()
                    lastStepExtraConsumed[item.localId] = parsed.extraExplain
                    pendingStepExplain.remove(item.localId)
                }
                bindStructuredSteps(item.localId, parsed.stepsMarkdown, StepView.INTERACTIVE)
            } else if (hasSteps) {
                bindStructuredSteps(item.localId, parsed.stepsMarkdown, StepView.ALL_STEPS)
            } else if (shouldAnimateTypewriter && media.isEmpty() && !hasMarkdownTable(parsed.stepsMarkdown)) {
                bindStructuredStepsStreaming(parsed.stepsMarkdown)
            } else {
                bindStructuredSteps(item.localId, parsed.stepsMarkdown)
            }
            bindQuickNotes(item.localId, conceptFormatted, mistakeFormatted)

            // Từng bước: giải thích theo từng bước (inline) ⇒ ẩn hộp "Giải thích thêm" chung ở dưới.
            if (isProgressiveSteps) {
                binding.layoutExtraExplainBox.isVisible = false
                binding.layoutBtnMoreDetail.isVisible = false
            } else {
                binding.layoutBtnMoreDetail.isVisible = true
                bindExtraExplain(item.localId, parsed.extraExplain)
            }
            }

            if (item.bookmark) {
                binding.btnMsgBookmark.text = "Đã lưu"
                binding.btnMsgBookmark.setTextColor(Pal.SUN_STRONG)
                binding.ivMsgBookmark.setImageResource(R.drawable.ic_chat_bookmark_filled)
                binding.layoutBtnBookmark.setBackgroundResource(R.drawable.bg_chat_action_btn_on)
            } else {
                binding.btnMsgBookmark.text = "Lưu"
                binding.btnMsgBookmark.setTextColor(com.aistudymentor.utils.ThemeColors.getColor(binding.root.context, com.aistudymentor.R.color.ink_2))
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
        /**
         * Thẻ "Ghi nhớ nhanh" gộp Khái niệm chính + Lỗi thường gặp. Ẩn hẳn khi cả hai trống
         * (chào hỏi, gõ sai…); mặc định thu gọn, bấm tiêu đề để mở/đóng (nhớ theo từng tin nhắn).
         */
        private fun bindQuickNotes(messageId: Long, concept: String, mistake: String) {
            binding.layoutQuickNotes.isVisible = false
        }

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
                if (hasMarkdownTable(extraText)) {
                    markwon.setMarkdown(binding.tvExtraExplainContent, com.aistudymentor.utils.MathText.toReadable(extraText))
                } else {
                    binding.tvExtraExplainContent.text = styleSectionHeadings(stripMarkdownNoise(extraText))
                }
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

        private fun bindStructuredSteps(messageId: Long, markdownText: String, view: StepView = StepView.PLAIN) {
            if (view == StepView.PLAIN && media.isNotEmpty()) {
                // Có hình ⇒ dựng xen kẽ chữ / hình theo đúng thứ tự trong bài.
                binding.tvAiIntro.isVisible = false
                binding.tvAiStepsMarkdown.isVisible = false
                binding.layoutStepsList.isVisible = true
                clearStepsList()
                addRichPieces(binding.layoutStepsList, markdownText) { tv, _, t ->
                    if (hasMarkdownTable(t)) markwon.setMarkdown(tv, com.aistudymentor.utils.MathText.toReadable(t))
                    else tv.text = styleSectionHeadings(stripMarkdownNoise(t))
                }
                return
            }
            if (view == StepView.PLAIN) {
                binding.tvAiIntro.isVisible = false
                binding.layoutStepsList.isVisible = false
                clearStepsList()
                binding.tvAiStepsMarkdown.isVisible = true
                if (hasMarkdownTable(markdownText)) {
                    markwon.setMarkdown(
                        binding.tvAiStepsMarkdown,
                        com.aistudymentor.utils.MathText.toReadable(markdownText)
                    )
                } else {
                    binding.tvAiStepsMarkdown.text = styleSectionHeadings(stripMarkdownNoise(markdownText))
                }
                return
            }

            val split = StepSplitter.split(stripMarkdownNoise(markdownText))
            val steps = split.steps
            val introHasMedia = com.aistudymentor.utils.AnswerMedia.hasPlaceholder(split.intro)
            binding.tvAiIntro.isVisible = split.intro.isNotBlank() && !introHasMedia
            if (binding.tvAiIntro.isVisible) binding.tvAiIntro.text = styleSectionHeadings(split.intro)

            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density
            val interactive = view == StepView.INTERACTIVE
            val revealed = if (interactive) (revealedSteps[messageId] ?: 1).coerceIn(1, steps.size) else steps.size

            binding.layoutStepsList.isVisible = true
            clearStepsList()
            if (introHasMedia) addRichPieces(binding.layoutStepsList, split.intro)
            val explMap = stepExplanations[messageId]
            val pendingStep = pendingStepExplain[messageId]
            var newestStepView: android.view.View? = null
            for (idx in 0 until revealed) {
                val rowView = buildStepRow(ctx, density, idx, steps[idx].number.toString(), steps[idx].displayText())
                binding.layoutStepsList.addView(rowView)
                if (idx == revealed - 1) newestStepView = rowView
                explMap?.get(idx)?.takeIf { it.isNotBlank() }?.let {
                    binding.layoutStepsList.addView(buildStepExplain(ctx, density, it))
                }
                if (interactive && pendingStep == idx) binding.layoutStepsList.addView(buildStepLoading(ctx, density))
            }

            val finished = messageId in finishedSteps
            if (interactive) {
                // Bước mới lộ ra (sau "Đã hiểu") trượt vào; bước đã hiện không nháy lại khi cuộn.
                val prevAnimated = animatedReveal[messageId] ?: 1
                if (revealed > prevAnimated) {
                    animatedReveal[messageId] = revealed
                    newestStepView?.let { playStepReveal(it) }
                } else if (messageId !in animatedReveal) {
                    animatedReveal[messageId] = revealed
                }
                if (pendingStep == null && !finished) {
                    binding.layoutStepsList.addView(buildStepPrompt(ctx, density, messageId, revealed, steps, revealed >= steps.size))
                }
            }
            // Kết luận chỉ hiện khi học sinh đã đi hết các bước (hoặc khi xem lại tin cũ).
            val showOutro = !interactive || finished
            val outroHasMedia = com.aistudymentor.utils.AnswerMedia.hasPlaceholder(split.outro)
            binding.tvAiStepsMarkdown.isVisible = showOutro && split.outro.isNotBlank() && !outroHasMedia
            binding.tvAiStepsMarkdown.text = if (binding.tvAiStepsMarkdown.isVisible) styleSectionHeadings(split.outro) else ""
            if (showOutro && outroHasMedia) addRichPieces(binding.layoutStepsList, split.outro)
        }

        private fun hasMarkdownTable(text: String): Boolean =
            text.contains("|") && Regex("(?m)^\\s*\\|?\\s*:?-{2,}").containsMatchIn(text)

        private fun buildStepRow(ctx: android.content.Context, density: Float, idx: Int, numStr: String, bodyStr: String): android.view.View {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (idx > 0) topMargin = (12 * density).toInt()
                }
            }
            val badge = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((24 * density).toInt(), (24 * density).toInt()).apply { marginEnd = (10 * density).toInt() }
                gravity = Gravity.CENTER
                text = "$numStr."
                setTextColor(Pal.TEAL_STRONG)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Caption_Bold)
            }
            // Dòng đầu là tên bước ⇒ luôn tô đậm (kể cả tên dài), nội dung ở các dòng dưới.
            fun titled(text: String) = styleSectionHeadings(text).apply {
                val titleEnd = indexOf('\n').let { if (it < 0) length else it }
                setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, titleEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(android.text.style.ForegroundColorSpan(HEADING_COLOR), 0, titleEnd, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val stepBody = if (com.aistudymentor.utils.AnswerMedia.hasPlaceholder(bodyStr)) {
                // Bước có hình ⇒ cột chữ + hình theo đúng thứ tự trong bước.
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addRichPieces(this, bodyStr) { tv, i, t -> tv.text = if (i == 0) titled(t) else styleSectionHeadings(t) }
                }
            } else {
                TextView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setTextColor(Pal.INK)
                    setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body)
                    setLineSpacing((5 * density), 1f)
                    justify(this)
                    text = titled(bodyStr)
                }
            }
            row.addView(badge); row.addView(stepBody)
            return row
        }

        /** Sau bước đang hiện: câu hỏi "đã hiểu chưa?" + 2 nút. [allShown] = đang ở bước cuối. */
        private fun buildStepPrompt(ctx: android.content.Context, density: Float, messageId: Long, revealed: Int, steps: List<StepSplitter.Step>, allShown: Boolean): android.view.View {
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (16 * density).toInt() }
            }
            container.addView(TextView(ctx).apply {
                text = if (allShown) "Bạn đã hiểu bước $revealed chưa? Đây là bước cuối rồi."
                    else "Bạn đã hiểu bước $revealed chưa? Mình cùng sang bước tiếp nhé."
                setTextColor(Pal.TEAL_STRONG)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body_Bold)
            })
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (10 * density).toInt() }
            }
            val okLabel = if (allShown) "Đã hiểu, xong 🎉" else "Đã hiểu 👍"
            val btnOk = makeStepChip(ctx, density, okLabel, true) {
                if (allShown) finishedSteps.add(messageId)              // bước cuối ⇒ kết thúc, hiện kết luận
                else revealedSteps[messageId] = (revealedSteps[messageId] ?: 1) + 1  // sang bước kế
                val pos = currentList.indexOfFirst { it.localId == messageId }
                if (pos >= 0) notifyItemChanged(pos)
            }
            (btnOk.layoutParams as LinearLayout.LayoutParams).marginEnd = (10 * density).toInt()
            val stepIdx = revealed - 1
            val timesExplained = stepExplainCount[messageId]?.get(stepIdx) ?: 0
            val noLabel = if (timesExplained == 0) "Chưa hiểu, giảng kỹ hơn" else "Vẫn chưa hiểu, giảng kỹ hơn nữa"
            val btnNo = makeStepChip(ctx, density, noLabel, false) {
                val step = steps[stepIdx]
                // Mỗi lần bấm "Chưa hiểu" tăng 1 mức ⇒ lần sau giảng chậm & cặn kẽ hơn lần trước.
                val level = timesExplained + 1
                stepExplainCount.getOrPut(messageId) { mutableMapOf() }[stepIdx] = level
                lastAskedStep[messageId] = stepIdx
                pendingStepExplain[messageId] = stepIdx             // hiện "đang giảng…" ngay dưới bước
                onImproveClick(
                    messageId,
                    com.aistudymentor.usecase.chat.ImproveAnswerUseCase.explainStepMode(level, "Bước ${step.number}: ${step.displayText()}")
                )
                val pos = currentList.indexOfFirst { it.localId == messageId }
                if (pos >= 0) notifyItemChanged(pos)
            }
            row.addView(btnOk); row.addView(btnNo)
            container.addView(row)
            return container
        }

        /** Hộp giải thích sâu hiện NGAY DƯỚI bước (khi bấm "Chưa hiểu"): nền teal nhạt, thụt vào cho dễ nhìn. */
        private fun buildStepExplain(ctx: android.content.Context, density: Float, text: String): android.view.View {
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (8 * density).toInt(); marginStart = (34 * density).toInt()
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 12 * density
                    setColor(android.graphics.Color.parseColor("#EAF6F3"))
                }
                val p = (12 * density).toInt(); setPadding(p, (10 * density).toInt(), p, (10 * density).toInt())
            }
            box.addView(TextView(ctx).apply {
                this.text = "💡 Giảng kỹ hơn"
                setTextColor(Pal.TEAL_STRONG)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Caption_Bold)
            })
            box.addView(TextView(ctx).apply {
                // AI hay để trống 1 dòng giữa mọi dòng ⇒ gom lại cho khung giảng gọn, dễ dò.
                this.text = styleSectionHeadings(stripMarkdownNoise(text).replace(Regex("\n[ \t]*\n+"), "\n"))
                setTextColor(Pal.INK_2)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Body)
                setLineSpacing((5 * density), 1f)
                justify(this)
                (layoutParams as? LinearLayout.LayoutParams)?.topMargin = (4 * density).toInt()
            })
            return box
        }

        /** Dòng "đang giảng kỹ hơn…" chờ AI trả về, hiện dưới bước đang hỏi. */
        private fun buildStepLoading(ctx: android.content.Context, density: Float): android.view.View =
            TextView(ctx).apply {
                text = "Đang giảng kỹ hơn bước này…"
                setTextColor(Pal.TEAL_STRONG)
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
                setTypeface(typeface, Typeface.ITALIC)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (8 * density).toInt(); marginStart = (34 * density).toInt()
                }
            }

        private fun makeStepChip(ctx: android.content.Context, density: Float, label: String, filled: Boolean, onClick: () -> Unit): TextView =
            TextView(ctx).apply {
                text = label
                setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small_Bold)
                val padH = (16 * density).toInt(); val padV = (9 * density).toInt()
                setPadding(padH, padV, padH, padV)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 20 * density
                    if (filled) setColor(Pal.TEAL_STRONG)
                    else { setColor(android.graphics.Color.TRANSPARENT); setStroke((1.5 * density).toInt(), Pal.TEAL_STRONG) }
                }
                setTextColor(if (filled) android.graphics.Color.WHITE else Pal.TEAL_STRONG)
                isClickable = true
                setOnClickListener { bounce(it); onClick() }
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }

        /**
         * Hiệu ứng gõ chữ từ từ (Typewriter / Streaming) cho câu trả lời mới của AI:
         * Viết lần lượt từ đầu đến cuối để người dùng vừa đọc vừa tự vuốt xuống theo ý muốn.
         */
        private fun bindStructuredStepsStreaming(markdownText: String) {
            val cleanedText = stripMarkdownNoise(markdownText)
            // Gõ cả lời giải liền mạch, đúng bố cục của bản hiển thị tĩnh ⇒ gõ xong không "nhảy" sang bố cục khác.
            binding.layoutConceptBox.isVisible = false
            binding.layoutMistakeBox.isVisible = false
            binding.tvAiIntro.isVisible = false
            binding.layoutStepsList.isVisible = false
            binding.tvAiStepsMarkdown.isVisible = true
            binding.tvAiStepsMarkdown.text = ""
            if (cleanedText.isNotBlank()) runTypewriterQueue(listOf(binding.tvAiStepsMarkdown to cleanedText), 0)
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
                    targetView.text = styleSectionHeadings(builder.toString())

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

        private val HEADING_COLOR = Pal.TEAL_STRONG

        /** Căn đều hai bên cho chữ AI trả về (dòng cuối đoạn vẫn căn trái). */
        fun justify(tv: TextView) {
            tv.justificationMode = android.graphics.text.LineBreaker.JUSTIFICATION_MODE_INTER_WORD
        }

        /** Tiêu đề màu xanh, **từ khóa** in đậm, `mã` nền xám, giãn đoạn đều — chung cho cả 3 phong cách. */
        fun styleSectionHeadings(text: String): android.text.SpannableStringBuilder = AnswerTextStyle.style(text)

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
                ""
            }
        }

        /**
         * Làm sạch chữ AI ĐANG CHẢY VỀ để hiện tạm: bỏ dòng đầu `[MÔN…] | [ĐỘ KHÓ…] | [CHỦ ĐỀ…]`, cắt phần "Khái niệm chính / Lỗi thường gặp /
         * Gợi ý luyện tiếp" (hiện ở bản chính thức), đổi công thức LaTeX sang chữ đọc được và tô tiêu đề đoạn.
         */
        fun cleanStreamingText(raw: String, stepMode: Boolean = false): CharSequence {
            var body = raw.trimStart()
            if (body.startsWith("[M")) {
                val lineEnd = body.indexOf('\n')
                body = if (lineEnd >= 0) body.substring(lineEnd + 1) else ""
            }
            // Hình đã viết xong ⇒ một dòng báo đang chuẩn bị hình, chữ phía sau vẫn chảy tiếp;
            // thẻ còn dở ở cuối ⇒ cắt để KHÔNG nhá JSON <genui> / mã sơ đồ / đồ thị / URL ảnh thô.
            body = com.aistudymentor.utils.AnswerMedia.forStreaming(body)
            val cut = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(Khái niệm chính|Lỗi thường gặp|Gợi ý luyện tiếp)").find(body)
            if (cut != null) body = body.substring(0, cut.range.first)
            // Từng bước: khi chữ đang chảy chỉ hiện tới hết Bước 1 (khớp bản lộ dần) ⇒ không hiện hết rồi co lại.
            if (stepMode) body = StepSplitter.cutBeforeSecondStep(body)
            return styleSectionHeadings(stripMarkdownNoise(body))
        }

        /** Làm sạch Markdown, GIỮ `**từ khóa**` và `mã` để [styleSectionHeadings] tô. */
        private fun stripMarkdownNoise(raw: String): String = AnswerTextStyle.clean(raw)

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

        /** Nhãn chủ đề trên thẻ trả lời: lấy đúng chủ đề AI đã đặt ([CHỦ ĐỀ]); không dùng bảng từ khóa cố định. */
        private fun deriveTopicBadge(summary: String, stepsMarkdown: String): String {
            val cleanSummary = summary.removePrefix("Đề bài:").trim()
            return when {
                cleanSummary.isBlank() -> "Kiến thức trọng tâm"
                cleanSummary.length <= 32 -> cleanSummary
                else -> cleanSummary.take(28).trimEnd() + "…"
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
