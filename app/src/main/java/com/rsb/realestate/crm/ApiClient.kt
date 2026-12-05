package com.rsb.realestate.crm

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object ApiClient {
    const val CRM_API = "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php"
    const val WA_API  = "https://rsb.magnacitypune.com/rsb_whatsapp_masked_messaging_updater.php"

    fun postJson(targetUrl: String, payload: JSONObject): JSONObject {
        return try {
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "RSBRealEstateAndroid/3.0")
                connectTimeout = 15000
                readTimeout = 20000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", "Connection error: ${e.message}")
        }
    }

    fun getJson(targetUrl: String): JSONObject {
        return try {
            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "RSBRealEstateAndroid/3.0")
                connectTimeout = 15000
                readTimeout = 20000
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(text)
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", "Connection error: ${e.message}")
        }
    }

    fun downloadBitmap(imageUrl: String): Bitmap? {
        if (imageUrl.isBlank()) return null
        return try {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
            }
            conn.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
    }
}