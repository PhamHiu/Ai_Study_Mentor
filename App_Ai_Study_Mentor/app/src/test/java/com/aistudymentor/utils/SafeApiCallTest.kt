package com.aistudymentor.utils

import com.aistudymentor.data.remote.dto.common.ApiResponse
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/** A1a-M3 — `safeApiCall` đổi HTTP lỗi ⇒ `AppResult.Error`; 429 (rate limit D7d, 11 Mục 3.8) ⇒ NETWORK. */
class SafeApiCallTest {
    private fun error(code: Int, body: String = "") =
        Response.error<ApiResponse<String>>(code, body.toResponseBody("application/json".toMediaType()))

    private fun errorOf(result: AppResult<String>) = result as AppResult.Error

    @Test fun http429_LaNetwork_GiuMaHttp() = runTest {
        val e = errorOf(safeApiCall { error(429) })

        assertEquals(AppConstants.ErrorCode.NETWORK, e.code)
        assertEquals(429, e.httpStatus)
    }

    @Test fun http429_CoBody_VanLaNetwork() = runTest {
        val e = errorOf(safeApiCall { error(429, """{"success":false,"message":"Quá nhiều","errorCode":"TOO_MANY"}""") })

        assertEquals(AppConstants.ErrorCode.NETWORK, e.code)
    }

    @Test fun http401_VanLaUnauthorized() = runTest {
        assertEquals(AppConstants.ErrorCode.UNAUTHORIZED, errorOf(safeApiCall { error(401) }).code)
    }

    @Test fun http403_DocErrorCodeServer() = runTest {
        val e = errorOf(safeApiCall { error(403, """{"success":false,"errorCode":"ACCOUNT_LOCKED"}""") })

        assertEquals("ACCOUNT_LOCKED", e.code)
    }

    @Test fun http500_VanLaUnknown() = runTest {
        assertEquals(AppConstants.ErrorCode.UNKNOWN, errorOf(safeApiCall { error(500) }).code)
    }

    @Test fun matMang_LaNetwork() = runTest {
        assertEquals(AppConstants.ErrorCode.NETWORK, errorOf(safeApiCall<String> { throw IOException("offline") }).code)
    }
}
