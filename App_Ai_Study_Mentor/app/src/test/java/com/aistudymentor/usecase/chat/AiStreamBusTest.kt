package com.aistudymentor.usecase.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiStreamBusTest {

    @Test fun twoQuestionsStreamingAtOnceDoNotMixText() {
        val bus = AiStreamBus()
        bus.begin(conversationLocalId = 1, userMessageLocalId = 10) // SyncWorker trả lời câu offline Q1
        bus.begin(conversationLocalId = 2, userMessageLocalId = 20) // học sinh hỏi Q2 ở hội thoại khác
        bus.append(10, "Q1 a ")
        bus.append(20, "Q2 a ")
        bus.append(10, "Q1 b")
        assertEquals("Q1 a Q1 b", bus.streams.value.getValue(10).text)
        assertEquals("Q2 a ", bus.streams.value.getValue(20).text)
    }

    @Test fun finishingOneQuestionKeepsTheOtherStream() {
        val bus = AiStreamBus()
        bus.begin(1, 10)
        bus.begin(1, 11)
        bus.append(11, "đang viết")
        bus.end(10)
        assertNull(bus.streams.value[10])
        assertEquals("đang viết", bus.latestFor(bus.streams.value, 1)?.text)
    }

    @Test fun restartClearsOnlyThatQuestion() {
        val bus = AiStreamBus()
        bus.begin(1, 10)
        bus.begin(2, 20)
        bus.append(10, "dở dang")
        bus.append(20, "giữ")
        bus.restart(10)
        assertEquals("", bus.streams.value.getValue(10).text)
        assertEquals("giữ", bus.streams.value.getValue(20).text)
        bus.endAll(listOf(10, 20))
        assertEquals(emptyMap<Long, StreamingAnswer>(), bus.streams.value)
    }

    @Test fun stepModeFollowsTheStyleAiActuallyUses() {
        val bus = AiStreamBus()
        bus.begin(1, 10, stepMode = true)
        bus.append(10, "Bước 1")
        bus.restart(10)
        assertEquals(true, bus.latestFor(bus.streams.value, 1)?.stepMode)
        bus.begin(1, 11)
        assertEquals(false, bus.latestFor(bus.streams.value, 1)?.stepMode)
    }
}
