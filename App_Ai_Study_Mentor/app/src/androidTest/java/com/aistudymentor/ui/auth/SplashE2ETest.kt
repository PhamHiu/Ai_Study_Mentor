package com.aistudymentor.ui.auth

import androidx.lifecycle.Lifecycle
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBackUnconditionally
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.waitUntil
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Module 01 — E2E (MainActivity thật, đăng nhập giả): mở app ⇒ splash ⇒ màn đích; splash không còn trong back stack.
 * Luồng "đã đăng nhập ⇒ Home" bằng tài khoản thật nằm ở LoginRealAccountE2ETest (Module 02).
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class SplashE2ETest {

    @get:Rule val hilt = HiltAndroidRule(this)
    @BindValue @JvmField val auth: IAuthRepository = TestAuthRepository(AuthState.LoggedOut)

    private fun currentDestination(scenario: ActivityScenario<MainActivity>): Int? {
        var id: Int? = null
        scenario.onActivity { id = it.findNavController(R.id.navHostFragment).currentDestination?.id }
        return id
    }

    @Test fun loggedOut_showsSplashThenLogin_andBackExitsApp() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        onView(withId(R.id.cow)).check(matches(isDisplayed()))
        assertEquals(R.id.welcomeFragment, currentDestination(scenario))
        waitUntil(8_000) { onView(withId(R.id.btnLogin)).check(matches(isDisplayed())) }
        assertEquals(R.id.loginFragment, currentDestination(scenario))
        pressBackUnconditionally()                                   // không quay lại splash
        waitUntil(3_000) { assertTrue(scenario.state == Lifecycle.State.DESTROYED) }
    }

    @Test fun splashLastsAtLeastFourSecondsEvenWhenDestinationIsKnown() {
        // Đo từ TRƯỚC khi mở Activity (đồng hồ splash bắt đầu khi tạo MainViewModel, tức là sau mốc này)
        val start = android.os.SystemClock.uptimeMillis()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        waitUntil(10_000, intervalMs = 50) { assertEquals(R.id.loginFragment, currentDestination(scenario)) }
        val elapsed = android.os.SystemClock.uptimeMillis() - start
        assertTrue("rời splash sau $elapsed ms", elapsed >= SplashTimeline.LEAVE_MS)
        scenario.close()
    }
}
