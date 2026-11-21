package com.aistudymentor.testing

import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * Các bước giao diện dùng chung cho E2E — đi đúng đường người dùng thật đi (không gọi thẳng Repository):
 * Thiết lập hồ sơ ⇒ Home ⇒ tab Cá nhân ⇒ Đăng xuất (màn Thiết lập hồ sơ không có nút đăng xuất).
 */
object UiFlows {

    fun destination(s: ActivityScenario<MainActivity>): Int? {
        var id: Int? = null
        s.onActivity { id = it.findNavController(R.id.navHostFragment).currentDestination?.id }
        return id
    }

    /** Chờ splash xong: app đã tới 1 trong 3 màn đích (Đăng nhập / Thiết lập hồ sơ / Home). */
    fun waitPastSplash(s: ActivityScenario<MainActivity>) = waitUntil(20_000) {
        val d = destination(s)
        assertTrue("đang ở $d", d == R.id.loginFragment || d == R.id.profileSetupFragment || d == R.id.homeFragment)
    }

    /** Mở app và đưa về màn Đăng nhập bằng giao diện: còn phiên cũ thì hoàn tất thiết lập (nếu cần) rồi đăng xuất ở Cá nhân. */
    fun launchLoggedOut(): ActivityScenario<MainActivity> {
        val s = ActivityScenario.launch(MainActivity::class.java)
        waitPastSplash(s)
        if (destination(s) == R.id.profileSetupFragment) completeProfileSetup(s)
        if (destination(s) != R.id.loginFragment) logoutFromProfile(s)
        return s
    }

    fun login(email: String, password: String) {
        waitUntil(10_000) { onView(withId(R.id.btnLogin)).check(matches(isDisplayed())) }
        onView(withId(R.id.edtEmail)).perform(replaceText(email))
        onView(withId(R.id.edtPassword)).perform(replaceText(password))
        closeSoftKeyboard()
        onView(withId(R.id.btnLogin)).perform(scrollTo(), click())
    }

    /**
     * Hoàn tất Thiết lập hồ sơ (wizard 3 bước — Module 06): THCS ⇒ Tiếp tục ⇒ Toán ⇒ Tiếp tục ⇒ Bắt đầu học
     * ⇒ app tự vào Home. Hồ sơ đã điền sẵn (lựa chọn đã có) thì chỉ bấm tiếp.
     */
    fun completeProfileSetup(s: ActivityScenario<MainActivity>) {
        onView(withText(R.string.au_level_thcs_title)).perform(scrollTo(), click())
        closeSoftKeyboard()
        onView(withId(R.id.btnSave)).perform(click())                                   // Tiếp tục ⇒ bước 2
        waitUntil(5_000) { onView(withId(R.id.chipGroupSubjects)).check(matches(isDisplayed())) }
        var mathChecked = false
        s.onActivity { a ->
            val group = a.findViewById<com.google.android.material.chip.ChipGroup>(R.id.chipGroupSubjects)
            mathChecked = (0 until group.childCount).any { (group.getChildAt(it) as com.google.android.material.chip.Chip).let { c -> c.tag == "MATH" && c.isChecked } }
        }
        if (!mathChecked) onView(withText(R.string.subject_math)).perform(scrollTo(), click())
        onView(withId(R.id.btnSave)).perform(click())                                   // Tiếp tục ⇒ bước 3
        waitUntil(5_000) { onView(withId(R.id.segConcise)).check(matches(isDisplayed())) }
        onView(withId(R.id.btnSave)).perform(click())                                   // Bắt đầu học
        waitUntil(15_000) { assertEquals(R.id.homeFragment, destination(s)) }
    }

    /** Tab Cá nhân ⇒ Đăng xuất (còn dữ liệu chưa sao lưu thì xác nhận "Vẫn đăng xuất") ⇒ màn Đăng nhập. */
    fun logoutFromProfile(s: ActivityScenario<MainActivity>) {
        onView(withId(R.id.btnProfile)).perform(click())               // avatar ở Trang chủ (BottomNav không còn tab Cá nhân)
        // Màn Cá nhân cuộn được ⇒ cuộn tới nút Đăng xuất ở cuối trước khi bấm.
        waitUntil(5_000) { onView(withId(R.id.btnLogout)).perform(scrollTo()).check(matches(isDisplayed())) }
        onView(withId(R.id.btnLogout)).perform(click())
        waitUntil(15_000) {
            if (destination(s) == R.id.loginFragment) return@waitUntil
            onView(withText(R.string.logout_confirm)).inRoot(isDialog()).perform(click())
            throw AssertionError("chờ về màn Đăng nhập")
        }
    }
}
