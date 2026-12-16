package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Employee: my targets (today / this month), my score, leave requests, warnings & appreciation from HR,
 * Employee of the Week / Month / Year.
 */
class MyHrActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private var data = JSONObject()
    private var coach: JSONObject? = null
    private var my2 = JSONObject()
    private var board = JSONObject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        val root = vbox().apply { setBackgroundColor(C.BG) }
        root.addView(RsbNav.topBar(this, "Goals, leave & awards", session.getEmpName()))
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(14), dp(2), dp(14), dp(40)) }
        sc.addView(body)
        root.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) load()
    }

    private fun load() {
        if (data.length() == 0) {
            body.removeAllViews()
            body.addView(txt("Loading...", 13f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0) }, lpMW(ctx = this))
        }
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_my"))
            if (res.optString("status") != "success") {
                body.removeAllViews()
                body.addView(txt(res.optString("message", "Could not load. Please check the internet."), 13f, C.RED, MEDIUM).apply { setPadding(dp(4), dp(20), 0, 0) })
                return@launch
            }
            data = res
            coach = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_coach")).takeIf { it.optString("status") == "success" }
            my2 = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_my2")).takeIf { it.optString("status") == "success" } ?: JSONObject()
            board = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_board")).takeIf { it.optString("status") == "success" } ?: JSONObject()
            render()
        }
    }

    private fun render() {
        body.removeAllViews()
        val notes = data.optJSONArray("notes") ?: JSONArray()
        coach?.let { body.addView(HrCoach.card(this, it, false), lpMW(0, 10, this)) }
        reviewsToSign()

        // Unread warnings first: must be acknowledged
        for (i in 0 until notes.length()) {
            val n = notes.getJSONObject(i)
            if (n.optString("kind") != "WARNING" || n.optBoolean("acknowledged")) continue
            val c = card(16, C.RED_BG, 22)
            c.addView(txt("⚠️ " + n.optString("level") + " warning from HR", 15f, C.RED, BOLD))
            c.addView(txt(n.optString("category"), 12f, C.RED, MEDIUM).apply { setPadding(0, dp(2), 0, dp(6)) })
            c.addView(txt(n.optString("message"), 13f, C.TEXT, REGULAR))
            c.addView(txt(n.optString("issued_by") + "  •  " + n.optString("issued_at"), 11f, C.MUTED, REGULAR).apply { setPadding(0, dp(6), 0, dp(10)) })
            c.addView(pillBtn("I have read it", C.RED, Color.WHITE, R.drawable.ic_check, 44).apply {
                setOnClickListener { post(JSONObject().put("sub", "note_ack").put("note_id", n.optInt("id"))) }
            })
            body.addView(c, lpMW(0, 10, this))
        }

        HrUi.awards(this, body, data.optJSONArray("awards"))

        // Targets
        val pr = data.optJSONObject("progress") ?: JSONObject()
        val tc = card(16)
        tc.addView(txt("🎯 Today's targets", 15f, C.TEXT, BOLD).apply { setPadding(0, 0, 0, dp(10)) })
        bars(tc, pr.optJSONArray("daily"))
        tc.addView(txt("📅 " + pr.optString("month_label") + " targets", 15f, C.TEXT, BOLD).apply { setPadding(0, dp(6), 0, dp(10)) })
        bars(tc, pr.optJSONArray("monthly"))
        val g = pr.optJSONObject("goals") ?: JSONObject()
        tc.addView(txt(if (g.optBoolean("is_default")) "Company default targets" else "Set by " + g.optString("updated_by") + " on " + g.optString("updated_at"), 11f, C.HINT, REGULAR))
        body.addView(tc, lpMW(0, 10, this))

        // Score
        val sc = data.optJSONObject("score")
        if (sc != null) {
            body.addView(HrUi.sectionTitle(this, "⭐ My score this month  •  rank #" + sc.optInt("rank")))
            body.addView(HrUi.perfCard(this, sc.put("rank", 0), false), lpMW(0, 4, this))
        }

        // Leave
        val bal = data.optJSONObject("leave_balance") ?: JSONObject()
        body.addView(HrUi.sectionTitle(this, "🌴 Leave"))
        val lc = card(16)
        lc.addView(txt("Used this year: " + bal.optString("used") + " of " + bal.optInt("per_year") + "   •   Left: " + bal.optString("left"), 13f, C.TEXT, MEDIUM))
        lc.addView(pillBtn("Ask for leave", C.NAVY, Color.WHITE, R.drawable.ic_calendar, 46).apply {
            setOnClickListener { leaveDialog() }
        }, lpMW(12, 0, this))
        body.addView(lc, lpMW(0, 8, this))
        val leaves = data.optJSONArray("leaves") ?: JSONArray()
        for (i in 0 until leaves.length()) body.addView(leaveRow(leaves.getJSONObject(i)), lpMW(0, 8, this))

        extraSections()

        // Notes history
        body.addView(HrUi.sectionTitle(this, "Warnings & appreciation"))
        if (notes.length() == 0) body.addView(HrUi.emptyCard(this, "Nothing here. Keep it up! 👍"))
        for (i in 0 until notes.length()) {
            val n = notes.getJSONObject(i)
            val warn = n.optString("kind") == "WARNING"
            val c = card(14, Color.WHITE, 20)
            c.addView(txt((if (warn) "⚠️ " + n.optString("level") + " warning" else "👏 Appreciation") + "  •  " + n.optString("category"), 13f, if (warn) C.RED else C.GREEN, BOLD))
            c.addView(txt(n.optString("message"), 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(4), 0, dp(4)) })
            c.addView(txt(n.optString("issued_at") + "  •  " + n.optString("issued_by"), 11f, C.HINT, REGULAR))
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun bars(parent: LinearLayout, arr: JSONArray?) {
        val a = arr ?: return
        for (i in 0 until a.length()) {
            val it = a.getJSONObject(i)
            parent.addView(HrUi.bar(this, it.optString("label"), it.optInt("done"), it.optInt("target"), it.optString("unit")))
        }
    }

    private fun leaveRow(l: JSONObject): LinearLayout {
        val c = card(14, Color.WHITE, 20)
        val top = hbox()
        top.addView(txt(l.optString("leave_type") + "  •  " + l.optString("days_txt"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
        val (fg, bg) = HrUi.statusColors(l.optString("status"))
        top.addView(pill(l.optString("status"), fg, bg))
        c.addView(top)
        c.addView(txt(l.optString("when"), 12f, C.NAVY, BOLD).apply { setPadding(0, dp(4), 0, 0) })
        c.addView(txt(l.optString("reason"), 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(2), 0, 0) })
        if (l.optString("hr_note").isNotEmpty()) c.addView(txt("HR: " + l.optString("hr_note"), 12f, C.TEXT, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
        if (l.optString("status") == "PENDING") {
            c.addView(txt("Cancel request", 12f, C.RED, BOLD).apply {
                setPadding(0, dp(8), 0, 0)
                setOnClickListener {
                    AlertDialog.Builder(this@MyHrActivity).setMessage("Cancel this leave request?")
                        .setPositiveButton("Yes, cancel") { _, _ -> post(JSONObject().put("sub", "leave_cancel").put("leave_id", l.optInt("id"))) }
                        .setNegativeButton("No", null).show()
                }
            })
        }
        return c
    }

    private fun leaveDialog() {
        val types = data.optJSONArray("leave_types") ?: JSONArray().put("Casual").put("Sick").put("Emergency").put("Half day").put("Other")
        val typeList = ArrayList<String>()
        for (i in 0 until types.length()) typeList.add(types.optString(i))
        val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
        var from = ymd(tomorrow)
        var to = from

        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(txt("Type", 12f, C.MUTED, BOLD))
        val spin = Spinner(this)
        spin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, typeList)
        box.addView(spin)
        val fromBtn = Button(this).apply { text = "From: $from"; isAllCaps = false }
        val toBtn = Button(this).apply { text = "To: $to"; isAllCaps = false }
        fromBtn.setOnClickListener {
            pick(from) { d -> from = d; fromBtn.text = "From: $d"; if (to < d) { to = d; toBtn.text = "To: $d" } }
        }
        toBtn.setOnClickListener {
            pick(to) { d -> to = if (d < from) from else d; toBtn.text = "To: $to" }
        }
        box.addView(fromBtn, lpMW(8, 0, this))
        box.addView(toBtn, lpMW(4, 0, this))
        box.addView(txt("Reason", 12f, C.MUTED, BOLD).apply { setPadding(0, dp(10), 0, 0) })
        val reason = EditText(this).apply {
            hint = "Why do you need leave?"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 2
        }
        box.addView(reason)
        AlertDialog.Builder(this).setTitle("Ask for leave").setView(box)
            .setPositiveButton("Send to HR") { _, _ ->
                val type = typeList.getOrElse(spin.selectedItemPosition) { "Casual" }
                post(JSONObject().put("sub", "leave_apply").put("leave_type", type).put("from", from).put("to", to)
                    .put("half_day", type == "Half day").put("reason", reason.text.toString()))
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ v10.11
    private fun reviewsToSign() {
        val rv = my2.optJSONArray("reviews") ?: return
        for (i in 0 until rv.length()) {
            val r = rv.getJSONObject(i)
            if (r.optBoolean("signed")) continue
            val c = card(16, C.BUTTER, 22)
            c.addView(txt("📝 Monthly review: " + r.optString("month_label"), 15f, C.TEXT, BOLD))
            c.addView(txt("CRM data score " + r.optString("data_score") + " (" + r.optString("data_grade") + ")  •  HR rating " + r.optString("avg_rating") + "/5", 12f, C.TEXT, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
            val rt = r.optJSONObject("ratings") ?: JSONObject()
            val parts = ArrayList<String>()
            rt.keys().forEach { k -> val v = rt.optInt(k); parts.add(k + " " + "★".repeat(v) + "☆".repeat(5 - v)) }
            c.addView(txt(parts.joinToString("\n"), 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
            listOf("strengths" to "👍 ", "improve" to "👎 ", "goals" to "🎯 ", "hr_remarks" to "HR: ").forEach { (k, p) ->
                if (r.optString(k).isNotEmpty()) c.addView(txt(p + r.optString(k), 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
            }
            c.addView(pillBtn("I have read it — sign", C.GREEN, Color.WHITE, R.drawable.ic_check, 44).apply {
                setOnClickListener {
                    val e = EditText(this@MyHrActivity).apply { hint = "Your comment (optional)" }
                    AlertDialog.Builder(this@MyHrActivity).setTitle("Sign review").setView(e)
                        .setPositiveButton("Sign") { _, _ -> post(JSONObject().put("sub", "review_sign").put("review_id", r.optInt("id")).put("comment", e.text.toString())) }
                        .setNegativeButton("Cancel", null).show()
                }
            }, lpMW(10, 0, this))
            body.addView(c, lpMW(0, 10, this))
        }
    }

    private fun extraSections() {
        // fair increment path
        val inc = my2.optJSONObject("increment")
        if (inc != null) {
            body.addView(HrUi.sectionTitle(this, "📈 My salary increase path"))
            val c = card(16)
            val trend = inc.optDouble("trend", 0.0)
            c.addView(txt("Last 3 months average score: " + inc.optString("avg_score") + " (" + inc.optString("grade") + ")" +
                (if (trend > 0) "  ▲ +$trend" else if (trend < 0) "  ▼ $trend" else ""), 13f, C.TEXT, BOLD))
            c.addView(txt(inc.optString("band"), 12f, C.NAVY, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
            if (inc.optInt("next_band_at") > 0) c.addView(txt("You need +" + inc.optString("points_to_next") + " points to reach the next level (" + inc.optInt("next_band_at") + "). More calls, visits and bookings = higher score.", 12f, C.BLUE, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
            c.addView(txt(my2.optString("increment_note"), 11f, C.HINT, REGULAR).apply { setPadding(0, dp(6), 0, 0) })
            body.addView(c, lpMW(0, 8, this))
        }

        // salary slips
        val slips = my2.optJSONArray("payslips") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "💰 My salary slips"))
        if (slips.length() == 0) body.addView(HrUi.emptyCard(this, "No salary slip yet."))
        for (i in 0 until slips.length()) {
            val p = slips.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(txt(p.optString("month_label"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            top.addView(txt(p.optString("net_txt"), 15f, C.GREEN, BOLD))
            c.addView(top)
            if (p.optDouble("incentive") > 0) c.addView(txt("Incentive " + p.optString("incentive_txt"), 12f, C.GREEN, MEDIUM))
            c.setOnClickListener { slipDialog(p) }
            body.addView(c, lpMW(0, 8, this))
        }

        // notice board, holidays, birthdays
        val notices = board.optJSONArray("notices") ?: JSONArray()
        val hol = board.optJSONArray("holidays") ?: JSONArray()
        val cel = board.optJSONArray("celebrations") ?: JSONArray()
        if (notices.length() + hol.length() + cel.length() > 0) {
            body.addView(HrUi.sectionTitle(this, "📢 Notice board"))
            val c = card(16)
            for (i in 0 until minOf(6, notices.length())) {
                val n = notices.getJSONObject(i)
                c.addView(txt(n.optString("title"), 13f, C.TEXT, BOLD).apply { setPadding(0, dp(if (i == 0) 0 else 10), 0, 0) })
                if (n.optString("body").isNotEmpty()) c.addView(txt(n.optString("body"), 12f, C.TEXT, REGULAR))
                c.addView(txt(n.optString("when"), 11f, C.HINT, REGULAR))
            }
            for (i in 0 until hol.length()) c.addView(txt("🎉 " + hol.getJSONObject(i).optString("title") + "  •  " + hol.getJSONObject(i).optString("when"), 12f, C.NAVY, BOLD).apply { setPadding(0, dp(8), 0, 0) })
            for (i in 0 until cel.length()) {
                val x = cel.getJSONObject(i)
                c.addView(txt(x.optString("label") + "  •  " + x.optString("emp_name") + "  •  " + (if (x.optInt("in_days") == 0) "TODAY" else x.optString("date")), 12f, C.TEXT, MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
            }
            body.addView(c, lpMW(0, 8, this))
        }

        // training
        val tr = my2.optJSONArray("training") ?: JSONArray()
        for (i in 0 until tr.length()) {
            val g = tr.getJSONObject(i)
            body.addView(HrUi.sectionTitle(this, "📚 My training (" + g.optInt("done") + "/" + g.optInt("total") + ")"))
            val c = card(14)
            val items = g.optJSONArray("items") ?: JSONArray()
            for (j in 0 until items.length()) {
                val item = items.getJSONObject(j)
                val done = item.optBoolean("done")
                val itemId = item.optInt("id")
                c.addView(txt((if (done) "☑  " else "☐  ") + item.optString("item"), 13f, if (done) C.HINT else C.TEXT, MEDIUM).apply {
                    setPadding(0, dp(7), 0, dp(7))
                    setOnClickListener { post(JSONObject().put("sub", "training_tick").put("item_id", itemId).put("done", !done)) }
                })
            }
            body.addView(c, lpMW(0, 8, this))
        }

        // complaint box
        body.addView(HrUi.sectionTitle(this, "📮 Complaint box (your name is NOT saved)"))
        val cb = card(16)
        cb.addView(txt("Nobody — not HR, not Admin — can see who sent it. You get a secret code to read the reply.", 12f, C.MUTED, REGULAR))
        val btns = hbox().apply { setPadding(0, dp(10), 0, 0) }
        btns.addView(pillBtn("Write", C.NAVY, Color.WHITE, R.drawable.ic_flag, 42).apply { setOnClickListener { complaintDialog() } }, lpWeight(this, 1f, 8))
        btns.addView(pillBtn("See replies", Color.WHITE, C.NAVY, R.drawable.ic_chat, 42).apply { setOnClickListener { complaintReplies() } }, lpWeight(this))
        cb.addView(btns)
        body.addView(cb, lpMW(0, 8, this))

        // resignation
        body.addView(HrUi.sectionTitle(this, "🚪 Resignation"))
        val ex = my2.optJSONArray("exits") ?: JSONArray()
        var openExit: JSONObject? = null
        for (i in 0 until ex.length()) { val x = ex.getJSONObject(i); if (x.optString("status") == "REQUESTED" || x.optString("status") == "ACCEPTED") { openExit = x; break } }
        val rc = card(14)
        if (openExit != null) {
            val o: JSONObject = openExit
            rc.addView(txt("Status: " + o.optString("status") + (if (o.optString("last_day").isNotEmpty()) "  •  last day " + o.optString("last_day") else ""), 13f, C.TEXT, BOLD))
            if (o.optString("hr_note").isNotEmpty()) rc.addView(txt("HR: " + o.optString("hr_note"), 12f, C.MUTED, REGULAR))
            if (o.optString("status") == "REQUESTED") rc.addView(txt("Withdraw resignation", 12f, C.RED, BOLD).apply {
                setPadding(0, dp(8), 0, 0)
                setOnClickListener { post(JSONObject().put("sub", "exit_withdraw").put("exit_id", o.optInt("id"))) }
            })
        } else {
            rc.addView(txt("Only if you want to leave the job. It goes to HR.", 12f, C.MUTED, REGULAR))
            rc.addView(txt("Write resignation", 13f, C.RED, BOLD).apply { setPadding(0, dp(8), 0, 0); setOnClickListener { exitDialog() } })
        }
        body.addView(rc, lpMW(0, 8, this))
    }

    private fun slipDialog(p: JSONObject) {
        val sb = StringBuilder()
        sb.append("Monthly salary: ").append(p.optString("gross_txt"))
        sb.append("\nUnpaid days (").append(p.optString("lop_days")).append("): -").append(p.optString("lop_txt"))
        val lines = p.optJSONArray("incentive_lines") ?: JSONArray()
        for (i in 0 until lines.length()) sb.append("\nIncentive: ").append(lines.getJSONObject(i).optString("label")).append(": +").append(lines.getJSONObject(i).optString("amount_txt"))
        if (p.optDouble("bonus") > 0) sb.append("\nBonus: +").append(p.optString("bonus_txt"))
        if (p.optDouble("deductions") > 0) sb.append("\nDeduction").append(if (p.optString("deduction_note").isNotEmpty()) " (" + p.optString("deduction_note") + ")" else "").append(": -").append(p.optString("deductions_txt"))
        if (p.optDouble("advance") > 0) sb.append("\nAdvance recovered: -").append(p.optString("advance_txt"))
        sb.append("\n\nNET PAY: ").append(p.optString("net_txt"))
        sb.append("\n\nAbsent without leave: ").append(p.optString("absent_days")).append("  •  Leave: ").append(p.optString("leave_days"))
        AlertDialog.Builder(this).setTitle("Salary slip • " + p.optString("month_label")).setMessage(sb.toString()).setPositiveButton("OK", null).show()
    }

    private fun prefs() = getSharedPreferences("rsb_hr_private", MODE_PRIVATE)

    private fun complaintDialog() {
        val cats = my2.optJSONArray("complaint_categories") ?: JSONArray().put("Other")
        val catList = ArrayList<String>(); for (i in 0 until cats.length()) catList.add(cats.optString(i))
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(txt("Topic", 12f, C.MUTED, BOLD))
        val cat = Spinner(this).apply { adapter = ArrayAdapter(this@MyHrActivity, android.R.layout.simple_spinner_dropdown_item, catList) }
        box.addView(cat)
        box.addView(txt("Send to", 12f, C.MUTED, BOLD).apply { setPadding(0, dp(8), 0, 0) })
        val to = Spinner(this).apply { adapter = ArrayAdapter(this@MyHrActivity, android.R.layout.simple_spinner_dropdown_item, listOf("HR (and Admin)", "Only Admin (e.g. about HR)")) }
        box.addView(to)
        val msg = EditText(this).apply { hint = "Write freely..."; minLines = 3; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        box.addView(msg, lpMW(8, 0, this))
        AlertDialog.Builder(this).setTitle("Complaint without your name").setView(box)
            .setPositiveButton("Send") { _, _ ->
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "complaint_add")
                        .put("category", catList.getOrElse(cat.selectedItemPosition) { "Other" }).put("send_to", if (to.selectedItemPosition == 1) "ADMIN" else "HR")
                        .put("message", msg.text.toString()))
                    val code = res.optString("code")
                    if (code.isNotEmpty()) {
                        val old = prefs().getString("cmp_codes", "") ?: ""
                        prefs().edit().putString("cmp_codes", (old.split(",").filter { it.isNotBlank() } + code).takeLast(30).joinToString(",")).apply()
                    }
                    AlertDialog.Builder(this@MyHrActivity).setMessage(res.optString("message", "Could not send.")).setPositiveButton("OK", null).show()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun complaintReplies() {
        val codes = prefs().getString("cmp_codes", "") ?: ""
        if (codes.isBlank()) { AlertDialog.Builder(this).setMessage("You have not sent a complaint from this phone.").setPositiveButton("OK", null).show(); return }
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "complaint_check").put("codes", codes))
            val arr = res.optJSONArray("complaints") ?: JSONArray()
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i)
                sb.append(c.optString("sent_on")).append("  •  ").append(c.optString("category")).append("  •  ").append(c.optString("status").replace('_', ' '))
                sb.append("\n").append(c.optString("message"))
                sb.append("\n").append(if (c.optString("reply").isNotEmpty()) "Reply: " + c.optString("reply") else "No reply yet.").append("\n\n")
            }
            AlertDialog.Builder(this@MyHrActivity).setTitle("My complaints").setMessage(sb.toString().ifEmpty { "Nothing found." }).setPositiveButton("OK", null).show()
        }
    }

    private fun exitDialog() {
        val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 30) }
        var last = ymd(c)
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val reason = EditText(this).apply { hint = "Reason"; minLines = 2; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        box.addView(reason)
        val dayBtn = Button(this).apply { text = "Last working day: $last"; isAllCaps = false }
        dayBtn.setOnClickListener { pick(last) { d -> last = d; dayBtn.text = "Last working day: $d" } }
        box.addView(dayBtn, lpMW(8, 0, this))
        AlertDialog.Builder(this).setTitle("Resignation").setView(box)
            .setPositiveButton("Send to HR") { _, _ -> post(JSONObject().put("sub", "exit_request").put("reason", reason.text.toString()).put("last_day", last)) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun ymd(c: Calendar): String = String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))

    private fun pick(cur: String, done: (String) -> Unit) {
        val c = Calendar.getInstance()
        try {
            val p = cur.split("-")
            c.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt())
        } catch (e: Exception) { }
        DatePickerDialog(this, { _, y, m, d -> done(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)) },
            c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun post(req: JSONObject) {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
            val ok = res.optString("status") == "success"
            AlertDialog.Builder(this@MyHrActivity)
                .setMessage(res.optString("message", if (ok) "Done." else "Could not save. Please try again."))
                .setPositiveButton("OK", null).show()
            if (ok) load()
        }
    }
}
