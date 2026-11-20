package com.aistudymentor.ui.auth

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.aistudymentor.MainActivity
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.UiFlows.destination
import com.aistudymentor.testing.UiFlows.waitPastSplash
import com.aistudymentor.testing.waitUntil
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Module 04/05 + 05.1 — E2E lặp lại được (MainActivity thật, đăng nhập giả): Đăng nhập ⇒ Quên mật khẩu ⇒ OTP ⇒ Đặt mật khẩu mới ⇒ lưu. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class ForgotPasswordE2ETest {

    @get:Rule val hilt = HiltAndroidRule(this)
    @BindValue @JvmField val auth: IAuthRepository = TestAuthRepository(AuthState.LoggedOut)

    @Test fun loginToForgot_sendCode_verify_opensUpdatePassword() {
        val s: ActivityScenario<MainActivity> = ActivityScenario.launch(MainActivity::class.java)
        waitPastSplash(s)
        onView(withId(R.id.btnForgot)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.forgotPasswordFragment, destination(s)) }

        onView(withId(R.id.edtEmail)).perform(replaceText("b@x.vn"))
        closeSoftKeyboard()
        onView(withId(R.id.btnSend)).perform(scrollTo(), click())
        waitUntil(5_000) { onView(withId(R.id.groupSent)).check(matches(isDisplayed())) }

        // Back hệ thống ở bước nhập mã ⇒ về bước nhập email, vẫn ở màn Quên mật khẩu
        androidx.test.espresso.Espresso.pressBack()
        waitUntil(5_000) { onView(withId(R.id.groupForm)).check(matches(isDisplayed())) }
        assertEquals(R.id.forgotPasswordFragment, destination(s))
        closeSoftKeyboard()
        onView(withId(R.id.btnSend)).perform(scrollTo(), click())
        waitUntil(5_000) { onView(withId(R.id.groupSent)).check(matches(isDisplayed())) }

        // Nút quay lại trên appbar ở bước nhập mã ⇒ cũng về bước nhập email
        onView(withId(R.id.btnBack)).perform(click())
        waitUntil(5_000) { onView(withId(R.id.groupForm)).check(matches(isDisplayed())) }
        assertEquals(R.id.forgotPasswordFragment, destination(s))
        closeSoftKeyboard()
        onView(withId(R.id.btnSend)).perform(scrollTo(), click())
        waitUntil(5_000) { onView(withId(R.id.groupSent)).check(matches(isDisplayed())) }

        onView(withId(R.id.edtCode)).perform(replaceText("123456"))
        closeSoftKeyboard()
        onView(withId(R.id.btnVerify)).perform(scrollTo(), click())
        // Mã đúng ⇒ có phiên + cờ đặt lại mật khẩu ⇒ MainActivity tự mở màn Đặt mật khẩu mới
        waitUntil(15_000) { assertEquals(R.id.updatePasswordFragment, destination(s)) }

        // Module 05.1: đặt mật khẩu mới (đủ mạnh + khớp) ⇒ lưu ⇒ quay lại màn trước (rời màn Đặt mật khẩu mới)
        onView(withId(R.id.edtPassword)).perform(replaceText("123a123@"))
        onView(withId(R.id.edtConfirm)).perform(replaceText("123a123@"))
        closeSoftKeyboard()
        onView(withId(R.id.btnSave)).perform(scrollTo(), click())
        waitUntil(10_000) { assertTrue(destination(s) != R.id.updatePasswordFragment) }
        s.close()
    }
}
