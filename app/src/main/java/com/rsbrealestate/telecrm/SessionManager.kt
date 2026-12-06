package com.rsbrealestate.telecrm

import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("rsb_telecrm_prefs", Context.MODE_PRIVATE)

    fun saveUser(id: Int, isAdmin: Boolean, name: String, role: String, virtualLine: String, photoUrl: String) {
        prefs.edit()
            .putBoolean("logged_in", true)
            .putInt("emp_id", id)
            .putBoolean("is_admin", isAdmin)
            .putString("emp_name", name)
            .putString("emp_role", role)
            .putString("virtual_line", virtualLine)
            .putString("photo_url", photoUrl)
            .apply()
    }

    fun updatePhotoUrl(url: String) {
        prefs.edit().putString("photo_url", url).apply()
    }

    fun isLoggedIn(): Boolean = prefs.getBoolean("logged_in", false)
    fun getEmpId(): Int = prefs.getInt("emp_id", 0)
    fun isAdmin(): Boolean = prefs.getBoolean("is_admin", false)
    fun getEmpName(): String = prefs.getString("emp_name", "Advisor") ?: "Advisor"
    fun getEmpRole(): String = prefs.getString("emp_role", "Presales") ?: "Presales"
    fun getVirtualLine(): String = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
    fun getPhotoUrl(): String = prefs.getString("photo_url", "") ?: ""

    fun getLastAlertKey(kind: String): String = prefs.getString("alert_$kind", "") ?: ""
    fun setLastAlertKey(kind: String, value: String) {
        prefs.edit().putString("alert_$kind", value).apply()
    }

    fun logout() {
        prefs.edit().clear().apply()
    }
}