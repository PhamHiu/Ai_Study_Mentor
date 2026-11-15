package com.aistudymentor.fakedata

/**
 * DỮ LIỆU GIẢ — tài khoản demo dùng khi `USE_FAKE_DATA=true` (chỉ bản debug).
 * Không tồn tại trên Supabase ⇒ không bao giờ đồng bộ được lên server.
 */
object FakeAccount {
    const val USER_UID = "00000000-0000-4000-8000-00000000demo"
    const val EMAIL = "hocsinh.demo@aistudymentor.local"
    const val DISPLAY_NAME = "Học sinh Demo"
}
