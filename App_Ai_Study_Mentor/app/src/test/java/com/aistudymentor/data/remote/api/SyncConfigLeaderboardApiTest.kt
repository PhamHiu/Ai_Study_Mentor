package com.aistudymentor.data.remote.api

import com.aistudymentor.data.remote.dto.sync.SyncChangeDto
import com.aistudymentor.data.remote.dto.sync.SyncPushRequestDto
import com.aistudymentor.utils.AppConstants
import com.aistudymentor.utils.AppJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * A1a-M2 — `ConfigApi`, `SyncApi`, `LeaderboardApi` gọi đúng đường dẫn / phương thức / tham số của server
 * (`ConfigApiController`, `SyncApiController`, `LeaderboardApiController` — 05 Mục 5) và đọc được `ApiResponse`.
 * Retrofit thật + interceptor giả (ghi lại request, trả JSON mẫu) — không gọi mạng.
 */
class SyncConfigLeaderboardApiTest {
    private var last: Request? = null
    private var reply = """{"success":true,"data":null}"""

    private val retrofit = Retrofit.Builder()
        .baseUrl("http://server.test/")
        .client(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            last = chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply.toResponseBody("application/json".toMediaType())).build()
        }).build())
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

    private fun body(r: Request) = Buffer().also { r.body!!.writeTo(it) }.readUtf8()

    @Test fun config_GuiVersion_DocKetQua() = runTest {
        reply = """{"success":true,"data":{"changed":false,"version":12,"latestSeq":{"message":5}}}"""

        val res = retrofit.create(ConfigApi::class.java).getConfig(version = 12)

        assertEquals("GET", last!!.method)
        assertEquals("/api/v1/config", last!!.url.encodedPath)
        assertEquals("12", last!!.url.queryParameter("version"))
        assertEquals(5L, res.body()!!.data!!.latestSeq["message"])
    }

    @Test fun config_LanDau_KhongGuiVersion() = runTest {
        reply = """{"success":true,"data":{"changed":true,"version":1,"latestSeq":{}}}"""

        retrofit.create(ConfigApi::class.java).getConfig(version = null)

        assertNull(last!!.url.queryParameter("version"))
        assertTrue(last!!.url.querySize == 0)
    }

    @Test fun push_PostBodyJson() = runTest {
        reply = """{"success":true,"data":{"results":[{"entity":"message","uid":"9a77","status":"APPLIED"}]}}"""

        val res = retrofit.create(SyncApi::class.java).push(SyncPushRequestDto(listOf(
            SyncChangeDto(entity = "message", uid = "9a77", rowVersion = 2, data = JsonObject(emptyMap())))))

        assertEquals("POST", last!!.method)
        assertEquals("/api/v1/sync/push", last!!.url.encodedPath)
        val sent = AppJson.parseToJsonElement(body(last!!)).jsonObject["changes"]!!.jsonArray.single().jsonObject
        assertEquals("9a77", sent["uid"]!!.jsonPrimitive.content)
        assertEquals("APPLIED", res.body()!!.data!!.results.single().status)
    }

    @Test fun pull_GuiEntityAfterLimit() = runTest {
        reply = """{"success":true,"data":{"items":[],"nextAfter":1520,"hasMore":false}}"""

        val res = retrofit.create(SyncApi::class.java).pull(entity = "message", after = 1520, limit = 200)

        assertEquals("GET", last!!.method)
        assertEquals("/api/v1/sync/pull", last!!.url.encodedPath)
        assertEquals(listOf("message", "1520", "200"),
            listOf("entity", "after", "limit").map { last!!.url.queryParameter(it) })
        assertEquals(1520L, res.body()!!.data!!.nextAfter)
    }

    @Test fun pull_MacDinhLimit_BangPullLimit() = runTest {
        reply = """{"success":true,"data":{"items":[],"nextAfter":0,"hasMore":false}}"""

        retrofit.create(SyncApi::class.java).pull(entity = "profile", after = 0)

        assertEquals(AppConstants.Sync.PULL_LIMIT.toString(), last!!.url.queryParameter("limit"))
    }

    @Test fun leaderboard_GetDocKetQua() = runTest {
        reply = """{"success":true,"data":{"weekStart":"2026-11-16T00:00:00Z","weekEnd":"2026-11-23T00:00:00Z",
            "entries":[{"userUid":"u1","displayName":"An","urlAvt":null,"rank":1,"weeklyXp":120,"level":3}],"myEntry":null}}"""

        val res = retrofit.create(LeaderboardApi::class.java).getLeaderboard()

        assertEquals("GET", last!!.method)
        assertEquals("/api/v1/leaderboard", last!!.url.encodedPath)
        assertEquals(120L, res.body()!!.data!!.entries.single().weeklyXp)
    }
}
