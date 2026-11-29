package com.aistudymentor.ui.chat

import android.Manifest
import com.aistudymentor.utils.Pal
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.aistudymentor.R
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.repository.AttachedFileInfo
import com.aistudymentor.data.repository.ChatRepositoryImpl
import com.aistudymentor.databinding.DialogAttachmentSheetBinding
import com.aistudymentor.databinding.FragmentChatBinding
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.ConversationTopic
import com.aistudymentor.utils.collectWhenStarted
import com.aistudymentor.utils.showToast
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import io.noties.markwon.Markwon
import java.io.File
import coil3.load
import coil3.request.crossfade

/**
 * [Bước 10 — Fragment] Màn Hỏi AI & Hội thoại (`#m-ask`, `#m-dup`, `#m-chat`, `#m-practice-sheet`,
 * `#m-offline-ask`, `#m-guard` trong `prototype/index.html`; Chủ: B).
 *
 * Tuân thủ nghiêm ngặt luật A1:
 * - Chỉ hiển thị dữ liệu thật từ [ChatViewModel] và chuyển sự kiện người dùng vào ViewModel.
 * - Xin quyền `CAMERA` khi chụp ảnh và quyền `READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE` khi mở Album ảnh.
 * - Khi ngoại tuyến bấm "Bật mạng" sẽ điều hướng sang Cài đặt mạng của thiết bị.
 */
@AndroidEntryPoint
class ChatFragment : Fragment(R.layout.fragment_chat) {

    private val viewModel: ChatViewModel by viewModels()
    private val reviewTime: com.aistudymentor.ui.progress.AnswerReviewViewModel by viewModels()
    private var _binding: FragmentChatBinding? = null
    private val binding get() = _binding!!

    private var messageAdapter: MessageAdapter? = null
    private var pendingCameraFile: File? = null
    private var lastRenderedMessageCount: Int = 0
    private var quickChipFollowUps: List<String> = emptyList()
    private var hasLearningAnswer: Boolean = false
    private var quickChipsForChitChat: Boolean = false
    private var quickChipsSignature: String = ""
    /** Hội thoại đang hiện trên header (có tin nhắn thật) — dùng cho menu "⋯"; `null` ⇒ ẩn nút "⋯". */
    private var headerConversation: ConversationEntity? = null
    /** Bảng lịch sử nhanh: mục "Đã lưu" đang mở rộng (hiện hết) hay chỉ 5 thẻ. */
    private var panelSavedExpanded = false

