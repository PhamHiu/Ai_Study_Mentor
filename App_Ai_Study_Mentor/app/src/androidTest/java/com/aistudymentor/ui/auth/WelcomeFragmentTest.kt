package com.aistudymentor.ui.auth

import androidx.core.widget.doAfterTextChanged
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudymentor.R
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.launchFragmentInHiltContainer
import com.aistudymentor.testing.waitUntil
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Module 01 — integration: splash hiển thị logo, thanh tải, dòng trạng thái đổi theo pha; tự dừng ở cửa lớp. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class WelcomeFragmentTest {

    @get:Rule val hilt = HiltAndroidRule(this)
    @BindValue @JvmField val auth: IAuthRepository = TestAuthRepository()

    @Test fun statusTextFollowsPhasesAndBarFills() {
        // Ghi lại mọi chữ trạng thái đã hiện (không lấy mẫu, để không bỏ lỡ pha ngắn)
        val shown = java.util.Collections.synchronizedList(mutableListOf<String>())
        val (scenario, nav) = launchFragmentInHiltContainer<WelcomeFragment>(R.id.welcomeFragment) { f ->
            val tv = f.requireView().findViewById<android.widget.TextView>(R.id.tvStatus)
            shown += tv.text.toString()
            tv.doAfterTextChanged { shown += it.toString() }
        }
        onView(withId(R.id.cow)).check(matches(isDisplayed()))
        waitUntil(6_000) { onView(withId(R.id.tvStatus)).check(matches(withText(R.string.splash_status_door))) }
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        assertEquals(
            listOf(R.string.splash_status_run, R.string.splash_status_fast, R.string.splash_status_walk, R.string.splash_status_door)
                .map(ctx::getString),
            shown.distinct()
        )
        scenario.onActivity {
            val track = it.findViewById<android.view.View>(R.id.loadTrack)
            val fill = it.findViewById<android.view.View>(R.id.loadFill)
            assertEquals(track.width, fill.layoutParams.width)       // thanh tải đã đầy
        }
        // Fragment không tự điều hướng — việc rời splash là của MainActivity
        assertEquals(R.id.welcomeFragment, nav.currentDestination?.id)
        scenario.close()
    }
}
