package com.aistudymentor.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageRequestDetectorTest {

    @Test fun recognizesExplicitImageRequests() {
        listOf(
            "Vẽ cho em bức tranh con mèo",
            "Tạo ảnh minh họa quá trình quang hợp",
            "hãy vẽ một bức ảnh hoàng hôn",
            "Giúp em tạo hình ảnh tế bào thực vật",
            "Cho mình vẽ tranh phong cảnh"
        ).forEach { assertEquals(it, ImageRequestDetector.promptOf(it)) }
    }

    @Test fun ignoresNormalQuestionsThatOnlyContainSimilarWords() {
        listOf(
            "Bài thơ viết về anh bộ đội Cụ Hồ",
            "Cấu tạo hình học của phân tử nước",
            "Phân tích hình ảnh người lính trong bài thơ",
            "Vẽ đồ thị hàm số y = x^2",
            "Vẽ hình tam giác ABC vuông tại A",
            "Ý nghĩa minh họa trong bài văn",
            "Tạo hình nhân vật trong truyện Kiều"
        ).forEach { assertNull(it, ImageRequestDetector.promptOf(it)) }
    }
}
