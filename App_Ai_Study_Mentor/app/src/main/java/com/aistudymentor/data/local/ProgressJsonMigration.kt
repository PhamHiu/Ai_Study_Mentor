package com.aistudymentor.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.aistudymentor.data.local.file.ProgressJsonStore
import com.aistudymentor.data.remote.dto.progress.InsightDto
import com.aistudymentor.data.remote.dto.progress.StoredProgressInsightDto
import com.aistudymentor.utils.AnswerReviewSlice
import com.aistudymentor.utils.AppJson

/**
 * DB 8 trở về đúng 17 bảng chung. Bản main v5 đi thẳng lên v8, không tạo bảng F31/F32.
 * Bản thử v6/v7 xuất JSON trước khi DROP. Ghi file lỗi => migration rollback, còn nguyên bảng cũ.
 * JSON ghi một phần trước lần rollback được nhập lại an toàn nhờ UID/thời điểm bất biến.
 */
fun progressJsonMigrations(files: ProgressJsonStore): Array<Migration> =
    intArrayOf(5, 6, 7).map { version ->
        object : Migration(version, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (hasTable(db, "answer_review_intervals")) {
                    db.query("SELECT uid,user_uid,message_uid,started_at,ended_at FROM answer_review_intervals ORDER BY started_at").use { rows ->
                        while (rows.moveToNext()) {
                            files.appendReview(rows.getString(1), AnswerReviewSlice(
                                rows.getString(0), rows.getString(2), rows.getLong(3), rows.getLong(4)))
                        }
                    }
                }
                if (hasTable(db, "progress_insight_cache")) {
                    db.query("SELECT user_uid,period,from_millis,until_millis,fingerprint,content_json,generated_at FROM progress_insight_cache").use { rows ->
                        while (rows.moveToNext()) {
                            // Cache JSON cũ sai cấu trúc vốn không đọc được; không làm hỏng 17 bảng chính.
                            val content = runCatching {
                                AppJson.decodeFromString<InsightDto>(rows.getString(5))
                            }.getOrNull() ?: continue
                            if (rows.getString(1) !in setOf("WEEK", "MONTH", "ALL")) continue
                            files.saveInsight(StoredProgressInsightDto(
                                rows.getString(0), rows.getString(1),
                                if (rows.isNull(2)) null else rows.getLong(2),
                                if (rows.isNull(3)) null else rows.getLong(3),
                                rows.getString(4), content, rows.getLong(6)))
                        }
                    }
                }
                db.execSQL("DROP TABLE IF EXISTS progress_insight_cache")
                db.execSQL("DROP TABLE IF EXISTS answer_review_intervals")
            }
        }
    }.toTypedArray()

private fun hasTable(db: SupportSQLiteDatabase, table: String): Boolean =
    db.query("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?", arrayOf(table))
        .use { it.moveToFirst() }
