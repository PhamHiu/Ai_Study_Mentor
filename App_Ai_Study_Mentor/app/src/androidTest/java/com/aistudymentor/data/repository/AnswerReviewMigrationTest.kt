package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.progressJsonMigrations
import com.aistudymentor.data.local.file.ProgressJsonStore
import java.io.File
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** DB mã hóa riêng: tái tạo schema 5 đã export, Room kiểm toàn schema sau migration. */
class AnswerReviewMigrationTest {
    @Test fun encryptedVersionFiveUpgradesWithoutDeletingExistingData(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "f31-migration-" + UUID.randomUUID() + ".db"
        val files = ProgressJsonStore(File(context.cacheDir, "json-migration-" + UUID.randomUUID()))
        val passphrase = ByteArray(32) { (it + 1).toByte() }
        System.loadLibrary("sqlcipher")
        val schema = instrumentation.context.assets.open(
            "com.aistudymentor.data.local.AppDatabase/5.json").bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val callback = object : SupportSQLiteOpenHelper.Callback(5) {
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
                db.execSQL("INSERT OR REPLACE INTO room_master_table(id, identity_hash) VALUES(42, ?)",
                    arrayOf(schema.getString("identityHash")))
            }
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Không dùng helper để migrate")
        }
        val helper = SupportOpenHelperFactory(passphrase.copyOf()).create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())
        try {
            helper.writableDatabase.apply {
                execSQL("""INSERT INTO users(user_uid,email,subjects,total_xp,level,current_streak,longest_streak,updated_at,row_version)
                    VALUES('migration-owner','test@example.test','[]',117,2,3,5,1,1)""")
                execSQL("INSERT INTO app_settings(setting_key,setting_value,updated_at) VALUES('f31_test','keep',1)")
                execSQL("INSERT INTO conversations(local_id,uid,created_at,updated_at,row_version,is_favorite) VALUES(1,'migration-conversation',1,1,1,0)")
                execSQL("INSERT INTO messages(local_id,uid,conversation_local_id,sender,content,bookmark,created_at,row_version) VALUES(1,'migration-answer',1,'ai','Giữ lời giải',1,1,1)")
            }
            helper.close()
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(passphrase.copyOf()))
                .addMigrations(*progressJsonMigrations(files)).build()
            try {
                assertEquals(117L, db.profileDao().get()!!.totalXp)
                assertTrue(db.conversationDao().findMessageByUid("migration-answer")!!.bookmark)
                assertEquals("keep", db.configDao().get("f31_test")!!.settingValue)
                assertTrue(files.reviewIntervals("migration-owner", null, null).isEmpty())
                assertEquals(8, db.openHelper.writableDatabase.version)
                db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name IN ('answer_review_intervals','progress_insight_cache')").use {
                    assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0))
                }
            } finally { db.close() }
        } finally { helper.close(); context.deleteDatabase(name); files.directory.deleteRecursively() }
    }
}
