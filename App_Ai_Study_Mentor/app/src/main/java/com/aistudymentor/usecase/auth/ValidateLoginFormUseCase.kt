package com.aistudymentor.usecase.auth

import com.aistudymentor.utils.LoginFormValidator
import javax.inject.Inject

/** Kiểm tra form Đăng nhập theo từng ô (F02) trước khi gọi [LoginUseCase]. */
class ValidateLoginFormUseCase @Inject constructor() {
    operator fun invoke(email: String, password: String): LoginFormValidator.FieldError? =
        LoginFormValidator.validate(email, password)
}
