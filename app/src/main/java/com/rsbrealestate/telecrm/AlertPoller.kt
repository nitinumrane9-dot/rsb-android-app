package com.rsbrealestate.telecrm

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** Asks the server every few seconds for new leads / WhatsApp replies / team updates and shows them on the phone. */
object AlertPoller {
    const val ACTION_UPDATED = "com.rsbrealestate.telecrm.ALERTS_UPDATED"
    private val lock = Mutex()

    suspend fun poll(ctx: Context) = lock.withLock {
        val s = SessionManager(ctx)
        if (!s.isLoggedIn()) return@withLock
        val res = ApiClient.postJson(
            ApiClient.MAIN_API_URL,
            JSONObject().put("sub", "check_alerts")
                .put("since_lead_id", s.getLastLeadId())
                .put("since_wa_id", s.getLastWaId())
        )
        if (res.optString("status") != "success") return@withLock

        // 1. New leads -> big popup + ringtone (first run only remembers the latest lead, no old alarms)
        val maxLead = res.optInt("max_lead_id", 0)
        if (s.getLastLeadId() > 0) {
            val nl = res.optJSONArray("new_leads") ?: JSONArray()
            for (i in 0 until nl.length()) nl.optJSONObject(i)?.let { RsbNotify.newLead(ctx, it) }
        }
        if (maxLead > s.getLastLeadId()) s.setLastLeadId(maxLead)

        // [v10.17] new lead not called in 5 / 15 min -> ring again, Isha says "please call now"
        val ng = res.optJSONArray("isha_nudge") ?: JSONArray()
        for (i in 0 until ng.length()) ng.optJSONObject(i)?.let { n ->
            RsbNotify.newLead(ctx, n)
            if (AppState.inForeground()) Isha.say(ctx, n.optString("speak"))
        }

        // 2. Client WhatsApp replies
        val maxWa = res.optInt("max_wa_id", 0)
        if (s.getLastWaId() > 0) {
            val nw = res.optJSONArray("new_wa") ?: JSONArray()
            for (i in 0 until nw.length()) nw.optJSONObject(i)?.let { RsbNotify.whatsapp(ctx, it) }
        }
        if (maxWa > s.getLastWaId()) s.setLastWaId(maxWa)

        // 3. Team messages + (admin) staff office in/out, location on/off — newest first from the server
        val items = res.optJSONArray("notifications") ?: JSONArray()
        s.setNotifCache(items)
        var newest = 0L
        val fresh = ArrayList<JSONObject>()
        val last = s.getLastAlertTs()
        for (i in 0 until items.length()) {
            val it = items.optJSONObject(i) ?: continue
            val ts = it.optLong("ts", 0L)
            if (ts > newest) newest = ts
            val type = it.optString("type")
            if (last > 0 && ts > last && !it.optBoolean("silent") && (type == "TEAM" || type == "GPS_ALERT" || type == "ASSIGN" || type == "VISIT" || type == "HR")) fresh.add(it)
        }
        // Lead assigned by Admin -> big full-screen popup with ringtone + Accept (like a visitor alert)
        if (last > 0) {
            fresh.filter { it.optString("type") == "ASSIGN" }.sortedBy { it.optLong("ts") }.forEach { RsbNotify.assignPopup(ctx, it) }
            fresh.removeAll { it.optString("type") == "ASSIGN" }
        }
        if (last > 0 && fresh.isNotEmpty()) {
            if (fresh.size > 3) {
                RsbNotify.updatesSummary(ctx, fresh.size)
            } else {
                fresh.sortBy { it.optLong("ts") }
                fresh.forEach { RsbNotify.update(ctx, it) }
            }
        }
        if (newest > last) s.setLastAlertTs(newest)
        ctx.sendBroadcast(Intent(ACTION_UPDATED).setPackage(ctx.packageName))
    }
}