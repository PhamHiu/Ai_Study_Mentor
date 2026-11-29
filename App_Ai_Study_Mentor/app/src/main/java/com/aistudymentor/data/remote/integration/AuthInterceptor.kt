package com.aistudymentor.data.remote.integration

import dagger.Lazy
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gắn `Authorization: Bearer <access token Supabase>` cho mọi request tới SERVER (06, Mục 11.3).
 * Cũng dùng cho AI (`ServerAiClient` gọi server, không gọi thẳng nhà cung cấp AI). supabase-kt tự làm mới token trước khi hết hạn.
 *
 * `Lazy`: chỉ tạo Supabase client khi thật sự gọi server (bản debug dữ liệu giả không tạo).
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val supabase: Lazy<SupabaseClient>
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = supabase.get().auth.currentAccessTokenOrNull()
        val request = chain.request().newBuilder().apply {
            if (token != null) header("Authorization", "Bearer $token")
        }.build()
        return chain.proceed(request)
    }
}
