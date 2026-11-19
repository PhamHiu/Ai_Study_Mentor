package com.aistudymentor.data.remote.integration.ai

import com.aistudymentor.utils.AppConstants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatStylePromptsTest {

    @Test
    fun `STEP prompt contains 4-part theory format, full step-by-step solution format, and Van Su Dia exception`() {
        val (system, _) = AiPrompts.buildChatPrompt(
            customSystemTemplate = null,
            educationLevel = AppConstants.EducationLevel.THPT,
            explanationStyle = AppConstants.ExplanationStyle.STEP_BY_STEP,
            conversationSummary = null,
            question = "Giải phương trình x^2 - 7x + 12 = 0"
        )
        assertTrue(system.contains("1. Định nghĩa:"))
        assertTrue(system.contains("2. Đặc điểm:"))
        assertTrue(system.contains("3. Ví dụ:"))
        assertTrue(system.contains("4. Ưu điểm và Nhược điểm:"))
        assertTrue(system.contains("NGOẠI LỆ RIÊNG CHO CÁC MÔN VĂN - SỬ - ĐỊA"))
        // Trả trọn lời giải 1 lần; app lộ dần từng bước ⇒ AI không tự liệt kê tổng quan / dừng ở Bước 1.
        assertTrue(system.contains("Viết TRỌN lời giải trong MỘT lần trả lời"))
        assertTrue(system.contains("KHÔNG liệt kê trước danh sách các bước"))
        assertFalse(system.contains("Chúng ta bắt đầu làm bài nhé!"))
        assertTrue(system.contains("[TRÌNH BÀY TOÁN / LÝ / HÓA"))
        assertTrue(system.contains("<graph>"))
        assertTrue(system.contains("<diagram>"))
    }

    @Test
    fun `all three styles share the math layout rules`() {
        listOf(
            AppConstants.ExplanationStyle.STEP_BY_STEP,
            AppConstants.ExplanationStyle.EXAMPLE,
            AppConstants.ExplanationStyle.CONCISE
        ).forEach { style ->
            assertTrue(style, ChatStylePrompts.forStyle(style).contains("MỘT DÒNG RIÊNG"))
        }
    }

    @Test
    fun `CONCISE prompt specifies quick solve format`() {
        val (system, _) = AiPrompts.buildChatPrompt(
            customSystemTemplate = null,
            educationLevel = AppConstants.EducationLevel.THCS,
            explanationStyle = AppConstants.ExplanationStyle.CONCISE,
            conversationSummary = null,
            question = "Tính 15 + 25"
        )
        assertTrue(system.contains("CHẾ ĐỘ GIẢI NHANH (PHONG CÁCH NGẮN GỌN)"))
        assertTrue(system.contains("NGOẠI LỆ RIÊNG CHO CÁC MÔN VĂN - SỬ - ĐỊA"))
    }

    @Test
    fun `DETAIL prompt specifies full solution and 4-part theory format`() {
        val (system, _) = AiPrompts.buildChatPrompt(
            customSystemTemplate = null,
            educationLevel = AppConstants.EducationLevel.DAIHOC,
            explanationStyle = AppConstants.ExplanationStyle.EXAMPLE,
            conversationSummary = null,
            question = "Quang hợp là gì?"
        )
        assertTrue(system.contains("PHONG CÁCH CHI TIẾT"))
        assertTrue(system.contains("4. Ưu điểm và Nhược điểm:"))
    }
}
