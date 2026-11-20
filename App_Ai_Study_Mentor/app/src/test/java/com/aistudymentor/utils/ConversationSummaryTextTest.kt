package com.aistudymentor.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationSummaryTextTest {
    @Test fun removesKnownMetadataButKeepsSummaryAndMath() {
        val raw = "<!--AISM_TITLE_LOCKED-->\n<!--AISM_EMBED:3:100,17:-50-->\nĐề bài: x² = 4\nKết luận: x = ±2."
        assertEquals("Đề bài: x² = 4\nKết luận: x = ±2.", ConversationSummaryText.unpack(raw))
    }
    @Test fun plainAndTitleLockedLegacySummaryRemainReadable() {
        assertEquals("Tóm tắt cũ", ConversationSummaryText.unpack("  Tóm tắt cũ  "))
        assertEquals("Nội dung", ConversationSummaryText.unpack(ConversationTopic.withTitleLock("Nội dung", true)))
        assertEquals("<!--chú thích-->\nNội dung", ConversationSummaryText.unpack("<!--chú thích-->\nNội dung"))
    }
    @Test fun damagedOrEmptyMetadataIsNeverShownAsPreview() {
        assertEquals("", ConversationSummaryText.unpack("<!--AISM_EMBED:1:100"))
        assertEquals("", ConversationSummaryText.unpack("<!--AISM_TITLE_LOCKED-->\n<!--AISM_EMBED:1:100-->"))
        assertEquals("Nội dung", ConversationSummaryText.unpack("<!--AISM_EMBED:-->\nNội dung"))
    }
}
