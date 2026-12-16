package com.rsbrealestate.telecrm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.*

/** All notifications in one list, newest first: new leads, WhatsApp replies, team messages and (admin) staff alerts. */
class NotificationsActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private var filter = "All"
    private var seenBefore = 0L
    private var receiverOn = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { render() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        seenBefore = session.getNotifSeenTs()

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = vbox()
        col.addView(RsbNav.topBar(this, "Notifications", "Newest first",
            circleBtn(R.drawable.ic_history, Color.WHITE, C.NAVY, desc = "Refresh").apply { setOnClickListener { refresh() } }))
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(110)) }
        sc.addView(body)
        col.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)
        RsbNav.attachFooter(this, root, if (session.isAdmin()) "" else RsbNav.ALERTS)
        setContentView(root)
        render()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        if (!receiverOn) {
            ContextCompat.registerReceiver(this, receiver, IntentFilter(AlertPoller.ACTION_UPDATED), ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverOn = true
        }
    }

    override fun onPause() {
        super.onPause()
        if (receiverOn) { try { unregisterReceiver(receiver) } catch (e: Exception) { }; receiverOn = false }
        markAllSeen()
    }

    private fun markAllSeen() {
        val arr = session.getNotifCache()
        var max = session.getNotifSeenTs()
        for (i in 0 until arr.length()) max = maxOf(max, arr.optJSONObject(i)?.optLong("ts", 0L) ?: 0L)
        session.setNotifSeenTs(max)
    }

    private fun refresh() {
        lifecycleScope.launch {
            try { AlertPoller.poll(this@NotificationsActivity) } catch (e: Exception) { }
            render()
        }
    }

    private fun typeLabel(t: String): String = when (t) {
        "LEAD" -> "Leads"; "ASSIGN" -> "Assigned"; "VISIT" -> "Site visits"; "WHATSAPP" -> "WhatsApp"; "TEAM" -> "Team chat"; "GPS_ALERT" -> "Staff location"; "HR" -> "HR"; else -> "Other"
    }

    private fun render() {
        body.removeAllViews()
        val all = session.getNotifCache()
        val items = ArrayList<JSONObject>()
        for (i in 0 until all.length()) all.optJSONObject(i)?.let { items.add(it) }
        items.sortByDescending { it.optLong("ts", 0L) } // always newest first

        // Filter chips
        val types = mutableListOf("All")
        listOf("LEAD", "ASSIGN", "VISIT", "HR", "WHATSAPP", "TEAM", "GPS_ALERT").forEach { t -> if (items.any { it.optString("type") == t }) types.add(typeLabel(t)) }
        val chips = hbox()
        types.forEach { f ->
            chips.addView(chip(f, f == filter).apply { setOnClickListener { filter = f; render() } })
            chips.addView(spacer(8, 1))
        }
        body.addView(hScroll(chips), lpMW(0, 12, this))

        val shown = items.filter { filter == "All" || typeLabel(it.optString("type")) == filter }
        if (shown.isEmpty()) {
            body.addView(card(22).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(circleBtn(R.drawable.ic_bell, C.BG, C.MUTED, 52, 24))
                addView(txt("All caught up", 15f, C.TEXT, BOLD).apply { setPadding(0, dp(12), 0, dp(4)) })
                addView(txt("New leads and messages will show here.", 12f, C.MUTED, REGULAR))
            })
            return
        }
        val startToday = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis / 1000
        val startYesterday = startToday - 86400
        var lastGroup = ""
        var group: LinearLayout? = null
        shown.forEach { n ->
            val ts = n.optLong("ts", 0L)
            val g = when { ts >= startToday -> "Today"; ts >= startYesterday -> "Yesterday"; else -> "Earlier" }
            if (g != lastGroup) {
                body.addView(txt(g, 13f, C.MUTED, BOLD).apply { setPadding(dp(6), dp(8), 0, dp(8)) })
                val g2 = card(4, Color.WHITE, 24)
                group = g2
                body.addView(g2, lpMW(0, 8, this))
                lastGroup = g
            } else {
                group?.addView(View(this).apply { setBackgroundColor(C.LINE) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dp(66); marginEnd = dp(14) })
            }
            group?.addView(row(n, ts > seenBefore))
        }
    }

    private fun row(n: JSONObject, unread: Boolean): LinearLayout {
        val type = n.optString("type")
        val (res, fg, bg) = when (type) {
            "LEAD" -> Triple(R.drawable.ic_add, C.NAVY, C.BUTTER)
            "WHATSAPP" -> Triple(R.drawable.ic_chat, C.WA, C.WA_BG)
            "GPS_ALERT" -> Triple(R.drawable.ic_place, C.RED, C.RED_BG)
            "ASSIGN" -> Triple(R.drawable.ic_person, C.NAVY, C.BUTTER)
            "VISIT" -> Triple(R.drawable.ic_calendar, C.GREEN, C.GREEN_BG)
            "HR" -> Triple(R.drawable.ic_flag, C.NAVY, C.BUTTER)
            else -> Triple(R.drawable.ic_group, C.BLUE, C.BLUE_BG)
        }
        val r = hbox().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            if (unread) background = roundBg(Color.parseColor("#FFF8E6"), 20)
        }
        r.addView(circleBtn(res, bg, fg, 42, 20))
        val c = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
        c.addView(hbox().apply {
            addView(txt(n.optString("title"), 14f, C.TEXT, BOLD, 1), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (n.optString("sub_tag").isNotEmpty()) addView(pill(n.optString("sub_tag"), C.NAVY, Color.parseColor("#EEF0F5")))
        })
        c.addView(txt(n.optString("subtitle"), 12f, C.MUTED, REGULAR, 2).apply { setPadding(0, dp(4), 0, dp(4)) })
        c.addView(txt(n.optString("time_ist"), 11f, C.HINT, MEDIUM))
        r.addView(c, lpWeight(this))
        if (unread) r.addView(View(this).apply { background = ovalBg(C.GOLD) }, LinearLayout.LayoutParams(dp(10), dp(10)))
        r.setOnClickListener { open(n) }
        return r
    }

    private fun open(n: JSONObject) {
        val lid = n.optInt("lead_id", 0)
        when (n.optString("type")) {
            "LEAD" -> if (lid > 0) startActivity(Intent(this, LeadDetailActivity::class.java).putExtra("lead_id", lid))
            "WHATSAPP" -> startActivity(Intent(this, WhatsAppChatActivity::class.java).putExtra("lead_id", lid))
            "GPS_ALERT" -> startActivity(Intent(this, LiveMapActivity::class.java))
            "ASSIGN", "VISIT" -> if (lid > 0) startActivity(Intent(this, LeadDetailActivity::class.java).putExtra("lead_id", lid))
                else startActivity(Intent(this, DashboardActivity::class.java).putExtra("tab", "LEADS"))
            "HR" -> startActivity(if (session.isAdmin() || session.isHr()) Intent(this, HrActivity::class.java).putExtra("tab", HrUi.tabFor(n.optString("title"))) else Intent(this, MyHrActivity::class.java))
            else -> startActivity(Intent(this, TeamChatActivity::class.java))
        }
    }
}
