package com.rsb.telecrm

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val CRM_API = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php"
    const val WA_API  = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"

    fun getJson(urlStr: String): JSONObject {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }

    fun postJson(urlStr: String, body: JSONObject): JSONObject {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 15000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }
            OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = BufferedReader(InputStreamReader(stream)).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", e.message ?: "Network error")
        }
    }
}