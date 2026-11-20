package com.aistudymentor.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** D/F31: migration cộng thêm, không xóa dữ liệu 17 bảng hiện có. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS answer_review_intervals (
            uid TEXT NOT NULL, user_uid TEXT NOT NULL, message_uid TEXT NOT NULL,
            started_at INTEGER NOT NULL, ended_at INTEGER NOT NULL,
            local_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_answer_review_intervals_uid ON answer_review_intervals(uid)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_answer_review_intervals_user_uid_started_at ON answer_review_intervals(user_uid, started_at)")
    }
}
