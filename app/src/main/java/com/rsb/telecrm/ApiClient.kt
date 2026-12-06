package com.rsb.telecrm

import android.content.Context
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

    fun postJson(urlStr: String, payload: JSONObject): JSONObject {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15000
                readTimeout = 15000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }

    fun getJson(urlStr: String): JSONObject {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                connectTimeout = 15000
                readTimeout = 15000
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }

    fun saveSession(ctx: Context, id: Int, isAdmin: Boolean, name: String, role: String, vLine: String, photo: String) {
        ctx.getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE).edit()
            .putInt("emp_id", id)
            .putBoolean("is_admin", isAdmin)
            .putString("emp_name", name)
            .putString("emp_role", role)
            .putString("virtual_line", vLine)
            .putString("emp_photo", photo)
            .apply()
    }

    fun clearSession(ctx: Context) {
        ctx.getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    }
}