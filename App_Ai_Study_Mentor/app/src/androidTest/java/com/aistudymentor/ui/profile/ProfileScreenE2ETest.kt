package com.aistudymentor.ui.profile

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.core.app.ActivityScenario
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.UiFlows
import com.aistudymentor.testing.UiFlows.destination
import com.aistudymentor.testing.UiFlows.waitPastSplash
import com.aistudymentor.testing.waitUntil
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Màn Cá nhân (MainActivity thật, user mới): hiện hồ sơ vừa thiết lập, tắt công tắc tổng thì công tắc nhắc ôn bị khóa
 * nhưng giữ giá trị, mở lại màn vẫn giữ lựa chọn, mở được màn Bảo mật.
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class ProfileScreenE2ETest {

    @get:Rule val hilt = HiltAndroidRule(this)
    @BindValue @JvmField val auth: IAuthRepository =
        TestAuthRepository(AuthState.LoggedIn("u-profile-${System.nanoTime()}", "pf@example.com"))

    private fun switchIn(row: Int) = onView(allOf(withId(R.id.switchView), isDescendantOfA(withId(row))))

    private fun openProfile(s: ActivityScenario<MainActivity>) {
        waitUntil(15_000) { assertEquals(R.id.homeFragment, destination(s)) }
        onView(withId(R.id.btnProfile)).perform(click())
        waitUntil(5_000) { assertEquals(R.id.profileFragment, destination(s)) }
    }

    @Test fun showsProfile_globalSwitchLocksReminder_choiceSurvivesReopen_opensSecurity() {
        val s = ActivityScenario.launch(MainActivity::class.java)
        waitPastSplash(s)
        UiFlows.completeProfileSetup(s)
        openProfile(s)

        waitUntil(5_000) { onView(withText("pf@example.com")).check(matches(isDisplayed())) }
        waitUntil(5_000) { switchIn(R.id.rowNotifyAll).check(matches(allOf(isEnabled(), isChecked()))) }
        switchIn(R.id.rowNotifyReminder).check(matches(allOf(isEnabled(), isChecked())))

        // Tắt tổng ⇒ nhắc ôn bị khóa nhưng vẫn giữ trạng thái bật
        switchIn(R.id.rowNotifyAll).perform(click())
        waitUntil(5_000) { switchIn(R.id.rowNotifyReminder).check(matches(not(isEnabled()))) }
        switchIn(R.id.rowNotifyReminder).check(matches(isChecked()))
        onView(withText(R.string.pf_notify_reminder_off_parent)).check(matches(isDisplayed()))

        // Rời màn rồi mở lại ⇒ lựa chọn còn nguyên
        s.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        openProfile(s)
        waitUntil(5_000) { switchIn(R.id.rowNotifyAll).check(matches(not(isChecked()))) }
        switchIn(R.id.rowNotifyReminder).check(matches(allOf(not(isEnabled()), isChecked())))

        // Giao diện tối chưa hỗ trợ ⇒ công tắc khóa
        switchIn(R.id.rowDark).check(matches(not(isEnabled())))

        onView(withId(R.id.rowSecurity)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.securityFragment, destination(s)) }
        onView(withId(R.id.btnUpdatePassword)).check(matches(isDisplayed()))
        s.close()
    }
}
