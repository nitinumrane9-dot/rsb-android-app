package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Daily work report: calls, talk time, WhatsApp, follow-ups, site visits, bookings.
 * Employee sees only own work. Admin sees the whole team employee-wise and can open one employee.
 * Any date or date range (Today / Yesterday / This week / This month / pick dates).
 */
class DailyReportActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private lateinit var subTitle: TextView
    private val ymd = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private var from = ""
    private var to = ""
    private var quick = "today"
    private var empPick = 0
    private var empPickName = "Whole team"
    private var allEmps = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        empPick = intent.getIntExtra("emp_id", 0)
        empPickName = intent.getStringExtra("emp_name") ?: (if (empPick > 0) "Employee" else "Whole team")
        setQuick("today")

        val root = vbox().apply { setBackgroundColor(C.BG) }
        val bar = RsbNav.topBar(this, "Daily work report", " ")
        subTitle = ((bar.getChildAt(1) as LinearLayout).getChildAt(1) as TextView)
        root.addView(bar)
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(14), dp(2), dp(14), dp(40)) }
        sc.addView(body)
        root.addView(sc, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        load()
    }

    private fun setQuick(q: String) {
        quick = q
        val c = Calendar.getInstance()
        val today = ymd.format(c.time)
        when (q) {
            "yesterday" -> { c.add(Calendar.DAY_OF_YEAR, -1); from = ymd.format(c.time); to = from }
            "week" -> { c.firstDayOfWeek = Calendar.MONDAY; c.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); if (c.time.after(Calendar.getInstance().time)) c.add(Calendar.DAY_OF_YEAR, -7); from = ymd.format(c.time); to = today }
            "month" -> { c.set(Calendar.DAY_OF_MONTH, 1); from = ymd.format(c.time); to = today }
            else -> { from = today; to = today }
        }
    }

    private fun load() {
        body.removeAllViews()
        body.addView(filters())
        body.addView(txt("Loading...", 13f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(30), 0, 0) }, lpMW(ctx = this))
        lifecycleScope.launch {
            val req = JSONObject().put("sub", "daily_report").put("from", from).put("to", to)
            if (session.isAdmin()) req.put("report_emp_id", empPick)
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
            body.removeAllViews()
            body.addView(filters())
            if (res.optString("status") != "success") {
                body.addView(txt(res.optString("message", "Could not load the report"), 13f, C.RED, MEDIUM).apply { setPadding(dp(4), dp(20), 0, 0) })
                return@launch
            }
            if (session.isAdmin()) allEmps = res.optJSONArray("all_employees") ?: JSONArray()
            val who = if (session.isAdmin()) empPickName else "My work"
            subTitle.text = who + " • " + res.optString("label")
            render(res)
        }
    }

    // ------------------------------------------------------------------ filters
    private fun filters(): View {
        val wrap = vbox()
        val row = hbox()
        fun q(key: String, label: String) {
            row.addView(chip(label, quick == key).apply {
                setOnClickListener { setQuick(key); load() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        }
        q("today", "Today"); q("yesterday", "Yesterday"); q("week", "This week"); q("month", "This month")
        row.addView(chip(if (quick == "custom") "$from → $to" else "Pick dates", quick == "custom").apply {
            setOnClickListener { pickDates() }
        })
        wrap.addView(hScroll(row), lpMW(0, 8, this))
        if (session.isAdmin()) {
            wrap.addView(pillBtn("Employee: $empPickName", Color.WHITE, C.NAVY, R.drawable.ic_person, 44).apply {
                setOnClickListener { pickEmployee() }
            }, lpMW(0, 10, this))
        }
        return wrap
    }

    private fun pickDates() {
        val c = Calendar.getInstance()
        try { c.time = ymd.parse(from) ?: c.time } catch (e: Exception) { }
        DatePickerDialog(this, { _, y, m, d ->
            val f = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
            val c2 = Calendar.getInstance()
            DatePickerDialog(this, { _, y2, m2, d2 ->
                val t = String.format(Locale.US, "%04d-%02d-%02d", y2, m2 + 1, d2)
                from = if (f <= t) f else t; to = if (f <= t) t else f
                quick = "custom"; load()
            }, c2.get(Calendar.YEAR), c2.get(Calendar.MONTH), c2.get(Calendar.DAY_OF_MONTH)).apply { setTitle("To date") }.show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply { setTitle("From date") }.show()
    }

    private fun pickEmployee() {
        val names = ArrayList<String>(); val ids = ArrayList<Int>()
        names.add("Whole team (employee-wise)"); ids.add(0)
        for (i in 0 until allEmps.length()) { val e = allEmps.getJSONObject(i); names.add(e.optString("emp_name")); ids.add(e.optInt("id")) }
        AlertDialog.Builder(this).setTitle("Report of")
            .setItems(names.toTypedArray()) { _, w ->
                empPick = ids[w]; empPickName = if (w == 0) "Whole team" else names[w]; load()
            }.show()
    }

    // ------------------------------------------------------------------ report
    private fun render(r: JSONObject) {
        val t = r.optJSONObject("totals") ?: JSONObject()
        val tiles = listOf(
            Triple("Calls", t.optInt("calls").toString(), C.SKY),
            Triple("Connected", t.optInt("connected").toString(), C.MINT),
            Triple("Talk time", t.optString("talk_time", "0m"), C.LILAC),
            Triple("WhatsApp sent", t.optInt("wa_sent").toString(), C.WA_BG),
            Triple("Follow-ups due", t.optInt("followups_due").toString(), C.BUTTER),
            Triple("Follow-ups done", t.optInt("followups_done").toString(), C.MINT),
            Triple("Overdue now", t.optInt("overdue").toString(), C.ROSE),
            Triple("Visits scheduled", t.optInt("visits_scheduled").toString(), C.LILAC),
            Triple("Visits lined up", t.optInt("visits_lineup").toString(), C.SKY),
            Triple("Visits done", t.optInt("visits_done").toString(), C.PEACH),
            Triple("Bookings", t.optInt("bookings").toString(), C.BUTTER),
            Triple("Leads worked", t.optInt("leads_worked").toString(), Color.WHITE),
        )
        var line: LinearLayout? = null
        tiles.forEachIndexed { i, (label, value, bg) ->
            if (i % 2 == 0) { line = hbox(); body.addView(line, lpMW(0, 10, this)) }
            val c = card(14, bg, 22)
            c.addView(txt(label, 12f, C.MUTED, BOLD, 1))
            c.addView(txt(value, 24f, C.TEXT, BOLD, 1).apply { setPadding(0, dp(6), 0, 0) })
            line?.addView(c, lpWeight(this, 1f, if (i % 2 == 0) 10 else 0))
        }

        // Call target
        val target = r.optInt("call_target", 0)
        val calls = t.optInt("calls")
        val tc = card(16)
        val th = hbox()
        th.addView(txt("Call target", 15f, C.TEXT, BOLD), lpWeight(this))
        th.addView(txt("$calls / $target", 16f, C.TEXT, BOLD))
        tc.addView(th)
        val track = FrameLayout(this).apply { background = roundBg(C.LINE, 99) }
        val pct = if (target > 0) (calls * 100 / target).coerceIn(0, 100) else 0
        val fill = View(this).apply { background = roundBg(C.BLUE, 99) }
        track.addView(fill, FrameLayout.LayoutParams(0, dp(10)))
        track.post { fill.layoutParams = FrameLayout.LayoutParams(track.width * pct / 100, dp(10)); fill.requestLayout() }
        tc.addView(track, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)).apply { topMargin = dp(10) })
        tc.addView(txt("Target: " + r.optInt("call_target_per_day") + " calls per employee per day", 11f, C.MUTED, REGULAR).apply { setPadding(0, dp(8), 0, 0) })
        body.addView(tc, lpMW(4, 10, this))

        // Calls by hour (one day)
        val hours = r.optJSONArray("calls_by_hour")
        if (hours != null && hours.length() > 0) {
            var mx = 1
            for (i in 0 until hours.length()) mx = maxOf(mx, hours.getJSONObject(i).optInt("calls"))
            val hc = card(16)
            hc.addView(txt("Calls by hour", 15f, C.TEXT, BOLD))
            val bars = hbox().apply { gravity = Gravity.BOTTOM }
            for (i in 0 until hours.length()) {
                val h = hours.getJSONObject(i)
                val n = h.optInt("calls")
                val colm = vbox().apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
                colm.addView(txt(if (n > 0) n.toString() else "", 9f, C.MUTED, BOLD).apply { gravity = Gravity.CENTER })
                colm.addView(View(this).apply { background = roundBg(if (n > 0) C.BLUE else C.LINE, 4) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(dp(3), dp(90) * n / mx)).apply { leftMargin = dp(2); rightMargin = dp(2) })
                colm.addView(txt(h.optString("label").replace(" ", ""), 8f, C.HINT, MEDIUM, 1).apply { gravity = Gravity.CENTER })
                bars.addView(colm, LinearLayout.LayoutParams(0, dp(120), 1f))
            }
            hc.addView(bars, lpMW(10, 0, this))
            body.addView(hc, lpMW(0, 10, this))
        }

        val emps = r.optJSONArray("employees") ?: JSONArray()
        if (session.isAdmin() && empPick == 0) {
            body.addView(txt("Employee-wise  •  tap a name", 15f, C.TEXT, BOLD).apply { setPadding(dp(4), dp(8), 0, dp(8)) })
            for (i in 0 until emps.length()) body.addView(empRow(emps.getJSONObject(i)), lpMW(0, 8, this))
        } else {
            list("Follow-ups", r.optJSONArray("followups"), "No follow-ups for these dates.")
            list("Site visits lined up", r.optJSONArray("visits"), "No site visits lined up.")
            list("Overdue follow-ups", r.optJSONArray("overdue_list"), "Nothing overdue. Great!")
            list("Bookings", r.optJSONArray("bookings_list"), "No bookings in these dates.")
        }
        body.addView(txt("Calls and talk time = calls made through the CRM office line. Visits and bookings = lead status set on these dates.", 10f, C.HINT, REGULAR).apply {
            setPadding(dp(4), dp(14), dp(4), 0)
        })
    }

    private fun empRow(e: JSONObject): LinearLayout {
        val c = card(14, Color.WHITE, 22)
        val top = hbox()
        top.addView(avatar(e.optString("emp_name"), 40, 14))
        top.addView(vbox().apply {
            setPadding(dp(12), 0, 0, 0)
            addView(txt(e.optString("emp_name"), 15f, C.TEXT, BOLD, 1))
            addView(txt(e.optString("emp_role"), 11f, C.MUTED, MEDIUM, 1))
        }, lpWeight(this))
        top.addView(icon(R.drawable.ic_chevron, C.HINT, 16))
        c.addView(top)
        val stats = hbox()
        fun s(label: String, v: String, col: Int = C.TEXT) {
            stats.addView(vbox().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(txt(v, 15f, col, BOLD, 1).apply { gravity = Gravity.CENTER })
                addView(txt(label, 9f, C.MUTED, MEDIUM, 1).apply { gravity = Gravity.CENTER })
            }, lpWeight(this))
        }
        s("Calls", e.optInt("calls").toString())
        s("Talk", e.optString("talk_time"))
        s("F-ups", e.optInt("followups_due").toString())
        s("Visits", e.optInt("visits_scheduled").toString() + "/" + e.optInt("visits_lineup"))
        s("Booked", e.optInt("bookings").toString(), C.GREEN)
        s("Overdue", e.optInt("overdue").toString(), if (e.optInt("overdue") > 0) C.RED else C.TEXT)
        c.addView(stats, lpMW(12, 0, this))
        c.setOnClickListener {
            startActivity(Intent(this, DailyReportActivity::class.java).putExtra("emp_id", e.optInt("emp_id")).putExtra("emp_name", e.optString("emp_name")))
        }
        return c
    }

    private fun list(title: String, arr: JSONArray?, empty: String) {
        val a = arr ?: JSONArray()
        body.addView(txt("$title (" + a.length() + ")", 15f, C.TEXT, BOLD).apply { setPadding(dp(4), dp(12), 0, dp(8)) })
        if (a.length() == 0) {
            body.addView(card(14).apply { addView(txt(empty, 12f, C.MUTED, MEDIUM)) }, lpMW(0, 4, this))
            return
        }
        val c = card(6)
        for (i in 0 until a.length()) {
            val item = a.getJSONObject(i)
            val row = hbox().apply { setPadding(dp(10), dp(10), dp(10), dp(10)) }
            row.addView(avatar(item.optString("client_name"), 38, 13))
            row.addView(vbox().apply {
                setPadding(dp(10), 0, dp(6), 0)
                addView(txt(item.optString("client_name") + "  " + item.optString("masked_phone"), 13f, C.TEXT, BOLD, 1))
                val sub = listOf(item.optString("project_name"), cleanStatus(item.optString("lead_status")),
                    if (session.isAdmin()) item.optString("owner") else "").filter { s -> s.isNotEmpty() }.joinToString(" • ")
                addView(txt(sub, 11f, C.MUTED, REGULAR, 1))
            }, lpWeight(this))
            row.addView(txt(item.optString("when"), 11f, C.NAVY, BOLD, 2).apply { gravity = Gravity.END })
            val lid = item.optInt("lead_id")
            if (lid > 0) row.setOnClickListener { startActivity(Intent(this, LeadDetailActivity::class.java).putExtra("lead_id", lid)) }
            c.addView(row)
            if (i < a.length() - 1) c.addView(View(this).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
        }
        body.addView(c, lpMW(0, 4, this))
    }
}
