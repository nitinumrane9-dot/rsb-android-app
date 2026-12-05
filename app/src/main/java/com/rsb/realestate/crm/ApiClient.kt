package com.rsb.realestate.crm
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
object ApiClient {
    const val CRM_API = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php"
    const val WA_API = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"
    fun postJson(targetUrl: String, payload: JSONObject): JSONObject = try {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; setRequestProperty("Content-Type", "application/json; charset=UTF-8"); doOutput = true; connectTimeout = 15000; readTimeout = 20000
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
        JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    } catch (e: Exception) { JSONObject().put("status", "error").put("message", e.message ?: "Error") }
    fun getJson(targetUrl: String): JSONObject = try {
        val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply { requestMethod = "GET"; connectTimeout = 15000; readTimeout = 20000 }
        JSONObject(conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    } catch (e: Exception) { JSONObject().put("status", "error").put("message", e.message ?: "Error") }
}
