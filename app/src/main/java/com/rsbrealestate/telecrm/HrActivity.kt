package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * HR panel (HR staff and Admin): overview, performance + salary suggestion, leave approvals,
 * warnings / appreciation, targets, attendance. No leads and no client numbers here.
 */
class HrActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private lateinit var tabsRow: LinearLayout
    private var tab = "home"
    private var period = "month"
    private var attDate = ""
    private var gapDate = ""
    private var payMonth = ""
    private var ciDate = ""
    private lateinit var drawer: View
    private lateinit var drawerList: LinearLayout
    private lateinit var secTitle: TextView

    // [v10.13] left menu: native screens, then web-panel pages opened inside the app
    private val sections = listOf("home" to "Overview", "ci" to "Check-ins (photo)", "perf" to "Performance", "leaves" to "Leave requests",
        "notes" to "Warnings & praise", "goals" to "Targets", "att" to "Attendance", "gap" to "Call gaps", "pay" to "Payroll & incentive",
        "inc" to "Fair increment", "board" to "Notice & holidays", "exit" to "Resignations", "cmp" to "Complaint box")
    private val webSections = listOf(
        Triple("Add new employee", "rsb_hr_panel.php?t=addemp", R.drawable.ic_add),
        Triple("Salary, week off & birthdays", "rsb_hr_panel.php?t=people", R.drawable.ic_person),
        Triple("Project sites (check-in)", "rsb_hr_panel.php?t=checkin", R.drawable.ic_place),
        Triple("Monthly review", "rsb_hr_panel.php?t=reviews", R.drawable.ic_check),
        Triple("Joining & training", "rsb_hr_panel.php?t=onboard", R.drawable.ic_flag),
        Triple("Documents", "rsb_hr_panel.php?t=docs", R.drawable.ic_shield),
        Triple("Awards", "rsb_hr_panel.php?t=awards", R.drawable.ic_flag),
        Triple("HR settings", "rsb_hr_panel.php?t=settings", R.drawable.ic_settings))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (SessionManager(this).isEmployee()) Isha.greetOnOpen(this) // [v10.17] HR: Isha greets by name with HR work
        session = SessionManager(this)
        if (!session.isLoggedIn()) { goLogin(); return }
        tab = intent.getStringExtra("tab") ?: "home"
        val hrOnly = !session.isAdmin()
        val frame = FrameLayout(this)
        val root = vbox().apply { setBackgroundColor(C.BG) }
        val menu = circleBtn(R.drawable.ic_menu, Color.WHITE, C.NAVY, desc = "Menu").apply { setOnClickListener { openDrawer(true) } }
        val backAct: (() -> Unit)? = if (hrOnly) fun() { moveTaskToBack(true) } else fun() { finish() }
        root.addView(RsbNav.topBar(this, "HR panel", if (hrOnly) session.getEmpName() + " • HR" else "Admin", menu, backAct))
        tabsRow = hbox()
        secTitle = txt("", 16f, C.TEXT, BOLD, 1).apply { setPadding(dp(18), 0, dp(14), dp(8)) }
        root.addView(secTitle)
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(14), dp(2), dp(14), dp(40)) }
        sc.addView(body)
        root.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        frame.addView(root, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        buildDrawer(frame, hrOnly)
        setContentView(frame)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawer.visibility == View.VISIBLE -> openDrawer(false)
                    tab != "home" -> show("home")
                    hrOnly -> moveTaskToBack(true)
                    else -> finish()
                }
            }
        })
        show(tab)
    }

    override fun onResume() {
        super.onResume()
        if (!::session.isInitialized || !session.isLoggedIn()) return
        // (the base screen already sends an employee to the phone-setup page if a permission is off)
        if (session.isEmployee() && PermissionGateActivity.allRequiredOk(this)) Background.ensureRunning(this)
    }

    private fun goLogin() {
        startActivity(Intent(this, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun menuDialog() {
        val items = arrayOf("My leave & awards", "Notifications", "Change password", "Sign out")
        AlertDialog.Builder(this).setItems(items) { _, w ->
            when (w) {
                0 -> startActivity(Intent(this, MyHrActivity::class.java))
                1 -> startActivity(Intent(this, NotificationsActivity::class.java))
                2 -> startActivity(Intent(this, PasswordActivity::class.java))
                else -> AlertDialog.Builder(this).setTitle("Sign out?").setMessage("Signing out stops your live location for the office.")
                    .setPositiveButton("Sign out") { _, _ ->
                        lifecycleScope.launch {
                            ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "logout"))
                            Background.stopAll(this@HrActivity)
                            session.logout()
                            goLogin()
                        }
                    }.setNegativeButton("Cancel", null).show()
            }
        }.show()
    }

    // ------------------------------------------------------------------ left menu [v10.13]
    private fun buildDrawer(frame: FrameLayout, hrOnly: Boolean) {
        val scrim = View(this).apply { setBackgroundColor(Color.parseColor("#88000000")); setOnClickListener { openDrawer(false) } }
        val panel = vbox().apply { setBackgroundColor(C.NAVY); isClickable = true }
        val head = vbox().apply { setPadding(dp(20), dp(28), dp(20), dp(16)) }
        head.addView(txt("HR panel", 20f, Color.WHITE, BOLD, 1))
        head.addView(txt(if (hrOnly) session.getEmpName() else "Admin", 12f, C.GOLD, MEDIUM, 1))
        panel.addView(head)
        drawerList = vbox().apply { setPadding(0, 0, 0, dp(30)) }
        panel.addView(ScrollView(this).apply { addView(drawerList) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val holder = FrameLayout(this).apply { visibility = View.GONE }
        holder.addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        holder.addView(panel, FrameLayout.LayoutParams(dp(286), ViewGroup.LayoutParams.MATCH_PARENT).apply { gravity = Gravity.START })
        frame.addView(holder, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        drawer = holder
        fillDrawer(hrOnly)
    }

    private fun fillDrawer(hrOnly: Boolean = !session.isAdmin()) {
        drawerList.removeAllViews()
        fun group(s: String) = drawerList.addView(txt(s.uppercase(Locale.US), 11f, C.HINT, BOLD, 1).apply { setPadding(dp(20), dp(14), dp(20), dp(4)) })
        fun item(label: String, res: Int, on: Boolean, click: () -> Unit) {
            val r = hbox().apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20), dp(11), dp(16), dp(11))
                if (on) setBackgroundColor(C.NAVY_3)
                isClickable = true
                setOnClickListener { openDrawer(false); click() }
            }
            r.addView(icon(res, if (on) C.GOLD else Color.parseColor("#C9CEDF"), 20))
            r.addView(txt(label, 14f, Color.WHITE, if (on) BOLD else MEDIUM, 1).apply { setPadding(dp(14), 0, 0, 0) })
            drawerList.addView(r)
        }
        val icons = mapOf("home" to R.drawable.ic_home, "ci" to R.drawable.ic_camera, "perf" to R.drawable.ic_flag, "leaves" to R.drawable.ic_calendar,
            "notes" to R.drawable.ic_shield, "goals" to R.drawable.ic_flag, "att" to R.drawable.ic_history, "gap" to R.drawable.ic_call, "pay" to R.drawable.ic_check,
            "inc" to R.drawable.ic_check, "board" to R.drawable.ic_bell, "exit" to R.drawable.ic_logout, "cmp" to R.drawable.ic_chat)
        item("Hey Isha", R.drawable.ic_mic, false) { startActivity(Intent(this, IshaActivity::class.java)) }
        group("HR work")
        sections.forEach { (k, label) -> item(label, icons[k] ?: R.drawable.ic_chevron, k == tab) { show(k) } }
        group("More (full HR panel)")
        webSections.forEach { (label, path, res) ->
            item(label, res, false) {
                val cls = if (session.isAdmin()) AdminWebActivity::class.java else HrWebActivity::class.java
                startActivity(Intent(this, cls).putExtra("path", path).putExtra("title", label))
            }
        }
        group("Me")
        if (hrOnly) {
            item("Check out (photo)", R.drawable.ic_camera, false) { startActivity(Intent(this, CheckInActivity::class.java).putExtra("kind", "OUT")) }
            item("My leave & awards", R.drawable.ic_person, false) { startActivity(Intent(this, MyHrActivity::class.java)) }
        }
        item("Notifications", R.drawable.ic_bell, false) { startActivity(Intent(this, NotificationsActivity::class.java)) }
        if (hrOnly) {
            item("Change password", R.drawable.ic_settings, false) { startActivity(Intent(this, PasswordActivity::class.java)) }
            item("Sign out", R.drawable.ic_logout, false) { menuDialogSignOut() }
        } else {
            item("Back to admin", R.drawable.ic_back, false) { finish() }
        }
    }

    private fun openDrawer(open: Boolean) {
        if (open) fillDrawer()
        drawer.visibility = if (open) View.VISIBLE else View.GONE
    }

    private fun menuDialogSignOut() {
        AlertDialog.Builder(this).setTitle("Sign out?").setMessage("Signing out stops your live location for the office.")
            .setPositiveButton("Sign out") { _, _ ->
                lifecycleScope.launch {
                    ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "logout"))
                    Background.stopAll(this@HrActivity)
                    CheckIn.clear(this@HrActivity)
                    session.logout()
                    goLogin()
                }
            }.setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ tabs
    private fun show(t: String) {
        tab = t
        secTitle.text = sections.firstOrNull { it.first == t }?.second ?: "Overview"
        loading()
        when (t) {
            "ci" -> call(JSONObject().put("sub", "hr_checkins").put("date", ciDate)) { renderCi(it) }
            "perf" -> loadPerf()
            "leaves" -> call(JSONObject().put("sub", "hr_leaves")) { renderLeaves(it) }
            "notes" -> call(JSONObject().put("sub", "hr_notes")) { renderNotes(it) }
            "goals" -> call(JSONObject().put("sub", "hr_goals")) { renderGoals(it) }
            "att" -> call(JSONObject().put("sub", "hr_attendance").put("date", attDate)) { renderAtt(it) }
            "gap" -> call(JSONObject().put("sub", "hr_idle").put("date", gapDate)) { renderGaps(it) }
            "pay" -> call(JSONObject().put("sub", "hr_payroll").put("month", payMonth)) { renderPay(it) }
            "inc" -> call(JSONObject().put("sub", "hr_increments")) { renderInc(it) }
            "board" -> call(JSONObject().put("sub", "hr_board")) { renderBoard(it) }
            "exit" -> call(JSONObject().put("sub", "hr_exits")) { renderExits(it) }
            "cmp" -> call(JSONObject().put("sub", "hr_complaints")) { renderComplaints(it) }
            else -> call(JSONObject().put("sub", "hr_home")) { renderHome(it) }
        }
    }

    private fun loading() {
        body.removeAllViews()
        body.addView(txt("Loading...", 13f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0) }, lpMW(ctx = this))
    }

    private fun call(req: JSONObject, ok: (JSONObject) -> Unit) {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
            body.removeAllViews()
            if (res.optString("status") != "success") {
                body.addView(txt(res.optString("message", "Could not load. Please check the internet."), 13f, C.RED, MEDIUM).apply { setPadding(dp(4), dp(20), 0, 0) })
                return@launch
            }
            ok(res)
        }
    }

    private fun act(req: JSONObject) {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
            val ok = res.optString("status") == "success"
            Toast.makeText(this@HrActivity, res.optString("message", if (ok) "Done." else "Could not save."), Toast.LENGTH_LONG).show()
            if (ok) show(tab)
        }
    }

    // ------------------------------------------------------------------ overview
    private fun renderHome(r: JSONObject) {
        val a = r.optJSONObject("attendance_today") ?: JSONObject()
        val tiles = listOf(
            Triple("Staff", r.optInt("staff_count").toString(), Color.WHITE),
            Triple("Working today", a.optInt("present").toString(), C.MINT),
            Triple("Late today", a.optInt("late").toString(), C.BUTTER),
            Triple("On leave", a.optInt("leave").toString(), C.SKY),
            Triple("Not in yet / absent", a.optInt("absent").toString(), C.ROSE),
            Triple("Warnings not read", r.optInt("unacknowledged_warnings").toString(), C.PEACH),
        )
        var line: LinearLayout? = null
        tiles.forEachIndexed { i, (label, value, bg) ->
            if (i % 2 == 0) { line = hbox(); body.addView(line, lpMW(0, 10, this)) }
            val c = card(14, bg, 22)
            c.addView(txt(label, 12f, C.MUTED, BOLD, 1))
            c.addView(txt(value, 24f, C.TEXT, BOLD, 1).apply { setPadding(0, dp(6), 0, 0) })
            line?.addView(c, lpWeight(this, 1f, if (i % 2 == 0) 10 else 0))
        }
        val pend = r.optJSONArray("pending_leaves") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "Leave requests waiting (" + pend.length() + ")"))
        if (pend.length() == 0) body.addView(HrUi.emptyCard(this, "No leave request is waiting."))
        for (i in 0 until pend.length()) body.addView(leaveCard(pend.getJSONObject(i), true), lpMW(0, 8, this))
        val onLeave = r.optJSONArray("on_leave_today") ?: JSONArray()
        if (onLeave.length() > 0) body.addView(txt("On leave today: " + HrUi.joinStr(onLeave), 12f, C.BLUE, BOLD).apply { setPadding(dp(4), dp(4), 0, 0) })

        val low = r.optJSONArray("needs_attention") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "Needs attention this month"))
        if (low.length() == 0) body.addView(HrUi.emptyCard(this, "Nobody is below grade B this month. 👍"))
        for (i in 0 until low.length()) {
            val p = low.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(txt(p.optString("emp_name"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            val (gf, gb) = HrUi.gradeColors(p.optString("grade"))
            top.addView(pill(p.optString("grade") + "  " + p.optString("score"), gf, gb))
            c.addView(top)
            c.addView(txt(HrUi.joinStr(p.optJSONArray("bad")), 12f, C.RED, MEDIUM).apply { setPadding(0, dp(4), 0, 0) })
            body.addView(c, lpMW(0, 8, this))
        }
        body.addView(HrUi.sectionTitle(this, "Awards"))
        HrUi.awards(this, body, r.optJSONArray("awards"))
    }

    // ------------------------------------------------------------------ performance
    private fun loadPerf() {
        call(JSONObject().put("sub", "hr_perf").put("period", period)) { renderPerf(it) }
    }

    private fun renderPerf(r: JSONObject) {
        val row = hbox()
        listOf("week" to "This week", "month" to "This month", "last_month" to "Last month", "3months" to "Last 3 months", "year" to "This year").forEach { (k, label) ->
            row.addView(chip(label, k == period).apply { setOnClickListener { period = k; loading(); loadPerf() } },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        }
        body.addView(hScroll(row), lpMW(0, 8, this))
        body.addView(card(14, C.BUTTER, 20).apply {
            addView(txt(r.optString("label") + "  •  " + r.optInt("working_days") + " working days", 13f, C.TEXT, BOLD))
            addView(txt("Score /100 = Work 60 (calls, talk time, visits, bookings, follow-ups vs targets) + Attendance 25 + Behaviour 15 (warnings, bad words / number sharing on calls, appreciation). Salary suggestion is a guide: check \"Last 3 months\" before deciding.", 11f, C.MUTED, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
        }, lpMW(0, 10, this))
        val rows = r.optJSONArray("rows") ?: JSONArray()
        if (rows.length() == 0) body.addView(HrUi.emptyCard(this, "No staff found."))
        for (i in 0 until rows.length()) body.addView(HrUi.perfCard(this, rows.getJSONObject(i), true), lpMW(0, 10, this))
    }

    // ------------------------------------------------------------------ leave
    private fun renderLeaves(r: JSONObject) {
        val pend = r.optJSONArray("pending") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "Waiting for decision (" + pend.length() + ")"))
        if (pend.length() == 0) body.addView(HrUi.emptyCard(this, "No leave request is waiting."))
        for (i in 0 until pend.length()) body.addView(leaveCard(pend.getJSONObject(i), true), lpMW(0, 8, this))
        val hist = r.optJSONArray("history") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "History"))
        if (hist.length() == 0) body.addView(HrUi.emptyCard(this, "No history yet."))
        for (i in 0 until hist.length()) body.addView(leaveCard(hist.getJSONObject(i), false), lpMW(0, 8, this))
    }

    private fun leaveCard(l: JSONObject, canDecide: Boolean): LinearLayout {
        val c = card(14, Color.WHITE, 20)
        val top = hbox()
        top.addView(txt(l.optString("emp_name") + "  •  " + l.optString("leave_type"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
        val (fg, bg) = HrUi.statusColors(l.optString("status"))
        top.addView(pill(l.optString("status"), fg, bg))
        c.addView(top)
        c.addView(txt(l.optString("when") + "  •  " + l.optString("days_txt"), 12f, C.NAVY, BOLD).apply { setPadding(0, dp(4), 0, 0) })
        c.addView(txt("“" + l.optString("reason") + "”", 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(2), 0, 0) })
        if (l.optString("decided_by").isNotEmpty()) c.addView(txt(l.optString("decided_by") + "  " + l.optString("decided_at") +
            (if (l.optString("hr_note").isNotEmpty()) "  •  " + l.optString("hr_note") else ""), 11f, C.HINT, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
        val mine = !session.isAdmin() && l.optInt("emp_id") == session.getEmpId()
        if (canDecide && l.optString("status") == "PENDING" && !mine) {
            val btns = hbox().apply { setPadding(0, dp(10), 0, 0) }
            btns.addView(pillBtn("Approve", C.GREEN, Color.WHITE, R.drawable.ic_check, 42).apply {
                setOnClickListener { decide(l, true) }
            }, lpWeight(this, 1f, 8))
            btns.addView(pillBtn("Reject", C.RED, Color.WHITE, R.drawable.ic_close, 42).apply {
                setOnClickListener { decide(l, false) }
            }, lpWeight(this))
            c.addView(btns)
        } else if (mine && l.optString("status") == "PENDING") {
            c.addView(txt("Your own request: Admin will decide.", 11f, C.MUTED, MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
        }
        return c
    }

    private fun decide(l: JSONObject, approve: Boolean) {
        val note = EditText(this).apply {
            hint = if (approve) "Note (optional)" else "Why is it rejected? (needed)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0); addView(note) }
        AlertDialog.Builder(this).setTitle((if (approve) "Approve" else "Reject") + " leave of " + l.optString("emp_name") + "?")
            .setMessage(l.optString("leave_type") + " • " + l.optString("when") + " • " + l.optString("days_txt"))
            .setView(box)
            .setPositiveButton(if (approve) "Approve" else "Reject") { _, _ ->
                act(JSONObject().put("sub", "hr_leave_decide").put("leave_id", l.optInt("id"))
                    .put("decision", if (approve) "approve" else "reject").put("note", note.text.toString()))
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ warnings / appreciation
    private fun renderNotes(r: JSONObject) {
        body.addView(pillBtn("Give warning / appreciation", C.NAVY, Color.WHITE, R.drawable.ic_flag, 48).apply {
            setOnClickListener { noteDialog(r) }
        }, lpMW(0, 10, this))
        val notes = r.optJSONArray("notes") ?: JSONArray()
        if (notes.length() == 0) body.addView(HrUi.emptyCard(this, "No warnings or appreciation yet."))
        for (i in 0 until notes.length()) {
            val n = notes.getJSONObject(i)
            val warn = n.optString("kind") == "WARNING"
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(txt(n.optString("emp_name"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            top.addView(if (warn) pill("⚠️ " + n.optString("level"), if (n.optString("level") == "Final") Color.WHITE else Color.parseColor("#8A5A00"),
                if (n.optString("level") == "Final") C.RED else C.BUTTER) else pill("👏 Praise", C.GREEN, C.GREEN_BG))
            c.addView(top)
            c.addView(txt(n.optString("category"), 12f, C.NAVY, BOLD).apply { setPadding(0, dp(4), 0, 0) })
            c.addView(txt(n.optString("message"), 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(2), 0, dp(4)) })
            c.addView(txt(n.optString("issued_at") + "  •  " + n.optString("issued_by") + "  •  " +
                (if (n.optBoolean("acknowledged")) "Read ✔ " + n.optString("ack_at") else "Not read yet"), 11f, if (n.optBoolean("acknowledged")) C.GREEN else C.HINT, MEDIUM))
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun spinner(items: List<String>): Spinner = Spinner(this).apply {
        adapter = ArrayAdapter(this@HrActivity, android.R.layout.simple_spinner_dropdown_item, items)
    }

    private fun noteDialog(r: JSONObject) {
        val emps = r.optJSONArray("employees") ?: JSONArray()
        val names = ArrayList<String>(); val ids = ArrayList<Int>()
        for (i in 0 until emps.length()) { val e = emps.getJSONObject(i); names.add(e.optString("emp_name") + " (" + e.optString("emp_role") + ")"); ids.add(e.optInt("id")) }
        if (ids.isEmpty()) { Toast.makeText(this, "No employees found.", Toast.LENGTH_SHORT).show(); return }
        val cats = ArrayList<String>()
        val ca = r.optJSONArray("categories") ?: JSONArray()
        for (i in 0 until ca.length()) cats.add(ca.optString(i))
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        fun label(s: String) = box.addView(txt(s, 12f, C.MUTED, BOLD).apply { setPadding(0, dp(8), 0, 0) })
        label("Employee"); val sEmp = spinner(names); box.addView(sEmp)
        label("Type"); val sKind = spinner(listOf("⚠️ Warning", "👏 Appreciation")); box.addView(sKind)
        label("Level (for warning)"); val sLvl = spinner(listOf("Verbal", "Written", "Final")); box.addView(sLvl)
        label("Reason"); val sCat = spinner(cats); box.addView(sCat)
        label("Message")
        val msg = EditText(this).apply {
            hint = "What happened and what you expect from now on"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 2
        }
        box.addView(msg)
        val sc = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle("Warning / appreciation").setView(sc)
            .setPositiveButton("Send") { _, _ ->
                act(JSONObject().put("sub", "hr_note_add").put("target_emp_id", ids.getOrElse(sEmp.selectedItemPosition) { 0 })
                    .put("kind", if (sKind.selectedItemPosition == 1) "PRAISE" else "WARNING")
                    .put("level", listOf("Verbal", "Written", "Final").getOrElse(sLvl.selectedItemPosition) { "Verbal" })
                    .put("category", cats.getOrElse(sCat.selectedItemPosition) { "Other" })
                    .put("message", msg.text.toString()))
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ targets
    private fun renderGoals(r: JSONObject) {
        body.addView(card(14, C.BUTTER, 20).apply {
            addView(txt("Tap an employee to give targets. The employee gets a notification and sees the progress on the phone.", 12f, C.TEXT, MEDIUM))
        }, lpMW(0, 10, this))
        val goals = r.optJSONArray("goals") ?: JSONArray()
        if (goals.length() > 0) body.addView(pillBtn("Same targets for ALL staff", C.NAVY, Color.WHITE, R.drawable.ic_group, 46).apply {
            setOnClickListener { goalDialog(goals.getJSONObject(0), true) }
        }, lpMW(0, 10, this))
        for (i in 0 until goals.length()) {
            val g = goals.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(avatar(g.optString("emp_name"), 38, 13))
            top.addView(vbox().apply {
                setPadding(dp(10), 0, 0, 0)
                addView(txt(g.optString("emp_name"), 14f, C.TEXT, BOLD, 1))
                addView(txt(if (g.optBoolean("is_default")) "Default targets" else "Set by " + g.optString("updated_by"), 11f, C.MUTED, REGULAR, 1))
            }, lpWeight(this))
            top.addView(icon(R.drawable.ic_chevron, C.HINT, 16))
            c.addView(top)
            c.addView(txt("Daily: " + g.optInt("d_calls") + " calls, " + g.optInt("d_talk_min") + " min talk" + (if (g.optInt("d_visits") > 0) ", " + g.optInt("d_visits") + " visits" else "") +
                "\nMonthly: " + g.optInt("m_calls") + " calls, " + g.optInt("m_visits") + " visits, " + (if (g.optInt("m_meetings") > 0) g.optInt("m_meetings").toString() + " meetings, " else "") + g.optInt("m_bookings") + " bookings", 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(8), 0, 0) })
            c.setOnClickListener { goalDialog(g, false) }
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun goalDialog(g: JSONObject, all: Boolean) {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val fields = LinkedHashMap<String, EditText>()
        listOf("d_calls" to "Daily calls", "d_talk_min" to "Daily talk time (minutes)", "d_visits" to "Daily site visits (0 = not daily)",
            "m_calls" to "Monthly calls (0 = daily × 26)", "m_visits" to "Monthly site visits", "m_meetings" to "Monthly meetings (cost sheet shared)", "m_bookings" to "Monthly bookings").forEach { (k, label) ->
            box.addView(txt(label, 12f, C.MUTED, BOLD).apply { setPadding(0, dp(8), 0, 0) })
            val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; setText(g.optInt(k).toString()) }
            fields[k] = e
            box.addView(e)
        }
        val sc = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this).setTitle(if (all) "Targets for ALL staff" else "Targets: " + g.optString("emp_name")).setView(sc)
            .setPositiveButton("Save") { _, _ ->
                val req = JSONObject().put("sub", "hr_goal_set")
                if (all) req.put("all_staff", 1) else req.put("target_emp_id", g.optInt("emp_id"))
                fields.forEach { (k, e) -> req.put(k, e.text.toString().trim().toIntOrNull() ?: 0) }
                act(req)
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ attendance
    private fun renderAtt(r: JSONObject) {
        attDate = r.optString("date")
        body.addView(pillBtn("Date: " + r.optString("label") + "  (change)", Color.WHITE, C.NAVY, R.drawable.ic_calendar, 44).apply {
            setOnClickListener {
                val c = Calendar.getInstance()
                try { val p = attDate.split("-"); c.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt()) } catch (e: Exception) { }
                DatePickerDialog(this@HrActivity, { _, y, m, d ->
                    attDate = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d); show("att")
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }
        }, lpMW(0, 10, this))
        val s = r.optJSONObject("summary") ?: JSONObject()
        body.addView(txt(s.optInt("present").toString() + " present  •  " + s.optInt("late") + " late  •  " + s.optInt("leave") + " on leave  •  " + s.optInt("absent") + " absent",
            13f, C.TEXT, BOLD).apply { setPadding(dp(4), 0, 0, dp(4)) })
        body.addView(txt("Office time " + r.optString("office_start") + " + " + r.optInt("grace_min") + " min grace. Working outside = no office visit, but calls / lead updates / location that day.", 11f, C.MUTED, REGULAR).apply { setPadding(dp(4), 0, 0, dp(8)) })
        val names = mapOf("PRESENT" to "Present", "LATE" to "Late", "LEAVE" to "On leave", "ABSENT" to "Absent", "NOT_YET" to "Not in yet", "WEEK_OFF" to "Week off", "FIELD" to "Working outside")
        val rows = r.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val e = rows.getJSONObject(i)
            val c = card(12, Color.WHITE, 18)
            val top = hbox().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(avatar(e.optString("emp_name"), 36, 12))
            top.addView(vbox().apply {
                setPadding(dp(10), 0, 0, 0)
                addView(txt(e.optString("emp_name"), 14f, C.TEXT, BOLD, 1))
                val t = listOf(if (e.optString("in_time").isNotEmpty()) "In " + e.optString("in_time") else "", if (e.optString("out_time").isNotEmpty()) "Out " + e.optString("out_time") else "",
                    if (e.optString("inside").isNotEmpty()) "Inside " + e.optString("inside") else "").filter { it.isNotEmpty() }.joinToString("  •  ")
                addView(txt(t.ifEmpty { e.optString("emp_role") }, 11f, C.MUTED, REGULAR, 1))
            }, lpWeight(this))
            val st = e.optString("status")
            val (fg, bg) = HrUi.statusColors(st)
            top.addView(pill(names[st] ?: st, fg, bg))
            c.addView(top)
            val dn = e.optString("day_note")
            if (dn.isNotEmpty()) c.addView(txt(dn, 11f, C.MUTED, REGULAR).apply { setPadding(dp(46), dp(4), 0, 0) })
            body.addView(c, lpMW(0, 8, this))
        }
    }

    // ------------------------------------------------------------------ check-ins (photo) [v10.13]
    private fun renderCi(r: JSONObject) {
        ciDate = r.optString("date")
        body.addView(pillBtn("Date: " + r.optString("label") + "  (change)", Color.WHITE, C.NAVY, R.drawable.ic_calendar, 44).apply {
            setOnClickListener { pickDay(ciDate) { ciDate = it; show("ci") } }
        }, lpMW(0, 10, this))
        val pend = r.optInt("pending")
        body.addView(txt(if (pend > 0) "$pend waiting for your check" else "Nothing waiting for your check", 13f, if (pend > 0) C.RED else C.MUTED, BOLD).apply { setPadding(dp(4), 0, 0, dp(4)) })
        body.addView(txt("Live camera photo + phone location; time is the server's. Office / project site = accepted at once. Elsewhere or face not clear = you decide.",
            11f, C.MUTED, REGULAR).apply { setPadding(dp(4), 0, 0, dp(8)) })
        val rows = r.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val e = rows.getJSONObject(i)
            val c = card(12, Color.WHITE, 18)
            val top = hbox().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(avatar(e.optString("emp_name"), 36, 12))
            top.addView(vbox().apply {
                setPadding(dp(10), 0, 0, 0)
                addView(txt(e.optString("emp_name"), 14f, C.TEXT, BOLD, 1))
                addView(txt(e.optString("off_reason").ifEmpty { e.optString("emp_role") }, 11f, C.MUTED, REGULAR, 2))
            }, lpWeight(this))
            if (e.optBoolean("missing")) top.addView(pill("Not checked in", C.RED, C.RED_BG))
            c.addView(top)
            val items = e.optJSONArray("items") ?: JSONArray()
            for (j in 0 until items.length()) c.addView(ciItem(items.getJSONObject(j)), lpMW(10, 0, this))
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun ciItem(x: JSONObject): LinearLayout {
        val row = hbox().apply { setPadding(0, dp(8), 0, 0) }
        val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = roundBg(C.LINE, 14) }
        row.addView(img, LinearLayout.LayoutParams(dp(84), dp(104)))
        if (x.optInt("has_photo") == 1) {
            lifecycleScope.launch {
                val p = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "hr_ci_photo").put("id", x.optInt("id")))
                val b = p.optString("jpeg")
                if (b.isNotEmpty()) try {
                    val bytes = Base64.decode(b, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    img.setImageBitmap(bmp)
                    img.setOnClickListener {
                        val big = ImageView(this@HrActivity).apply { setImageBitmap(bmp); adjustViewBounds = true }
                        AlertDialog.Builder(this@HrActivity).setView(big).setPositiveButton("Close", null).show()
                    }
                } catch (e: Exception) { }
            }
        }
        val col = vbox().apply { setPadding(dp(10), 0, 0, 0) }
        col.addView(txt((if (x.optString("kind") == "IN") "Check-in" else "Check-out") + " • " + x.optString("time"), 13f, C.TEXT, BOLD, 1))
        col.addView(txt(x.optString("where") + "  ±" + x.optInt("acc_m") + "m", 11f, C.MUTED, REGULAR, 2))
        if (x.optInt("face_ok") == 0) col.addView(txt("Face not found in photo", 11f, C.RED, BOLD, 1))
        val note = x.optString("note")
        if (note.isNotEmpty() && note != "null") col.addView(txt("\"" + note + "\"", 12f, C.TEXT, MEDIUM))
        val st = x.optString("status")
        val (fg, bg) = when (st) { "APPROVED" -> C.GREEN to C.GREEN_BG; "REJECTED" -> C.RED to C.RED_BG; else -> C.NAVY to C.BUTTER }
        val stRow = hbox().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
        stRow.addView(pill(when (st) { "APPROVED" -> "Accepted"; "REJECTED" -> "Not accepted"; else -> "Waiting for you" }, fg, bg))
        stRow.addView(txt("  Map", 12f, C.BLUE, BOLD, 1).apply {
            setOnClickListener { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(x.optString("map")))) } catch (e: Exception) { } }
        })
        col.addView(stRow)
        if (st == "PENDING") {
            val btns = hbox().apply { setPadding(0, dp(6), 0, 0) }
            btns.addView(pillBtn("Accept", C.GREEN, Color.WHITE, 0, 38).apply {
                setOnClickListener { act(JSONObject().put("sub", "hr_ci_decide").put("id", x.optInt("id")).put("approve", 1)) }
            }, lpWeight(this, 1f, 6))
            btns.addView(pillBtn("Not accept", C.RED, Color.WHITE, 0, 38).apply {
                setOnClickListener { askNote("Why not accepted? (employee sees this)") { n -> act(JSONObject().put("sub", "hr_ci_decide").put("id", x.optInt("id")).put("approve", 0).put("note", n)) } }
            }, lpWeight(this))
            col.addView(btns, lpMW(0, 0, this))
        }
        row.addView(col, lpWeight(this))
        return row
    }

    // ------------------------------------------------------------------ v10.11
    private fun pickDay(cur: String, done: (String) -> Unit) {
        val c = Calendar.getInstance()
        try { val p = cur.split("-"); c.set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt()) } catch (e: Exception) { }
        DatePickerDialog(this, { _, y, m, d -> done(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)) },
            c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun webNote(s: String) {
        body.addView(card(14, C.BUTTER, 20).apply { addView(txt(s, 12f, C.TEXT, MEDIUM)) }, lpMW(0, 10, this))
    }

    private fun renderGaps(r: JSONObject) {
        gapDate = r.optString("date")
        body.addView(pillBtn("Date: " + r.optString("label") + "  (change)", Color.WHITE, C.NAVY, R.drawable.ic_calendar, 44).apply {
            setOnClickListener { pickDay(gapDate) { d -> gapDate = d; show("gap") } }
        }, lpMW(0, 10, this))
        body.addView(txt("Gap = no CRM call for " + r.optInt("idle_min") + "+ min in working time " + r.optString("office") + ". You get an alert during the day.", 11f, C.MUTED, REGULAR).apply { setPadding(dp(4), 0, 0, dp(8)) })
        val rows = r.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val e = rows.getJSONObject(i)
            val c = card(12, Color.WHITE, 18)
            val top = hbox().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(avatar(e.optString("emp_name"), 36, 12))
            top.addView(vbox().apply {
                setPadding(dp(10), 0, 0, 0)
                addView(txt(e.optString("emp_name") + if (e.optBoolean("on_leave")) "  (on leave)" else "", 14f, C.TEXT, BOLD, 1))
                addView(txt(e.optInt("calls").toString() + " calls" + (if (e.optString("last_call").isNotEmpty()) "  •  last " + e.optString("last_call") else ""), 11f, C.MUTED, REGULAR, 1))
            }, lpWeight(this))
            val since = if (e.isNull("mins_since_last")) -1 else e.optInt("mins_since_last")
            val big = e.optInt("longest_gap") >= r.optInt("idle_min")
            top.addView(pill(if (since >= 0) "$since min since call" else "longest " + e.optInt("longest_gap") + " min",
                if (big || since >= r.optInt("idle_min")) C.RED else C.GREEN, if (big || since >= r.optInt("idle_min")) C.RED_BG else C.GREEN_BG))
            c.addView(top)
            val gaps = e.optJSONArray("gaps") ?: JSONArray()
            for (j in 0 until gaps.length()) {
                val g = gaps.getJSONObject(j)
                c.addView(txt("⏸ " + g.optString("from") + " → " + g.optString("to") + "   " + g.optInt("minutes") + " min", 12f, C.RED, MEDIUM).apply { setPadding(dp(46), dp(4), 0, 0) })
            }
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun renderPay(r: JSONObject) {
        payMonth = r.optString("month")
        val nav = hbox()
        nav.addView(pillBtn("◀", Color.WHITE, C.NAVY, 0, 42).apply { setOnClickListener { payMonth = shiftMonth(payMonth, -1); show("pay") } }, lpWeight(this, 1f, 8))
        nav.addView(txt(r.optString("month_label"), 15f, C.TEXT, BOLD).apply { gravity = Gravity.CENTER }, lpWeight(this, 2f, 8))
        nav.addView(pillBtn("▶", Color.WHITE, C.NAVY, 0, 42).apply { setOnClickListener { payMonth = shiftMonth(payMonth, 1); show("pay") } }, lpWeight(this))
        body.addView(nav, lpMW(0, 10, this))
        val rows = r.optJSONArray("rows") ?: JSONArray()
        var drafts = 0
        for (i in 0 until rows.length()) if (rows.getJSONObject(i).optString("status") == "DRAFT") drafts++
        body.addView(pillBtn("Work out salary (draft)", C.GREEN, Color.WHITE, R.drawable.ic_check, 44).apply {
            setOnClickListener { act(JSONObject().put("sub", "hr_payroll_gen").put("month", payMonth)) }
        }, lpMW(0, 8, this))
        if (drafts > 0) body.addView(pillBtn("Make final & send slips ($drafts)", C.NAVY, Color.WHITE, R.drawable.ic_send, 44).apply {
            setOnClickListener {
                AlertDialog.Builder(this@HrActivity).setMessage("Make all draft slips final? They cannot be changed after this.")
                    .setPositiveButton("Make final") { _, _ -> act(JSONObject().put("sub", "hr_payroll_final").put("month", payMonth)) }
                    .setNegativeButton("Cancel", null).show()
            }
        }, lpMW(0, 8, this))
        webNote("Total net: " + r.optString("total_txt") + ". Set each person's salary, incentive rules, monthly reviews, documents and joining checklists in the HR panel on the website.")
        for (i in 0 until rows.length()) {
            val p = rows.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(txt(p.optString("emp_name"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            top.addView(txt(p.optString("net_txt"), 15f, C.GREEN, BOLD))
            c.addView(top)
            c.addView(txt("Salary " + p.optString("gross_txt") + "  •  unpaid " + p.optString("lop_days") + " days (-" + p.optString("lop_txt") + ")\nIncentive " + p.optString("incentive_txt") +
                "  •  bonus " + p.optString("bonus_txt") + "  •  advance " + p.optString("advance_txt"), 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(4), 0, dp(4)) })
            val (fg, bg) = if (p.optString("status") == "FINAL") C.GREEN to C.GREEN_BG else C.NAVY to C.BUTTER
            c.addView(pill(if (p.optString("status") == "FINAL") "Final" else "Draft • tap to edit", fg, bg))
            if (p.optString("status") == "DRAFT") c.setOnClickListener { payDialog(p) }
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun shiftMonth(m: String, d: Int): String {
        val c = Calendar.getInstance()
        try { val p = m.split("-"); c.set(p[0].toInt(), p[1].toInt() - 1, 1) } catch (e: Exception) { }
        c.add(Calendar.MONTH, d)
        return String.format(Locale.US, "%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
    }

    private fun payDialog(p: JSONObject) {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val f = LinkedHashMap<String, EditText>()
        listOf("lop_days" to "Unpaid days (correct if needed)", "bonus" to "Bonus ₹", "advance" to "Advance to recover ₹").forEach { (k, label) ->
            box.addView(txt(label, 12f, C.MUTED, BOLD).apply { setPadding(0, dp(8), 0, 0) })
            val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL; setText(p.optString(k)) }
            f[k] = e; box.addView(e)
        }
        AlertDialog.Builder(this).setTitle(p.optString("emp_name")).setView(box)
            .setPositiveButton("Save") { _, _ ->
                act(JSONObject().put("sub", "hr_payroll_adjust").put("pay_id", p.optInt("id")).put("lop_days", f["lop_days"]!!.text.toString())
                    .put("bonus", f["bonus"]!!.text.toString()).put("advance", f["advance"]!!.text.toString()))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun renderInc(r: JSONObject) {
        webNote(r.optString("note") + " Nobody gets a higher grade by pleasing the manager.")
        val rows = r.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val e = rows.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox().apply { gravity = Gravity.CENTER_VERTICAL }
            top.addView(txt(e.optString("emp_name"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            val (fg, bg) = HrUi.gradeColors(e.optString("grade"))
            top.addView(pill(e.optString("avg_score") + "  " + e.optString("grade"), fg, bg))
            c.addView(top)
            val tr = e.optDouble("trend", 0.0)
            c.addView(txt((if (tr > 0) "▲ +$tr" else if (tr < 0) "▼ $tr" else "steady") + "  •  3 months: " + e.optInt("calls_3m") + " calls, " + e.optInt("bookings_3m") + " bookings", 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
            c.addView(txt(e.optString("band"), 12f, HrUi.salaryColor(e.optString("band_code")), BOLD).apply { setPadding(0, dp(4), 0, 0) })
            if (e.optString("fairness_flag").isNotEmpty()) c.addView(txt("⚠ " + e.optString("fairness_flag"), 12f, C.RED, BOLD).apply { setPadding(0, dp(4), 0, 0) })
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun renderBoard(r: JSONObject) {
        val btns = hbox()
        btns.addView(pillBtn("Send notice", C.NAVY, Color.WHITE, R.drawable.ic_send, 44).apply { setOnClickListener { noticeDialog(false) } }, lpWeight(this, 1f, 8))
        btns.addView(pillBtn("Add holiday", C.GREEN, Color.WHITE, R.drawable.ic_calendar, 44).apply { setOnClickListener { noticeDialog(true) } }, lpWeight(this))
        body.addView(btns, lpMW(0, 10, this))
        body.addView(txt("Long-press an item to remove it.", 11f, C.MUTED, REGULAR).apply { setPadding(dp(4), 0, 0, dp(6)) })
        fun item(title: String, sub: String, id: Int) {
            val c = card(14, Color.WHITE, 20)
            c.addView(txt(title, 14f, C.TEXT, BOLD))
            if (sub.isNotEmpty()) c.addView(txt(sub, 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
            if (id > 0) c.setOnLongClickListener {
                AlertDialog.Builder(this@HrActivity).setMessage("Remove \"$title\"?")
                    .setPositiveButton("Remove") { _, _ -> act(JSONObject().put("sub", "hr_notice_del").put("notice_id", id)) }
                    .setNegativeButton("Cancel", null).show(); true
            }
            body.addView(c, lpMW(0, 8, this))
        }
        val hol = r.optJSONArray("holidays") ?: JSONArray()
        if (hol.length() > 0) body.addView(HrUi.sectionTitle(this, "🎉 Holidays"))
        for (i in 0 until hol.length()) { val h = hol.getJSONObject(i); item(h.optString("title"), h.optString("when"), h.optInt("id")) }
        val cel = r.optJSONArray("celebrations") ?: JSONArray()
        if (cel.length() > 0) body.addView(HrUi.sectionTitle(this, "🎂 Birthdays & anniversaries"))
        for (i in 0 until cel.length()) { val x = cel.getJSONObject(i); item(x.optString("label") + " • " + x.optString("emp_name"), if (x.optInt("in_days") == 0) "TODAY" else x.optString("date"), 0) }
        val n = r.optJSONArray("notices") ?: JSONArray()
        body.addView(HrUi.sectionTitle(this, "📢 Notices"))
        if (n.length() == 0) body.addView(HrUi.emptyCard(this, "No notice yet."))
        for (i in 0 until n.length()) { val x = n.getJSONObject(i); item(x.optString("title"), (x.optString("body") + "\n" + x.optString("when")).trim(), x.optInt("id")) }
    }

    private fun noticeDialog(holiday: Boolean) {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        val title = EditText(this).apply { hint = if (holiday) "e.g. Diwali" else "Title"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        box.addView(title)
        val msg = EditText(this).apply { hint = if (holiday) "Note (optional)" else "Message"; minLines = 2; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        box.addView(msg)
        var day = String.format(Locale.US, "%1\$tY-%1\$tm-%1\$td", Calendar.getInstance())
        if (holiday) {
            val b = Button(this).apply { text = "Date: $day"; isAllCaps = false }
            b.setOnClickListener { pickDay(day) { d -> day = d; b.text = "Date: $d" } }
            box.addView(b, lpMW(8, 0, this))
        }
        AlertDialog.Builder(this).setTitle(if (holiday) "Add holiday" else "Notice to everyone").setView(box)
            .setPositiveButton(if (holiday) "Add" else "Send") { _, _ ->
                act(JSONObject().put("sub", "hr_notice_add").put("kind", if (holiday) "HOLIDAY" else "NOTICE").put("title", title.text.toString())
                    .put("body", msg.text.toString()).put("date", day))
            }.setNegativeButton("Cancel", null).show()
    }

    private fun renderExits(r: JSONObject) {
        val ex = r.optJSONArray("exits") ?: JSONArray()
        if (ex.length() == 0) body.addView(HrUi.emptyCard(this, "No resignation."))
        for (i in 0 until ex.length()) {
            val x = ex.getJSONObject(i)
            val st = x.optString("status")
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(txt(x.optString("emp_name"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            val (fg, bg) = HrUi.statusColors(if (st == "REQUESTED") "PENDING" else if (st == "ACCEPTED") "LEAVE" else if (st == "RETAINED") "APPROVED" else "CANCELLED")
            top.addView(pill(st, fg, bg))
            c.addView(top)
            c.addView(txt("Asked " + x.optString("asked_at") + (if (x.optString("last_day").isNotEmpty()) "  •  last day " + x.optString("last_day") else if (x.optString("asked_last_day").isNotEmpty()) "  •  wants " + x.optString("asked_last_day") else ""), 12f, C.NAVY, BOLD).apply { setPadding(0, dp(4), 0, 0) })
            c.addView(txt(x.optString("reason"), 12f, C.TEXT, REGULAR).apply { setPadding(0, dp(4), 0, 0) })
            if (x.optString("hr_note").isNotEmpty()) c.addView(txt("HR: " + x.optString("hr_note"), 12f, C.MUTED, REGULAR))
            val id = x.optInt("id")
            if (st == "REQUESTED") {
                val b = hbox().apply { setPadding(0, dp(10), 0, 0) }
                b.addView(pillBtn("Accept", C.GREEN, Color.WHITE, R.drawable.ic_check, 42).apply { setOnClickListener { exitAccept(id) } }, lpWeight(this, 1f, 8))
                b.addView(pillBtn("Talked, staying", Color.WHITE, C.NAVY, 0, 42).apply {
                    setOnClickListener { askNote("Note") { n -> act(JSONObject().put("sub", "hr_exit_decide").put("exit_id", id).put("action", "reject").put("note", n)) } }
                }, lpWeight(this))
                c.addView(b)
            } else if (st == "ACCEPTED") {
                c.addView(pillBtn("Exit complete (handover done)", C.NAVY, Color.WHITE, R.drawable.ic_check, 42).apply {
                    setOnClickListener { act(JSONObject().put("sub", "hr_exit_decide").put("exit_id", id).put("action", "complete")) }
                }, lpMW(10, 0, this))
                c.addView(txt("Tick the exit checklist (SIM, laptop, leads handover...) in the HR panel on the website.", 11f, C.MUTED, REGULAR).apply { setPadding(0, dp(6), 0, 0) })
            }
            body.addView(c, lpMW(0, 8, this))
        }
    }

    private fun exitAccept(id: Int) {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 30) }
        val def = String.format(Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
        pickDay(def) { d -> act(JSONObject().put("sub", "hr_exit_decide").put("exit_id", id).put("action", "accept").put("last_day", d)) }
        Toast.makeText(this, "Choose the last working day", Toast.LENGTH_SHORT).show()
    }

    private fun askNote(title: String, done: (String) -> Unit) {
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val wrap = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        AlertDialog.Builder(this).setTitle(title).setView(wrap).setPositiveButton("Save") { _, _ -> done(e.text.toString()) }.setNegativeButton("Cancel", null).show()
    }

    private fun renderComplaints(r: JSONObject) {
        webNote("Anonymous: the CRM does not save who sent it. Your reply is shown to the sender with their secret code." + if (session.isAdmin()) "" else " Complaints sent only to Admin are not shown here.")
        val list = r.optJSONArray("complaints") ?: JSONArray()
        if (list.length() == 0) body.addView(HrUi.emptyCard(this, "No complaint. 🙂"))
        val names = mapOf("OPEN" to "Open", "IN_PROGRESS" to "Working on it", "CLOSED" to "Closed")
        for (i in 0 until list.length()) {
            val x = list.getJSONObject(i)
            val c = card(14, Color.WHITE, 20)
            val top = hbox()
            top.addView(txt(x.optString("category"), 14f, C.TEXT, BOLD, 1), lpWeight(this))
            val st = x.optString("status")
            top.addView(pill(names[st] ?: st, if (st == "CLOSED") C.GREEN else C.RED, if (st == "CLOSED") C.GREEN_BG else C.RED_BG))
            c.addView(top)
            c.addView(txt(x.optString("sent_on") + "  •  to " + x.optString("send_to"), 11f, C.HINT, REGULAR))
            c.addView(txt(x.optString("message"), 13f, C.TEXT, REGULAR).apply { setPadding(0, dp(6), 0, 0) })
            if (x.optString("reply").isNotEmpty()) c.addView(txt("Reply: " + x.optString("reply"), 12f, C.GREEN, MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
            val id = x.optInt("id")
            c.setOnClickListener {
                val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
                val e = EditText(this).apply { setText(x.optString("reply")); hint = "Reply / action taken"; minLines = 2; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
                box.addView(e)
                val sp = Spinner(this).apply { adapter = ArrayAdapter(this@HrActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Working on it", "Solved / closed", "Open")) }
                box.addView(sp)
                AlertDialog.Builder(this).setTitle("Reply").setView(box).setPositiveButton("Save") { _, _ ->
                    act(JSONObject().put("sub", "hr_complaint_reply").put("complaint_id", id).put("reply", e.text.toString())
                        .put("state", listOf("IN_PROGRESS", "CLOSED", "OPEN")[sp.selectedItemPosition.coerceIn(0, 2)]))
                }.setNegativeButton("Cancel", null).show()
            }
            body.addView(c, lpMW(0, 8, this))
        }
    }
}