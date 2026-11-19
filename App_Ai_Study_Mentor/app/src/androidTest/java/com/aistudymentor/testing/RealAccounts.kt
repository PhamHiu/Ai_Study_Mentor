package com.aistudymentor.testing

/**
 * Tài khoản Supabase THẬT dùng cho E2E (theo yêu cầu chủ dự án: ghi thẳng vào code test;
 * server hiện chỉ có các tài khoản này, sau này sẽ đổi).
 * - A: Đăng nhập, splash ⇒ Home.
 * - B: Đăng ký (tạo mới), Quên mật khẩu + OTP, Đặt mật khẩu mới, Google, Thiết lập hồ sơ lần đầu.
 */
object RealAccounts {
    const val A_EMAIL = "phamquanghieu14022003@gmail.com"
    const val A_PASSWORD = "123@123a"

    const val B_EMAIL = "phamquanghieu1423@gmail.com"
    const val B_PASSWORD = "123@123a"
    /** Mật khẩu mới của B sau test Đặt mật khẩu mới. */
    const val B_NEW_PASSWORD = "123a123@"
}
