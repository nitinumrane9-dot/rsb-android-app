package com.rsb.telecrm

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val BASE_URL = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=native_mobile_api"
    const val WA_URL   = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"
    const val CALL_URL = "https://rsb.magnacitypune.com/api_click_to_call.php"

    fun postJson(targetUrl: String, payload: JSONObject): JSONObject {
        return try {
            val url = URL(targetUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            val idx = raw.indexOf('{')
            if (idx >= 0) JSONObject(raw.substring(idx)) else JSONObject().put("status", "error")
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }
}