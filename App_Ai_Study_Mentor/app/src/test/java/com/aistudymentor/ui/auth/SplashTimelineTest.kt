package com.aistudymentor.ui.auth

import com.aistudymentor.ui.auth.SplashTimeline.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Module 01 — mốc thời gian splash khớp prototype `AU_SPLASH`. */
class SplashTimelineTest {

    @Test fun phasesFollowPrototypeMilestones() {
        assertEquals(Phase.RUN, SplashTimeline.phase(0))
        assertEquals(Phase.RUN, SplashTimeline.phase(999))
        assertEquals(Phase.FAST, SplashTimeline.phase(1000))
        assertEquals(Phase.FAST, SplashTimeline.phase(2499))
        assertEquals(Phase.WALK, SplashTimeline.phase(2500))
        assertEquals(Phase.WALK, SplashTimeline.phase(3299))
        assertEquals(Phase.DOOR, SplashTimeline.phase(3300))
        assertEquals(Phase.DOOR, SplashTimeline.phase(10_000))
    }

    @Test fun speedStepsUpAt1500And2000() {
        assertEquals(1, SplashTimeline.speed(1200))
        assertEquals(2, SplashTimeline.speed(1500))
        assertEquals(2, SplashTimeline.speed(1999))
        assertEquals(3, SplashTimeline.speed(2000))
        assertEquals(3, SplashTimeline.speed(2400))
    }

    @Test fun leavesAfterCowEntersAndDoorCloses() {
        assertEquals(4700L, SplashTimeline.LEAVE_MS)
        // cửa mở trước khi bò vào · bò vào hẳn rồi cửa mới đóng · đóng xong mới rời splash
        assertTrue(SplashTimeline.DOOR_OPEN_MS < SplashTimeline.DOOR_MS)
        assertTrue(SplashTimeline.DOOR_END_MS < SplashTimeline.DOOR_CLOSED_MS)
        assertTrue(SplashTimeline.DOOR_CLOSED_MS <= SplashTimeline.LEAVE_MS)
    }
}
