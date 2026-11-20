package com.aistudymentor.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Test

/** Module 0 — bố cục vòng tròn nền khớp prototype `AU_BG`. */
class AuthBackgroundLayoutsTest {

    @Test fun everyScreenHasFourCircles() {
        listOf("welcome", "login", "register", "forgot", "otp", "newpw", "setup-0", "setup-1", "setup-2").forEach {
            assertEquals(it, 4, AuthBackgroundLayouts.layoutFor(it).size)
        }
    }

    @Test fun loginMatchesPrototype() {
        val first = AuthBackgroundLayouts.layoutFor(AuthBackgroundLayouts.LOGIN).first()
        assertEquals(AuthBackgroundLayouts.Circle(0f, 0f, 230f), first)
    }

    @Test fun unknownOrNullKeyFallsBackToLogin() {
        val login = AuthBackgroundLayouts.layoutFor(AuthBackgroundLayouts.LOGIN)
        assertEquals(login, AuthBackgroundLayouts.layoutFor("lạ"))
        assertEquals(login, AuthBackgroundLayouts.layoutFor(null))
    }

    @Test fun setupKeyIsClampedToThreeSteps() {
        assertEquals("setup-0", AuthBackgroundLayouts.setupKey(-1))
        assertEquals("setup-1", AuthBackgroundLayouts.setupKey(1))
        assertEquals("setup-2", AuthBackgroundLayouts.setupKey(5))
    }
}
