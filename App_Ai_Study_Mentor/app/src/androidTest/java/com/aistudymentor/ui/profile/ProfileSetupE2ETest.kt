package com.aistudymentor.ui.profile

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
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
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Module 06 — integration + E2E (MainActivity thật, đăng nhập giả user mới ⇒ chưa có hồ sơ ⇒ Thiết lập hồ sơ):
 * nút đáy tắt/bật đúng lúc, xem trước đổi theo phong cách, đi hết 3 bước ⇒ Home; sửa từ Cá nhân ⇒ điền sẵn + nhảy bước.
 */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class ProfileSetupE2ETest {

    @get:Rule val hilt = HiltAndroidRule(this)
    @BindValue @JvmField val auth: IAuthRepository = TestAuthRepository(AuthState.LoggedIn("u-setup-${System.nanoTime()}", "moi@example.com"))

    private fun openSetup(): ActivityScenario<MainActivity> {
        val s = ActivityScenario.launch(MainActivity::class.java)
        waitPastSplash(s)
        waitUntil(15_000) { assertEquals(R.id.profileSetupFragment, destination(s)) }
        return s
    }

    @Test fun wizard_buttonRules_preview_thenHome_thenEditFromProfile() {
        val s = openSetup()
        onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 1/3")))
        onView(withId(R.id.btnSave)).check(matches(not(isEnabled())))                 // chưa chọn cấp học
        onView(withText(R.string.au_level_thpt_title)).perform(scrollTo(), click())
        onView(withId(R.id.btnSave)).check(matches(isEnabled())).perform(click())

        onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 2/3")))
        onView(withId(R.id.btnSave)).check(matches(not(isEnabled())))                 // chưa chọn môn
        onView(withText(R.string.subject_physics)).perform(scrollTo(), click())
        onView(withId(R.id.tvSubjectCount)).check(matches(withText("Đã chọn 1 môn")))
        onView(withId(R.id.btnSave)).check(matches(isEnabled())).perform(click())

        onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 3/3")))
        onView(withId(R.id.segDetail)).check(matches(withText("Chi tiết"))).perform(click())
        onView(withId(R.id.tvPreview)).check(matches(withSubstring("Giải chi tiết")))
        onView(withId(R.id.segConcise)).perform(click())
        onView(withId(R.id.tvPreview)).check(matches(withSubstring("có hai nghiệm x = 2 và x = 3")))
        onView(withId(R.id.btnSave)).perform(click())                                  // Bắt đầu học
        waitUntil(15_000) { assertEquals(R.id.homeFragment, destination(s)) }

        // Sửa từ tab Cá nhân: điền sẵn, bấm chấm bước 3 nhảy thẳng tới phong cách
        onView(withId(R.id.btnProfile)).perform(click())                              // avatar ở Trang chủ (BottomNav không còn tab Cá nhân)
        waitUntil(5_000) { onView(withId(R.id.btnEditProfile)).check(matches(isDisplayed())) }
        onView(withId(R.id.btnEditProfile)).perform(click())
        waitUntil(5_000) { assertEquals(R.id.profileSetupFragment, destination(s)) }
        waitUntil(5_000) { onView(withId(R.id.btnSave)).check(matches(isEnabled())) }  // cấp học đã điền sẵn
        onView(withId(R.id.dot2)).perform(click())
        waitUntil(3_000) { onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 3/3"))) }
        onView(withId(R.id.segStep)).perform(click())
        onView(withId(R.id.btnSave)).perform(click())                                  // lưu ⇒ quay lại Cá nhân
        waitUntil(10_000) { assertEquals(R.id.profileFragment, destination(s)) }
        s.close()
    }

    @Test fun backOnStep2_returnsToStep1() {
        val s = openSetup()
        onView(withText(R.string.au_level_thcs_title)).perform(scrollTo(), click())
        onView(withId(R.id.btnSave)).perform(click())
        onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 2/3")))
        onView(withId(R.id.btnBack)).perform(click())
        waitUntil(3_000) { onView(withId(R.id.tvStepNo)).check(matches(withText("Bước 1/3"))) }
        assertEquals(R.id.profileSetupFragment, destination(s))
        UiFlows.completeProfileSetup(s)                                                 // hàm dùng chung cũng chạy được
        s.close()
    }
}
