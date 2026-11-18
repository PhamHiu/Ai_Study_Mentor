package com.aistudymentor.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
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
import com.aistudymentor.data.local.entity.AiUsageLogEntity
import com.aistudymentor.data.local.entity.AppSettingEntity
import com.aistudymentor.data.local.entity.ConversationEntity
import com.aistudymentor.data.local.entity.ConversationSummaryEntity
import com.aistudymentor.data.local.entity.FeedbackEntity
import com.aistudymentor.data.local.entity.GameEntity
import com.aistudymentor.data.local.entity.LevelRewardEntity
import com.aistudymentor.data.local.entity.MessageEntity
import com.aistudymentor.data.local.entity.NotificationEntity
import com.aistudymentor.data.local.entity.OutboxEntity
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.local.entity.QuestionEntity
import com.aistudymentor.data.local.entity.QuizAnswerEntity
import com.aistudymentor.data.local.entity.QuizAttemptEntity
import com.aistudymentor.data.local.entity.QuizEntity
import com.aistudymentor.data.local.entity.UserLevelRewardEntity
import com.aistudymentor.data.local.entity.XpLedgerEntity
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Database Room của app — BẢN CHÍNH dữ liệu của user (06, Mục 6). Mã hóa toàn bộ bằng SQLCipher.
 * 17 bảng gốc = 16 bảng server + outbox; v6 thêm khoảng đọc F31, v7 thêm cache F32 chỉ ở app.
 * Chuỗi migration 5→6→7 cộng thêm bảng, giữ dữ liệu cũ; xem tài liệu Part_D F31/F32.
 *
 * QUY TẮC KHI SỬA (file dùng chung — 09, Mục 2):
 * 1. Bảng đã có đủ: B, C, D chỉ THÊM hàm truy vấn vào Dao của mình (khối B / C / D).
 * 2. Thêm entity / cột ⇒ TĂNG `version` lên 1.
 *    Giai đoạn phát triển dùng `fallbackToDestructiveMigration` (xóa DB cũ khi đổi version);
 *    trước khi phát hành phải viết Migration thật.
 * 3. Mỗi Dao mới ⇒ thêm 1 dòng `provide…Dao` trong `di/AppModule.kt`.
 */
@Database(
    entities = [
        // ── A: users · app_settings · outbox · feedback ──
        OutboxEntity::class,
        ProfileEntity::class,
        AppSettingEntity::class,
        FeedbackEntity::class,

        // ── B: conversations · messages · conversation_summary · ai_usage_logs ──
        ConversationEntity::class,
        MessageEntity::class,
        ConversationSummaryEntity::class,
        AiUsageLogEntity::class,

        // ── C: games · quizzes · questions · quiz_attempts · quiz_answers ──
        GameEntity::class,
        QuizEntity::class,
        QuestionEntity::class,
        QuizAttemptEntity::class,
        QuizAnswerEntity::class,

        // ── D: xp_ledger · level_rewards · user_level_rewards ──
        XpLedgerEntity::class,
        LevelRewardEntity::class,
        UserLevelRewardEntity::class,
        com.aistudymentor.data.local.entity.AnswerReviewIntervalEntity::class, // D/F31, chỉ app
        com.aistudymentor.data.local.entity.ProgressInsightEntity::class, // D/F32, cache chỉ app

        // ── Giai đoạn sau: notifications ──
        NotificationEntity::class,
    ],
    version = 7,
    exportSchema = true   // lưu schema JSON ở app/schemas/ để viết Migration sau này
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {

    // ── A ──
    abstract fun outboxDao(): OutboxDao
    abstract fun profileDao(): ProfileDao
    abstract fun configDao(): ConfigDao
    abstract fun feedbackDao(): FeedbackDao

    // ── B ──
    abstract fun conversationDao(): ConversationDao
    abstract fun aiUsageDao(): AiUsageDao

    // ── C ──
    abstract fun gameDao(): GameDao
    abstract fun attemptDao(): AttemptDao

    // ── D ──
    abstract fun gamificationDao(): GamificationDao
    abstract fun answerReviewDao(): com.aistudymentor.data.local.dao.AnswerReviewDao
    abstract fun progressInsightDao(): com.aistudymentor.data.local.dao.ProgressInsightDao

    // ── Giai đoạn sau ──
    abstract fun notificationDao(): NotificationDao

    companion object {
        /** Tên file DB trong bộ nhớ app. */
        const val NAME = "ai_study_mentor.db"

        /**
         * Mở DB mã hóa SQLCipher bằng [passphrase] (lấy từ `SecureStorage.getOrCreateDbPassphrase()`).
         * Chỉ `di/AppModule` gọi hàm này (và instrumented test kiểm tra mã hóa).
         */
        fun create(context: Context, passphrase: ByteArray): AppDatabase {
            System.loadLibrary("sqlcipher")   // nạp thư viện native của SQLCipher trước khi mở DB
            return Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7) // F31: giữ dữ liệu bản 5; không dùng fallback cho bước này.
                .fallbackToDestructiveMigration(dropAllTables = true)   // TODO trước phát hành: thay bằng Migration
                .build()
        }
    }
}
