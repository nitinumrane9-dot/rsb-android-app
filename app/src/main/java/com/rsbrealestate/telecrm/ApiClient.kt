package com.rsbrealestate.telecrm

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val BASE = "https://rsb.magnacitypune.com"
    const val MAIN_API_URL = "$BASE/rsb_complete_start_to_end_updater.php?action=native_mobile_api"
    const val CALL_API_URL = "$BASE/api_click_to_call.php"
    const val WA_API_URL   = "$BASE/rsb_whatsapp_masked_messaging_updater.php"

    @Volatile private var appCtx: Context? = null
    /** Set when the server says the sign-in is no longer valid (employee removed, app reinstalled...). */
    @Volatile var loginExpired = false

    fun init(ctx: Context) {
        if (appCtx == null) appCtx = ctx.applicationContext
    }

    /** POST JSON. The signed sign-in token is added automatically; the server never trusts emp_id / is_admin from the phone. */
    suspend fun postJson(urlStr: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val ctx = appCtx
        if (ctx != null && !body.has("app_token")) {
            val tk = SessionManager(ctx).getToken()
            if (tk.isNotEmpty()) body.put("app_token", tk)
        }
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            conn.disconnect()
            val json = JSONObject(text.trim().ifEmpty { "{}" })
            if (json.optString("code") == "login_required" && body.optString("sub") != "login") loginExpired = true
            json
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("offline", true).put("message", "No internet. Please check your connection.")
        }
    }
}