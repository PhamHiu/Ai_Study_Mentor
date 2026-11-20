package com.aistudymentor.ui.auth

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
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
import org.junit.Rule
import org.junit.Test

/** Module 03 — E2E lặp lại được (MainActivity thật, đăng nhập giả): điều hướng quanh màn Đăng ký. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class RegisterE2ETest {

    @get:Rule val hilt = HiltAndroidRule(this)
    private val fake = TestAuthRepository(AuthState.LoggedOut)
    @BindValue @JvmField val auth: IAuthRepository = fake

    private fun openRegister(): ActivityScenario<MainActivity> {
        val s = ActivityScenario.launch(MainActivity::class.java)
        waitPastSplash(s)
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.registerFragment, destination(s)) }
        return s
    }

    @Test fun backFromRegister_returnsToLogin_notExit() {
        val s = openRegister()
        closeSoftKeyboard()
        pressBack()
        waitUntil(5_000) { assertEquals(R.id.loginFragment, destination(s)) }
        s.close()
    }

    private fun fillAndSubmit() {
        onView(withId(R.id.edtName)).perform(replaceText("Minh"))
        onView(withId(R.id.edtEmail)).perform(replaceText("moi@example.com"))
        onView(withId(R.id.edtPassword)).perform(replaceText("123@123a"))
        onView(withId(R.id.edtConfirm)).perform(replaceText("123@123a"))
        onView(withId(R.id.cbTerms)).perform(scrollTo(), click())
        closeSoftKeyboard()
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
    }

    /** Giống Supabase thật (bật xác nhận email): thẻ "Kiểm tra email" ⇒ "Quay lại đăng nhập" ⇒ màn Đăng nhập. */
    @Test fun emailConfirmRequired_showsCheckEmail_thenBackToLogin() {
        fake.signUpResult = com.aistudymentor.utils.AppResult.Success(true)
        val s = openRegister()
        fillAndSubmit()
        waitUntil(10_000) { onView(withId(R.id.groupCheckEmail)).check(androidx.test.espresso.assertion.ViewAssertions.matches(androidx.test.espresso.matcher.ViewMatchers.isDisplayed())) }
        assertEquals(R.id.registerFragment, destination(s))                 // chưa đăng nhập được
        onView(withId(R.id.btnBackToLogin)).perform(scrollTo(), click())
        waitUntil(5_000) { assertEquals(R.id.loginFragment, destination(s)) }
        s.close()
    }

    /** Project không bật xác nhận email ⇒ đăng nhập luôn ⇒ Thiết lập hồ sơ. */
    @Test fun registerSucceeds_withoutEmailConfirm_goesToProfileSetup() {
        val s = openRegister()
        onView(withId(R.id.edtName)).perform(replaceText("Minh"))
        onView(withId(R.id.edtEmail)).perform(replaceText("moi@example.com"))
        onView(withId(R.id.edtPassword)).perform(replaceText("123@123a"))
        onView(withId(R.id.edtConfirm)).perform(replaceText("123@123a"))
        onView(withId(R.id.cbTerms)).perform(scrollTo(), click())
        closeSoftKeyboard()
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        waitUntil(15_000) { assertEquals(R.id.profileSetupFragment, destination(s)) }
        s.close()
    }
}
