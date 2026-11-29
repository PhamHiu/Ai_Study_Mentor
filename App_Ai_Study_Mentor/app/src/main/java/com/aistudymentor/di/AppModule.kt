package com.aistudymentor.di

import android.content.Context
import com.aistudymentor.BuildConfig
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.dao.AiUsageDao
import com.aistudymentor.data.local.dao.AttemptDao
import com.aistudymentor.data.local.dao.ConfigDao
import com.aistudymentor.data.local.dao.ConversationDao
import com.aistudymentor.data.local.dao.FeedbackDao
import com.aistudymentor.data.local.dao.GameDao
import com.aistudymentor.data.local.dao.GamificationDao
import com.aistudymentor.data.local.dao.NotificationDao
import com.aistudymentor.data.local.dao.OutboxDao
import com.aistudymentor.data.local.dao.ProfileDao
import com.aistudymentor.data.remote.api.AccountApi
import com.aistudymentor.data.remote.api.ConfigApi
import com.aistudymentor.data.remote.api.LeaderboardApi
import com.aistudymentor.data.remote.api.SyncApi
import com.aistudymentor.data.remote.integration.storage.AttachmentStorage
import com.aistudymentor.data.remote.integration.fcm.FcmTokenSource
import com.aistudymentor.data.remote.integration.fcm.FirebaseFcmTokenSource
import com.aistudymentor.data.remote.integration.storage.StorageClient
import com.aistudymentor.data.remote.integration.AuthInterceptor
import com.aistudymentor.data.remote.integration.ai.ServerAiClient
import com.aistudymentor.data.remote.integration.SecureSessionManager
import com.aistudymentor.data.repository.AuthRepositoryImpl
import io.github.jan.supabase.auth.FlowType
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.SecureStorage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Singleton

/**
 * Khởi tạo hạ tầng dùng chung (06, Mục 11.4). Thêm dần theo lộ trình (Mục 14.2):
 * Supabase (Auth + Storage), AuthInterceptor, 4 Api, AppDatabase (SQLCipher), 1 dòng / Dao.
 * Mỗi người chỉ THÊM dòng vào khối của mình.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton
    fun provideJson(): Json = AppJson

    /**
     * Supabase: Auth (đăng nhập) + Storage (upload ảnh/PDF ở giai đoạn Đồng bộ) — 06, Mục 11.4.
     * Phiên lưu mã hóa qua [SecureSessionManager]. URL / khóa đọc từ local.properties (BuildConfig).
     * Chỉ được tạo khi có nơi cần (đăng nhập thật) — bản debug dùng dữ liệu giả sẽ không tạo.
     */
    @Provides @Singleton
    fun provideSupabase(sessionManager: SecureSessionManager): SupabaseClient =
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY) {
            install(Auth) {
                this.sessionManager = sessionManager
                // Deep link aistudymentor://login-callback (Facebook, xác nhận email, đặt lại mật khẩu)
                scheme = AuthRepositoryImpl.DEEPLINK_SCHEME
                host = AuthRepositoryImpl.DEEPLINK_HOST
                flowType = FlowType.IMPLICIT          // để nhận biết liên kết đặt lại mật khẩu (type=recovery)
            }
            install(Storage)
        }

    @Provides @Singleton                              // client gọi SERVER: có gắn token Supabase
    fun provideOkHttp(authInterceptor: AuthInterceptor): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .apply {
            if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BODY))
        }
        .build()

    @Provides @Singleton                              // AI đi QUA SERVER: dùng client có token Supabase (document/project_structure/12)
    fun provideServerAiClient(client: OkHttpClient, json: Json): ServerAiClient =
        ServerAiClient(client, json, BuildConfig.API_BASE_URL)

    @Provides @Singleton
    fun provideRetrofit(client: OkHttpClient, json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    // ── Api (1 dòng / Api) ───────────────────────────────────────────────
    @Provides @Singleton fun provideAccountApi(retrofit: Retrofit): AccountApi = retrofit.create(AccountApi::class.java)
    @Provides @Singleton fun provideConfigApi(retrofit: Retrofit): ConfigApi = retrofit.create(ConfigApi::class.java)
    @Provides @Singleton fun provideSyncApi(retrofit: Retrofit): SyncApi = retrofit.create(SyncApi::class.java)
    @Provides @Singleton fun provideLeaderboardApi(retrofit: Retrofit): LeaderboardApi = retrofit.create(LeaderboardApi::class.java)

    // Upload tệp đính kèm (D7b) — interface để test thay bản giả
    @Provides fun provideAttachmentStorage(client: StorageClient): AttachmentStorage = client
    // FCM token hiện tại — interface để test thay bản giả
    @Provides fun provideFcmTokenSource(source: FirebaseFcmTokenSource): FcmTokenSource = source

    // ── Database + Dao (1 dòng / Dao) ────────────────────────────────────

    /** DB mã hóa SQLCipher, passphrase giữ trong SecureStorage (06, Mục 6.3). */
    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context, secureStorage: SecureStorage): AppDatabase =
        AppDatabase.create(context, secureStorage.getOrCreateDbPassphrase())

    // A
    @Provides fun provideOutboxDao(db: AppDatabase): OutboxDao = db.outboxDao()
    @Provides fun provideProfileDao(db: AppDatabase): ProfileDao = db.profileDao()
    @Provides fun provideConfigDao(db: AppDatabase): ConfigDao = db.configDao()
    @Provides fun provideFeedbackDao(db: AppDatabase): FeedbackDao = db.feedbackDao()

    // B
    @Provides fun provideConversationDao(db: AppDatabase): ConversationDao = db.conversationDao()
    @Provides fun provideAiUsageDao(db: AppDatabase): AiUsageDao = db.aiUsageDao()

    // C
    @Provides fun provideGameDao(db: AppDatabase): GameDao = db.gameDao()
    @Provides fun provideAttemptDao(db: AppDatabase): AttemptDao = db.attemptDao()

    // D
    @Provides fun provideGamificationDao(db: AppDatabase): GamificationDao = db.gamificationDao()

    // Giai đoạn sau
    @Provides fun provideNotificationDao(db: AppDatabase): NotificationDao = db.notificationDao()
}
