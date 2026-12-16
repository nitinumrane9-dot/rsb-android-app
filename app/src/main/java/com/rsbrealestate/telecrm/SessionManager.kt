package com.rsbrealestate.telecrm

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("rsb_telecrm_prefs", Context.MODE_PRIVATE)

    fun saveUser(id: Int, isAdmin: Boolean, name: String, role: String, virtualLine: String, photoUrl: String, token: String) {
        prefs.edit()
            .putBoolean("logged_in", true)
            .putInt("emp_id", id)
            .putBoolean("is_admin", isAdmin)
            .putString("emp_name", name)
            .putString("emp_role", role)
            .putString("virtual_line", virtualLine)
            .putString("photo_url", photoUrl)
            .putString("app_token", token)
            .putInt("last_lead_id", 0)
            .putInt("last_wa_id", 0)
            .putLong("last_alert_ts", 0L)
            .apply()
    }

    fun isLoggedIn(): Boolean = prefs.getBoolean("logged_in", false) && getToken().isNotEmpty()
    fun getToken(): String = prefs.getString("app_token", "") ?: ""
    fun getEmpId(): Int = prefs.getInt("emp_id", 0)
    fun isAdmin(): Boolean = prefs.getBoolean("is_admin", false)
    fun isEmployee(): Boolean = isLoggedIn() && !isAdmin() && getEmpId() > 0
    /** HR staff: no leads, only the HR panel. */
    fun isHr(): Boolean = isEmployee() && HrUi.isHrRole(getEmpRole())
    fun getEmpName(): String = prefs.getString("emp_name", "Advisor") ?: "Advisor"
    fun getEmpRole(): String = prefs.getString("emp_role", "Presales") ?: "Presales"
    fun getVirtualLine(): String = prefs.getString("virtual_line", "") ?: ""
    fun getPhotoUrl(): String = prefs.getString("photo_url", "") ?: ""
    fun updatePhotoUrl(url: String) { prefs.edit().putString("photo_url", url).apply() }

    // Last items already announced on this phone (so each new lead / message rings only once)
    fun getLastLeadId(): Int = prefs.getInt("last_lead_id", 0)
    fun setLastLeadId(id: Int) { prefs.edit().putInt("last_lead_id", id).apply() }
    fun getLastWaId(): Int = prefs.getInt("last_wa_id", 0)
    fun setLastWaId(id: Int) { prefs.edit().putInt("last_wa_id", id).apply() }
    fun getLastAlertTs(): Long = prefs.getLong("last_alert_ts", 0L)
    fun setLastAlertTs(ts: Long) { prefs.edit().putLong("last_alert_ts", ts).apply() }

    // Notification page: cached list + what the user has already seen
    fun getNotifCache(): JSONArray = try { JSONArray(prefs.getString("notif_cache", "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
    fun setNotifCache(arr: JSONArray) { prefs.edit().putString("notif_cache", arr.toString()).apply() }
    fun getNotifSeenTs(): Long = prefs.getLong("notif_seen_ts", 0L)
    fun setNotifSeenTs(ts: Long) { prefs.edit().putLong("notif_seen_ts", ts).apply() }
    fun unreadCount(): Int {
        val arr = getNotifCache(); val seen = getNotifSeenTs(); var n = 0
        for (i in 0 until arr.length()) if ((arr.optJSONObject(i)?.optLong("ts", 0L) ?: 0L) > seen) n++
        return n
    }

    // Location points saved while the phone had no internet (sent later with their real time)
    @Synchronized fun queuePoint(lat: Double, lng: Double, acc: Float, t: Long) {
        val arr = getQueue()
        arr.put(JSONObject().put("lat", lat).put("lng", lng).put("acc", acc.toDouble()).put("t", t))
        val trimmed = JSONArray()
        val start = if (arr.length() > 400) arr.length() - 400 else 0
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        prefs.edit().putString("loc_queue", trimmed.toString()).apply()
    }
    @Synchronized fun getQueue(): JSONArray = try { JSONArray(prefs.getString("loc_queue", "[]") ?: "[]") } catch (e: Exception) { JSONArray() }
    @Synchronized fun clearQueue() { prefs.edit().putString("loc_queue", "[]").apply() }

    /** Admin gave a one-time password -> the employee must set an own password before using the app. */
    fun mustChangePw(): Boolean = prefs.getBoolean("must_change_pw", false)
    fun setMustChangePw(v: Boolean) { prefs.edit().putBoolean("must_change_pw", v).apply() }

    fun isAutostartConfirmed(): Boolean = prefs.getBoolean("autostart_ok", false)
    fun setAutostartConfirmed() { prefs.edit().putBoolean("autostart_ok", true).apply() }

    fun logout() {
        prefs.edit().clear().apply()
    }
}
