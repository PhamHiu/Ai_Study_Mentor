package com.aistudymentor.ui.auth

import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withSubstring
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.aistudymentor.R
import com.aistudymentor.data.repository.IAuthRepository
import com.aistudymentor.di.AuthModule
import com.aistudymentor.testing.TestAuthRepository
import com.aistudymentor.testing.launchFragmentInHiltContainer
import com.aistudymentor.testing.waitUntil
import com.aistudymentor.utils.AppResult
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Module 03 — integration: RegisterFragment + ViewModel + UseCase thật, Supabase thay bằng TestAuthRepository. */
@HiltAndroidTest
@UninstallModules(AuthModule::class)
class RegisterFragmentTest {

    @get:Rule val hilt = HiltAndroidRule(this)
    private val fake = TestAuthRepository()
    @BindValue @JvmField val auth: IAuthRepository = fake

    private fun fill(name: String, email: String, pw: String, confirm: String, terms: Boolean) {
        onView(withId(R.id.edtName)).perform(replaceText(name))
        onView(withId(R.id.edtEmail)).perform(replaceText(email))
        onView(withId(R.id.edtPassword)).perform(replaceText(pw))
        onView(withId(R.id.edtConfirm)).perform(replaceText(confirm))
        if (terms) onView(withId(R.id.cbTerms)).perform(scrollTo(), click())
        closeSoftKeyboard()
    }

    @Test fun buttonEnabledOnlyWhenPasswordIsStrongEnough_andMeterLabelFollows() {
        val (scenario, _) = launchFragmentInHiltContainer<RegisterFragment>(R.id.registerFragment)
        onView(withId(R.id.btnBack)).check(doesNotExist())                     // prototype: không có nút quay lại
        onView(withId(R.id.btnRegister)).check(matches(not(isEnabled())))
        onView(withId(R.id.tvStrength)).check(matches(withText("")))           // chưa gõ ⇒ chưa hiện mức
        onView(withId(R.id.edtPassword)).perform(replaceText("abc"))           // 0 tiêu chí — cùng điểm với ô trống
        onView(withId(R.id.btnRegister)).check(matches(not(isEnabled())))
        onView(withId(R.id.tvStrength)).check(matches(withText(R.string.password_strength_0)))
        onView(withId(R.id.edtPassword)).perform(replaceText("abcdefgh"))      // 1 tiêu chí
        onView(withId(R.id.tvStrength)).check(matches(withText(R.string.password_strength_1)))
        onView(withId(R.id.edtPassword)).perform(replaceText("123@123a"))
        onView(withId(R.id.btnRegister)).check(matches(isEnabled()))
        onView(withId(R.id.tvStrength)).check(matches(withText(R.string.password_strength_3)))
        scenario.close()
    }

    @Test fun mismatch_showsErrorUnderButton_andDoesNotCallSupabase() {
        val (scenario, _) = launchFragmentInHiltContainer<RegisterFragment>(R.id.registerFragment)
        fill("Minh", "b@x.vn", "123@123a", "khac-hoan-toan", terms = true)
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        waitUntil(3_000) { onView(withId(R.id.tvError)).check(matches(isDisplayed())) }
        assertTrue(fake.calls.none { it.startsWith("signUp") })
        scenario.close()
    }

    @Test fun mustConfirmEmail_showsCheckEmailCardWithEmail() {
        fake.signUpResult = AppResult.Success(true)
        val (scenario, _) = launchFragmentInHiltContainer<RegisterFragment>(R.id.registerFragment)
        fill("Minh", "b@x.vn", "123@123a", "123@123a", terms = true)
        onView(withId(R.id.btnRegister)).perform(scrollTo(), click())
        waitUntil(3_000) { onView(withId(R.id.groupCheckEmail)).check(matches(isDisplayed())) }
        onView(withId(R.id.tvCheckEmail)).check(matches(withSubstring("b@x.vn")))
        onView(withId(R.id.groupForm)).check(matches(not(isDisplayed())))
        assertEquals(listOf("signUp:b@x.vn"), fake.calls)
        scenario.close()
    }

    @Test fun loginLink_navigatesToLogin() {
        val (scenario, nav) = launchFragmentInHiltContainer<RegisterFragment>(R.id.registerFragment)
        onView(withId(R.id.btnLoginLink)).perform(scrollTo(), click())
        assertEquals(R.id.loginFragment, nav.currentDestination?.id)
        scenario.close()
    }
}
