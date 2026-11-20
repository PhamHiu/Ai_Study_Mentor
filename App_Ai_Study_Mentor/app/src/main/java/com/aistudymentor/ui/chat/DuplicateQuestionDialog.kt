package com.aistudymentor.ui.chat

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.aistudymentor.databinding.DialogDuplicateQuestionBinding

/**
 * Hộp thoại phát hiện câu hỏi trùng lặp (`09 · Phát hiện câu hỏi trùng` — `#m-dup` trong `prototype/index.html`; Chủ: B).
 *
 * Cho phép người dùng chọn:
 * - **Mở hội thoại cũ**: chuyển sang hội thoại đã hỏi trước đây và xóa bản nháp hiện tại.
 * - **Vẫn hỏi hội thoại mới**: bỏ qua cảnh báo và gửi câu hỏi mới cho AI.
 */
class DuplicateQuestionDialog : DialogFragment() {

    var onOpenOldConversation: ((matchedConversationLocalId: Long) -> Unit)? = null
    var onContinueNewQuestion: (() -> Unit)? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = Dialog(requireContext())
        val binding = DialogDuplicateQuestionBinding.inflate(LayoutInflater.from(requireContext()))
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)

        val matchedId = requireArguments().getLong(ARG_MATCHED_ID, -1L)
        val title = requireArguments().getString(ARG_TITLE).orEmpty()
            .ifBlank { getString(com.aistudymentor.R.string.chat_dup_fallback_title) }
        val subject = requireArguments().getString(ARG_SUBJECT).orEmpty()
        val messageCount = requireArguments().getInt(ARG_MSG_COUNT, 0)
        val hasBookmark = requireArguments().getBoolean(ARG_HAS_BOOKMARK, false)
        val updatedAt = requireArguments().getLong(ARG_UPDATED_AT, 0L)

        val subjectDisplay = MessageAdapter.displaySubjectName(subject)
        val subjectInitial = subjectDisplay.firstOrNull()?.uppercaseChar()?.toString() ?: "T"
        binding.tvDupSubjectTag.text = subjectInitial
        binding.tvDupTitle.text = title
        val bookmarkSuffix = if (hasBookmark) " · đã đánh dấu" else ""
        binding.tvDupMeta.text = listOfNotNull(
            subjectDisplay.takeIf { subject.isNotBlank() },
            if (updatedAt > 0L) java.text.SimpleDateFormat("dd/MM", java.util.Locale.getDefault()).format(java.util.Date(updatedAt)) else null,
            if (messageCount > 0) "$messageCount tin nhắn" else null
        ).joinToString(" · ") + bookmarkSuffix

        binding.btnOpenOldConversation.setOnClickListener {
            dismissAllowingStateLoss()
            if (matchedId > 0L) {
                onOpenOldConversation?.invoke(matchedId)
            }
        }

        binding.btnContinueNewQuestion.setOnClickListener {
            dismissAllowingStateLoss()
            onContinueNewQuestion?.invoke()
        }

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.90).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return dialog
    }

    companion object {
        const val TAG = "DuplicateQuestionDialog"
        private const val ARG_MATCHED_ID = "arg_matched_id"
        private const val ARG_TITLE = "arg_title"
        private const val ARG_SUBJECT = "arg_subject"
        private const val ARG_MSG_COUNT = "arg_msg_count"
        private const val ARG_HAS_BOOKMARK = "arg_has_bookmark"
        private const val ARG_UPDATED_AT = "arg_updated_at"

        fun newInstance(
            matchedConversationLocalId: Long,
            title: String,
            subject: String?,
            messageCount: Int,
            hasBookmark: Boolean,
            updatedAt: Long = 0L
        ): DuplicateQuestionDialog = DuplicateQuestionDialog().apply {
            arguments = bundleOf(
                ARG_MATCHED_ID to matchedConversationLocalId,
                ARG_TITLE to title,
                ARG_SUBJECT to subject.orEmpty(),
                ARG_MSG_COUNT to messageCount,
                ARG_HAS_BOOKMARK to hasBookmark,
                ARG_UPDATED_AT to updatedAt
            )
        }
    }
}
