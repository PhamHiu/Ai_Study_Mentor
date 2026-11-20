package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.sqlite.db.*
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.*
import com.aistudymentor.data.remote.dto.progress.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
import java.util.UUID

class ProgressInsightMigrationTest {
    @Test fun versionSixKeepsXpReviewHistoryAndNewCacheSurvivesReopening(): Unit = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "f32-migration-" + UUID.randomUUID() + ".db"
        val passphrase = ByteArray(32) { (it + 1).toByte() }
        System.loadLibrary("sqlcipher")
        val schema = instrumentation.context.assets.open(
            "com.aistudymentor.data.local.AppDatabase/6.json").bufferedReader().use {
            JSONObject(it.readText()).getJSONObject("database")
        }
        val callback = object : SupportSQLiteOpenHelper.Callback(6) {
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
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                error("Không dùng helper để migrate")
            }
        }
        val helper = SupportOpenHelperFactory(passphrase.copyOf()).create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build())
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .openHelperFactory(SupportOpenHelperFactory(passphrase.copyOf())).addMigrations(MIGRATION_6_7).build()
        try {
            helper.writableDatabase.apply {
                execSQL("""INSERT INTO users(user_uid,email,subjects,total_xp,level,current_streak,longest_streak,updated_at,row_version)
                    VALUES('owner','migration@example.test','[]',117,2,3,5,1,1)""")
                execSQL("INSERT INTO conversations(local_id,uid,created_at,updated_at,row_version,is_favorite) VALUES(1,'conversation',1,1,1,0)")
                execSQL("INSERT INTO messages(local_id,uid,conversation_local_id,sender,content,bookmark,created_at,row_version) VALUES(1,'answer',1,'ai','Lời giải',1,1,1)")
                execSQL("INSERT INTO answer_review_intervals(uid,user_uid,message_uid,started_at,ended_at) VALUES('review','owner','answer',10000,15000)")
            }
            helper.close()
            val original = StoredProgressInsightDto("owner","ALL",null,null,"a".repeat(64),
                InsightDto("Lưu bền sau migration"),20000)
            var db = open()
            try {
                assertEquals(117L, db.profileDao().get()!!.totalXp)
                assertTrue(db.conversationDao().findMessageByUid("answer")!!.bookmark)
                assertEquals(5000L, db.answerReviewDao().intervals("owner",null,null).single().let { it.endedAt - it.startedAt })
                assertEquals(7, db.openHelper.writableDatabase.version)
                ProgressInsightRepositoryImpl(db).save(original)
            } finally { db.close() }
            db = open()
            try {
                assertEquals(original, ProgressInsightRepositoryImpl(db).observe("ALL",null,null).first().report)
            } finally { db.close() }
        } finally { helper.close(); context.deleteDatabase(name) }
    }
}
