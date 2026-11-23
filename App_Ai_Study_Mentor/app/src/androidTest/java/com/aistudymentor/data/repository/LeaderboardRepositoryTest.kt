package com.aistudymentor.data.repository

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.aistudymentor.data.local.AppDatabase
import com.aistudymentor.data.repository.sync.FakeSyncServer
import com.aistudymentor.utils.AppConstants.ErrorCode
import com.aistudymentor.utils.AppResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Clock

/** A4-M5 — bảng xếp hạng tuần (F37): `GET /leaderboard` qua `safeApiCall`, cần mạng, không lưu Room (09 Mục 4.2). */
class LeaderboardRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var server: FakeSyncServer
    private lateinit var repo: GamificationRepositoryImpl

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        server = FakeSyncServer()
        repo = GamificationRepositoryImpl(db, db.gamificationDao(), db.profileDao(), db.configDao(), db.outboxDao(), Clock.systemUTC(), {})
            .also { it.leaderboardApi = server.leaderboardApi }
    }

    @After fun tearDown() { db.close() }

    @Test fun t16_layBangXepHang() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.ok("""{"weekStart":"2026-11-16T00:00:00Z","weekEnd":"2026-11-23T00:00:00Z",
            "entries":[{"userUid":"u1","displayName":"An","urlAvt":null,"rank":1,"weeklyXp":120,"level":3}],
            "myEntry":{"userUid":"u2","displayName":"Bình","urlAvt":null,"rank":7,"weeklyXp":15,"level":1}}""") }

        val res = repo.getLeaderboard()

        assertEquals("GET /api/v1/leaderboard", server.paths().single())
        val board = (res as AppResult.Success).data
        assertEquals(120L to 7, board.entries.single().weeklyXp to board.myEntry!!.rank)
    }

    @Test fun t16b_matMang_Network() = runBlocking {
        server.handler = { _, _ -> FakeSyncServer.offline() }

        assertEquals(ErrorCode.NETWORK, (repo.getLeaderboard() as AppResult.Error).code)
    }
}
