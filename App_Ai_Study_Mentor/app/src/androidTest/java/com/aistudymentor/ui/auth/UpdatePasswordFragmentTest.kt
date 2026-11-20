package com.aistudymentor.ui.auth

import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import com.aistudymentor.R
import com.aistudymentor.data.repository.AuthState
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.launchFragmentInHiltContainer
import com.aistudymentor.testing.waitUntil
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Module 05.1 — integration: email phiên, gợi ý chưa khớp, nút chỉ bật khi đủ mạnh và khớp, lưu ⇒ gọi Supabase. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class UpdatePasswordFragmentTest {

    @get:Rule val hilt = HiltAndroidRule(this)
    private val fake = TestAuthRepository(AuthState.LoggedIn("u-b", "b@x.vn"))
    @BindValue @JvmField val auth: IAuthRepository = fake

    private fun confirmError(s: androidx.test.core.app.ActivityScenario<*>): CharSequence? {
        var e: CharSequence? = null
        s.onActivity { e = it.findViewById<TextInputLayout>(R.id.tilConfirm).error }
        return e
    }

    @Test fun showsSessionEmail_andButtonRules() {
        val (s, _) = launchFragmentInHiltContainer<UpdatePasswordFragment>(R.id.updatePasswordFragment)
        waitUntil(3_000) { onView(withId(R.id.tvSubtitle)).check(matches(withSubstring("b@x.vn"))) }
        onView(withId(R.id.btnSave)).check(matches(not(isEnabled())))

        onView(withId(R.id.edtPassword)).perform(replaceText("abc"))           // yếu + khớp ⇒ tắt
        onView(withId(R.id.edtConfirm)).perform(replaceText("abc"))
        onView(withId(R.id.btnSave)).check(matches(not(isEnabled())))

        onView(withId(R.id.edtPassword)).perform(replaceText("123a123@"))      // mạnh + chưa khớp ⇒ tắt + gợi ý
        onView(withId(R.id.btnSave)).check(matches(not(isEnabled())))
        waitUntil(3_000) { assertEquals("Mật khẩu nhập lại chưa khớp.", confirmError(s)?.toString()) }

        onView(withId(R.id.edtConfirm)).perform(replaceText("123a123@"))       // mạnh + khớp ⇒ bật
        waitUntil(3_000) { assertNull(confirmError(s)) }
        onView(withId(R.id.btnSave)).check(matches(isEnabled()))
        s.close()
    }

    @Test fun save_callsSupabase() {
        val (s, _) = launchFragmentInHiltContainer<UpdatePasswordFragment>(R.id.updatePasswordFragment)
        onView(withId(R.id.edtPassword)).perform(replaceText("123a123@"))
        onView(withId(R.id.edtConfirm)).perform(replaceText("123a123@"))
        closeSoftKeyboard()
        onView(withId(R.id.btnSave)).perform(scrollTo(), click())
        waitUntil(3_000) { assertEquals("update", fake.calls.lastOrNull()) }
        s.close()
    }

    @Test fun noSession_showsGenericAccountText() {
        fake.session.value = AuthState.LoggedOut
        val (s, _) = launchFragmentInHiltContainer<UpdatePasswordFragment>(R.id.updatePasswordFragment)
        waitUntil(3_000) { onView(withId(R.id.tvSubtitle)).check(matches(withSubstring("tài khoản của bạn"))) }
        s.close()
    }
}
