package com.rsbrealestate.telecrm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ApiClient {
    const val BASE_BACKEND_URL = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php"
    const val CALL_API_URL = "https://rsb.magnacitypune.com/api_click_to_call.php"
    const val WA_API_URL = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun postJson(url: String, payload: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        try {
            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(url).post(body).build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: "{}"
                JSONObject(raw)
            }
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }
}