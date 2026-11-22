package com.aistudymentor.data.repository.sync

import com.aistudymentor.data.remote.api.AccountApi
import com.aistudymentor.data.remote.api.ConfigApi
import com.aistudymentor.data.remote.api.LeaderboardApi
import com.aistudymentor.data.remote.api.SyncApi
import com.aistudymentor.utils.AppJson
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Server giả cho test A3: Retrofit thật + interceptor trả lời theo [handler] (không gọi mạng).
 * Ghi lại mọi request ([requests], [bodies]) để kiểm thứ tự / tham số.
 */
class FakeSyncServer {
    /** Trả (mã HTTP, JSON). Ném [IOException] ⇒ giả mất mạng. */
    @Volatile var handler: (Request, String?) -> Pair<Int, String> = { _, _ -> 404 to "" }
    val requests = CopyOnWriteArrayList<Request>()
    val bodies = CopyOnWriteArrayList<String?>()

    private val retrofit = Retrofit.Builder()
        .baseUrl("http://server.test/")
        .client(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val req = chain.request()
            val body = req.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }
            requests += req; bodies += body
            val (code, json) = handler(req, body)
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(json.toResponseBody("application/json".toMediaType())).build()
        }).build())
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

    val configApi: ConfigApi = retrofit.create(ConfigApi::class.java)
    val syncApi: SyncApi = retrofit.create(SyncApi::class.java)
    val accountApi: AccountApi = retrofit.create(AccountApi::class.java)
    val leaderboardApi: LeaderboardApi = retrofit.create(LeaderboardApi::class.java)

    fun paths() = requests.map { it.method + " " + it.url.encodedPath }

    companion object {
        fun ok(dataJson: String) = 200 to """{"success":true,"data":$dataJson}"""
        fun error(code: Int, errorCode: String? = null) =
            code to (errorCode?.let { """{"success":false,"message":"x","errorCode":"$it"}""" } ?: "")
        fun offline(): Nothing = throw IOException("offline")
    }
}
