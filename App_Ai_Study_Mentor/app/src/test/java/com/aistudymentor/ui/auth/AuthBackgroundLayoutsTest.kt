package com.aistudymentor.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Bố cục vòng tròn nền màn auth: ngẫu nhiên nhưng luôn 4 vòng, sát mép, mỗi góc 1 vòng. */
class AuthBackgroundLayoutsTest {

    private val keys = listOf("welcome", "login", "register", "forgot", "otp", "newpw", "setup-0", "setup-1", "setup-2", null, "lạ")

    @Test fun everyScreenHasFourBalls_welcomeAlsoKeepsLogoCircle() {
        keys.forEach { assertEquals(it.toString(), if (it == "welcome") 5 else 4, AuthBackgroundLayouts.randomLayout(it).size) }
    }

    @Test fun welcomeBallsNeverTouchLogoEllipse() {
        listOf(360f to 740f, 400f to 860f, 480f to 1000f).forEach { (w, h) ->
            repeat(200) { seed ->
                val balls = AuthBackgroundLayouts.randomLayout(AuthBackgroundLayouts.WELCOME, w, h, Random(seed)).drop(1)
                assertEquals(4, balls.size)
                balls.forEach { assertTrue("$w x $h seed=$seed $it", AuthBackgroundLayouts.clearOfLogo(it, w, h)) }
            }
        }
    }

    @Test fun circlesHugLeftOrRightEdgeWithBoundedSize() {
        repeat(200) { seed ->
            val circles = AuthBackgroundLayouts.randomLayout(AuthBackgroundLayouts.LOGIN, random = Random(seed))
            circles.forEach { c ->
                assertTrue("x=${c.xPercent}", c.xPercent <= 8f || c.xPercent >= 92f)
                assertTrue("d=${c.diameterDp}", c.diameterDp in AuthBackgroundLayouts.MIN_DIAMETER..AuthBackgroundLayouts.MAX_DIAMETER)
            }
            // mỗi góc đúng 1 vòng
            val corners = circles.map { (it.xPercent < 50f) to (it.yPercent < 50f) }.toSet()
            assertEquals(4, corners.size)
        }
    }

    @Test fun positionsChangeBetweenShows() {
        val a = AuthBackgroundLayouts.randomLayout(AuthBackgroundLayouts.LOGIN, random = Random(1))
        val b = AuthBackgroundLayouts.randomLayout(AuthBackgroundLayouts.LOGIN, random = Random(2))
        assertNotEquals(a, b)
    }

    @Test fun welcomeKeepsCenterCircleBehindLogo() {
        repeat(20) { seed ->
            assertEquals(AuthBackgroundLayouts.WELCOME_CENTER, AuthBackgroundLayouts.randomLayout(AuthBackgroundLayouts.WELCOME, random = Random(seed)).first())
        }
    }

    @Test fun setupKeyIsClampedToThreeSteps() {
        assertEquals("setup-0", AuthBackgroundLayouts.setupKey(-1))
        assertEquals("setup-1", AuthBackgroundLayouts.setupKey(1))
        assertEquals("setup-2", AuthBackgroundLayouts.setupKey(5))
    }
}
