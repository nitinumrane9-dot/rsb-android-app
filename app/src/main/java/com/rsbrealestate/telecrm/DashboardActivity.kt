package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.*

class DashboardActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var drawer: DrawerLayout
    private lateinit var root: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var body: LinearLayout
    private lateinit var titleTxt: TextView
    private lateinit var subTxt: TextView
    private lateinit var badge: TextView
    private var footer: View? = null

    private var tab = RsbNav.HOME
    private var stats = JSONObject()
    private var leads = JSONArray()
    private var employees = JSONArray()
    private var calls = JSONArray()
    private var loaded = false
    private var leadFilter = "All"
    private var leadQuery = ""
    private var refreshJob: Job? = null
    private var receiverOn = false

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) uploadPhoto(uri)
    }

    private val alertsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { updateBadge() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { goLogin(); return }
        if (session.isHr()) { startActivity(Intent(this, HrActivity::class.java)); finish(); return } // HR has no leads
        tab = intent.getStringExtra("tab") ?: RsbNav.HOME

        drawer = DrawerLayout(this)
        root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = vbox()
        col.addView(header())
        scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        body = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(110)) }
        scroll.addView(body)
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)
        drawer.addView(root, DrawerLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        drawer.addView(buildDrawer(), DrawerLayout.LayoutParams(dp(300), ViewGroup.LayoutParams.MATCH_PARENT).apply { gravity = GravityCompat.START })
        setContentView(drawer)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawer.isDrawerOpen(GravityCompat.START) -> drawer.closeDrawer(GravityCompat.START)
                    tab != RsbNav.HOME -> showTab(RsbNav.HOME)
                    else -> moveTaskToBack(true) // keep the shift running, just hide the app
                }
            }
        })
        showTab(tab)
        if (session.isEmployee()) loadAwardLine()
    }

    // [v10.11] daily coach: last call timer, calls left, streak, incentive (refreshed with the home screen)
    private var coachData: JSONObject? = null
    private var daily: JSONObject? = null   // [v10.17] yesterday's report, team stars, today's pending work
    private var coachAt = 0L
    private fun loadCoach() {
        if (System.currentTimeMillis() - coachAt < 50_000) return
        coachAt = System.currentTimeMillis()
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_coach"))
            if (res.optString("status") != "success") return@launch
            coachData = res
            if (tab == RsbNav.HOME && loaded) render()
        }
    }

    // Employee of the week on the home screen (loaded once)
    private var awardLine = ""
    private fun loadAwardLine() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_awards"))
            val arr = res.optJSONArray("awards") ?: return@launch
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                if (a.optString("type") != "WEEK") continue
                val w = a.optJSONObject("winner")
                val lead = a.optJSONArray("leaders")?.optJSONObject(0)
                awardLine = when {
                    w != null -> "Employee of the week: " + w.optString("emp_name")
                    lead != null -> "Leading this week: " + lead.optString("emp_name")
                    else -> ""
                }
            }
            if (awardLine.isNotEmpty() && tab == RsbNav.HOME && loaded) render()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("tab")?.let { showTab(it) }
    }

    override fun onResume() {
        super.onResume()
        if (!::session.isInitialized || !session.isLoggedIn()) return
        // Employees cannot work with location / alerts switched off
        if (session.isEmployee() && !PermissionGateActivity.allRequiredOk(this)) {
            startActivity(Intent(this, PermissionGateActivity::class.java))
            return
        }
        Background.ensureRunning(this)
        if (!receiverOn) {
            ContextCompat.registerReceiver(this, alertsReceiver, IntentFilter(AlertPoller.ACTION_UPDATED), ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverOn = true
        }
        updateBadge()
        refreshJob?.cancel()
        refreshJob = lifecycleScope.launch {
            while (isActive) {
                loadData()
                if (session.isEmployee()) loadCoach()
                delay(60000)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        refreshJob?.cancel()
        if (receiverOn) {
            try { unregisterReceiver(alertsReceiver) } catch (e: Exception) { }
            receiverOn = false
        }
    }

    // ---------------- Header + footer ----------------

    private fun header(): LinearLayout {
        val h = hbox().apply { setPadding(dp(16), dp(14), dp(16), dp(10)) }
        h.addView(circleBtn(R.drawable.ic_menu, Color.WHITE, C.NAVY, desc = "Menu").apply {
            setOnClickListener { drawer.openDrawer(GravityCompat.START) }
        })
        val c = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
        titleTxt = txt("", 18f, C.TEXT, BOLD, 1)
        subTxt = txt("", 12f, C.MUTED, MEDIUM, 1).apply { setPadding(0, 0, 0, dp(3)) }
        c.addView(subTxt)
        c.addView(titleTxt)
        h.addView(c, lpWeight(this))
        val bellWrap = FrameLayout(this)
        bellWrap.addView(circleBtn(R.drawable.ic_bell, Color.WHITE, C.NAVY, desc = "Notifications").apply {
            setOnClickListener { RsbNav.go(this@DashboardActivity, RsbNav.ALERTS) }
        })
        badge = txt("", 10f, Color.WHITE, BOLD).apply {
            gravity = Gravity.CENTER
            background = roundBg(C.RED, 99, Color.WHITE, 2)
            minWidth = dp(20)
            setPadding(dp(5), dp(2), dp(5), dp(2))
            visibility = View.GONE
        }
        bellWrap.addView(badge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END))
        h.addView(bellWrap)
        return h
    }

    private fun updateBadge() {
        if (!::badge.isInitialized) return
        val n = session.unreadCount()
        badge.text = if (n > 99) "99+" else n.toString()
        badge.visibility = if (n > 0) View.VISIBLE else View.GONE
    }

    /** Footer / menu: Home, Leads and Calls are tabs of this screen. */
    fun showTab(key: String) {
        if (!::body.isInitialized) { tab = key; return }
        tab = when (key) { RsbNav.LEADS, RsbNav.CALLS -> key; else -> RsbNav.HOME }
        footer?.let { root.removeView(it) }
        footer = RsbNav.attachFooter(this, root, tab)
        val first = session.getEmpName().split(" ").firstOrNull() ?: ""
        when (tab) {
            RsbNav.HOME -> { subTxt.text = greeting() + ","; titleTxt.text = if (session.isAdmin()) "Director" else first }
            RsbNav.LEADS -> { subTxt.text = if (session.isAdmin()) "All leads" else "Assigned to you"; titleTxt.text = "Leads" }
            RsbNav.CALLS -> { subTxt.text = "Office line " + session.getVirtualLine(); titleTxt.text = "Calls" }
        }
        refreshDrawerSelection()
        render()
        scroll.scrollTo(0, 0)
        if (tab == RsbNav.CALLS) loadCalls()
    }

    private fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
    }

    // ---------------- Data ----------------

    private suspend fun loadData() {
        val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "dashboard"))
        if (res.optString("status") == "success") {
            stats = res.optJSONObject("stats") ?: JSONObject()
            daily = res.optJSONObject("daily")
            leads = res.optJSONArray("leads") ?: JSONArray()
            employees = res.optJSONArray("employees") ?: JSONArray()
            val photo = res.optString("emp_photo", "")
            if (photo.isNotEmpty()) session.updatePhotoUrl(photo)
            val first = !loaded
            loaded = true
            // On the Leads tab only the list is refreshed, so typing in search is not interrupted
            if (tab == RsbNav.LEADS && !first) renderLeadList() else if (tab != RsbNav.CALLS || first) render()
            refreshDrawerProfile()
        } else if (!loaded) {
            body.removeAllViews()
            body.addView(emptyCard(R.drawable.ic_close, "Could not load", res.optString("message", "Please check the internet and try again.")))
        }
    }

    private fun loadCalls() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "call_history"))
            if (res.optString("status") == "success") {
                calls = res.optJSONArray("calls") ?: JSONArray()
                if (tab == RsbNav.CALLS) render()
            }
        }
    }

    private fun render() {
        body.removeAllViews()
        if (!loaded && tab != RsbNav.CALLS) {
            body.addView(txt("Loading…", 14f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(80), 0, 0) }, lpMW(ctx = this))
            return
        }
        when (tab) {
            RsbNav.HOME -> if (session.isAdmin()) renderAdminHome() else renderEmployeeHome()
            RsbNav.LEADS -> renderLeads()
            RsbNav.CALLS -> renderCalls()
        }
    }

    // ---------------- Employee home ----------------

    private fun renderEmployeeHome() {
        val prof = card(16).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        prof.addView(photoView(session.getEmpName(), session.getPhotoUrl(), 56))
        val pc = vbox().apply { setPadding(dp(14), 0, dp(6), 0) }
        pc.addView(txt(session.getEmpName(), 17f, C.TEXT, BOLD, 1))
        pc.addView(txt(session.getEmpRole(), 12f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, dp(8)) })
        val gpsOn = PermissionGateActivity.gpsOk(this) && PermissionGateActivity.fineOk(this)
        pc.addView(hbox().apply {
            addView(pill(if (gpsOn) "● Location ON" else "● Location OFF", if (gpsOn) C.GREEN else C.RED, if (gpsOn) C.GREEN_BG else C.RED_BG))
            addView(spacer(6, 1))
            addView(pill("Shift running", C.NAVY, C.BUTTER))
        })
        prof.addView(pc, lpWeight(this))
        body.addView(prof, lpMW(0, 14, this))

        addIshaCard()
        daily?.let { d -> addDailyCards(d, false); maybeMorningReport(d) }
        Isha.greetOnOpen(this)

        coachData?.let { cd ->
            body.addView(HrCoach.card(this, cd, true).apply {
                isClickable = true
                setOnClickListener { startActivity(Intent(this@DashboardActivity, MyHrActivity::class.java)) }
            }, lpMW(0, 14, this))
        }

        // [v10.10 HR] targets, leave, warnings, awards
        val hrCard = card(16, C.BUTTER, 26).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true }
        hrCard.addView(circleBtn(R.drawable.ic_flag, C.NAVY, C.GOLD, 46, 22))
        hrCard.addView(vbox().apply {
            setPadding(dp(12), 0, dp(8), 0)
            addView(txt("🏆 Goals, leave & awards", 15f, C.TEXT, BOLD, 1))
            addView(txt(awardLine.ifEmpty { "My targets, leave request, HR notes" }, 12f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
        }, lpWeight(this))
        hrCard.addView(icon(R.drawable.ic_chevron, C.MUTED, 20))
        hrCard.setOnClickListener { startActivity(Intent(this, MyHrActivity::class.java)) }
        body.addView(hrCard, lpMW(0, 14, this))

        val act = card(18, C.NAVY, 26)
        act.addView(hbox().apply {
            addView(txt("My leads", 13f, Color.parseColor("#AEB5CC"), MEDIUM), lpWeight(this@DashboardActivity))
            addView(pill("Today", C.NAVY, C.GOLD))
        })
        act.addView(txt(stats.optInt("valid_leads").toString(), 40f, Color.WHITE, BOLD).apply { setPadding(0, dp(8), 0, dp(4)) })
        act.addView(txt("${stats.optInt("today_call_done")} leads updated today", 12f, Color.parseColor("#C9CEDD"), MEDIUM))
        body.addView(act, lpMW(0, 14, this))

        body.addView(bento(stageTiles()), lpMW(0, 14, this))

        val next = nextFollowup()
        if (next != null) {
            body.addView(sectionTitle("Next follow-up"), lpMW(4, 8, this))
            body.addView(leadCard(next, highlight = true), lpMW(0, 14, this))
        }
        body.addView(sectionTitle("Recent leads", "See all") { showTab(RsbNav.LEADS) }, lpMW(4, 8, this))
        if (leads.length() == 0) body.addView(emptyCard(R.drawable.ic_group, "No leads yet", "New leads will ring on this phone."))
        for (i in 0 until minOf(5, leads.length())) body.addView(leadCard(leads.getJSONObject(i)), lpMW(0, 10, this))
    }

    // [v10.17] yesterday's report + team stars + today's pending work (pending stays until the lead is updated)
    private fun addDailyCards(d: JSONObject, admin: Boolean) {
        val me = d.optJSONObject("me")
        if (!admin && me != null && me.optBoolean("has")) {
            val v = me.optString("verdict")
            val bg = when (v) { "great" -> Color.parseColor("#047857"); "ok" -> Color.parseColor("#1D4ED8"); else -> Color.parseColor("#C2410C") }
            val rc = card(16, bg, 26)
            rc.addView(txt("YOUR REPORT · " + me.optString("label").uppercase(Locale.US), 11f, Color.parseColor("#E5E7EB"), BOLD))
            rc.addView(txt((if (v == "great") "🎉 " else if (v == "ok") "👍 " else "💪 ") + me.optString("message"), 15f, Color.WHITE, BOLD).apply { setPadding(0, dp(6), 0, dp(6)) })
            rc.addView(txt("📞 ${me.optInt("calls")} calls (${me.optInt("connected")} connected) · ⏱ ${me.optString("talk")} · 🏠 ${me.optInt("visits")} visits · ✅ ${me.optInt("bookings")} bookings", 12f, Color.parseColor("#F3F4F6"), MEDIUM))
            val tips = me.optJSONArray("tips")
            if (tips != null) for (i in 0 until tips.length()) rc.addView(txt("• " + tips.optString(i), 12f, Color.WHITE, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
            body.addView(rc, lpMW(0, 14, this))
        }
        val sp = d.optJSONObject("speed")
        if (!admin && sp != null && sp.optInt("total") > 0) {
            val late = sp.optBoolean("late")
            val sc0 = card(14, if (late) Color.parseColor("#FFFBEB") else Color.parseColor("#ECFDF5"), 26)
            sc0.addView(txt("⚡ " + sp.optString("ratio_text"), 12f, if (late) Color.parseColor("#92400E") else Color.parseColor("#065F46"), BOLD))
            if (sp.optString("message").isNotEmpty()) sc0.addView(txt(sp.optString("message"), 13f, C.TEXT, MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
            body.addView(sc0, lpMW(0, 14, this))
        }
        val st = d.optJSONObject("stars")
        if (st != null) {
            val lines = mutableListOf<String>()
            val bk = st.optJSONArray("bookings")
            if (bk != null) for (i in 0 until bk.length()) { val b = bk.getJSONObject(i); lines.add("🎉 " + b.optString("name") + " got " + b.optInt("count") + " booking" + (if (b.optInt("count") > 1) "s" else "") + " on " + st.optString("label")) }
            val ss = st.optJSONArray("stars")
            val medals = listOf("🥇", "🥈", "🥉")
            if (ss != null) for (i in 0 until ss.length()) { val x = ss.getJSONObject(i); lines.add(medals.getOrElse(i) { "⭐" } + " " + x.optString("name") + " · " + x.optString("why")) }
            st.optJSONObject("week_star")?.let { w -> lines.add("🏆 Employee of the week: " + w.optString("name")) }
            if (lines.isNotEmpty()) {
                val sc = card(16, Color.parseColor("#FFFBEB"), 26)
                sc.addView(txt("🌟 TEAM STARS", 12f, Color.parseColor("#B45309"), BOLD))
                lines.forEach { sc.addView(txt(it, 13f, C.TEXT, MEDIUM).apply { setPadding(0, dp(6), 0, 0) }) }
                body.addView(sc, lpMW(0, 14, this))
            }
        }
        val p = d.optJSONObject("pending") ?: return
        val total = p.optInt("visit_count") + p.optInt("followup_count")
        if (admin || total <= 0) return
        val pc = card(14, Color.parseColor("#FFF1F2"), 26)
        val late = p.optInt("late_count")
        pc.addView(txt("⏰ Today's work: $total pending" + (if (late > 0) " · $late missed" else ""), 15f, Color.parseColor("#9F1239"), BOLD))
        pc.addView(txt("Stays here until you update the lead", 11f, Color.parseColor("#BE123C"), MEDIUM).apply { setPadding(0, dp(2), 0, dp(6)) })
        val items = mutableListOf<JSONObject>()
        p.optJSONArray("visits")?.let { a -> for (i in 0 until a.length()) items.add(a.getJSONObject(i)) }
        p.optJSONArray("followups")?.let { a -> for (i in 0 until a.length()) items.add(a.getJSONObject(i)) }
        items.take(8).forEach { x ->
            val isVisit = x.optString("kind") == "visit"
            val row = hbox().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); background = roundBg(Color.WHITE, 16); isClickable = true }
            row.addView(txt((if (isVisit) "🏠 Site visit · " else "📞 Follow-up · ") + x.optString("client"), 13f, C.TEXT, BOLD, 1), lpWeight(this))
            row.addView(txt(x.optString("when"), 11f, if (x.optBoolean("late")) C.RED else Color.parseColor("#B45309"), BOLD, 1))
            val lid = x.optInt("lead_id")
            row.setOnClickListener {
                if (isVisit) startActivity(Intent(this, HrWebActivity::class.java).putExtra("path", "rsb_visit_complete.php").putExtra("title", "Site visits"))
                else startActivity(Intent(this, LeadDetailActivity::class.java).putExtra("lead_id", lid))
            }
            pc.addView(row, lpMW(0, 6, this))
        }
        if (items.size > 8 || total > items.size) pc.addView(txt("+ ${total - minOf(8, items.size)} more · open Leads → Overdue", 12f, Color.parseColor("#9F1239"), BOLD).apply { setPadding(dp(4), dp(4), 0, 0) })
        body.addView(pc, lpMW(0, 14, this))
    }

    private fun addIshaCard() {
        val ic = card(14, C.NAVY, 26).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true }
        ic.addView(circleBtn(R.drawable.ic_mic, C.GOLD, C.NAVY, 46, 22))
        ic.addView(vbox().apply {
            setPadding(dp(12), 0, dp(8), 0)
            addView(txt("Hey Isha 🎙️", 15f, Color.WHITE, BOLD, 1))
            addView(txt("Ask anything: leave, calls, projects, who did good work. Tell problems or ideas.", 12f, Color.parseColor("#C9CEDD"), MEDIUM, 2).apply { setPadding(0, dp(3), 0, 0) })
        }, lpWeight(this))
        ic.setOnClickListener { startActivity(Intent(this, IshaActivity::class.java).putExtra("listen", true)) }
        body.addView(ic, lpMW(0, 14, this))
    }

    // [v10.17] once a day: yesterday's report pops up (Isha reads it out)
    private fun maybeMorningReport(d: JSONObject) {
        val me = d.optJSONObject("me") ?: return
        if (!me.optBoolean("has")) return
        val pr = getSharedPreferences("rsb_daily", MODE_PRIVATE)
        val today = d.optString("today")
        if (today.isEmpty() || pr.getString("shown_day", "") == today) return
        pr.edit().putString("shown_day", today).apply()
        val p = d.optJSONObject("pending")
        val pend = (p?.optInt("visit_count") ?: 0) + (p?.optInt("followup_count") ?: 0)
        val first = session.getEmpName().trim().split(" ").firstOrNull().orEmpty()
        val ish = d.optJSONObject("isha")
        Isha.skipNextGreeting()
        if (ish != null) { Isha.setLang(this, ish.optString("lang", "en")); Isha.say(this, ish.optString("speak"), ish.optString("lang", "en")) }
        val spd = d.optJSONObject("speed")
        AlertDialog.Builder(this)
            .setTitle(greeting() + ", $first ☀️")
            .setMessage(me.optString("message") + "\n\n📞 ${me.optInt("calls")} calls · 🏠 ${me.optInt("visits")} site visits · ✅ ${me.optInt("bookings")} bookings" +
                (if (spd != null && spd.optString("message").isNotEmpty()) "\n\n⚡ " + spd.optString("message") else "") +
                (if (spd != null && spd.optString("ratio_text").isNotEmpty()) "\n" + spd.optString("ratio_text") else "") +
                (if (pend > 0) "\n\n⏰ $pend pending tasks today" else ""))
            .setPositiveButton("Let's go", null)
            .show()
    }

    private fun nextFollowup(): JSONObject? {
        val today = ymd(Date())
        var best: JSONObject? = null
        var bestKey = ""
        for (i in 0 until leads.length()) {
            val l = leads.getJSONObject(i)
            val d = l.optString("followup_date")
            val st = cleanStatus(l.optString("status")).lowercase()
            if (d.isEmpty() || d < today || st.contains("not interested") || st.contains("booked")) continue
            val key = d + " " + l.optString("followup_time")
            if (best == null || key < bestKey) { best = l; bestKey = key }
        }
        return best
    }

    // ---------------- Admin home ----------------

    private fun renderAdminHome() {
        val tot = card(20, C.NAVY, 28)
        tot.addView(hbox().apply {
            addView(txt("Total valid leads", 13f, Color.parseColor("#AEB5CC"), MEDIUM), lpWeight(this@DashboardActivity))
            addView(pill("Form leads", C.NAVY, C.GOLD))
        })
        tot.addView(txt(stats.optInt("valid_leads").toString(), 44f, Color.WHITE, BOLD).apply { setPadding(0, dp(8), 0, dp(12)) })
        var online = 0
        for (i in 0 until employees.length()) if (employees.getJSONObject(i).optBoolean("is_online")) online++
        tot.addView(hbox().apply {
            addView(miniStat("${stats.optInt("today_call_done")}", "Updated today"), lpWeight(this@DashboardActivity, 1f, 8))
            addView(miniStat("$online/${employees.length()}", "Staff online"), lpWeight(this@DashboardActivity, 1f, 8))
            addView(miniStat("${stats.optInt("overdue")}", "Overdue"), lpWeight(this@DashboardActivity))
        })
        body.addView(tot, lpMW(0, 14, this))
        addIshaCard()
        daily?.let { addDailyCards(it, true) }
        Isha.greetOnOpen(this)

        body.addView(bento(stageTiles()), lpMW(0, 14, this))

        val mapCard = card(16, Color.WHITE, 26).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; isClickable = true }
        mapCard.addView(circleBtn(R.drawable.ic_place, C.NAVY, C.GOLD, 48, 24))
        mapCard.addView(vbox().apply {
            setPadding(dp(12), 0, dp(8), 0)
            addView(txt("Live team map", 15f, C.TEXT, BOLD))
            addView(txt("See every staff member move on the map", 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(3), 0, 0) })
        }, lpWeight(this))
        mapCard.addView(icon(R.drawable.ic_chevron, C.MUTED, 20))
        mapCard.setOnClickListener { RsbNav.go(this, RsbNav.MAP) }
        body.addView(mapCard, lpMW(0, 14, this))

        body.addView(sectionTitle("Team now", "Open map") { RsbNav.go(this, RsbNav.MAP) }, lpMW(4, 8, this))
        val team = card(6, Color.WHITE, 26)
        for (i in 0 until employees.length()) {
            team.addView(teamRow(employees.getJSONObject(i)))
            if (i < employees.length() - 1) team.addView(View(this).apply { setBackgroundColor(C.LINE) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dp(68); marginEnd = dp(14) })
        }
        if (employees.length() == 0) team.addView(txt("No staff yet", 13f, C.MUTED, MEDIUM).apply { setPadding(dp(14), dp(14), dp(14), dp(14)) })
        body.addView(team, lpMW(0, 14, this))

        body.addView(sectionTitle("Recent leads", "See all") { showTab(RsbNav.LEADS) }, lpMW(4, 8, this))
        for (i in 0 until minOf(5, leads.length())) body.addView(leadCard(leads.getJSONObject(i)), lpMW(0, 10, this))
    }

    private fun miniStat(v: String, l: String): LinearLayout = vbox().apply {
        background = roundBg(C.NAVY_2, 18)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        addView(txt(v, 17f, Color.WHITE, BOLD))
        addView(txt(l, 10f, Color.parseColor("#AEB5CC"), MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
    }

    private fun teamRow(e: JSONObject): LinearLayout {
        val r = hbox().apply { setPadding(dp(10), dp(10), dp(10), dp(10)); isClickable = true }
        val on = e.optBoolean("is_online")
        val wrap = FrameLayout(this)
        wrap.addView(photoView(e.optString("emp_name"), e.optString("emp_photo"), 46))
        wrap.addView(View(this).apply { background = ovalBg(if (on) C.GREEN else C.HINT).apply { setStroke(dp(2), Color.WHITE) } },
            FrameLayout.LayoutParams(dp(13), dp(13), Gravity.BOTTOM or Gravity.END))
        r.addView(wrap)
        val c = vbox().apply { setPadding(dp(12), 0, dp(6), 0) }
        c.addView(txt(e.optString("emp_name"), 14f, C.TEXT, BOLD, 1))
        val bat = e.optInt("battery_pct", -1)
        c.addView(txt(listOf(e.optString("location_zone"), if (bat >= 0) "Battery $bat%" else "").filter { it.isNotBlank() }.joinToString("  •  "),
            11f, C.MUTED, REGULAR, 1).apply { setPadding(0, dp(3), 0, 0) })
        r.addView(c, lpWeight(this))
        r.addView(vbox().apply {
            gravity = Gravity.END
            addView(pill("${e.optInt("lead_count")} leads", C.NAVY, Color.parseColor("#EEF0F5")))
            addView(txt(e.optString("last_seen_ist"), 10f, C.HINT, MEDIUM).apply { setPadding(0, dp(4), 0, 0); gravity = Gravity.END })
        })
        r.setOnClickListener { startActivity(Intent(this, LiveMapActivity::class.java).putExtra("emp_id", e.optInt("id"))) }
        return r
    }

    // ---------------- Shared pieces ----------------

    private data class Tile(val label: String, val value: Int, val bg: Int, val iconRes: Int, val filter: String)

    private fun bento(tiles: List<Tile>): LinearLayout {
        val grid = vbox()
        tiles.chunked(2).forEachIndexed { rowIdx, pair ->
            val row = hbox()
            pair.forEachIndexed { i, t ->
                val c = vbox().apply {
                    background = roundBg(t.bg, 24)
                    setPadding(dp(16), dp(14), dp(16), dp(16))
                    isClickable = true
                    setOnClickListener { leadFilter = t.filter; showTab(RsbNav.LEADS) }
                }
                c.addView(hbox().apply {
                    addView(txt(t.label, 12f, C.NAVY, BOLD, 1), lpWeight(this@DashboardActivity))
                    addView(circleBtn(t.iconRes, Color.WHITE, C.NAVY, 30, 16))
                })
                c.addView(txt(t.value.toString(), 28f, C.NAVY, BOLD).apply { setPadding(0, dp(10), 0, 0) })
                row.addView(c, lpWeight(this, 1f, if (i == 0) 10 else 0))
            }
            grid.addView(row, lpMW(if (rowIdx > 0) 10 else 0, 0, this))
        }
        return grid
    }

    private fun sectionTitle(t: String, action: String = "", onAction: (() -> Unit)? = null): LinearLayout = hbox().apply {
        setPadding(dp(4), 0, dp(4), 0)
        addView(txt(t, 16f, C.TEXT, BOLD), lpWeight(this@DashboardActivity))
        if (action.isNotEmpty()) addView(txt(action, 12f, C.BLUE, BOLD).apply {
            setPadding(dp(8), dp(4), 0, dp(4))
            setOnClickListener { onAction?.invoke() }
        })
    }

    private fun emptyCard(iconRes: Int, t: String, s: String): LinearLayout = card(22).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(circleBtn(iconRes, C.BG, C.MUTED, 52, 24))
        addView(txt(t, 15f, C.TEXT, BOLD).apply { setPadding(0, dp(12), 0, dp(4)); gravity = Gravity.CENTER })
        addView(txt(s, 12f, C.MUTED, REGULAR).apply { gravity = Gravity.CENTER })
    }

    private fun photoView(name: String, url: String, size: Int): View {
        val fl = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)) }
        fl.addView(avatar(name, size, size / 3), FrameLayout.LayoutParams(dp(size), dp(size)))
        if (url.startsWith("http")) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = roundBg(Color.TRANSPARENT, size / 3)
                clipToOutline = true
            }
            fl.addView(iv, FrameLayout.LayoutParams(dp(size), dp(size)))
            Photos.load(lifecycleScope, url, iv)
        }
        return fl
    }

    private fun leadCard(l: JSONObject, highlight: Boolean = false): LinearLayout {
        val c = card(14, Color.WHITE, 24).apply { isClickable = true }
        if (highlight) c.background = roundBg(Color.WHITE, 24, C.GOLD, 2)
        val top = hbox()
        val name = l.optString("client_name", "Buyer").replace(" (Duplicate / Already Enquired)", "")
        top.addView(avatar(name, 46, 16))
        val mid = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
        mid.addView(txt(name, 15f, C.TEXT, BOLD, 1))
        mid.addView(txt(l.optString("masked_phone"), 12f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
        top.addView(mid, lpWeight(this))
        top.addView(circleBtn(R.drawable.ic_call, C.GOLD, C.NAVY, 42, 20, "Call").apply {
            setOnClickListener { openLead(l, autoCall = true) }
        })
        c.addView(top)
        val tags = hbox().apply { setPadding(0, dp(12), 0, 0) }
        val st = cleanStatus(l.optString("status"))
        val sc = statusColors(st)
        tags.addView(pill(st, sc.first, sc.second))
        tags.addView(spacer(6, 1))
        val pc = prioColors(l.optString("priority"))
        tags.addView(pill(l.optString("priority"), pc.first, pc.second))
        if (l.optBoolean("is_duplicate")) { tags.addView(spacer(6, 1)); tags.addView(pill("Repeat enquiry", C.RED, C.RED_BG)) }
        if (l.has("is_form_lead") && !l.optBoolean("is_form_lead")) { tags.addView(spacer(6, 1)); tags.addView(pill("Other enquiry", C.BLUE, C.BLUE_BG)) }
        c.addView(hScroll(tags))
        val info = listOf(l.optString("project_name"), l.optString("bhk"), l.optString("budget")).filter { it.isNotBlank() }.joinToString("  •  ")
        c.addView(txt(info, 12f, C.MUTED, REGULAR, 1).apply { setPadding(dp(2), dp(10), 0, 0) })
        val f = l.optString("followup_date")
        val bottom = mutableListOf<String>()
        if (f.isNotEmpty()) bottom.add("Follow-up: " + niceDate(f) + (if (l.optString("followup_time").isNotEmpty()) ", " + l.optString("followup_time") else ""))
        if (session.isAdmin()) bottom.add("Owner: " + l.optString("owner_name"))
        if (bottom.isNotEmpty()) c.addView(txt(bottom.joinToString("   "), 11f, C.NAVY, MEDIUM, 1).apply { setPadding(dp(2), dp(6), 0, 0) })
        // When the lead came in, and when it was given to the employee (if later)
        val came = l.optString("created_ist")
        val given = l.optString("assigned_ist")
        if (came.isNotEmpty()) c.addView(txt("Lead came: $came", 11f, C.MUTED, MEDIUM, 1).apply { setPadding(dp(2), dp(6), 0, 0) })
        if (l.optString("handover_label").isNotEmpty()) c.addView(txt(l.optString("handover_label"), 11f, C.BLUE, BOLD, 1).apply { setPadding(dp(2), dp(2), 0, 0) }) // [v10.20] site visit handover
        if (given.isNotEmpty()) {
            val by = l.optString("assigned_by")
            c.addView(txt((if (session.isAdmin()) "Assigned: " else "Given to you: ") + given + (if (by.isNotEmpty()) " · by $by" else ""), 11f, C.NAVY, BOLD, 1).apply { setPadding(dp(2), dp(2), 0, 0) })
        }
        c.setOnClickListener { openLead(l) }
        return c
    }

    private fun ymd(d: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d)

    private fun niceDate(s: String): String = try {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s)!!
        val tomorrow = ymd(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.time)
        when (s) { ymd(Date()) -> "Today"; tomorrow -> "Tomorrow"; else -> SimpleDateFormat("d MMM", Locale.US).format(d) }
    } catch (e: Exception) { s }

    private fun openLead(l: JSONObject, autoCall: Boolean = false) {
        startActivity(Intent(this, LeadDetailActivity::class.java)
            .putExtra("lead_json", l.toString())
            .putExtra("lead_id", l.optInt("id"))
            .putExtra("auto_call", autoCall))
    }

    // ---------------- Leads tab ----------------

    private var leadList: LinearLayout? = null

    private fun renderLeads() {
        val top = hbox()
        val search = hbox().apply {
            background = roundBg(Color.WHITE, 99)
            setPadding(dp(14), 0, dp(10), 0)
            minimumHeight = dp(48)
        }
        search.addView(icon(R.drawable.ic_search, C.MUTED, 20))
        val et = EditText(this).apply {
            hint = "Search name, project, last 3 digits"
            setHintTextColor(C.HINT); setTextColor(C.TEXT); textSize = 14f
            background = null; isSingleLine = true
            setPadding(dp(10), 0, 0, 0)
            setText(leadQuery)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { leadQuery = s.toString().trim(); renderLeadList() }
            })
        }
        search.addView(et, lpWeight(this))
        top.addView(search, lpWeight(this, 1f, 10))
        top.addView(circleBtn(R.drawable.ic_add, C.NAVY, Color.WHITE, 48, 22, "Add lead").apply { setOnClickListener { addLeadDialog() } })
        body.addView(top, lpMW(0, 12, this))

        // Stage tabs: Fresh + Ongoing + Not Interested = All (same rule as the website)
        if (leadFilter == "New") leadFilter = "Fresh"
        if (leadFilter == "Not interested") leadFilter = "Not Interested"
        val cnt = HashMap<String, Int>()
        for (i in 0 until leads.length()) { val k = leadStage(leads.getJSONObject(i)); cnt[k] = (cnt[k] ?: 0) + 1 }
        val tabs = hbox()
        listOf("Fresh", "Ongoing", "Not Interested", "All").forEach { k ->
            val n = if (k == "All") leads.length() else (cnt[k] ?: 0)
            val on = k == leadFilter
            tabs.addView(vbox().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(14), dp(8), dp(14), 0)
                isClickable = true
                setOnClickListener { leadFilter = k; render() }
                addView(txt("$k ($n)", 13f, if (on) C.NAVY else C.MUTED, if (on) BOLD else MEDIUM))
                addView(View(this@DashboardActivity).apply { setBackgroundColor(if (on) C.NAVY else Color.TRANSPARENT) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)).apply { topMargin = dp(8) })
            })
        }
        body.addView(hScroll(tabs), lpMW(0, 8, this))
        val chips = hbox()
        listOf("Due today", "Overdue", "Hot", "Site visit").forEach { f ->
            chips.addView(chip(f, f == leadFilter).apply { setOnClickListener { leadFilter = if (leadFilter == f) "All" else f; render() } })
            chips.addView(spacer(8, 1))
        }
        body.addView(hScroll(chips), lpMW(0, 12, this))
        val ll = vbox()
        leadList = ll
        body.addView(ll)
        renderLeadList()
    }

    // [v10.19] home tiles: Hot lead / Not interested / Fresh lead / Ongoing leads (same counts as the Leads tabs)
    private fun isHotLead(l: JSONObject): Boolean =
        (l.optString("priority").equals("Hot", true) || cleanStatus(l.optString("status")).lowercase().contains("hot")) && leadStage(l) != "Not Interested"

    private fun stageTiles(): List<Tile> {
        var hot = 0; var ni = 0; var fresh = 0; var ongoing = 0
        for (i in 0 until leads.length()) {
            val l = leads.getJSONObject(i)
            when (leadStage(l)) { "Fresh" -> fresh++; "Not Interested" -> ni++; else -> ongoing++ }
            if (isHotLead(l)) hot++
        }
        val sv = stats.optJSONObject("stage") // server counts every lead (the list here holds the newest 250)
        if (sv != null && sv.optInt("all") >= leads.length()) {
            hot = sv.optInt("hot"); ni = sv.optInt("not_interested"); fresh = sv.optInt("fresh"); ongoing = sv.optInt("ongoing")
        }
        return listOf(
            Tile("Hot lead", hot, C.PEACH, R.drawable.ic_flag, "Hot"),
            Tile("Not interested", ni, C.ROSE, R.drawable.ic_close, "Not Interested"),
            Tile("Fresh lead", fresh, C.SKY, R.drawable.ic_add, "Fresh"),
            Tile("Ongoing leads", ongoing, C.MINT, R.drawable.ic_calendar, "Ongoing")
        )
    }

    private fun leadStage(l: JSONObject): String {
        val st = cleanStatus(l.optString("status")).lowercase()
        if (st.isEmpty() || st == "new lead" || st == "new") return "Fresh"
        if (st.contains("not interested") || st.contains("lost") || st.contains("invalid") || st.contains("wrong number") || st.contains("junk")) return "Not Interested"
        return "Ongoing"
    }

    private fun renderLeadList() {
        val ll = leadList ?: return
        if (tab != RsbNav.LEADS) return
        ll.removeAllViews()
        val today = ymd(Date())
        val q = leadQuery.lowercase()
        var shown = 0
        for (i in 0 until leads.length()) {
            val l = leads.getJSONObject(i)
            val st = cleanStatus(l.optString("status")).lowercase()
            val f = l.optString("followup_date")
            val ok = when (leadFilter) {
                "Fresh", "Ongoing", "Not Interested" -> leadStage(l) == leadFilter
                "New" -> st.contains("new")
                "Due today" -> f == today
                "Overdue" -> f.isNotEmpty() && f < today && !st.contains("not interested") && !st.contains("booked")
                "Hot" -> isHotLead(l)
                "Site visit" -> st.contains("site visit")
                "Not interested" -> st.contains("not interested") || st.contains("lost")
                else -> true
            }
            if (!ok) continue
            if (q.isNotEmpty()) {
                val hay = (l.optString("client_name") + " " + l.optString("project_name") + " " + l.optString("last_3_digits") + " " +
                    l.optString("owner_name") + " " + l.optString("source")).lowercase()
                if (!hay.contains(q)) continue
            }
            ll.addView(leadCard(l), lpMW(0, 10, this))
            shown++
        }
        if (shown == 0) ll.addView(emptyCard(R.drawable.ic_search, "No leads here", "Try another filter or search."))
        else ll.addView(txt("$shown leads", 11f, C.HINT, MEDIUM).apply { gravity = Gravity.CENTER }, lpMW(4, 0, this))
    }

    private fun addLeadDialog() {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        fun field(h: String, type: Int): EditText = EditText(this).apply {
            hint = h; inputType = type; isSingleLine = true; textSize = 15f
            background = roundBg(C.BG, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val n = field("Client name", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        val p = field("Mobile number (10 digits)", InputType.TYPE_CLASS_PHONE)
        val pr = field("Project (e.g. Upper Kharadi)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        box.addView(n, lpMW(0, 10, this)); box.addView(p, lpMW(0, 10, this)); box.addView(pr, lpMW(0, 4, this))
        AlertDialog.Builder(this).setTitle("Add new lead").setView(box)
            .setPositiveButton("Save") { _, _ ->
                val digits = p.text.toString().filter { it.isDigit() }
                if (digits.length < 10) {
                    Toast.makeText(this, "Enter a 10 digit mobile number", Toast.LENGTH_SHORT).show()
                } else lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "add_lead")
                        .put("client_name", n.text.toString().trim().ifEmpty { "New Buyer" })
                        .put("phone", digits)
                        .put("project_name", pr.text.toString().trim().ifEmpty { "Upper Kharadi" }))
                    Toast.makeText(this@DashboardActivity, if (res.optString("status") == "success") "Lead added" else res.optString("message", "Could not add"), Toast.LENGTH_SHORT).show()
                    loadData()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ---------------- Calls tab ----------------

    private fun renderCalls() {
        val hero = card(18, C.NAVY, 26).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hero.addView(circleBtn(R.drawable.ic_call, C.GOLD, C.NAVY, 52, 24))
        hero.addView(vbox().apply {
            setPadding(dp(14), 0, 0, 0)
            addView(txt("Cloud calling", 16f, Color.WHITE, BOLD))
            addView(txt("Tap call on any lead. The office line rings you first, then connects the client. The client's number stays hidden.", 11f, Color.parseColor("#C9CEDD"), REGULAR).apply { setPadding(0, dp(4), 0, 0) })
        }, lpWeight(this))
        body.addView(hero, lpMW(0, 14, this))

        body.addView(pillBtn("Call a lead", C.GOLD, C.NAVY, R.drawable.ic_call, 50).apply {
            setOnClickListener { showTab(RsbNav.LEADS) }
        }, lpMW(0, 16, this))

        body.addView(sectionTitle("Recent calls", "Refresh") { loadCalls() }, lpMW(4, 8, this))
        if (calls.length() == 0) {
            body.addView(emptyCard(R.drawable.ic_call, "No calls yet", "Your calls will show here."))
            return
        }
        val list = card(6, Color.WHITE, 26)
        for (i in 0 until calls.length()) {
            val c = calls.getJSONObject(i)
            val mode = c.optString("call_mode").uppercase()
            val incoming = mode.contains("IN") && !mode.contains("OUT")
            val status = c.optString("call_status")
            val s = status.lowercase()
            val missed = s.contains("miss") || s.contains("fail") || s.contains("no answer") || s.contains("busy") || s.contains("cancel")
            val r = hbox().apply { setPadding(dp(10), dp(10), dp(10), dp(10)); isClickable = true }
            r.addView(circleBtn(R.drawable.ic_call, if (missed) C.RED_BG else if (incoming) C.GREEN_BG else C.BLUE_BG,
                if (missed) C.RED else if (incoming) C.GREEN else C.BLUE, 42, 18))
            val m = vbox().apply { setPadding(dp(12), 0, dp(6), 0) }
            m.addView(txt(c.optString("client_name").ifEmpty { "Client" }, 14f, C.TEXT, BOLD, 1))
            m.addView(txt((if (incoming) "Incoming" else "Outgoing") + "  •  " + status.ifEmpty { "-" } + "  •  " + c.optString("duration_fmt"),
                11f, C.MUTED, REGULAR, 1).apply { setPadding(0, dp(3), 0, 0) })
            r.addView(m, lpWeight(this))
            r.addView(txt(c.optString("time_ist"), 11f, C.HINT, MEDIUM))
            val lid = c.optInt("lead_id", 0)
            if (lid > 0) r.setOnClickListener { startActivity(Intent(this, LeadDetailActivity::class.java).putExtra("lead_id", lid)) }
            list.addView(r)
        }
        body.addView(list)
    }

    // ---------------- Side menu ----------------

    private val drawerRows = mutableMapOf<String, LinearLayout>()
    private var drawerPhotoBox: FrameLayout? = null

    private fun buildDrawer(): View {
        val panel = vbox().apply { setBackgroundColor(C.NAVY); isClickable = true }
        val sc = ScrollView(this).apply { isFillViewport = true }
        val col = vbox().apply { setPadding(dp(18), dp(24), dp(18), dp(18)) }

        col.addView(hbox().apply {
            addView(logoView(50, 14))
            addView(vbox().apply {
                setPadding(dp(12), 0, 0, 0)
                addView(txt("RSB Real Estate", 15f, Color.WHITE, BOLD))
                addView(txt("Buyers  •  Tele-CRM", 11f, Color.parseColor("#AEB5CC"), MEDIUM).apply { setPadding(0, dp(3), 0, 0) })
            })
        })

        val prof = hbox().apply {
            background = roundBg(C.NAVY_2, 22)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val pb = FrameLayout(this)
        drawerPhotoBox = pb
        prof.addView(pb)
        prof.addView(vbox().apply {
            setPadding(dp(12), 0, 0, 0)
            addView(txt(session.getEmpName(), 14f, Color.WHITE, BOLD, 1))
            addView(txt(session.getEmpRole(), 11f, Color.parseColor("#AEB5CC"), MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
            if (!session.isAdmin()) addView(txt("Change photo", 11f, C.GOLD, BOLD).apply {
                setPadding(0, dp(6), 0, 0)
                setOnClickListener { pickPhoto.launch("image/*") }
            })
        }, lpWeight(this))
        col.addView(prof, lpMW(20, 10, this))
        refreshDrawerProfile()

        fun group(t: String) = col.addView(txt(t.uppercase(), 10f, Color.parseColor("#7F88A6"), BOLD).apply {
            letterSpacing = 0.08f
            setPadding(dp(8), dp(14), 0, dp(6))
        })
        fun item(key: String, res: Int, label: String, sub: String = "", action: () -> Unit) {
            val r = hbox().apply {
                setPadding(dp(10), dp(9), dp(10), dp(9))
                isClickable = true
                setOnClickListener { drawer.closeDrawer(GravityCompat.START); action() }
            }
            r.addView(circleBtn(res, C.NAVY_3, Color.WHITE, 38, 18))
            r.addView(vbox().apply {
                setPadding(dp(12), 0, 0, 0)
                addView(txt(label, 14f, Color.WHITE, BOLD, 1))
                if (sub.isNotEmpty()) addView(txt(sub, 11f, Color.parseColor("#9AA2BC"), REGULAR, 1).apply { setPadding(0, dp(2), 0, 0) })
            }, lpWeight(this))
            r.addView(icon(R.drawable.ic_chevron, Color.parseColor("#59628A"), 16))
            col.addView(r, lpMW(0, 2, this))
            if (key.isNotEmpty()) drawerRows[key] = r
        }

        group("Work")
        item(RsbNav.HOME, R.drawable.ic_home, "Home") { showTab(RsbNav.HOME) }
        item(RsbNav.LEADS, R.drawable.ic_group, if (session.isAdmin()) "All leads" else "My leads") { showTab(RsbNav.LEADS) }
        item(RsbNav.CALLS, R.drawable.ic_call, "Calls") { showTab(RsbNav.CALLS) }
        item("", R.drawable.ic_add, "Add a lead") { showTab(RsbNav.LEADS); addLeadDialog() }
        item("", R.drawable.ic_history, "Daily work report", if (session.isAdmin()) "Employee-wise, any date" else "Calls, visits, follow-ups") {
            startActivity(Intent(this, DailyReportActivity::class.java))
        }
        if (session.isAdmin()) {
            item("", R.drawable.ic_flag, "HR panel", "Performance, leave, warnings, targets") { startActivity(Intent(this, HrActivity::class.java)) }
        } else {
            item("", R.drawable.ic_flag, "Goals, leave & awards", "Targets, ask for leave, HR notes") { startActivity(Intent(this, MyHrActivity::class.java)) }
            item("", R.drawable.ic_camera, "Check out (photo)", "End your day before going home") { startActivity(Intent(this, CheckInActivity::class.java).putExtra("kind", "OUT")) }
            // [v10.17] own calls with recordings, and site visits (complete with a photo at the site)
            item("", R.drawable.ic_call, "My calls & recordings", "Listen to your own calls") {
                startActivity(Intent(this, HrWebActivity::class.java).putExtra("path", "rsb_my_calls.php").putExtra("title", "My calls"))
            }
            item("", R.drawable.ic_place, "Site visits", "Scheduled and completed") {
                startActivity(Intent(this, HrWebActivity::class.java).putExtra("path", "rsb_visit_complete.php").putExtra("title", "Site visits"))
            }
        }
        group("Messages")
        item("", R.drawable.ic_mic, "Hey Isha", "Your voice assistant") { startActivity(Intent(this, IshaActivity::class.java)) }
        item("", R.drawable.ic_bell, "Notifications", "All alerts, newest first") { RsbNav.go(this, RsbNav.ALERTS) }
        item("", R.drawable.ic_chat, "WhatsApp chats", "Clients you chatted with") { RsbNav.go(this, RsbNav.CHATS) }
        item("", R.drawable.ic_group, "Team chat", "Groups and colleagues") { startActivity(Intent(this, TeamChatActivity::class.java)) }
        if (session.isAdmin()) {
            group("Team")
            item("", R.drawable.ic_place, "Live team map", "Where everyone is now") { RsbNav.go(this, RsbNav.MAP) }
            fun web(res: Int, label: String, sub: String, path: String) = item("", res, label, sub) {
                startActivity(Intent(this, AdminWebActivity::class.java).putExtra("path", path).putExtra("title", label))
            }
            group("Admin panel")
            web(R.drawable.ic_settings, "Full admin panel", "Everything from the website", "admin_dashboard.php")
            web(R.drawable.ic_group, "Assign leads", "Filter, bulk assign, other enquiries", "admin_dashboard.php?tab=crm_leads")
            web(R.drawable.ic_person, "Employees", "Add staff, roles, cloud numbers", "admin_dashboard.php?tab=manage_employees")
            web(R.drawable.ic_place, "Live location report", "Office in/out, distance", "admin_dashboard.php?tab=employee_tracking")
            web(R.drawable.ic_call, "Cloud calling setup", "Smartflo number for each employee", "api_click_to_call.php?action=smartflo_setup")
            web(R.drawable.ic_home, "Home loan leads", "Loan applications", "admin_dashboard.php?tab=loan_leads")
            web(R.drawable.ic_flag, "Facebook ads report", "Campaigns, ad sets, ads", "admin_dashboard.php?tab=meta_ads_report")
            web(R.drawable.ic_calendar, "Projects", "All projects and brochures", "admin_dashboard.php?tab=view_projects")
            web(R.drawable.ic_send, "Landing pages", "Website lead pages", "admin_dashboard.php?tab=landing_pages")
        } else {
            group("Phone")
            item("", R.drawable.ic_shield, "Phone setup", "Location, battery, alerts") {
                startActivity(Intent(this, PermissionGateActivity::class.java))
            }
        }
        group("Account")
        item("", R.drawable.ic_shield, "Change password", "Set your own secret password") {
            startActivity(Intent(this, PasswordActivity::class.java))
        }
        if (session.isAdmin()) {
            item("", R.drawable.ic_person, "Password requests", "Staff who forgot the password") {
                startActivity(Intent(this, PasswordActivity::class.java).putExtra("mode", "requests"))
            }
        }
        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        col.addView(pillBtn("Sign out", C.NAVY_3, Color.WHITE, R.drawable.ic_logout, 50).apply {
            setOnClickListener { confirmLogout() }
        }, lpMW(18, 6, this))
        col.addView(txt("Version " + appVersion(), 10f, Color.parseColor("#7F88A6"), MEDIUM).apply { gravity = Gravity.CENTER }, lpMW(6, 0, this))

        sc.addView(col)
        panel.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        refreshDrawerSelection()
        return panel
    }

    private fun appVersion(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    private fun refreshDrawerSelection() {
        drawerRows.forEach { (k, v) -> v.background = if (k == tab) roundBg(C.NAVY_2, 18) else null }
    }

    private fun refreshDrawerProfile() {
        val pb = drawerPhotoBox ?: return
        pb.removeAllViews()
        pb.addView(photoView(session.getEmpName(), session.getPhotoUrl(), 48))
    }

    private fun confirmLogout() {
        val msg = if (session.isAdmin()) "Sign out from this phone?"
                  else "Signing out stops your live location for the office. Sign out only when your shift is over."
        AlertDialog.Builder(this).setTitle("Sign out?").setMessage(msg)
            .setPositiveButton("Sign out") { _, _ ->
                lifecycleScope.launch {
                    ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "logout"))
                    Background.stopAll(this@DashboardActivity)
                    session.logout()
                    goLogin()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun goLogin() {
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun uploadPhoto(uri: Uri) {
        lifecycleScope.launch {
            val b64 = withContext(Dispatchers.IO) {
                try {
                    val src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    if (src == null) "" else {
                        val side = minOf(src.width, src.height)
                        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
                        val scaled = Bitmap.createScaledBitmap(sq, 360, 360, true)
                        val out = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    }
                } catch (e: Exception) { "" }
            }
            if (b64.isEmpty()) { Toast.makeText(this@DashboardActivity, "Could not read the photo", Toast.LENGTH_SHORT).show(); return@launch }
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "upload_photo_b64").put("image_b64", b64))
            if (res.optString("status") == "success") {
                session.updatePhotoUrl(res.optString("photo_url"))
                refreshDrawerProfile()
                render()
                Toast.makeText(this@DashboardActivity, "Photo updated", Toast.LENGTH_SHORT).show()
            } else Toast.makeText(this@DashboardActivity, res.optString("message", "Upload failed"), Toast.LENGTH_SHORT).show()
        }
    }
}
