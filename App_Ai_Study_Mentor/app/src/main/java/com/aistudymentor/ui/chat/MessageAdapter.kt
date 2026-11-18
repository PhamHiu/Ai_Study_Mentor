package com.aistudymentor.ui.chat

import android.graphics.BitmapFactory
import com.aistudymentor.utils.Pal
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
import coil3.request.crossfade
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.DifficultyStyle
import io.noties.markwon.Markwon
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Thẻ ảnh AI sinh ra `<image>URL</image>` nhúng trong câu trả lời (sống sót pipeline làm sạch vì không phải markdown). */
private val IMAGE_TAG = Regex("<image>\\s*(.*?)\\s*</image>", RegexOption.DOT_MATCHES_ALL)

/** Đếm số "Bước N:" để nhận biết câu trả lời theo phong cách Từng bước. */
private val STEP_COUNT_RE = Regex("(?im)^\\s*(?:\\*\\*)?Bước\\s*\\d+[:.]")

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
    private val onSuggestedClick: (prompt: String) -> Unit = {}
) : ListAdapter<MessageEntity, RecyclerView.ViewHolder>(DiffCallback) {

    /** Bộ dựng Generative UI (Markwon riêng có LaTeX + bảng); tạo 1 lần từ context lúc bind đầu tiên. */
    private var genUiRenderer: GenUiRenderer? = null

    /** (hộiThoạiId, thờiĐiểmTạo) ⇒ tin AI này vừa được nhận theo luồng (streaming) nên KHÔNG gõ chữ giả lần hai. */
    var wasStreamed: (conversationLocalId: Long, createdAt: Long) -> Boolean = { _, _ -> false }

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
        }
    }

    inner class UserMessageViewHolder(
        private val binding: ItemMessageUserBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: MessageEntity) {
            val content = item.content
            maybePlayEnter(binding.root, item, fromRight = true)

            // 1. Trường hợp tin nhắn bị chặn từ ngữ tục tĩu / chửi bậy (#m-guard)
            if (content.startsWith(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)) {
                val masked = content.removePrefix(ChatRepositoryImpl.BLOCKED_MESSAGE_PREFIX)
                    .ifBlank { "••••• •••• ••••••• •••" }
                binding.layoutUserBubble.isVisible = true
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.text = masked
                binding.tvUserContent.setTextColor(Pal.ON_TEAL)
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
                binding.tvUserContent.setShadowLayer(8f, 0f, 0f, Pal.ON_TEAL)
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
                binding.tvUserContent.setTextColor(Pal.INK)
            } else {
                binding.layoutUserBubble.setBackgroundResource(R.drawable.bg_chat_bubble_user)
                binding.tvUserContent.setTextColor(Pal.ON_TEAL)
            }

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
                    val file = File(attachmentPath)
                    if (file.exists()) {
                        val bmp = BitmapFactory.decodeFile(file.absolutePath)
                        if (bmp != null) {
                            binding.ivUserAttachment.setImageBitmap(bmp)
                        } else {
                            binding.ivUserAttachment.setImageURI(Uri.fromFile(file))
                        }
                    } else {
                        binding.ivUserAttachment.setImageURI(Uri.parse(attachmentPath))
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
                    else -> Pal.INK_3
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

        /** Hủy mọi WebView sơ đồ Mermaid trong khối GenUI khi view bị tái sử dụng (tránh rò rỉ). */
        fun releaseGenUi() {
            genUiRenderer?.destroyWebViews(binding.layoutGenUi)
        }

        /** Vẽ đồ thị hàm số từ khối ```graph``` (MPAndroidChart); `null` ⇒ ẩn. */
        private fun bindGraphChart(spec: com.aistudymentor.utils.mathplot.GraphSpec?) {
            val chart = binding.chartAiGraph
            if (spec == null || spec.series.isEmpty()) {
                chart.isVisible = false
                return
            }
            val colors = intArrayOf(
                android.graphics.Color.parseColor("#0F766E"),
                android.graphics.Color.parseColor("#EA580C"),
                android.graphics.Color.parseColor("#7C3AED"),
                android.graphics.Color.parseColor("#16A34A")
            )
            val sets = spec.series.mapIndexed { i, s ->
                val entries = s.points.map { com.github.mikephil.charting.data.Entry(it.first, it.second) }
                com.github.mikephil.charting.data.LineDataSet(entries, s.label).apply {
                    color = colors[i % colors.size]
                    lineWidth = 2f
                    setDrawCircles(false)
                    setDrawValues(false)
                    mode = com.github.mikephil.charting.data.LineDataSet.Mode.LINEAR
                }
            }
            chart.data = com.github.mikephil.charting.data.LineData(sets)
            chart.description.isEnabled = false
            chart.legend.isEnabled = spec.series.size > 1
            chart.axisRight.isEnabled = false
            chart.xAxis.position = com.github.mikephil.charting.components.XAxis.XAxisPosition.BOTTOM
            chart.axisLeft.setDrawZeroLine(true)
            chart.setNoDataText("")
            chart.setTouchEnabled(true)
            chart.setScaleEnabled(true)
            chart.invalidate()
            chart.isVisible = true
        }

        /** Tải ảnh AI sinh ra từ URL (Coil); `null` ⇒ ẩn. */
        private fun bindGeneratedImage(url: String?) {
            val iv = binding.ivAiImage
            if (url.isNullOrBlank()) {
                iv.isVisible = false
                return
            }
            iv.isVisible = true
            iv.load(url) { crossfade(320) }
        }

        /** Dựng câu trả lời Generative UI vào container riêng, ẩn các khối của luồng cũ để không chồng nội dung. */
        private fun bindGenUi(response: com.aistudymentor.usecase.chat.genui.GenUiResponse) {
            binding.tvAiIntro.isVisible = false
            binding.layoutStepsList.isVisible = false
            binding.layoutStepsList.removeAllViews()
            binding.tvAiStepsMarkdown.isVisible = false
            binding.chartAiGraph.isVisible = false
            binding.ivAiImage.isVisible = false
            binding.layoutExtraExplainBox.isVisible = false
            binding.layoutQuickNotes.isVisible = false
            binding.layoutBtnMoreDetail.isVisible = false
            binding.layoutBtnShorter.isVisible = false

            val renderer = genUiRenderer ?: GenUiRenderer(binding.root.context).also { genUiRenderer = it }
            binding.layoutGenUi.isVisible = true
            renderer.render(binding.layoutGenUi, response) { onSuggestedClick(it) }
        }

        fun bind(item: MessageEntity) {
            cancelTypewriter()
            // Tin AI đã hiện sống trong thẻ streaming ⇒ item chính thức xuất hiện LIỀN MẠCH, KHÔNG trượt lại
            // (nếu không sẽ trông như "load lại màn hình rồi hiển thị lại"). Tin chào hỏi/ảnh (không stream) vẫn trượt 1 lần.
            if (!wasStreamed(item.conversationLocalId, item.createdAt)) {
                maybePlayEnter(binding.root, item, fromRight = false)
            } else {
                enteredIds.add(item.localId)
            }
            val rawParsed = ChatRepositoryImpl.parseStructuredAiMessage(item.content)
            // Khối <graph> ⇒ vẽ đồ thị trên máy; thẻ <image> ⇒ tải ảnh AI sinh ra. Bỏ cả hai khỏi phần chữ.
            val graphBlock = com.aistudymentor.utils.mathplot.FunctionPlotter.extractGraphBlock(rawParsed.stepsMarkdown)
            bindGraphChart(graphBlock?.let { com.aistudymentor.utils.mathplot.FunctionPlotter.parse(it) })
            val imageUrl = IMAGE_TAG.find(rawParsed.stepsMarkdown)?.groupValues?.get(1)?.trim()
            bindGeneratedImage(imageUrl)
            var cleaned = rawParsed.stepsMarkdown
            if (graphBlock != null) cleaned = com.aistudymentor.utils.mathplot.FunctionPlotter.stripGraphBlocks(cleaned)
            if (!imageUrl.isNullOrBlank()) cleaned = IMAGE_TAG.replace(cleaned, "").trim()
            val parsed = if (cleaned != rawParsed.stepsMarkdown) rawParsed.copy(stepsMarkdown = cleaned) else rawParsed

            // Generative UI: nếu tin chứa khối <genui>{…}</genui> hợp lệ ⇒ dựng bằng view gốc; ngược lại giữ nguyên luồng cũ.
            val genUi = com.aistudymentor.usecase.chat.genui.GenUiParser.parseFromMessage(item.content)
                ?.let { com.aistudymentor.usecase.chat.genui.GenUiSchemaValidator.validate(it) }

            binding.tvAiSubjectTag.text = displaySubjectName(parsed.subject)
            // Trả lời chào hỏi tại chỗ (chủ đề "Trò chuyện") không cộng XP ⇒ ẩn huy hiệu +XP.
            (binding.tvAiXpBadge.parent as? android.view.View)?.isVisible = parsed.summary != "Trò chuyện"
            binding.tvAiDifficultyTag.text = "Độ khó: ${displayDifficultyName(parsed.difficulty)}"
            // Dễ xanh · Trung bình vàng · Khó đỏ
            DifficultyStyle.paletteFor(parsed.difficulty).let { palette ->
                binding.tvAiDifficultyTag.background =
                    DifficultyStyle.pillBackground(parsed.difficulty, binding.root.resources.displayMetrics.density)
                binding.tvAiDifficultyTag.setTextColor(palette.text)
            }
            binding.tvAiTopicTag.text = deriveTopicBadge(parsed.summary, parsed.stepsMarkdown)

            if (genUi != null) {
                bindGenUi(genUi)
            } else {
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

            val stepCount = STEP_COUNT_RE.findAll(parsed.stepsMarkdown).count()
            val isProgressiveSteps = stepCount >= 2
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
                bindStructuredSteps(item.localId, parsed.stepsMarkdown)
            } else if (shouldAnimateTypewriter) {
                bindStructuredStepsStreaming(
                    markdownText = parsed.stepsMarkdown,
                    conceptText = conceptFormatted,
                    mistakeText = mistakeFormatted
                )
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
                binding.btnMsgBookmark.setTextColor(Pal.INK_2)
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
            val hasAny = concept.isNotBlank() || mistake.isNotBlank()
            binding.layoutQuickNotes.isVisible = hasAny
            if (!hasAny) return

            binding.tvConceptContent.text = concept
            binding.layoutConceptBox.isVisible = concept.isNotBlank()
            binding.tvMistakeContent.text = mistake
            binding.layoutMistakeBox.isVisible = mistake.isNotBlank()

            fun applyState() {
                val open = messageId in expandedNoteIds
                binding.layoutQuickNotesBody.isVisible = open
                binding.ivQuickNotesChevron.rotation = if (open) 270f else 90f
            }
            applyState()
            binding.layoutQuickNotesHeader.setOnClickListener {
                if (!expandedNoteIds.remove(messageId)) expandedNoteIds.add(messageId)
                applyState()
            }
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

        private fun bindStructuredSteps(messageId: Long, markdownText: String) {
            val cleanedText = stripMarkdownNoise(markdownText)
            val lines = cleanedText.lines().map { it.trim() }.filter { it.isNotBlank() }
            val stepRegex = Regex("^(?:\\*\\*)?Bước\\s*(\\d+)[:.]?(?:\\*\\*)?\\s*(.+)$", RegexOption.IGNORE_CASE)

            val introLines = mutableListOf<String>()
            val steps = mutableListOf<Pair<String, String>>()
            val outroLines = mutableListOf<String>()
            for (line in lines) {
                val match = stepRegex.find(line)
                if (match != null) steps.add(match.groupValues[1] to stripMarkdownNoise(match.groupValues[2].trim()))
                else if (steps.isEmpty()) introLines.add(stripMarkdownNoise(line))
                else outroLines.add(stripMarkdownNoise(line))
            }

            if (steps.isEmpty()) {
                binding.tvAiIntro.isVisible = false
                binding.layoutStepsList.isVisible = false
                binding.tvAiStepsMarkdown.isVisible = true
                binding.tvAiStepsMarkdown.text = styleSectionHeadings(cleanedText)
                return
            }

            val introText = introLines.joinToString("\n")
            binding.tvAiIntro.isVisible = introText.isNotBlank()
            if (introText.isNotBlank()) binding.tvAiIntro.text = styleSectionHeadings(introText)

            val ctx = binding.root.context
            val density = ctx.resources.displayMetrics.density
            // Hiện DẦN: nhiều bước ⇒ mặc định lộ 1 bước, "Đã hiểu" tăng dần. Một bước ⇒ hiện luôn.
            val progressive = steps.size >= 2
            val revealed = if (progressive) (revealedSteps[messageId] ?: 1).coerceIn(1, steps.size) else steps.size

            binding.layoutStepsList.isVisible = true
            binding.layoutStepsList.removeAllViews()
            val explMap = stepExplanations[messageId]
            val pendingStep = pendingStepExplain[messageId]
            var newestStepView: android.view.View? = null
            for (idx in 0 until revealed) {
                val (numStr, bodyStr) = steps[idx]
                val rowView = buildStepRow(ctx, density, idx, numStr, bodyStr)
                binding.layoutStepsList.addView(rowView)
                if (idx == revealed - 1) newestStepView = rowView
                // Giải thích sâu inline cho bước này (nếu đã có).
                explMap?.get(idx)?.takeIf { it.isNotBlank() }?.let {
                    binding.layoutStepsList.addView(buildStepExplain(ctx, density, it))
                }
                // Đang chờ AI giảng kỹ hơn bước này.
                if (pendingStep == idx) {
                    binding.layoutStepsList.addView(buildStepLoading(ctx, density))
                }
            }
            // Bước mới lộ ra (sau khi bấm "Đã hiểu" sang bước 2, 3…) trượt vào; Bước 1 đã hiện lúc streaming nên không nháy lại.
            if (progressive) {
                val prevAnimated = animatedReveal[messageId] ?: 1
                if (revealed > prevAnimated) {
                    animatedReveal[messageId] = revealed
                    newestStepView?.let { playStepReveal(it) }
                } else if (messageId !in animatedReveal) {
                    animatedReveal[messageId] = revealed
                }
            }

            val allShown = revealed >= steps.size
            val finished = messageId in finishedSteps
            // Câu hỏi "đã hiểu chưa?": hiện khi là từng bước, KHÔNG đang chờ giải thích, và chưa kết thúc.
            if (progressive && pendingStep == null && !finished) {
                binding.layoutStepsList.addView(buildStepPrompt(ctx, density, messageId, revealed, steps, allShown))
            }
            // Kết luận chỉ hiện khi đã lộ hết bước và học sinh xác nhận hiểu bước cuối (hoặc không phải từng bước).
            if (!progressive || (allShown && finished)) {
                val outroText = outroLines.joinToString("\n\n")
                binding.tvAiStepsMarkdown.isVisible = outroText.isNotBlank()
                if (outroText.isNotBlank()) binding.tvAiStepsMarkdown.text = styleSectionHeadings(outroText)
            } else {
                binding.tvAiStepsMarkdown.isVisible = false
            }
        }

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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(typeface, Typeface.BOLD)
            }
            val stepBody = TextView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setTextColor(Pal.INK)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setLineSpacing((5 * density), 1f)
                text = bodyStr
            }
            row.addView(badge); row.addView(stepBody)
            return row
        }

        /** Sau bước đang hiện: câu hỏi "đã hiểu chưa?" + 2 nút. [allShown] = đang ở bước cuối. */
        private fun buildStepPrompt(ctx: android.content.Context, density: Float, messageId: Long, revealed: Int, steps: List<Pair<String, String>>, allShown: Boolean): android.view.View {
            val container = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (16 * density).toInt() }
            }
            container.addView(TextView(ctx).apply {
                text = if (allShown) "Bạn đã hiểu bước $revealed chưa? Đây là bước cuối rồi."
                    else "Bạn đã hiểu bước $revealed chưa? Mình cùng sang bước tiếp nhé."
                setTextColor(Pal.TEAL_STRONG)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(typeface, Typeface.BOLD)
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
            val btnNo = makeStepChip(ctx, density, "Chưa hiểu, giảng kỹ hơn", false) {
                val (num, body) = steps[revealed - 1]
                lastAskedStep[messageId] = revealed - 1
                pendingStepExplain[messageId] = revealed - 1         // hiện "đang giảng…" ngay dưới bước
                onImproveClick(messageId, com.aistudymentor.usecase.chat.ImproveAnswerUseCase.MODE_EXPLAIN_STEP_PREFIX + "Bước $num: $body")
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(typeface, Typeface.BOLD)
            })
            box.addView(TextView(ctx).apply {
                this.text = styleSectionHeadings(stripMarkdownNoise(text))
                setTextColor(Pal.INK_2)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setLineSpacing((5 * density), 1f)
                (layoutParams as? LinearLayout.LayoutParams)?.topMargin = (4 * density).toInt()
            })
            return box
        }

        /** Dòng "đang giảng kỹ hơn…" chờ AI trả về, hiện dưới bước đang hỏi. */
        private fun buildStepLoading(ctx: android.content.Context, density: Float): android.view.View =
            TextView(ctx).apply {
                text = "Đang giảng kỹ hơn bước này…"
                setTextColor(Pal.TEAL_STRONG)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(typeface, Typeface.ITALIC)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = (8 * density).toInt(); marginStart = (34 * density).toInt()
                }
            }

        private fun makeStepChip(ctx: android.content.Context, density: Float, label: String, filled: Boolean, onClick: () -> Unit): TextView =
            TextView(ctx).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTypeface(typeface, Typeface.BOLD)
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
                        gravity = Gravity.CENTER
                        text = "$numStr."
                        setTextColor(Pal.TEAL_STRONG)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTypeface(typeface, Typeface.BOLD)
                    }

                    val stepBody = TextView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f
                        )
                        setTextColor(Pal.INK)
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

            // "Ghi nhớ nhanh" thu gọn mặc định ⇒ không gõ chữ vào phần đang ẩn; bindQuickNotes() điền nội dung ngay.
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
        private val HEADING_LINE = Regex("^[^.!?]{2,60}:$")
        private val LEAD_LABEL = Regex("^(Kết luận|Đáp án|Đáp số|Ý nghĩa|Lưu ý|Hình minh họa)\\s*:", RegexOption.IGNORE_CASE)

        /**
         * Tô đậm màu teal các dòng tiêu đề đoạn (dòng ngắn kết thúc bằng ":" — phong cách "Chi tiết")
         * và nhãn đầu dòng "Kết luận:", "Đáp án:"… để lời giải dễ đọc. Giữ nguyên bảng màu của app.
         */
        fun styleSectionHeadings(text: String): CharSequence {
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
                    out.setSpan(android.text.style.ForegroundColorSpan(HEADING_COLOR), s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
                ""
            }
        }

        /**
         * Làm sạch chữ AI ĐANG CHẢY VỀ để hiện tạm: bỏ dòng đầu `[MÔN…] | [ĐỘ KHÓ…] | [CHỦ ĐỀ…]`, cắt phần "Khái niệm chính / Lỗi thường gặp /
         * Gợi ý luyện tiếp" (hiện ở bản chính thức), đổi công thức LaTeX sang chữ đọc được và tô tiêu đề đoạn.
         */
        fun cleanStreamingText(raw: String): CharSequence {
            var body = raw.trimStart()
            if (body.startsWith("[M")) {
                val lineEnd = body.indexOf('\n')
                body = if (lineEnd >= 0) body.substring(lineEnd + 1) else ""
            }
            // Khi chữ đang chảy, cắt bỏ từ marker cấu trúc trở đi để KHÔNG nhá JSON <genui> / mã sơ đồ / đồ thị / URL ảnh thô.
            listOf("<genui>", "<diagram>", "<graph>", "<image>")
                .mapNotNull { tag -> body.indexOf(tag, 0, ignoreCase = true).takeIf { it >= 0 } }
                .minOrNull()
                ?.let { body = body.substring(0, it) }
            val cut = Regex("(?im)^[\\s#*💡⚠️✨\\-•]*(Khái niệm chính|Lỗi thường gặp|Gợi ý luyện tiếp)").find(body)
            if (cut != null) body = body.substring(0, cut.range.first)
            // Phong cách Từng bước: lúc chữ đang chảy CHỈ hiện tới hết Bước 1 (khớp với "hiện dần" ở bản chính thức),
            // tránh cảnh hiện hết các bước rồi lại co về 1 bước.
            val stepHeads = Regex("(?im)^\\s*(?:\\*\\*)?Bước\\s*\\d+[:.]").findAll(body).toList()
            if (stepHeads.size >= 2) body = body.substring(0, stepHeads[1].range.first)
            return styleSectionHeadings(stripMarkdownNoise(body))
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
