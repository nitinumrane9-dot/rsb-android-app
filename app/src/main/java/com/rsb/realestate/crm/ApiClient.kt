package com.rsb.realestate.crm

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val CRM_API = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php"
    const val WA_API  = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"

    fun postJson(urlStr: String, body: JSONObject): JSONObject {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 20000
                readTimeout = 20000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(body.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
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
                connectTimeout = 20000
                readTimeout = 20000
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }
}