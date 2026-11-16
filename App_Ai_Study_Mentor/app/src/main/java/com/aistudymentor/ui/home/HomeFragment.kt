package com.aistudymentor.ui.home

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentHomeBinding
import com.aistudymentor.ui.chat.DuplicateQuestionDialog
import com.aistudymentor.ui.chat.PracticeSetupDialog
import dagger.hilt.android.AndroidEntryPoint

/** Tab Trang chủ kèm menu kiểm thử các chức năng Phần B. */
@AndroidEntryPoint
class HomeFragment : Fragment(R.layout.fragment_home) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentHomeBinding.bind(view)

        binding.btnOpenChat.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_chat)
        }

        binding.btnOpenDuplicate.setOnClickListener {
            DuplicateQuestionDialog.newInstance(
                matchedConversationLocalId = 1L,
                title = "Định lý Pytago",
                subject = "MATH",
                messageCount = 4,
                hasBookmark = true
            ).show(childFragmentManager, DuplicateQuestionDialog.TAG)
        }

        binding.btnOpenPractice.setOnClickListener {
            PracticeSetupDialog.newInstance(
                topic = "Bài tập từ hội thoại hiện tại",
                subject = "MATH"
            ).show(childFragmentManager, PracticeSetupDialog.TAG)
        }

        binding.btnOpenHistory.setOnClickListener {
            findNavController().navigate(R.id.historyFragment)
        }
    }
}
