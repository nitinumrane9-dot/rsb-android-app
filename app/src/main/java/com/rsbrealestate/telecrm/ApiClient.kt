package com.rsbrealestate.telecrm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val MAIN_API_URL = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=native_mobile_api"
    const val CALL_API_URL = "https://rsb.magnacitypune.com/api_click_to_call.php"
    const val WA_API_URL   = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"

    suspend fun postJson(urlStr: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 20000
                readTimeout = 20000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }
}