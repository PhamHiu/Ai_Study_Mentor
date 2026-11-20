package com.aistudymentor.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChitChatResponderTest {

    @Test fun repliesUseTeacherStudentAddressing() {
        for (msg in listOf("cảm ơn", "ok", "hay", "xin chào", "hehe")) {
            for (variant in 0..2) {
                val reply = ChitChatResponder.respond(msg, "Demo", variant)!!
                assertTrue(reply, reply.contains("thầy", ignoreCase = true))
                assertFalse(reply, Regex("\\b(mình|bạn)\\b", RegexOption.IGNORE_CASE).containsMatchIn(reply))
            }
        }
    }

    @Test fun studyQuestionsAreNotAnsweredLocally() {
        assertNull(ChitChatResponder.respond("Giải phương trình x + 1 = 2", "Demo", 0))
        assertNull(ChitChatResponder.respond("Vì sao lửa có thể bay lên cao vậy thầy", "Demo", 0))
    }
}
