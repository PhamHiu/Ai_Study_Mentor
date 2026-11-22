package com.aistudymentor.data.repository.sync

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.local.entity.ProfileEntity
import com.aistudymentor.data.repository.SyncRepositoryImpl
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppConstants.SyncEntity
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A3b-M3 — `loadAfterLogin()`: `GET /config` bản đủ + pull CHỈ `profile` (11 Mục 3.3); các loại khác để `requestSync` lo ở nền. */
class LoadAfterLoginTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: SyncRepositoryImpl
    private lateinit var keep: SyncTestStorage

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        server = FakeSyncServer(); keep = SyncTestStorage(context)
        repo = SyncTestStorage.repository(context, db, server, keep.storage)
    }

    @After fun tearDown() { db.close(); keep.restore() }

    @Test fun t35_taiCauHinhVaChiHoSo() = runBlocking {
        db.profileDao().insert(ProfileEntity(userUid = "u1", email = "a@b.c", updatedAt = 0, rowVersion = 1))   // ensureLocalProfile tạo
        server.handler = { req, _ ->
            when (req.url.encodedPath) {
                "/api/v1/config" -> FakeSyncServer.ok("""{"changed":true,"version":3,"latestSeq":{},"settings":{},"rewards":[]}""")
                else -> FakeSyncServer.ok("""{"items":[{"uid":"u1","rowVersion":4,"seq":9,"data":{"displayName":"An","educationLevel":"THPT",
                    "updatedAt":"2026-11-22T05:00:00Z","email":"a@b.c"}}],"nextAfter":9,"hasMore":false}""")
            }
        }

        assertTrue(repo.loadAfterLogin() is AppResult.Success)

        assertEquals(listOf("GET /api/v1/config", "GET /api/v1/sync/pull"), server.paths())
        assertEquals(SyncEntity.PROFILE, server.requests.last().url.queryParameter("entity"))
        assertEquals("THPT", db.profileDao().get()!!.educationLevel)
    }

    @Test fun t36_matMang_TraNetwork() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.offline() }

        val res = repo.loadAfterLogin()

        assertEquals(ErrorCode.NETWORK, (res as AppResult.Error).code)
    }

    @Test fun t37_biKhoa_TraAccountLocked() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.error(403, ErrorCode.ACCOUNT_LOCKED) }

        assertEquals(ErrorCode.ACCOUNT_LOCKED, (repo.loadAfterLogin() as AppResult.Error).code)
    }
}
