package com.aistudymentor.ui.home

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.aistudymentor.R
import com.aistudymentor.databinding.FragmentHomeBinding
import dagger.hilt.android.AndroidEntryPoint

/**
 * Tab Trang chủ tạm: lối vào Hỏi AI và Lịch sử. Các hộp thoại "phát hiện câu hỏi trùng" / "luyện tập" chỉ mở từ bên trong
 * màn chat bằng dữ liệu thật (không còn nút mở bằng dữ liệu giả).
 */
@AndroidEntryPoint
class HomeFragment : Fragment(R.layout.fragment_home) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentHomeBinding.bind(view)

        binding.btnOpenChat.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_chat)
        }
        // Lối vào thử tạm cho Dịch thuật và Máy tính Casio — Trang chủ thật do Hiếu thiết kế.
        binding.btnOpenTranslate.setOnClickListener { findNavController().navigate(R.id.action_home_to_translate) }
        binding.btnOpenCalculator.setOnClickListener { findNavController().navigate(R.id.action_home_to_calculator) }

        binding.btnOpenHistory.setOnClickListener {
            findNavController().navigate(R.id.historyFragment)
        }
    }
}
