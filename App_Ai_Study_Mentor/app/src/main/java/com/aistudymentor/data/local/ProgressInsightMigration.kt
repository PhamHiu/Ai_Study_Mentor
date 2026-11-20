package com.aistudymentor.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** D/F32: chỉ thêm cache, giữ nguyên bảng và dữ liệu v6. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS progress_insight_cache (
            uid TEXT NOT NULL, user_uid TEXT NOT NULL, period TEXT NOT NULL,
            from_millis INTEGER, until_millis INTEGER, fingerprint TEXT NOT NULL,
            content_json TEXT NOT NULL, generated_at INTEGER NOT NULL,
            local_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            FOREIGN KEY(user_uid) REFERENCES users(user_uid) ON UPDATE NO ACTION ON DELETE CASCADE)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_progress_insight_cache_uid ON progress_insight_cache(uid)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_progress_insight_cache_user_uid_period ON progress_insight_cache(user_uid, period)")
    }
}
