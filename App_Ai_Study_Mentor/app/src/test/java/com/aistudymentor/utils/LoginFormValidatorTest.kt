package com.aistudymentor.utils

import com.aistudymentor.utils.LoginFormValidator.Field
import com.aistudymentor.utils.LoginFormValidator.FieldError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Module 02 — kiểm tra form Đăng nhập: đúng thứ tự, đúng thông báo, đúng ô như prototype `auLogin`. */
class LoginFormValidatorTest {

    @Test fun emptyEmailComesFirst() =
        assertEquals(FieldError(Field.EMAIL, "Vui lòng nhập email."), LoginFormValidator.validate("   ", ""))

    @Test fun invalidEmail() =
        assertEquals(FieldError(Field.EMAIL, "Email chưa đúng định dạng."), LoginFormValidator.validate("abc@", "x"))

    @Test fun emptyPasswordAfterValidEmail() =
        assertEquals(FieldError(Field.PASSWORD, "Vui lòng nhập mật khẩu."), LoginFormValidator.validate("a@b.vn", ""))

    @Test fun validFormTrimsEmail() = assertNull(LoginFormValidator.validate("  a@b.vn  ", "123@123a"))

    @Test fun passwordIsNotTrimmed() = assertNull(LoginFormValidator.validate("a@b.vn", " "))
}
