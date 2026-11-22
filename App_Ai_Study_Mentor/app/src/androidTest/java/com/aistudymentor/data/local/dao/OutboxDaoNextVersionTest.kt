package com.aistudymentor.data.local.dao

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppConstants.SyncState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.UUID

/** A0-M1 — `OutboxDao.nextVersion` trên Room thật: đọc dòng Outbox của bản ghi ⇒ luật D2 (11, Mục 3.2). */
class OutboxDaoNextVersionTest {
    private lateinit var db: AppDatabase
    private lateinit var outbox: OutboxDao
    private val uid = UUID.randomUUID().toString()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        outbox = db.outboxDao()
    }

    @After fun tearDown() { db.close() }

    private fun sql(statement: String) = db.openHelper.writableDatabase.execSQL(statement)

    @Test fun banGhiMoiChuaGui_SuaTiep_GiuVersion() = runBlocking {
        outbox.enqueue(SyncEntity.CONVERSATION, uid, 1)

        assertEquals(1, db.withTransaction { outbox.nextVersion(SyncEntity.CONVERSATION, uid, 1) })
    }

    @Test fun daGuiXong_KhongConDong_TangMot() = runBlocking {
        outbox.enqueue(SyncEntity.CONVERSATION, uid, 1)
        val row = outbox.find(SyncEntity.CONVERSATION, uid)!!
        outbox.deleteIfSent(row.localId, sentVersion = 1)

        assertEquals(2, db.withTransaction { outbox.nextVersion(SyncEntity.CONVERSATION, uid, 1) })
    }

    @Test fun dangGui_TangMot() = runBlocking {
        outbox.enqueue(SyncEntity.MESSAGE, uid, 2)
        sql("UPDATE outbox SET status = '${SyncState.SYNCING}'")

        assertEquals(3, db.withTransaction { outbox.nextVersion(SyncEntity.MESSAGE, uid, 2) })
    }

    @Test fun pendingCoLoiMang_TangMot() = runBlocking {
        outbox.enqueue(SyncEntity.PROFILE, uid, 4)
        sql("UPDATE outbox SET last_error = 'NETWORK'")

        assertEquals(5, db.withTransaction { outbox.nextVersion(SyncEntity.PROFILE, uid, 4) })
    }

    @Test fun chiXetDongCuaDungBanGhi() = runBlocking {
        outbox.enqueue(SyncEntity.CONVERSATION, uid, 1)            // cùng uid nhưng khác loại
        outbox.enqueue(SyncEntity.MESSAGE, UUID.randomUUID().toString(), 1)

        assertEquals(2, db.withTransaction { outbox.nextVersion(SyncEntity.MESSAGE, uid, 1) })
    }

    @Test fun sua2LanLienTiepChuaGui_VersionKhongChayLen() = runBlocking {
        // Mô phỏng Repository: mỗi lần sửa ⇒ nextVersion ⇒ enqueue cùng transaction
        var version = 1
        outbox.enqueue(SyncEntity.CONVERSATION, uid, version)                           // lần đầu backup (bản chưa gửi)
        outbox.deleteIfSent(outbox.find(SyncEntity.CONVERSATION, uid)!!.localId, 1)      // đã gửi xong
        repeat(3) {
            db.withTransaction {
                version = outbox.nextVersion(SyncEntity.CONVERSATION, uid, version)
                outbox.enqueue(SyncEntity.CONVERSATION, uid, version)
            }
        }

        assertEquals(2, version)                                                        // 3 lần sửa offline ⇒ chỉ 1 version mới
        assertEquals(2, outbox.find(SyncEntity.CONVERSATION, uid)!!.queuedVersion)
    }
}