    /** Xin quyền Máy ảnh (CAMERA) trước khi chụp ảnh đề bài. */
    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCameraCaptureInternal()
        } else {
            showToast("Vui lòng cấp quyền Máy ảnh để chụp ảnh đề bài")
        }
    }

    /** Xin quyền truy cập Album ảnh (READ_MEDIA_IMAGES trên Android 13+ hoặc READ_EXTERNAL_STORAGE). */
    private val requestGalleryPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            openPhotoAlbumInternal()
        } else {
            showToast("Vui lòng cấp quyền truy cập Thư viện ảnh để tải ảnh đề bài")
        }
    }

    /** Mở Album ảnh của thiết bị (MediaStore.Images). */
    private val pickGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = result.data?.data
            if (uri != null) {
                viewModel.attachFile(uri.toString())
            }
        }
    }

    /** Bộ chọn tệp PDF từ bộ nhớ máy. */
    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.attachFile(uri.toString())
        }
    }

    /** Chụp ảnh đề bài trực tiếp từ Camera. */
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            viewModel.attachFile(file.absolutePath)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentChatBinding.bind(view)

        setupWindowInsets()
        setupRecyclerView()
        setupClickListeners()
        setupMascot()
        setupHistoryPanel()
        observeViewModel()
        collectWhenStarted(viewModel.conversationLocalId) { reviewTime.open(it) }
        collectWhenStarted(reviewTime.saveFailed) { failed ->
            if (failed) showToast(getString(R.string.d_review_time_save_error))
        }
        com.aistudymentor.ui.progress.AnswerReviewObserver(this, reviewTime, view,
            binding.scrollActiveChat, binding.rvMessages, messageAdapter!!, intArrayOf(
                R.id.tvAiIntro, R.id.layoutStepsList, R.id.tvAiStepsMarkdown,
                R.id.tvConceptContent, R.id.tvMistakeContent, R.id.tvExtraExplainContent, R.id.layoutGenUi
            ))
    }

    /**
     * Đồng bộ nâng thanh composer lên trên bàn phím (IME) mượt mà khi người dùng gõ câu hỏi,
     * đồng thời giữ khoảng cách an toàn với thanh điều hướng cử chỉ của hệ thống.
     */
    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.chatContent) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val bottom = if (ime.bottom > 0) ime.bottom else sys.bottom
            v.setPadding(0, 0, 0, bottom)
            if (ime.bottom > 0) {
                binding.scrollActiveChat.post {
                    _binding?.scrollActiveChat?.let { scroll ->
                        scroll.smoothScrollTo(0, scroll.bottom)
                    }
                }
            }
            insets
        }

        ViewCompat.setWindowInsetsAnimationCallback(
            binding.chatContent,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>
                ): WindowInsetsCompat {
                    val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
                    val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                    val bottom = if (ime.bottom > 0) ime.bottom else sys.bottom
                    _binding?.chatContent?.setPadding(0, 0, 0, bottom)
                    return insets
                }
            }
        )
        ViewCompat.requestApplyInsets(binding.chatContent)
    }

    override fun onResume() {
        super.onResume()
        if (arguments?.getBoolean(com.aistudymentor.utils.AppConstants.NavArgs.OPEN_CAMERA) == true) {
            arguments?.remove(com.aistudymentor.utils.AppConstants.NavArgs.OPEN_CAMERA)
            checkPermissionAndLaunchCamera()
        }
        // Khi người dùng từ màn Cài đặt mạng quay lại app, kiểm tra và tự gửi câu hỏi chờ nếu đã có mạng
        if (!viewModel.isOffline.value) {
            viewModel.syncPendingMessagesInCurrentConversation()
        }
    }

    private fun setupRecyclerView() {
        val markwon = Markwon.builder(requireContext())
            .usePlugin(io.noties.markwon.ext.tables.TablePlugin.create(requireContext()))
            .build()
        val adapter = MessageAdapter(
            markwon = markwon,
            onBookmarkClick = { msgId -> viewModel.toggleMessageBookmark(msgId) },
            onImproveClick = { msgId, mode -> viewModel.improveAnswer(msgId, mode) },
            onReportClick = { _ -> navigateToFeedback() },
            onRetryClick = { msgId -> viewModel.retryMessage(msgId) },
            onOpenSavedClick = { runCatching { findNavController().navigate(R.id.historyFragment) } },
            onOpenGameClick = { runCatching { findNavController().navigate(R.id.gameListFragment) } },
            onSuggestedClick = { prompt -> viewModel.submitQuestion(prompt) },
            onAttachmentClick = { item ->
                com.aistudymentor.ui.history.HistoryAttachmentDialog.open(childFragmentManager, item.uid)
            }
        )
        adapter.wasStreamed = { convId, createdAt -> viewModel.wasAnswerStreamed(convId, createdAt) }
        messageAdapter = adapter
        binding.rvMessages.apply {
            layoutManager = LinearLayoutManager(requireContext()).apply {
                stackFromEnd = false
            }
            itemAnimator = null
            this.adapter = adapter
        }
    }

    private fun setupClickListeners() {
        binding.btnHistoryPanel.setOnClickListener { binding.chatDrawer.openDrawer(androidx.core.view.GravityCompat.START) }

        binding.btnConversationMore.setOnClickListener(::showConversationMenu)

        // Bấm "Bật mạng" trên thanh ngoại tuyến ⇒ Điều hướng sang Cài đặt mạng của hệ thống
        binding.btnSyncPendingNow.setOnClickListener {
            if (viewModel.isOffline.value) {
                openNetworkSettings()
            } else {
                viewModel.syncPendingMessagesInCurrentConversation()
            }
        }

        binding.btnDismissGuard.setOnClickListener {
            viewModel.dismissGuardAlert()
        }

        // Mở BottomSheet Thêm đề bài (#m-ask sheet)
        binding.btnComposerAttach.setOnClickListener {
            bounceView(it)
            hopCowAlongComposer(0.03f, AiBlobMascotView.Mood.CURIOUS, "Oa đề bài gì đây ta")
            showAttachmentSourceSheet()
        }
        binding.btnRemoveComposerAttachment.setOnClickListener {
            viewModel.clearAttachment()
        }

        // Chọn phong cách trả lời ở thanh nhập câu hỏi
        binding.btnComposerStyle.setOnClickListener {
            hopCowAlongComposer(0.65f, AiBlobMascotView.Mood.WINK, "Chọn kiểu bé bò giảng nha")
            showStylePickerMenu()
        }

        // Khi người dùng chạm vào ô nhập: chú bò nhảy xuống bám mép khung nhập nhòm vào, chữ hiển thị sang bên cạnh
        binding.edtComposerInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                val len = binding.edtComposerInput.text?.length ?: 0
                syncMascotState()
                binding.mascotCompanionBlob.onUserTyping(len)
                updateCowSpeech("Cho bé bò nhòm chữ với nha")
                hopCowAlongComposer(((len % 28) / 28f).coerceIn(0.04f, 0.58f))
            } else if (!viewModel.isBusy.value) {
                syncMascotState()
            }
        }

        // Gửi câu hỏi từ thanh composer màn 10 (#m-chat)
        binding.edtComposerInput.doOnTextChanged { text, _, _, _ ->
            refreshQuickChips()
            val len = text?.length ?: 0
            if (len > 0) {
                syncMascotState()
                binding.mascotWelcomeBlob.onUserTyping(len)
                binding.mascotCompanionBlob.onUserTyping(len)
                val peekLine = when ((len / 6) % 4) {
                    0 -> "Cho bé bò nhòm chữ với nha"
                    1 -> "Oa bạn viết chữ xinh thế"
                    2 -> "Để bé bò xem đề bài nào"
                    else -> "Bài này nhìn thú vị ghê á"
                }
                updateCowSpeech(peekLine)
                // Chú bò bước lon ton ngang theo độ dài dòng chữ người dùng đang gõ để nhòm xuống
                val normX = (0.04f + (len.coerceAtMost(32) / 32f) * 0.54f).coerceIn(0.04f, 0.58f)
                hopCowAlongComposer(normX)
            } else if (!viewModel.isBusy.value) {
                syncMascotState()
            }
        }

        binding.btnComposerSend.setOnClickListener {
            bounceView(it)
            hopCowAlongComposer(0.14f, AiBlobMascotView.Mood.THINKING, "Đợi xíu bé bò giải giúp nha")
            val text = binding.edtComposerInput.text?.toString().orEmpty()
            viewModel.submitQuestion(text)
            if (text.isNotBlank()) {
                binding.edtComposerInput.setText("")
            }
        }

        // Điều hướng khi đang ngoại tuyến hoặc hết lượt
        binding.cardPracticeCta.setOnClickListener {
            showPracticeSetupSheet()
        }
        binding.cardOfflineHistory.setOnClickListener {
            runCatching { findNavController().navigate(R.id.historyFragment) }
        }
        binding.cardOfflineGame.setOnClickListener {
            runCatching { findNavController().navigate(R.id.gameListFragment) }
        }
        binding.btnGuardSaved.setOnClickListener {
            runCatching { findNavController().navigate(R.id.historyFragment) }
        }
        binding.btnGuardGame.setOnClickListener {
            runCatching { findNavController().navigate(R.id.gameListFragment) }
        }
    }

    private fun showStylePickerMenu() {
        val popup = androidx.appcompat.widget.PopupMenu(requireContext(), binding.btnComposerStyle)
        val currentStyle = viewModel.selectedStyle.value
        val items = listOf(
            Triple(1, "Ngắn gọn", AppConstants.ExplanationStyle.CONCISE),
            Triple(2, "Chi tiết", AppConstants.ExplanationStyle.EXAMPLE),
            Triple(3, "Từng bước", AppConstants.ExplanationStyle.STEP_BY_STEP)
        )
        items.forEach { (id, title, style) ->
            val isSelected = currentStyle == style
            val prefix = if (isSelected) "✓  " else "    "
            popup.menu.add(0, id, id - 1, "$prefix$title")
        }
        popup.setOnMenuItemClickListener { menuItem ->
            val selected = items.firstOrNull { it.first == menuItem.itemId }?.third
            if (selected != null) {
                viewModel.setExplanationStyle(selected)
            }
            true
        }
        popup.show()
    }

    private fun observeViewModel() {
        collectWhenStarted(viewModel.conversation) { conv ->
            renderConversationHeader(conv, viewModel.messages.value, viewModel.isOffline.value)
        }

        collectWhenStarted(viewModel.messages) { list ->
            renderMessages(list, viewModel.isOffline.value)
            renderConversationHeader(viewModel.conversation.value, list, viewModel.isOffline.value)
        }

        collectWhenStarted(viewModel.messageXp) { xp ->
            messageAdapter?.submitXp(xp)
        }

        collectWhenStarted(viewModel.attachedFile) { attached ->
            renderAttachmentPreview(attached)
            syncMascotState()
        }

        // Chữ AI chảy về (streaming): chỉ hiện thẻ tạm khi đã có chữ hiển thị thật, ẩn chấm "đang phân tích".
        collectWhenStarted(viewModel.streamingAnswer) { answer ->
            val text = answer?.text
            // Theo phong cách AI dùng thật cho câu này (học sinh gõ "giải từng bước", hay SyncWorker tự chọn), không theo nút đang chọn.
            val stepMode = answer?.stepMode == true
            val cleaned = if (!text.isNullOrBlank()) MessageAdapter.cleanStreamingText(text, stepMode) else ""
            val hasVisibleText = cleaned.isNotBlank()
            if (text == null) {
                binding.layoutStreamingCard.isVisible = false
                binding.layoutAiThinking.isVisible = viewModel.isBusy.value
            } else if (hasVisibleText) {
                val wasHidden = !binding.layoutStreamingCard.isVisible
                binding.layoutStreamingCard.isVisible = true
                binding.tvStreamingText.text = cleaned
                binding.layoutAiThinking.isVisible = false
                if (wasHidden) {
                    // Lần đầu có chữ: cuộn tới đầu thẻ để người dùng đọc từ trên xuống.
                    binding.layoutStreamingCard.post {
                        val b = _binding ?: return@post
                        b.scrollActiveChat.smoothScrollTo(0, (b.rvMessages.top + b.layoutStreamingCard.top - 24).coerceAtLeast(0))
                    }
                }
            } else {
                binding.layoutStreamingCard.isVisible = false
                binding.layoutAiThinking.isVisible = viewModel.isBusy.value
            }
            syncMascotState()
        }

        collectWhenStarted(viewModel.isBusy) { busy ->
            binding.layoutAiThinking.isVisible = busy && binding.layoutStreamingCard.isVisible.not()
            refreshQuickChips()
            syncMascotState()
            if (!busy) messageAdapter?.onImproveFinished()   // AI lỗi ⇒ hộp "Giải thích thêm" không kẹt ở "Đang soạn…"
        }

        collectWhenStarted(viewModel.busyMessage) { msg ->
            binding.tvAiThinkingText.text = msg
        }

        collectWhenStarted(viewModel.isOffline) { offline ->
            renderOfflineState(offline, viewModel.messages.value)
            renderConversationHeader(viewModel.conversation.value, viewModel.messages.value, offline)
            syncMascotState()
        }

        collectWhenStarted(viewModel.selectedStyle) { style ->
            binding.tvComposerStyleName.text = when (style) {
                AppConstants.ExplanationStyle.STEP_BY_STEP -> "Từng bước"
                AppConstants.ExplanationStyle.EXAMPLE -> "Chi tiết"
                else -> "Ngắn gọn"
            }
        }

        collectWhenStarted(viewModel.quotaState) { (remaining, _) ->
            updateComposerQuotaLock(remaining <= 0 || viewModel.conversationQuotaExhausted.value, viewModel.messages.value)
        }

        collectWhenStarted(viewModel.conversationQuotaExhausted) { exhausted ->
            updateComposerQuotaLock(exhausted || viewModel.quotaState.value.first <= 0, viewModel.messages.value)
        }

        collectWhenStarted(viewModel.guardAlert) { alert ->
            binding.layoutGuardBanner.isVisible =
                alert?.type == GuardAlertType.BLOCKED_CONTENT || alert?.type == GuardAlertType.INVALID_FILE
            binding.layoutRateLimitBanner.isVisible = alert?.type == GuardAlertType.RATE_LIMIT
            binding.layoutQuotaExceededCard.isVisible = alert?.type == GuardAlertType.QUOTA_EXCEEDED
            if (alert?.type == GuardAlertType.QUOTA_EXCEEDED) binding.tvQuotaExceededTitle.text = alert.title

            if (alert != null && (alert.type == GuardAlertType.BLOCKED_CONTENT || alert.type == GuardAlertType.INVALID_FILE)) {
                binding.tvGuardTitle.text = alert.title
                binding.tvGuardMessage.text = alert.message
            }
            syncMascotState()
        }

        collectWhenStarted(viewModel.duplicatePrompt) { prompt ->
            if (prompt != null) {
                showDuplicateDialog(prompt)
            }
        }

        collectWhenStarted(viewModel.toastMessage) { msg ->
            showToast(msg)
            val lower = msg.lowercase()
            if (lower.contains("lỗi") || lower.contains("không thể") || lower.contains("ngoại tuyến") || lower.contains("thất bại") || lower.contains("hết")) {
                binding.mascotWelcomeBlob.setMood(AiBlobMascotView.Mood.WORRIED, forceBounce = true)
                binding.mascotCompanionBlob.setMood(AiBlobMascotView.Mood.WORRIED, forceBounce = true)
                updateCowSpeech("Huhu lỗi mất rùi bò xin lỗi nha", isHurt = true)
            }
        }

        collectWhenStarted(viewModel.navigateToQuiz) { quizLocalId ->
            try {
                // Bộ câu luyện tập đã lưu vào bảng Game (chế độ PRACTICE) ⇒ mở thẳng màn làm bài của Game
                // (cùng giao diện Exam/Standard, chấm điểm + XP Practice theo SubmitQuizUseCase).
                findNavController().navigate(
                    R.id.quizPlayFragment,
                    bundleOf(AppConstants.NavArgs.QUIZ_ID to quizLocalId)
                )
            } catch (e: Exception) {
                showToast("Không thể mở màn hình bài tập: ${e.message}")
            }
        }
    }

    private fun updateComposerQuotaLock(isQuotaLocked: Boolean, messages: List<MessageEntity>) {
        val hasQuotaCardInChat = messages.any {
            it.content.startsWith(ChatRepositoryImpl.QUOTA_MESSAGE_PREFIX)
        }
        val locked = isQuotaLocked || hasQuotaCardInChat
        if (locked) {
            binding.btnComposerAttach.isVisible = false
            binding.edtComposerInput.isEnabled = false
            binding.edtComposerInput.setText("")
            binding.edtComposerInput.hint = "Hết lượt hỏi hôm nay"
            binding.edtComposerInput.alpha = 0.6f
            binding.btnComposerStyle.isEnabled = false
            binding.btnComposerStyle.alpha = 0.4f
            binding.btnComposerSend.isEnabled = false
            binding.btnComposerSend.alpha = 0.4f
        } else {
            binding.btnComposerAttach.isVisible = true
            binding.edtComposerInput.isEnabled = true
            binding.edtComposerInput.hint = getString(R.string.chat_composer_hint)
            binding.edtComposerInput.alpha = 1.0f
            binding.btnComposerStyle.isEnabled = true
            binding.btnComposerStyle.alpha = 1.0f
            binding.btnComposerSend.isEnabled = true
            binding.btnComposerSend.alpha = 1.0f
        }
    }

    /**
     * Bật / tắt khả năng đổi tên chủ đề ở header. Đổi tên chính nằm trong menu "⋯"; chạm tiêu đề vẫn mở hộp thoại
     * sửa tên như lối tắt (không còn biểu tượng bút cạnh tiêu đề cho gọn).
     * [conv] = `null` ⇒ chưa có hội thoại thật (chưa có tin nhắn hợp lệ) nên chưa cho sửa.
     */
    private fun setTitleRenamable(conv: ConversationEntity?) {
        headerConversation = conv
        binding.btnConversationMore.isVisible = conv != null
        binding.btnNewChat.isVisible = conv != null   // đang ở hội thoại mới trống thì không cần nút này
        binding.tvToolbarTitle.contentDescription = if (conv != null) getString(R.string.chat_rename_a11y) else null
        binding.tvToolbarTitle.setOnClickListener(if (conv != null) View.OnClickListener { showRenameDialog(conv) } else null)
        binding.tvToolbarTitle.isClickable = conv != null
    }

    /** Menu "⋯" trên header: Lưu / Bỏ lưu hội thoại · Đổi tên hội thoại. */
    private fun showConversationMenu(anchor: View) {
        val conv = headerConversation ?: return
        android.widget.PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_SAVE, 0, if (conv.isFavorite) R.string.chat_menu_unsave else R.string.chat_menu_save)
            menu.add(0, MENU_RENAME, 1, R.string.chat_menu_rename)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_SAVE -> viewModel.toggleConversationFavorite()
                    MENU_RENAME -> showRenameDialog(conv)
                }
                true
            }
            show()
        }
    }

    /** Hộp thoại sửa tên chủ đề: điền sẵn tên hiện tại, tối đa [ConversationTopic.MAX_TITLE_LENGTH] ký tự. */
    private fun showRenameDialog(conv: ConversationEntity) {
        val density = resources.displayMetrics.density
        val input = EditText(requireContext()).apply {
            setText(conv.title.orEmpty())
            setSelection(text.length)
            hint = getString(R.string.chat_rename_hint)
            filters = arrayOf(InputFilter.LengthFilter(ConversationTopic.MAX_TITLE_LENGTH))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 2
        }
        val suggestBtn = android.widget.TextView(requireContext()).apply {
            text = getString(R.string.chat_rename_ai_suggest)
            setTextColor(Pal.TEAL_STRONG)
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_chat_sparkle, 0, 0, 0)
            compoundDrawablePadding = (6 * density).toInt()
            setPadding(0, (10 * density).toInt(), 0, (4 * density).toInt())
            setOnClickListener {
                isEnabled = false
                text = getString(R.string.chat_rename_ai_thinking)
                viewLifecycleOwner.lifecycleScope.launch {
                    val suggestion = viewModel.suggestConversationTitle()
                    if (!suggestion.isNullOrBlank()) {
                        input.setText(suggestion)
                        input.setSelection(input.text.length)
                    }
                    text = getString(R.string.chat_rename_ai_suggest)
                    isEnabled = true
                }
            }
        }
        val container = android.widget.LinearLayout(requireContext()).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val side = (22 * density).toInt()
            setPadding(side, (10 * density).toInt(), side, 0)
            addView(input, android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(suggestBtn, android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.chat_rename_title)
            .setView(container)
            .setPositiveButton(R.string.chat_rename_save) { _, _ -> viewModel.renameConversation(input.text.toString()) }
            .setNegativeButton(R.string.chat_rename_cancel, null)
            .show()
    }

    private fun renderConversationHeader(
        conv: ConversationEntity?,
        messages: List<MessageEntity>,
        isOffline: Boolean
    ) {
        if (conv == null || messages.isEmpty()) {
            binding.tvToolbarTitle.text = getString(R.string.chat_title_new)
            binding.tvToolbarSubtitle.text = if (isOffline) {
                getString(R.string.chat_subtitle_offline)
            } else {
                getString(R.string.chat_subtitle_auto)
            }
            setTitleRenamable(null)
        } else {
            val realMessages = messages.filterNot { ChatRepositoryImpl.isGuardMessage(it.content) }
            // Môn chưa xác định (AI chưa trả lời) ⇒ không hiện nhãn môn, thay vì hiện bừa một môn
            val subjectLabel = conv.subject?.takeIf { it.isNotBlank() }?.let { MessageAdapter.displaySubjectName(it) }
            val statusSuffix = if (isOffline) "Ngoại tuyến" else null

            if (realMessages.isEmpty()) {
                binding.tvToolbarTitle.text = ConversationTopic.TITLE_GUARD
                binding.tvToolbarSubtitle.text = listOfNotNull(subjectLabel, statusSuffix).joinToString(" · ")
                setTitleRenamable(null)
            } else {
                binding.tvToolbarTitle.text = conv.title?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.chat_title_new)
                binding.tvToolbarSubtitle.text =
                    listOfNotNull(subjectLabel, "${realMessages.size} tin nhắn", statusSuffix).joinToString(" · ")
                setTitleRenamable(conv)
            }
        }
    }

    private fun renderMessages(messages: List<MessageEntity>, isOffline: Boolean) {
        updateComposerQuotaLock(
            viewModel.quotaState.value.first <= 0 || viewModel.conversationQuotaExhausted.value,
            messages
        )

        val previousCount = lastRenderedMessageCount
        lastRenderedMessageCount = messages.size
        val gotNewAiMessage = messages.size > previousCount &&
            messages.lastOrNull()?.sender == ChatRepositoryImpl.SENDER_AI

        messageAdapter?.submitList(messages) {
            val b = _binding ?: return@submitList
            if (messages.isEmpty()) return@submitList
            val lastMsg = messages.last()
            val justFinishedStreaming = lastMsg.sender == ChatRepositoryImpl.SENDER_AI &&
                viewModel.wasAnswerStreamed(lastMsg.conversationLocalId, lastMsg.createdAt)
            if (lastMsg.sender == ChatRepositoryImpl.SENDER_AI) {
                // Ẩn thẻ streaming tạm ngay đúng frame RecyclerView vừa gắn xong thẻ AI chính thức ⇒ không bao giờ nháy ẩn rồi hiện lại
                b.layoutStreamingCard.isVisible = false
                viewModel.clearStreamingAnswer(
                    messages.filter {
                        it.sender == ChatRepositoryImpl.SENDER_USER && it.requestState == AppConstants.RequestState.COMPLETED
                    }.map { it.localId }
                )
            }
            if (previousCount == 0 && !justFinishedStreaming) {
                // Khi mới bắt đầu hội thoại, giữ nguyên vị trí ở đầu trang để người dùng đọc từ trên xuống
                b.scrollActiveChat.post {
                    _binding?.scrollActiveChat?.scrollTo(0, 0)
                }
            } else if (messages.size > previousCount && !justFinishedStreaming) {
                // Khi có tin nhắn mới (chưa cuộn lúc stream), chỉ cuộn nhẹ tới phần ĐẦU của tin nhắn mới
                b.rvMessages.post {
                    val cur = _binding ?: return@post
                    val lastChild = cur.rvMessages.getChildAt(cur.rvMessages.childCount - 1)
                    if (lastChild != null) {
                        val targetTop = (cur.rvMessages.top + lastChild.top - 24).coerceAtLeast(0)
                        cur.scrollActiveChat.smoothScrollTo(0, targetTop)
                    }
                }
            }
        }

        val lastAiMsg = messages.lastOrNull { it.sender == ChatRepositoryImpl.SENDER_AI }
        if (lastAiMsg != null) {
            val parsed = ChatRepositoryImpl.parseStructuredAiMessage(lastAiMsg.content)
            val genUi = com.aistudymentor.usecase.chat.genui.GenUiParser.parseFromMessage(lastAiMsg.content)
            val genUiFollowUps = genUi?.suggestedQuestions?.mapNotNull { q -> q.prompt.takeIf { it.isNotBlank() } }.orEmpty()
            quickChipFollowUps = parsed.followUps.ifEmpty { genUiFollowUps }
            val isChitChat = parsed.summary.equals("Trò chuyện", ignoreCase = true)
            quickChipsForChitChat = isChitChat
            hasLearningAnswer = !isChitChat
        } else {
            quickChipFollowUps = emptyList()
            quickChipsForChitChat = false
            hasLearningAnswer = false
        }
        refreshQuickChips()

        // Câu chờ vừa được AI trả lời (danh sách đổi, mạng không đổi) ⇒ phải cập nhật CẢ thanh "Ngoại tuyến",
        // không chỉ 2 thẻ — trước đây thanh kẹt "Ngoại tuyến · Gửi câu chờ" tới khi mở lại màn.
        renderOfflineState(isOffline, messages)
        syncMascotState(justCompletedAiAnswer = gotNewAiMessage && previousCount > 0)
    }

    /**
     * Khởi tạo nhân vật Mascot "Chú Bò Sữa Chibi" (AiBlobMascotView):
     * - Chỉ nói vài câu nũng nịu cực kỳ dễ thương ở dòng chữ nhỏ ngay bên dưới (không dùng bất kỳ icon nhựa / emoji nào).
     * - Khi chạm vào chú bò: chú bò bị thương kêu "Ui zia ui zia...", chạm càng nhiều càng sưng cục u, dán băng cá nhân,
     *   quấn băng trắng, khóc huhu và chắp 2 móng van xin đừng đánh nữa.
     */
    private fun setupMascot() {
        val handleCowHurt: (Int, Boolean) -> Unit = { level, isCompanion ->
            val hurtLine = when (level) {
                1 -> "Ui zia đau bé bò mà"
                2 -> "Ui zia ui zia sưng cục u rùi kìa"
                3 -> "Huhu ui zia đau quá đừng đánh bò nữa mà"
                4 -> "Tha cho bé bò đi mà huhu đừng làm vậy nữa"
                5 -> "Ui zia bò bầm dập hết rùi thương bò đi mà"
                else -> "Huhu bò sắp xỉu rùi bò hứa sẽ ngoan mà"
            }
            updateCowSpeech(hurtLine, isHurt = true)
            if (isCompanion) {
                // Chú bò né nhẹ sang một bên trên thanh nhập khi bị chạm đau
                val nextNorm = (0.04f + Math.random().toFloat() * 0.48f)
                hopCowAlongComposer(nextNorm)
            }
        }

        binding.mascotWelcomeBlob.onCowHurt = { level ->
            handleCowHurt(level, false)
        }
        binding.mascotCompanionBlob.onCowHurt = { level ->
            handleCowHurt(level, true)
        }

        val handleCowHealed: () -> Unit = {
            updateCowSpeech("Phù hết đau rùi thương bé bò nha", isHurt = false)
        }
        binding.mascotWelcomeBlob.onCowHealed = handleCowHealed
        binding.mascotCompanionBlob.onCowHealed = handleCowHealed

        val handlePlayfulMood: (AiBlobMascotView.Mood) -> Unit = { playfulMood ->
            val line = when (playfulMood) {
                AiBlobMascotView.Mood.SLEEPY -> "Khò khò bé bò buồn ngủ quá"
                AiBlobMascotView.Mood.STAR_EYES -> "Mắt bé bò sáng lấp lánh luôn nè"
                AiBlobMascotView.Mood.WINK -> "Hihi bò nháy mắt với bạn nè"
                AiBlobMascotView.Mood.HAPPY -> "Học bài cùng bạn vui quá đi"
                AiBlobMascotView.Mood.CURIOUS -> "Hôm nay mình giải bài gì nhỉ"
                else -> "Mòoo bé bò chào bạn nha"
            }
            updateCowSpeech(line, isHurt = false)
        }
        binding.mascotWelcomeBlob.onPlayfulMoodAutoChanged = handlePlayfulMood
        binding.mascotCompanionBlob.onPlayfulMoodAutoChanged = handlePlayfulMood

        binding.scrollActiveChat.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            val dy = scrollY - oldScrollY
            if (kotlin.math.abs(dy) > 18 && !viewModel.isBusy.value && binding.edtComposerInput.text.isNullOrBlank()) {
                val norm = if (dy > 0) 0.45f else 0.08f
                binding.mascotCompanionBlob.lookTowards(if (dy > 0) 0.5f else -0.5f, AiBlobMascotView.Mood.CURIOUS)
                hopCowAlongComposer(norm, speech = if (dy > 0) "Ủa kéo xuống xem gì thế" else "Kéo lên đọc lại bài hả")
            }
        }
    }

    private fun updateCowSpeech(line: String, isHurt: Boolean = false) {
        val b = _binding ?: return
        val textColor = if (isHurt) {
            android.graphics.Color.parseColor("#C2410C")
        } else {
            android.graphics.Color.parseColor("#0F6E56")
        }
        b.tvMascotWelcomeSpeech.text = line
        b.tvMascotCompanionSpeech.text = line
        b.tvMascotWelcomeSpeech.setTextColor(textColor)
        b.tvMascotCompanionSpeech.setTextColor(textColor)
    }

    /**
     * Cho chú bò cùng dòng chữ nhỏ dưới chân nhảy lon ton dọc theo mép trên của khung nhập câu hỏi.
     */
    private fun hopCowAlongComposer(
        normX: Float,
        newMood: AiBlobMascotView.Mood? = null,
        speech: String? = null
    ) {
        val b = _binding ?: return
        val dockWidth = b.layoutMascotDock.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val groupWidth = b.layoutMascotCompanionGroup.width.takeIf { it > 0 } ?: (136 * resources.displayMetrics.density).toInt()
        val maxTravel = (dockWidth - groupWidth - (24 * resources.displayMetrics.density)).coerceAtLeast(0f)
        val targetX = maxTravel * normX.coerceIn(0f, 1f)

        newMood?.let {
            b.mascotCompanionBlob.lookTowards((normX - 0.4f) * 1.8f, it)
        }
        speech?.let {
            if (b.mascotCompanionBlob.hurtLevel == 0) {
                updateCowSpeech(it, isHurt = false)
            }
        }

        b.layoutMascotCompanionGroup.animate()
            .translationX(targetX)
            .setDuration(240L)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.35f))
            .start()
    }

    /**
     * Đồng bộ biểu cảm, vị trí và lời nói dễ thương của Mascot "Chú Bò Sữa Chibi" theo trạng thái thật của Chatbot:
     * - Khi hội thoại trống VÀ chưa chạm vào ô nhập ⇒ đứng ở giữa màn hình vẫy tay chào.
     * - Ngay khi người dùng chạm vào ô nhập hoặc gõ chữ ⇒ chú bò NHẢY PHỐC XUỐNG sát mép khung nhập,
     *   bám 2 móng vào mép trên và nhấp nhô đầu nhòm nhòm vào từng chữ đang gõ!
     * - Khi đang bị thương (hurtLevel > 0) ⇒ giữ nguyên trạng thái mếu máo van xin cho tới khi tự lành hoặc người dùng gõ chữ.
     */
    private var lastAiAnswerCompletedAtMs: Long = 0L

    private fun syncMascotState(justCompletedAiAnswer: Boolean = false) {
        val b = _binding ?: return
        val nowMs = System.currentTimeMillis()
        if (justCompletedAiAnswer) {
            lastAiAnswerCompletedAtMs = nowMs
        }
        val celebratingRecentAnswer = justCompletedAiAnswer || (nowMs - lastAiAnswerCompletedAtMs in 0..4000L)
        val messages = viewModel.messages.value
        val busy = viewModel.isBusy.value
        val streaming = b.layoutStreamingCard.isVisible
        val typingLen = b.edtComposerInput.text?.length ?: 0
        val inputFocused = b.edtComposerInput.hasFocus()
        val attached = viewModel.attachedFile.value != null
        val alert = viewModel.guardAlert.value != null
        val offline = viewModel.isOffline.value

        val wasDockHidden = !b.layoutMascotDock.isVisible
        // Nếu người dùng bắt đầu nhập chữ / chạm vào ô nhập / đính kèm tệp ⇒ chú bò lập tức nhảy xuống thanh nhập để nhòm!
        val showWelcomeStage = messages.isEmpty() && !busy && !streaming && typingLen == 0 && !inputFocused && !attached
        b.layoutMascotWelcome.isVisible = showWelcomeStage
        b.layoutMascotDock.isVisible = !showWelcomeStage

        if (!showWelcomeStage && wasDockHidden) {
            // Hiệu ứng chú bò từ trên nhảy phốc xuống đậu lên mép khung nhập
            val jumpDist = -72f * resources.displayMetrics.density
            b.layoutMascotCompanionGroup.translationY = jumpDist
            b.layoutMascotCompanionGroup.animate()
                .translationY(0f)
                .setDuration(420L)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.75f))
                .start()
        }

        // Nếu đang nhập chữ hoặc đặt con trỏ vào ô nhập, ưu tiên hành động nhòm chữ
        if (!busy && !streaming && !celebratingRecentAnswer && (typingLen > 0 || inputFocused)) {
            b.mascotWelcomeBlob.onUserTyping(typingLen)
            b.mascotCompanionBlob.onUserTyping(typingLen)
            if (b.mascotCompanionBlob.hurtLevel == 0 && typingLen == 0) {
                updateCowSpeech("Cho bé bò nhòm chữ với nha")
            }
            return
        }

        val lastMsg = messages.lastOrNull()
        val hasFailedOrGuardMessage = lastMsg != null && (
            ChatRepositoryImpl.isGuardMessage(lastMsg.content) ||
                (!busy && !streaming && lastMsg.sender == ChatRepositoryImpl.SENDER_USER &&
                    lastMsg.requestState != AppConstants.RequestState.COMPLETED)
            )

        val (targetMood, speechLine) = when {
            streaming -> {
                hopCowAlongComposer(0.22f)
                AiBlobMascotView.Mood.TALKING to "Nghe bé bò giảng bài nha"
            }
            busy -> {
                hopCowAlongComposer(0.12f)
                AiBlobMascotView.Mood.THINKING to "Đợi xíu bò đang vắt óc nghĩ nè"
            }
            alert || offline || hasFailedOrGuardMessage -> {
                val errSpeech = when {
                    offline -> "Huhu mất mạng rùi bò chờ mạng nha"
                    lastMsg != null && lastMsg.requestState == AppConstants.RequestState.FAILED ->
                        "Huhu lỗi kết nối AI mất rùi"
                    else -> "Huhu có lỗi rùi kiểm tra giúp bò nha"
                }
                AiBlobMascotView.Mood.WORRIED to errSpeech
            }
            celebratingRecentAnswer -> {
                hopCowAlongComposer(0.28f)
                AiBlobMascotView.Mood.STAR_EYES to "Giải xong rùi nè bạn giỏi quá"
            }
            attached -> {
                hopCowAlongComposer(0.06f)
                AiBlobMascotView.Mood.CURIOUS to "Oa đề bài gì đây ta"
            }
            messages.isEmpty() -> {
                AiBlobMascotView.Mood.WAVE to "Mòoo bé bò chào bạn nha"
            }
            else -> {
                AiBlobMascotView.Mood.IDLE to "Hỏi bé bò thêm bài nữa đi mà"
            }
        }

        val isErrorState = targetMood == AiBlobMascotView.Mood.WORRIED
        val isCurrentlyHurt = b.mascotWelcomeBlob.hurtLevel > 0 || b.mascotCompanionBlob.hurtLevel > 0
        if (!isCurrentlyHurt || celebratingRecentAnswer || busy || streaming || isErrorState) {
            updateCowSpeech(speechLine, isHurt = isErrorState)
        }
        b.mascotWelcomeBlob.setMood(targetMood, forceBounce = justCompletedAiAnswer || isErrorState)
        b.mascotCompanionBlob.setMood(targetMood, forceBounce = justCompletedAiAnswer || isErrorState)
    }

    private fun renderAttachmentPreview(attached: AttachedFileInfo?) {
        if (attached == null) {
            binding.layoutComposerAttachment.isVisible = false
            return
        }

        binding.layoutComposerAttachment.isVisible = true
        val thumb = binding.ivComposerAttachmentThumb
        thumb.clipToOutline = true   // bo góc theo nền
        if (attached.mimeType.startsWith("image/")) {
            // Ảnh chụp / ảnh chọn từ máy ⇒ hiện chính ảnh đó (bo góc, nút ✕ ở góc), không hiện tên tệp.
            thumb.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            thumb.load(File(attached.localPath)) { crossfade(200) }
            binding.tvComposerAttachmentName.isVisible = false
        } else {
            // PDF / tệp khác: không có ảnh xem trước ⇒ biểu tượng tệp + tên và dung lượng.
            thumb.scaleType = android.widget.ImageView.ScaleType.CENTER
            thumb.setImageResource(R.drawable.ic_chat_file)
            val sizeKb = (attached.sizeBytes / 1024L).coerceAtLeast(1L)
            binding.tvComposerAttachmentName.isVisible = true
            binding.tvComposerAttachmentName.text = "${attached.displayName} (${sizeKb} KB)"
        }
    }

    private fun renderOfflineState(isOffline: Boolean, messages: List<MessageEntity>) {
        val hasPendingOfflineMsg = messages.any {
            it.sender == ChatRepositoryImpl.SENDER_USER &&
                it.requestState == AppConstants.RequestState.RECEIVED
        }

        binding.layoutOfflineBanner.isVisible = isOffline || hasPendingOfflineMsg
        binding.btnSyncPendingNow.text = if (isOffline) "Bật mạng" else "Gửi câu chờ"
        binding.layoutOfflineCloudCard.isVisible = isOffline || hasPendingOfflineMsg
        binding.layoutOfflineFeatures.isVisible = isOffline || hasPendingOfflineMsg

        binding.btnComposerAttach.alpha = if (isOffline) 0.4f else 1.0f
    }

    /**
     * Điều hướng sang Cài đặt mạng / Wi-Fi của thiết bị khi người dùng bấm "Bật mạng".
     */
    private fun openNetworkSettings() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
            } else {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (_: Exception) {
                runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
    }

    /**
     * Hiển thị BottomSheet "Thêm đề bài" (`#m-ask` sheet).
     * Kiểm tra và xin quyền runtime (`CAMERA` / `READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE`) trước khi mở Camera hoặc Album ảnh.
     */
    private fun showAttachmentSourceSheet() {
        val dialog = BottomSheetDialog(requireContext())
        val sheetBinding = DialogAttachmentSheetBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.btnCloseAttachSheet.setOnClickListener {
            dialog.dismiss()
        }

        sheetBinding.btnAttachCamera.setOnClickListener {
            dialog.dismiss()
            checkPermissionAndLaunchCamera()
        }

        sheetBinding.btnAttachGallery.setOnClickListener {
            dialog.dismiss()
            checkPermissionAndOpenPhotoAlbum()
        }

        sheetBinding.btnAttachPdf.setOnClickListener {
            dialog.dismiss()
            pickPdfLauncher.launch(arrayOf("application/pdf"))
        }

        dialog.show()
    }

    private fun checkPermissionAndLaunchCamera() {
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCameraPerm) {
            launchCameraCaptureInternal()
        } else {
            requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraCaptureInternal() {
        try {
            val dir = File(requireContext().filesDir, "attachments").apply { mkdirs() }
            val photoFile = File(dir, "camera_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = photoFile
            val authority = "${requireContext().packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(requireContext(), authority, photoFile)
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            showToast("Không thể mở Máy ảnh: ${e.message}")
        }
    }

    private fun checkPermissionAndOpenPhotoAlbum() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        val hasGalleryPerm = ContextCompat.checkSelfPermission(
            requireContext(),
            permission
        ) == PackageManager.PERMISSION_GRANTED

        if (hasGalleryPerm) {
            openPhotoAlbumInternal()
        } else {
            requestGalleryPermissionLauncher.launch(permission)
        }
    }

    private fun openPhotoAlbumInternal() {
        try {
            val intent = Intent(Intent.ACTION_PICK).apply {
                setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png"))
            }
            pickGalleryLauncher.launch(intent)
        } catch (_: Exception) {
            val fallbackIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png"))
            }
            pickGalleryLauncher.launch(fallbackIntent)
        }
    }

    private fun showDuplicateDialog(prompt: DuplicatePromptState) {
        val existing = childFragmentManager.findFragmentByTag(DuplicateQuestionDialog.TAG)
        if (existing != null) return

        val dialog = DuplicateQuestionDialog.newInstance(
            matchedConversationLocalId = prompt.matchedConversationLocalId,
            title = prompt.matchedTitle,
            subject = prompt.matchedSubject,
            messageCount = prompt.matchedMessageCount,
            hasBookmark = prompt.matchedHasBookmark,
            updatedAt = prompt.matchedUpdatedAt
        )
        dialog.onOpenOldConversation = { matchedId ->
            viewModel.onDuplicateOpenOld(matchedId)
        }
        dialog.onContinueNewQuestion = {
            viewModel.onDuplicateContinueNew()
        }
        dialog.show(childFragmentManager, DuplicateQuestionDialog.TAG)
    }

    /**
     * Hàng chip gợi ý hỏi tiếp (kiểu chat nhanh) cố định trên ô nhập: tối đa 3 gợi ý của AI ("Luyện tập thêm" chỉ ở
     * khung [cardPracticeCta] dưới câu trả lời). Tin nhắn chào hỏi / gõ sai ⇒ chỉ chip hướng dẫn.
     * Tự ẩn khi AI đang xử lý, đang gõ, hết lượt hỏi, hoặc không có gợi ý nào.
     */
    private fun refreshQuickChips() {
        val b = _binding ?: return
        val typing = !b.edtComposerInput.text.isNullOrBlank()
        val busy = viewModel.isBusy.value
        val locked = !b.edtComposerInput.isEnabled
        val hasLearning = hasLearningAnswer
        b.cardPracticeCta.isVisible = hasLearning && !busy
        val hasChips = if (hasLearning) quickChipFollowUps.isNotEmpty() else quickChipsForChitChat
        val show = !typing && !busy && !locked && hasChips

        val signature = "$hasLearning|$quickChipsForChitChat|${quickChipFollowUps.joinToString("¦")}"
        if (show && signature != quickChipsSignature) {
            quickChipsSignature = signature
            b.layoutQuickChips.removeAllViews()
            if (hasLearning) {
                quickChipFollowUps.take(3).forEach { q ->
                    b.layoutQuickChips.addView(buildQuickChip(q, R.drawable.ic_chat_sparkle, false) {
                        viewModel.submitQuestion(q)
                    })
                }
                staggerChipsIn(b.layoutQuickChips)
            } else {
                b.layoutQuickChips.addView(
                    buildQuickChip(getString(R.string.chat_quick_chip_send_photo), R.drawable.ic_chat_camera, false) {
                        showAttachmentSourceSheet()
                    }
                )
                b.layoutQuickChips.addView(
                    buildQuickChip(getString(R.string.chat_quick_chip_ask_concept), R.drawable.ic_chat_book, false) {
                        b.edtComposerInput.requestFocus()
                    }
                )
                staggerChipsIn(b.layoutQuickChips)
            }
            b.scrollQuickChips.scrollTo(0, 0)
        }
        b.scrollQuickChips.isVisible = show
    }

    private fun buildQuickChip(label: String, iconRes: Int, highlight: Boolean, onClick: () -> Unit): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        return android.widget.TextView(ctx).apply {
            text = label
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = (240 * d).toInt()
            setTextAppearance(com.aistudymentor.R.style.TextAppearance_App_Chat_Small)
            setTextColor(android.graphics.Color.parseColor(if (highlight) "#B45309" else "#0F2E2B"))
            setBackgroundResource(if (highlight) R.drawable.bg_chat_quick_chip_practice else R.drawable.bg_chat_quick_chip)
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding((12 * d).toInt(), (8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt())
            setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes, 0, 0, 0)
            compoundDrawablePadding = (6 * d).toInt()
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(
                android.graphics.Color.parseColor(if (highlight) "#B45309" else "#0B7A70")
            )
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * d).toInt() }
            setOnClickListener { bounceView(it); onClick() }
        }
    }

    /** Các chip vừa dựng hiện lần lượt (trượt lên + mờ dần, lệch 45ms mỗi chip). */
    private fun staggerChipsIn(row: android.widget.LinearLayout) {
        val d = resources.displayMetrics.density
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i)
            chip.alpha = 0f
            chip.translationY = 10f * d
            chip.animate().alpha(1f).translationY(0f)
                .setStartDelay(i * 45L)
                .setDuration(260L)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
                .start()
        }
    }

    /** Phản hồi khi chạm: thu nhỏ nhẹ rồi nảy lại. */
    private fun bounceView(v: View) {
        v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80L)
            .withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(150L)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
            }.start()
    }

    private fun showPracticeSetupSheet() {
        val existing = childFragmentManager.findFragmentByTag(PracticeSetupDialog.TAG)
        if (existing != null) return

        val conv = viewModel.conversation.value
        // Ưu tiên tiêu đề AI đặt cho hội thoại (vd "Chủ tịch Hồ Chí Minh") — câu hỏi đầu có thể chỉ là
        // "Giải giúp mình đề bài trong tệp đính kèm này." khi học sinh gửi ảnh không kèm chữ.
        val firstUserQuestion = viewModel.messages.value
            .firstOrNull {
                it.sender == ChatRepositoryImpl.SENDER_USER && !ChatRepositoryImpl.isGuardMessage(it.content) &&
                    it.content != ChatRepositoryImpl.ATTACHMENT_ONLY_QUESTION &&
                    it.requestState != AppConstants.RequestState.FAILED
            }
            ?.content
        val actualTopic = conv?.title?.takeIf { !ConversationTopic.isPlaceholderTitle(it) }
            ?: firstUserQuestion?.takeIf { it.isNotBlank() }

        val sheet = PracticeSetupDialog.newInstance(
            topic = actualTopic,
            subject = conv?.subject
        )
        sheet.focusLoader = { viewModel.loadPracticeFocusSuggestions() }
        sheet.onStartPractice = { count, difficulty, types, topic, focus ->
            viewModel.createPracticeFromConversation(count, difficulty, types, topic, focus)
        }
        sheet.show(childFragmentManager, PracticeSetupDialog.TAG)
    }

    private fun navigateToFeedback() {
        try {
            findNavController().navigate(R.id.action_chat_to_feedback)
        } catch (_: Exception) {
            showToast("Mở màn Báo sai / Gửi phản hồi câu trả lời AI")
        }
    }

    /**
     * Bảng lịch sử nhanh (☰): rộng 2/3 màn hình, đè lên màn Chat. Tên app ⇒ Trang chủ · Hội thoại mới ·
     * "Đã lưu" (5 gần nhất) · "Lịch sử" (mới nhất trước). Back khi bảng đang mở ⇒ đóng bảng trước.
     */
    private fun setupHistoryPanel() {
        val panel = binding.historyPanel
        panel.root.layoutParams = panel.root.layoutParams.apply {
            width = resources.displayMetrics.widthPixels * 2 / 3
        }
        val open: (com.aistudymentor.data.remote.dto.history.HistoryItemDto) -> Unit = { openConversation(it.localId) }
        val savedAdapter = ChatPanelAdapter(open)
        val historyAdapter = ChatPanelAdapter(open)
        panel.rvPanelSaved.layoutManager = LinearLayoutManager(requireContext())
        panel.rvPanelSaved.adapter = savedAdapter
        panel.rvPanelHistory.layoutManager = LinearLayoutManager(requireContext())
        panel.rvPanelHistory.adapter = historyAdapter
        panel.panelHome.setOnClickListener { goHome() }
        panel.panelNewChat.setOnClickListener { openConversation(-1L) }
        binding.btnNewChat.setOnClickListener { openConversation(-1L) }

        // Nút tìm kiếm cạnh tên app: hiện / ẩn ô tìm; gõ tới đâu lọc tới đó (cả "Đã lưu" và "Lịch sử")
        val ime = androidx.core.view.WindowInsetsControllerCompat(requireActivity().window, panel.edtPanelSearch)
        panel.btnPanelSearch.setOnClickListener {
            val show = !panel.edtPanelSearch.isVisible
            panel.edtPanelSearch.isVisible = show
            if (show) {
                panel.edtPanelSearch.requestFocus()
                ime.show(WindowInsetsCompat.Type.ime())
            } else {
                panel.edtPanelSearch.setText("")
                ime.hide(WindowInsetsCompat.Type.ime())
            }
        }
        panel.edtPanelSearch.doOnTextChanged { text, _, _, _ -> viewModel.setPanelQuery(text?.toString().orEmpty()) }
        panel.edtPanelSearch.setOnEditorActionListener { _, _, _ -> ime.hide(WindowInsetsCompat.Type.ime()); true }
        val emptyText = { normal: Int ->
            getString(if (viewModel.isPanelSearching()) R.string.chat_panel_search_empty else normal)
        }

        // "Đã lưu": mặc định 5 thẻ; quá 5 ⇒ nút "Xem thêm (n)" / "Thu gọn"
        fun renderSaved(all: List<com.aistudymentor.data.remote.dto.history.HistoryItemDto>) {
            savedAdapter.submitList(if (panelSavedExpanded) all else all.take(PANEL_SAVED_LIMIT))
            panel.tvPanelSavedEmpty.isVisible = all.isEmpty()
            panel.tvPanelSavedEmpty.text = emptyText(R.string.chat_panel_saved_empty)
            panel.btnPanelSavedMore.isVisible = all.size > PANEL_SAVED_LIMIT
            panel.btnPanelSavedMore.text = if (panelSavedExpanded) getString(R.string.chat_panel_saved_less)
                else getString(R.string.chat_panel_saved_more, all.size - PANEL_SAVED_LIMIT)
        }
        panel.btnPanelSavedMore.setOnClickListener {
            panelSavedExpanded = !panelSavedExpanded
            renderSaved(viewModel.panelSaved.value)
        }
        collectWhenStarted(viewModel.panelSaved) { renderSaved(it) }
        collectWhenStarted(viewModel.panelHistory) {
            historyAdapter.submitList(it)
            panel.tvPanelHistoryEmpty.isVisible = it.isEmpty()
            panel.tvPanelHistoryEmpty.text = emptyText(R.string.chat_panel_history_empty)
        }
        collectWhenStarted(viewModel.conversationLocalId) {   // tô nền hội thoại đang mở
            savedAdapter.currentLocalId = it
            historyAdapter.currentLocalId = it
        }

        val closePanelOnBack = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { _binding?.chatDrawer?.closeDrawer(androidx.core.view.GravityCompat.START) }
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closePanelOnBack)
        binding.chatDrawer.addDrawerListener(object : androidx.drawerlayout.widget.DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) { closePanelOnBack.isEnabled = true }
            override fun onDrawerClosed(drawerView: View) { closePanelOnBack.isEnabled = false }
        })
    }

    /** Mở hội thoại [localId] (`-1` = hội thoại mới) THAY màn Chat hiện tại, không chồng thêm màn. */
    private fun openConversation(localId: Long) {
        binding.chatDrawer.closeDrawer(androidx.core.view.GravityCompat.START)
        if (localId > 0 && localId == viewModel.conversationLocalId.value) return
        if (localId <= 0 && headerConversation == null) return   // đang ở hội thoại mới trống rồi
        findNavController().navigate(
            R.id.chatFragment,
            bundleOf(AppConstants.NavArgs.CONVERSATION_LOCAL_ID to localId),
            androidx.navigation.navOptions { popUpTo(R.id.chatFragment) { inclusive = true } }
        )
    }

    /** Bấm tên app trong bảng lịch sử ⇒ về Trang chủ. */
    private fun goHome() {
        binding.chatDrawer.closeDrawer(androidx.core.view.GravityCompat.START)
        findNavController().navigate(
            R.id.homeFragment, null,
            androidx.navigation.navOptions { popUpTo(R.id.homeFragment) { inclusive = true } }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        messageAdapter = null
        _binding = null
    }

    private companion object {
        const val MENU_SAVE = 1
        const val MENU_RENAME = 2
    }
}
