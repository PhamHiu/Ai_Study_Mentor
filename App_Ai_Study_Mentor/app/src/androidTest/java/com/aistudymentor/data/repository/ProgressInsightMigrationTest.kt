package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.sqlite.db.*
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.progressJsonMigrations
import com.aistudymentor.data.local.file.ProgressJsonStore
import com.aistudymentor.data.remote.dto.progress.*
import com.aistudymentor.utils.AppJson
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import java.io.IOException
import java.util.UUID

class ProgressInsightMigrationTest {
    @Test fun versionSixExportsReviewAndCanSaveJsonInsight() = verify(6)
    @Test fun versionSevenExportsBothAndReopensWithoutRoomTables() = verify(7)
    @Test fun failedJsonExportKeepsLegacyDatabaseAndCanRetry() = verify(7, true)

    private fun verify(version: Int, failFirst: Boolean = false): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "progress-json-migration-" + UUID.randomUUID() + ".db"
        val passphrase = ByteArray(32) { (it + 1).toByte() }
        val directory = File(context.cacheDir, "migration-json-" + UUID.randomUUID())
        var reject = failFirst
        var writes = 0
        val files = ProgressJsonStore(directory) {
            writes++
            if (reject && writes == 2) throw IOException("disk failure after exporting review")
        }
        System.loadLibrary("sqlcipher")
        val schema = instrumentation.context.assets.open(
            "com.aistudymentor.data.local.AppDatabase/$version.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("database")
        }
        fun legacyHelper() = SupportOpenHelperFactory(passphrase.copyOf()).create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val entities = schema.getJSONArray("entities")
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            db.execSQL(entity.getString("createSql").replace("$" + "{TABLE_NAME}", entity.getString("tableName")))
                            val indices = entity.optJSONArray("indices") ?: org.json.JSONArray()
                            for (j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql")
                                .replace("$" + "{TABLE_NAME}", entity.getString("tableName")))
                        }
                        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                        db.execSQL("INSERT OR REPLACE INTO room_master_table(id,identity_hash) VALUES(42,?)",
                            arrayOf(schema.getString("identityHash")))
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                        error("Use Room migration")
                }).build())
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(passphrase.copyOf()))
            .addMigrations(*progressJsonMigrations(files)).build()
        val original = StoredProgressInsightDto("owner", "ALL", null, null, "a".repeat(64),
            InsightDto("Nhận xét giữ nguyên sau khi chuyển JSON"), 20000)
        val helper = legacyHelper()
        try {
            helper.writableDatabase.apply {
                execSQL("""INSERT INTO users(user_uid,email,subjects,total_xp,level,current_streak,longest_streak,updated_at,row_version)
                    VALUES('owner','migration@example.test','[]',117,2,3,5,1,1)""")
                execSQL("INSERT INTO conversations(local_id,uid,created_at,updated_at,row_version,is_favorite) VALUES(1,'conversation',1,1,1,0)")
                execSQL("INSERT INTO messages(local_id,uid,conversation_local_id,sender,content,bookmark,created_at,row_version) VALUES(1,'answer',1,'ai','Lời giải',1,1,1)")
                execSQL("INSERT INTO answer_review_intervals(uid,user_uid,message_uid,started_at,ended_at) VALUES('review','owner','answer',10000,15000)")
                if (version == 7) execSQL("""INSERT INTO progress_insight_cache(uid,user_uid,period,fingerprint,content_json,generated_at)
                    VALUES('report','owner','ALL',?,?,20000)""", arrayOf(original.fingerprint, AppJson.encodeToString(original.content)))
            }
            helper.close()
            if (failFirst) {
                val failed = open()
                try { failed.profileDao().get(); fail("Export failure must stop migration") }
                catch (_: Exception) { }
                finally { failed.close() }
                legacyHelper().use { old ->
                    assertEquals(version, old.writableDatabase.version)
                    old.writableDatabase.query("SELECT COUNT(*) FROM answer_review_intervals").use {
                        assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0))
                    }
                }
                reject = false
            }
            var db = open()
            try {
                assertEquals(117L, db.profileDao().get()!!.totalXp)
                assertTrue(db.conversationDao().findMessageByUid("answer")!!.bookmark)
                assertEquals(5000L, files.reviewIntervals("owner", null, null).single().let { it.endedAt - it.startedAt })
                assertEquals(8, db.openHelper.writableDatabase.version)
                db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN ('answer_review_intervals','progress_insight_cache')").use {
                    assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
                }
                val cache = ProgressInsightRepositoryImpl(db, files)
                if (version == 7) assertEquals(original, cache.observe("ALL", null, null).first().report)
                else assertTrue(cache.save(original) is AppResult.Success)
            } finally { db.close() }
            db = open()
            try {
                val reopenedFiles = ProgressJsonStore(directory)
                assertEquals(original, ProgressInsightRepositoryImpl(db, reopenedFiles).observe("ALL", null, null).first().report)
                assertEquals(1, reopenedFiles.reviewIntervals("owner", null, null).size)
            } finally { db.close() }
        } finally { helper.close(); context.deleteDatabase(name); directory.deleteRecursively() }
    }
}
