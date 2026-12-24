package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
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
import java.text.SimpleDateFormat
import java.util.*

class LeadDetailActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private var lead = JSONObject()
    private var leadId = 0
    private var remarks = JSONArray()

    // form state
    private var fStatus = ""
    private var fPrio = ""
    private var fDate = ""
    private var fTime = ""
    private var fVisit = ""
    // [v10.20] hand the lead to another employee (site visit / sales)
    private var fHandId = 0
    private var fHandName = ""
    // [v10.20] native lead options (same as the website card): site visits, brochures, call recordings
    private var tools = JSONObject()
    private var player: android.media.MediaPlayer? = null
    private var budgetEt: EditText? = null
    private var bhkEt: EditText? = null
    private var remarkEt: EditText? = null
    private var calling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        try { lead = JSONObject(intent.getStringExtra("lead_json") ?: "{}") } catch (e: Exception) { }
        leadId = intent.getIntExtra("lead_id", lead.optInt("id", 0))

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = vbox()
        col.addView(RsbNav.topBar(this, if (leadId > 0) "Lead #$leadId" else "Lead", "Client details"))
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(110)) }
        sc.addView(body)
        col.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(col)
        RsbNav.attachFooter(this, root, RsbNav.LEADS)
        setContentView(root)

        if (lead.has("id")) { fillForm(); render() }
        else body.addView(txt("Loading…", 14f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(80), 0, 0) })
        load(autoCall = intent.getBooleanExtra("auto_call", false))
    }

    private fun load(autoCall: Boolean = false) {
        if (leadId <= 0) return
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "lead_get").put("lead_id", leadId))
            if (res.optString("status") == "success") {
                lead = res.optJSONObject("lead") ?: lead
                fillForm()
            } else if (!lead.has("id")) {
                body.removeAllViews()
                body.addView(card(22).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    addView(txt("Can't open this lead", 15f, C.TEXT, BOLD))
                    addView(txt(res.optString("message", "Please check the internet."), 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(6), 0, 0); gravity = Gravity.CENTER })
                })
                return@launch
            }
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "lead_remarks").put("lead_id", leadId))
            remarks = r.optJSONArray("remarks") ?: JSONArray()
            val t = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "lead_tools").put("lead_id", leadId))
            if (t.optString("status") == "success") tools = t
            render()
            if (autoCall) startCall()
        }
    }

    private fun fillForm() {
        fStatus = lead.optString("lead_status", cleanStatus(lead.optString("status")))
        fPrio = lead.optString("priority")
        fDate = lead.optString("followup_date")
        fTime = lead.optString("followup_time")
        fVisit = lead.optString("site_visit_date")
    }

    private fun render() {
        body.removeAllViews()
        val name = lead.optString("client_name", "Buyer").replace(" (Duplicate / Already Enquired)", "")

        // Hero
        val hero = card(18, C.NAVY, 28)
        val top = hbox()
        top.addView(avatar(name, 56, 18))
        top.addView(vbox().apply {
            setPadding(dp(14), 0, 0, 0)
            addView(txt(name, 19f, Color.WHITE, BOLD, 1))
            addView(txt(lead.optString("masked_phone"), 13f, Color.parseColor("#C9CEDD"), MEDIUM, 1).apply { setPadding(0, dp(4), 0, 0) })
        }, lpWeight(this))
        hero.addView(top)
        val tags = hbox().apply { setPadding(0, dp(14), 0, dp(16)) }
        val sc = statusColors(fStatus)
        tags.addView(pill(fStatus, sc.first, sc.second))
        tags.addView(spacer(6, 1))
        val pc = prioColors(lead.optString("priority"))
        tags.addView(pill(lead.optString("priority"), pc.first, pc.second))
        if (lead.optBoolean("is_duplicate")) { tags.addView(spacer(6, 1)); tags.addView(pill("Repeat enquiry", C.RED, C.RED_BG)) }
        // [v10.20] handed over for a site visit: presales sees who has it now, the taker sees who gave it
        if (lead.optString("handover_label").isNotEmpty()) { tags.addView(spacer(6, 1)); tags.addView(pill(lead.optString("handover_label"), C.BLUE, C.BLUE_BG)) }
        hero.addView(hScroll(tags))
        hero.addView(hbox().apply {
            addView(pillBtn("Call now", C.GOLD, C.NAVY, R.drawable.ic_call, 50).apply { setOnClickListener { startCall() } }, lpWeight(this@LeadDetailActivity, 1f, 10))
            addView(pillBtn("WhatsApp", C.WA, Color.WHITE, R.drawable.ic_chat, 50).apply {
                setOnClickListener {
                    startActivity(Intent(this@LeadDetailActivity, WhatsAppChatActivity::class.java)
                        .putExtra("lead_id", leadId).putExtra("client_name", name))
                }
            }, lpWeight(this@LeadDetailActivity))
        })
        // [v10.18] Client's other numbers: add one, choose which number gets WhatsApp / Calls (numbers stay hidden)
        hero.addView(pillBtn("Client numbers (WhatsApp / Call)", Color.WHITE, C.NAVY, R.drawable.ic_call, 44).apply {
            setOnClickListener { showNumbers(null) }
        }, lpMW(10, 0, this))
        // [v10.17] Site visit: completed only with a photo taken at the site (+ location)
        val stLow = cleanStatus(lead.optString("status")).lowercase()
        if (!session.isAdmin() && stLow.contains("site visit") && !stLow.contains("done")) {
            hero.addView(pillBtn("Complete site visit (photo at site)", Color.WHITE, C.NAVY, R.drawable.ic_check, 48).apply {
                setOnClickListener {
                    startActivity(Intent(this@LeadDetailActivity, HrWebActivity::class.java)
                        .putExtra("path", "rsb_visit_complete.php").putExtra("title", "Site visits"))
                }
            }, lpMW(10, 0, this))
        }
        body.addView(hero, lpMW(0, 14, this))
        body.addView(toolsCard(), lpMW(0, 14, this))

        // Info tiles
        val info = mutableListOf(
            Triple("Project", lead.optString("project_name"), C.SKY),
            Triple("BHK", lead.optString("bhk"), C.MINT),
            Triple("Budget", lead.optString("budget"), C.BUTTER),
            Triple("Source", lead.optString("source"), C.LILAC),
            Triple("Follow-up", (niceDate(lead.optString("followup_date")) + " " + lead.optString("followup_time")).trim().ifEmpty { "Not set" }, C.PEACH),
            Triple("Site visit", niceDate(lead.optString("site_visit_date")).ifEmpty { "Not set" }, C.ROSE)
        )
        if (session.isAdmin()) info.add(Triple("Owner", lead.optString("owner_name"), Color.WHITE))
        if (lead.optString("created_ist").isNotEmpty()) info.add(Triple("Came on", lead.optString("created_ist"), Color.WHITE))
        if (lead.optString("assigned_ist").isNotEmpty()) info.add(Triple(if (session.isAdmin()) "Assigned" else "Given to you", lead.optString("assigned_ist") + (if (lead.optString("assigned_by").isNotEmpty()) " · by " + lead.optString("assigned_by") else ""), Color.WHITE))
        info.chunked(2).forEach { pair ->
            val row = hbox()
            pair.forEachIndexed { i, (l, v, bg) ->
                row.addView(vbox().apply {
                    background = roundBg(bg, 20)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    addView(txt(l, 11f, C.MUTED, MEDIUM))
                    addView(txt(v.ifEmpty { "-" }, 14f, C.NAVY, BOLD, 2).apply { setPadding(0, dp(4), 0, 0) })
                }, lpWeight(this, 1f, if (i == 0 && pair.size > 1) 10 else 0))
            }
            if (pair.size == 1) row.addView(spacer(0, 1), lpWeight(this))
            body.addView(row, lpMW(0, 10, this))
        }
        if (lead.optString("last_remark").isNotEmpty()) {
            body.addView(card(14, Color.WHITE, 20).apply {
                addView(txt("Last note", 11f, C.MUTED, MEDIUM))
                addView(txt(lead.optString("last_remark"), 13f, C.TEXT, REGULAR, 4).apply { setPadding(0, dp(4), 0, 0) })
            }, lpMW(0, 14, this))
        }

        body.addView(updateCard(), lpMW(4, 14, this))
        body.addView(historyCard())
    }

    private fun label(t: String): TextView = txt(t, 12f, C.MUTED, BOLD).apply { setPadding(dp(2), dp(14), 0, dp(8)) }

    private fun updateCard(): LinearLayout {
        val c = card(16, Color.WHITE, 26)
        c.addView(txt("Update after the call", 16f, C.TEXT, BOLD))

        c.addView(label("Status"))
        val sRow = hbox()
        val statuses = if (LEAD_STATUSES.contains(fStatus) || fStatus.isEmpty()) LEAD_STATUSES else listOf(fStatus) + LEAD_STATUSES
        statuses.forEach { s ->
            sRow.addView(chip(s, s == fStatus).apply {
                if (s != fStatus) background = roundBg(C.BG, 99)
                setOnClickListener { saveScrollAndRender { fStatus = s } }
            })
            sRow.addView(spacer(8, 1))
        }
        c.addView(hScroll(sRow))

        c.addView(label("Priority"))
        val pRow = hbox()
        listOf("Hot", "Warm", "Cold").forEach { p ->
            pRow.addView(chip(p, p.equals(fPrio, true)).apply {
                if (!p.equals(fPrio, true)) background = roundBg(C.BG, 99)
                setOnClickListener { saveScrollAndRender { fPrio = p } }
            })
            pRow.addView(spacer(8, 1))
        }
        c.addView(pRow)

        c.addView(label("Next follow-up"))
        c.addView(hbox().apply {
            addView(pickBtn(if (fDate.isEmpty()) "Pick date" else niceDate(fDate), R.drawable.ic_calendar) { pickDate(fDate) { fDate = it } },
                lpWeight(this@LeadDetailActivity, 1f, 10))
            addView(pickBtn(fTime.ifEmpty { "Pick time" }, R.drawable.ic_history) { pickTime() }, lpWeight(this@LeadDetailActivity))
        })
        c.addView(label("Site visit date"))
        c.addView(pickBtn(if (fVisit.isEmpty()) "Pick date" else niceDate(fVisit), R.drawable.ic_place) { pickDate(fVisit) { fVisit = it } })

        if (!session.isAdmin()) {
            c.addView(label("Give lead to (site visit / sales)"))
            c.addView(pickBtn(if (fHandId > 0) "Give to: $fHandName" else "Keep with me", R.drawable.ic_person) { pickHandover() })
        }

        c.addView(label("Budget and BHK"))
        val keepBudget = budgetEt?.text?.toString()
        val keepBhk = bhkEt?.text?.toString()
        val keepRemark = remarkEt?.text?.toString()
        val bEt = input(lead.optString("budget").takeIf { it != "70 Lacs+" } ?: "", "e.g. 90 Lacs").also { if (keepBudget != null) it.setText(keepBudget) }
        val kEt = input(lead.optString("bhk").takeIf { it != "2/3 BHK" } ?: "", "e.g. 2 BHK").also { if (keepBhk != null) it.setText(keepBhk) }
        budgetEt = bEt
        bhkEt = kEt
        c.addView(hbox().apply {
            addView(bEt, lpWeight(this@LeadDetailActivity, 1f, 10))
            addView(kEt, lpWeight(this@LeadDetailActivity))
        })
        c.addView(label("What did the client say?"))
        val rEt = input("", "Write a short note").apply {
            isSingleLine = false
            minLines = 3
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            if (keepRemark != null) setText(keepRemark)
        }
        remarkEt = rEt
        c.addView(rEt)
        c.addView(pillBtn("Save update", C.NAVY, Color.WHITE, R.drawable.ic_check, 52).apply { setOnClickListener { save(this) } }, lpMW(16, 0, this))
        return c
    }

    private var scrollKeep = 0
    private fun saveScrollAndRender(change: () -> Unit) {
        val sv = body.parent as? ScrollView
        scrollKeep = sv?.scrollY ?: 0
        change()
        render()
        sv?.post { sv.scrollTo(0, scrollKeep) }
    }

    private fun input(value: String, hint: String): EditText = EditText(this).apply {
        setText(value)
        this.hint = hint
        setHintTextColor(C.HINT); setTextColor(C.TEXT); textSize = 14f
        isSingleLine = true
        background = roundBg(C.BG, 16)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }

    private fun pickBtn(label: String, iconRes: Int, onClick: () -> Unit): LinearLayout = hbox().apply {
        background = roundBg(C.BG, 16)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        isClickable = true
        addView(icon(iconRes, C.NAVY, 18))
        addView(txt(label, 14f, C.NAVY, BOLD, 1).apply { setPadding(dp(10), 0, 0, 0) })
        setOnClickListener { onClick() }
    }

    private fun pickDate(current: String, set: (String) -> Unit) {
        val cal = Calendar.getInstance()
        try { if (current.isNotEmpty()) cal.time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(current)!! } catch (e: Exception) { }
        DatePickerDialog(this, { _, y, m, d ->
            saveScrollAndRender { set(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)) }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
        }.show()
    }

    private fun pickTime() {
        val cal = Calendar.getInstance()
        TimePickerDialog(this, { _, h, m ->
            val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
            saveScrollAndRender { fTime = SimpleDateFormat("hh:mm a", Locale.US).format(c.time) }
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
    }

    private fun pickHandover() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "handover_list"))
            val arr = res.optJSONArray("people") ?: JSONArray()
            if (res.optString("status") != "success") {
                Toast.makeText(this@LeadDetailActivity, res.optString("message", "Please check the internet."), Toast.LENGTH_LONG).show()
                return@launch
            }
            val ids = ArrayList<Int>()
            val names = ArrayList<String>()
            val labels = ArrayList<String>()
            ids.add(0); names.add(""); labels.add("Keep with me")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                ids.add(o.optInt("id")); names.add(o.optString("name"))
                labels.add(o.optString("name") + (if (o.optString("role").isNotBlank()) "  ·  " + o.optString("role") else ""))
            }
            if (ids.size == 1) {
                Toast.makeText(this@LeadDetailActivity, "No other employee is active right now.", Toast.LENGTH_LONG).show()
                return@launch
            }
            AlertDialog.Builder(this@LeadDetailActivity)
                .setTitle("Give this lead to")
                .setItems(labels.toTypedArray()) { _, w ->
                    saveScrollAndRender { fHandId = ids[w]; fHandName = names[w] }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun save(btn: View) {
        if (fHandId > 0 && btn.tag != "ok") {
            AlertDialog.Builder(this)
                .setTitle("Give lead to $fHandName?")
                .setMessage("$fHandName will get this lead (with an alert in the app). You keep it in your list too.")
                .setPositiveButton("Yes, give") { _, _ -> btn.tag = "ok"; save(btn) }
                .setNegativeButton("Cancel", null)
                .show()
            return
        }
        btn.tag = null
        btn.isEnabled = false
        btn.alpha = 0.6f
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject()
                .put("sub", "update_lead")
                .put("lead_id", leadId)
                .put("lead_status", fStatus)
                .put("lead_priority", fPrio)
                .put("followup_date", fDate)
                .put("followup_time", fTime)
                .put("site_visit_date", fVisit)
                .put("client_budget", budgetEt?.text?.toString()?.trim() ?: "")
                .put("preferred_bhk", bhkEt?.text?.toString()?.trim() ?: "")
                .put("remark", remarkEt?.text?.toString()?.trim() ?: "")
                .put("handover_to", fHandId))
            btn.isEnabled = true
            btn.alpha = 1f
            if (res.optString("status") == "success") {
                Toast.makeText(this@LeadDetailActivity, if (fHandId > 0) res.optString("message", "Saved") else "Saved", Toast.LENGTH_LONG).show()
                fHandId = 0; fHandName = ""
                remarkEt?.setText("")
                budgetEt = null; bhkEt = null; remarkEt = null
                load()
            } else {
                Toast.makeText(this@LeadDetailActivity, res.optString("message", "Could not save"), Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------------------------------------------------------------- [v10.20] site visits / brochure / recordings (native)
    override fun onDestroy() { try { player?.release() } catch (e: Exception) { }; player = null; super.onDestroy() }

    private fun toolsCard(): LinearLayout {
        val c = card(16, Color.WHITE, 26)
        c.addView(txt("Site visit, brochure, recordings", 15f, C.TEXT, BOLD))
        val visits = tools.optJSONArray("visits") ?: JSONArray()
        val calls = tools.optJSONArray("calls") ?: JSONArray()
        var recN = 0
        for (i in 0 until calls.length()) if (calls.getJSONObject(i).optString("rec").isNotEmpty()) recN++
        val nextV = (0 until visits.length()).map { visits.getJSONObject(it) }.firstOrNull { it.optString("status") in listOf("Scheduled", "Confirmed") }
        if (nextV != null) c.addView(txt("Next visit: " + nextV.optString("project") + " · " + niceDate(nextV.optString("date")) + " " + nextV.optString("time"), 12f, C.NAVY, BOLD, 2).apply { setPadding(0, dp(6), 0, 0) })
        c.addView(hbox().apply {
            addView(pillBtn("Site visits (${visits.length()})", C.BUTTER, C.NAVY, R.drawable.ic_place, 46).apply { setOnClickListener { showVisits() } }, lpWeight(this@LeadDetailActivity, 1f, 8))
            addView(pillBtn("Brochure", C.MINT, C.NAVY, R.drawable.ic_send, 46).apply { setOnClickListener { showBrochures() } }, lpWeight(this@LeadDetailActivity))
        }, lpMW(10, 0, this))
        c.addView(pillBtn("Call recordings & AI audit ($recN)", C.ROSE, C.NAVY, R.drawable.ic_mic, 46).apply { setOnClickListener { showRecordings() } }, lpMW(8, 0, this))
        return c
    }

    private fun sheet(title: String, content: View): AlertDialog {
        val sv = ScrollView(this)
        sv.addView(content)
        return AlertDialog.Builder(this).setTitle(title).setView(sv).setNegativeButton("Close", null).show()
    }

    private fun toolsReload(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        load()
    }

    private fun showVisits() {
        val visits = tools.optJSONArray("visits") ?: JSONArray()
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), dp(10)) }
        var dlg: AlertDialog? = null
        box.addView(pillBtn("Schedule new site visit", C.NAVY, Color.WHITE, R.drawable.ic_add, 46).apply {
            setOnClickListener { dlg?.dismiss(); visitForm(null) }
        })
        if (visits.length() == 0) box.addView(txt("No site visit yet.", 13f, C.MUTED, REGULAR).apply { setPadding(0, dp(12), 0, 0) })
        for (i in 0 until visits.length()) {
            val v = visits.getJSONObject(i)
            val vc = vbox().apply { background = roundBg(C.BG, 18); setPadding(dp(14), dp(12), dp(14), dp(12)) }
            vc.addView(txt(v.optString("code") + " · " + v.optString("status"), 11f, C.MUTED, BOLD, 1))
            vc.addView(txt(v.optString("project") + (if (v.optString("location").isNotEmpty()) " (" + v.optString("location") + ")" else ""), 14f, C.NAVY, BOLD, 2).apply { setPadding(0, dp(3), 0, 0) })
            vc.addView(txt(niceDate(v.optString("date")) + "  " + v.optString("time") + (if (v.optString("meeting_point").isNotEmpty()) "  · Meet: " + v.optString("meeting_point") else ""), 12f, C.TEXT, MEDIUM, 2).apply { setPadding(0, dp(3), 0, 0) })
            val team = v.optJSONArray("team") ?: JSONArray()
            val names = (0 until team.length()).map { team.getJSONObject(it).optString("name") }
            if (names.isNotEmpty()) vc.addView(txt("Team: " + names.joinToString(", "), 12f, C.MUTED, MEDIUM, 2).apply { setPadding(0, dp(3), 0, 0) })
            val fb = v.optJSONArray("feedback") ?: JSONArray()
            for (j in 0 until fb.length()) {
                val f = fb.getJSONObject(j)
                vc.addView(txt("📝 " + f.optString("employee_name") + " (" + f.optString("customer_interest_level") + "): " + f.optString("customer_feedback"), 12f, C.TEXT, REGULAR, 4).apply { setPadding(0, dp(5), 0, 0) })
            }
            val open = v.optString("status") in listOf("Scheduled", "Confirmed")
            val acts = hbox().apply { setPadding(0, dp(8), 0, 0) }
            fun act(label: String, run: () -> Unit) {
                acts.addView(chip(label, false).apply { background = roundBg(Color.WHITE, 99); setOnClickListener { dlg?.dismiss(); run() } })
                acts.addView(spacer(6, 1))
            }
            act("Feedback") { feedbackForm(v) }
            if (open) {
                act("Edit / Reschedule") { visitForm(v) }
                if (v.optString("status") == "Scheduled") act("Confirmed") { visitStatus(v, "Confirmed") }
                act("Cancel") { visitStatus(v, "Cancelled") }
                act("No show") { visitStatus(v, "No Show") }
            }
            vc.addView(hScroll(acts))
            box.addView(vc, lpMW(10, 0, this))
        }
        dlg = sheet("Site visits", box)
    }

    private fun visitStatus(v: JSONObject, st: String) {
        val et = input("", "Reason / note (optional)")
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), 0); addView(et) }
        AlertDialog.Builder(this).setTitle(v.optString("code") + ": " + st + "?").setView(box)
            .setPositiveButton("Yes") { _, _ ->
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "visit_status").put("visit_id", v.optInt("id"))
                        .put("visit_status", st).put("remarks", et.text.toString().trim()))
                    toolsReload(res.optString("message", if (res.optString("status") == "success") "Saved" else "Could not save"))
                }
            }.setNegativeButton("Back", null).show()
    }

    private fun visitForm(v: JSONObject?) {
        val projects = tools.optJSONArray("projects") ?: JSONArray()
        val people = tools.optJSONArray("people") ?: JSONArray()
        val me = session.getEmpId()
        var projId = v?.optInt("project_id") ?: 0
        var projName = v?.optString("project") ?: lead.optString("project_name")
        var date = v?.optString("date") ?: ""
        var time = v?.optString("time") ?: "11:00 AM"
        val team = HashSet<Int>()
        (v?.optJSONArray("team") ?: JSONArray()).let { t -> for (i in 0 until t.length()) team.add(t.getJSONObject(i).optInt("id")) }
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), dp(10)) }
        val projBtn = TextView(this)
        val dateBtn = TextView(this)
        val timeBtn = TextView(this)
        fun styleBtn(t: TextView) { t.setTextColor(C.NAVY); t.textSize = 14f; t.typeface = BOLD; t.background = roundBg(C.BG, 16); t.setPadding(dp(14), dp(12), dp(14), dp(12)) }
        listOf(projBtn, dateBtn, timeBtn).forEach { styleBtn(it) }
        fun refresh() {
            projBtn.text = if (projName.isEmpty()) "Choose project" else projName
            dateBtn.text = if (date.isEmpty()) "Pick date" else niceDate(date)
            timeBtn.text = time.ifEmpty { "Pick time" }
        }
        refresh()
        val locEt = input(v?.optString("location") ?: "", "Location (if not in the list)")
        val meetEt = input(v?.optString("meeting_point") ?: "", "Meeting point (optional)")
        val noteEt = input("", "Note (optional)")
        projBtn.setOnClickListener {
            val labels = ArrayList<String>(); val ids = ArrayList<Int>(); val nm = ArrayList<String>()
            labels.add("Other site (type the name)"); ids.add(0); nm.add("")
            for (i in 0 until projects.length()) { val p = projects.getJSONObject(i); ids.add(p.optInt("id")); nm.add(p.optString("name")); labels.add(p.optString("name") + (if (p.optString("area").isNotEmpty()) "  ·  " + p.optString("area") else "")) }
            AlertDialog.Builder(this).setTitle("Project").setItems(labels.toTypedArray()) { _, w ->
                if (w == 0) {
                    val et = input("", "Site / project name")
                    AlertDialog.Builder(this).setTitle("Site name").setView(vbox().apply { setPadding(dp(18), dp(6), dp(18), 0); addView(et) })
                        .setPositiveButton("OK") { _, _ -> projId = 0; projName = et.text.toString().trim(); refresh() }.setNegativeButton("Back", null).show()
                } else { projId = ids[w]; projName = nm[w]; refresh() }
            }.show()
        }
        dateBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            try { if (date.isNotEmpty()) cal.time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!! } catch (e: Exception) { }
            DatePickerDialog(this, { _, y, m, d -> date = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d); refresh() },
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
        }
        timeBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            TimePickerDialog(this, { _, h, m ->
                val cc = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }
                time = SimpleDateFormat("hh:mm a", Locale.US).format(cc.time); refresh()
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false).show()
        }
        box.addView(label("Project")); box.addView(projBtn)
        box.addView(label("Date and time"))
        box.addView(hbox().apply { addView(dateBtn, lpWeight(this@LeadDetailActivity, 1f, 8)); addView(timeBtn, lpWeight(this@LeadDetailActivity)) })
        box.addView(label("Location")); box.addView(locEt)
        box.addView(label("Meeting point")); box.addView(meetEt)
        box.addView(label("Who comes on the visit"))
        for (i in 0 until people.length()) {
            val p = people.getJSONObject(i)
            val pid = p.optInt("id")
            if (pid == me) continue
            box.addView(CheckBox(this).apply {
                text = p.optString("name") + (if (p.optString("role").isNotBlank()) "  ·  " + p.optString("role") else "")
                setTextColor(C.TEXT); isChecked = team.contains(pid)
                setOnCheckedChangeListener { _, on -> if (on) team.add(pid) else team.remove(pid) }
            })
        }
        box.addView(label("Note")); box.addView(noteEt)
        val sv = ScrollView(this); sv.addView(box)
        val d = AlertDialog.Builder(this).setTitle(if (v == null) "New site visit" else "Edit " + v.optString("code")).setView(sv)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (projName.isEmpty()) { Toast.makeText(this, "Please choose the project", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            if (date.isEmpty()) { Toast.makeText(this, "Please pick the date", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            val ids = JSONArray(); team.filter { it != me }.forEach { ids.put(it) }
            lifecycleScope.launch {
                val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "visit_save").put("lead_id", leadId).put("visit_id", v?.optInt("id") ?: 0)
                    .put("project_id", projId).put("project_name", projName).put("site_location", locEt.text.toString().trim())
                    .put("visit_date", date).put("visit_time", time).put("meeting_point", meetEt.text.toString().trim())
                    .put("visit_notes", noteEt.text.toString().trim()).put("team_ids", ids))
                if (res.optString("status") == "success") { d.dismiss(); toolsReload(res.optString("message", "Saved")) }
                else Toast.makeText(this@LeadDetailActivity, res.optString("message", "Could not save"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun feedbackForm(v: JSONObject) {
        var interest = "Medium"
        var next = ""
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), dp(10)) }
        val iRow = hbox()
        val levels = listOf("High", "Medium", "Low", "Not Interested")
        val chips = levels.map { lv -> chip(lv, lv == interest) }
        chips.forEachIndexed { i, ch ->
            if (levels[i] != interest) ch.background = roundBg(C.BG, 99)
            ch.setOnClickListener {
                interest = levels[i]
                chips.forEachIndexed { k, o -> o.background = roundBg(if (k == i) C.NAVY else C.BG, 99); o.setTextColor(if (k == i) Color.WHITE else C.TEXT) }
            }
            iRow.addView(ch); iRow.addView(spacer(6, 1))
        }
        val fbEt = input("", "What did the client say?").apply { isSingleLine = false; minLines = 3; gravity = Gravity.TOP }
        val unitEt = input("", "Flat / unit liked (optional)")
        val budEt = input("", "Budget talk (optional)")
        val objEt = input("", "Doubts / objections (optional)")
        val nextBtn = TextView(this).apply { text = "Next follow-up date (optional)"; setTextColor(C.NAVY); textSize = 14f; typeface = BOLD; background = roundBg(C.BG, 16); setPadding(dp(14), dp(12), dp(14), dp(12)) }
        nextBtn.setOnClickListener {
            val cal = Calendar.getInstance()
            DatePickerDialog(this, { _, y, m, d -> next = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d); nextBtn.text = "Next follow-up: " + niceDate(next) },
                cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
        }
        box.addView(label("Client interest")); box.addView(hScroll(iRow))
        box.addView(label("Feedback")); box.addView(fbEt)
        box.addView(label("Details")); box.addView(unitEt); box.addView(spacer(1, 8)); box.addView(budEt); box.addView(spacer(1, 8)); box.addView(objEt)
        box.addView(label("Next follow-up")); box.addView(nextBtn)
        val sv = ScrollView(this); sv.addView(box)
        val d = AlertDialog.Builder(this).setTitle("Visit feedback · " + v.optString("code")).setView(sv)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null).show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (fbEt.text.toString().isBlank()) { Toast.makeText(this, "Please write what the client said", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            lifecycleScope.launch {
                val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "visit_feedback").put("visit_id", v.optInt("id"))
                    .put("interest", interest).put("customer_feedback", fbEt.text.toString().trim()).put("property_interested", unitEt.text.toString().trim())
                    .put("budget_discussion", budEt.text.toString().trim()).put("objections", objEt.text.toString().trim()).put("next_followup_date", next))
                if (res.optString("status") == "success") { d.dismiss(); toolsReload("Feedback saved") }
                else Toast.makeText(this@LeadDetailActivity, res.optString("message", "Could not save"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showBrochures() {
        val kits = tools.optJSONArray("kits") ?: JSONArray()
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), dp(10)) }
        val search = input("", "Search: project, BHK, area")
        val list = vbox()
        var dlg: AlertDialog? = null
        fun fill(q: String) {
            list.removeAllViews()
            val ql = q.lowercase().trim()
            var n = 0
            for (i in 0 until kits.length()) {
                val k = kits.getJSONObject(i)
                val hay = (k.optString("name") + " " + k.optString("area") + " " + k.optString("bhk") + " " + k.optString("keys") + " " + k.optString("price")).lowercase()
                if (ql.isNotEmpty() && !hay.contains(ql)) continue
                n++
                val kc = vbox().apply { background = roundBg(C.BG, 18); setPadding(dp(14), dp(12), dp(14), dp(12)) }
                kc.addView(txt(k.optString("name"), 14f, C.NAVY, BOLD, 2))
                kc.addView(txt(listOf(k.optString("area"), k.optString("bhk"), k.optString("price")).filter { it.isNotBlank() }.joinToString("  ·  "), 12f, C.MUTED, MEDIUM, 2).apply { setPadding(0, dp(3), 0, 0) })
                kc.addView(pillBtn("Send on WhatsApp", C.WA, Color.WHITE, R.drawable.ic_send, 40).apply {
                    setOnClickListener {
                        AlertDialog.Builder(this@LeadDetailActivity).setTitle("Send " + k.optString("name") + " brochure to the client?")
                            .setPositiveButton("Send") { _, _ ->
                                lifecycleScope.launch {
                                    val res = ApiClient.postJson(ApiClient.WA_API_URL, JSONObject().put("wa_action", "send_masked_wa_message").put("lead_id", leadId)
                                        .put("send_mode", "project_kit").put("kit_id", k.optInt("id")))
                                    Toast.makeText(this@LeadDetailActivity, if (res.optString("status") == "success") "Brochure sent on WhatsApp" else res.optString("message", "Not sent"), Toast.LENGTH_LONG).show()
                                    if (res.optString("status") == "success") { dlg?.dismiss(); load() }
                                }
                            }.setNegativeButton("Back", null).show()
                    }
                }, lpMW(8, 0, this@LeadDetailActivity))
                list.addView(kc, lpMW(10, 0, this@LeadDetailActivity))
            }
            if (n == 0) list.addView(txt("No matching project.", 13f, C.MUTED, REGULAR).apply { setPadding(0, dp(12), 0, 0) })
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) { fill(e?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
        box.addView(search); box.addView(list)
        fill("")
        dlg = sheet("Send project brochure", box)
    }

    private fun showRecordings() {
        val calls = tools.optJSONArray("calls") ?: JSONArray()
        val box = vbox().apply { setPadding(dp(18), dp(6), dp(18), dp(10)) }
        if (calls.length() == 0) box.addView(txt("No calls on this lead yet.", 13f, C.MUTED, REGULAR))
        var playingBtn: TextView? = null
        for (i in 0 until calls.length()) {
            val cl = calls.getJSONObject(i)
            val cc = vbox().apply { background = roundBg(C.BG, 18); setPadding(dp(14), dp(12), dp(14), dp(12)) }
            val dur = cl.optInt("dur")
            cc.addView(txt(cl.optString("mode") + " · " + cl.optString("status") + " · " + (if (dur > 0) String.format(Locale.US, "%d:%02d", dur / 60, dur % 60) else "0:00"), 13f, C.NAVY, BOLD, 1))
            cc.addView(txt(cl.optString("time") + (if (cl.optString("by").isNotEmpty()) " · " + cl.optString("by") else ""), 11f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
            if (cl.optString("ai_score").isNotEmpty() || cl.optString("ai_mood").isNotEmpty())
                cc.addView(txt("AI audit: " + listOf(cl.optString("ai_mood"), if (cl.optString("ai_score").isNotEmpty()) "score " + cl.optString("ai_score") else "").filter { it.isNotBlank() }.joinToString(" · "), 12f, C.TEXT, BOLD, 1).apply { setPadding(0, dp(5), 0, 0) })
            if (cl.optString("ai_note").isNotEmpty()) cc.addView(txt(cl.optString("ai_note"), 12f, C.TEXT, REGULAR, 6).apply { setPadding(0, dp(3), 0, 0) })
            val rec = cl.optString("rec")
            if (rec.isNotEmpty()) {
                val b = chip("▶ Play recording", false).apply { background = roundBg(Color.WHITE, 99) }
                b.setOnClickListener {
                    if (playingBtn == b) {
                        try { player?.stop(); player?.release() } catch (e: Exception) { }
                        player = null; b.text = "▶ Play recording"; playingBtn = null
                        return@setOnClickListener
                    }
                    try { player?.stop(); player?.release() } catch (e: Exception) { }
                    playingBtn?.text = "▶ Play recording"
                    b.text = "Loading…"
                    playingBtn = b
                    player = android.media.MediaPlayer().apply {
                        try {
                            setAudioAttributes(android.media.AudioAttributes.Builder().setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            setDataSource(rec)
                            setOnPreparedListener { it.start(); b.text = "■ Stop" }
                            setOnCompletionListener { b.text = "▶ Play recording"; if (playingBtn == b) playingBtn = null }
                            setOnErrorListener { _, _, _ -> b.text = "▶ Play recording"; Toast.makeText(this@LeadDetailActivity, "Recording could not play", Toast.LENGTH_SHORT).show(); true }
                            prepareAsync()
                        } catch (e: Exception) { b.text = "▶ Play recording"; Toast.makeText(this@LeadDetailActivity, "Recording could not play", Toast.LENGTH_SHORT).show() }
                    }
                }
                cc.addView(b, lpMW(8, 0, this))
            } else cc.addView(txt("No recording", 11f, C.HINT, MEDIUM).apply { setPadding(0, dp(5), 0, 0) })
            box.addView(cc, lpMW(10, 0, this))
        }
        sheet("Call recordings", box).setOnDismissListener {
            try { player?.stop(); player?.release() } catch (e: Exception) { }
            player = null
        }
    }

    private fun historyCard(): LinearLayout {
        val c = card(16, Color.WHITE, 26)
        c.addView(txt("History", 16f, C.TEXT, BOLD))
        if (remarks.length() == 0) {
            c.addView(txt("No notes yet.", 12f, C.MUTED, REGULAR).apply { setPadding(0, dp(10), 0, 0) })
            return c
        }
        for (i in 0 until remarks.length()) {
            val r = remarks.getJSONObject(i)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, 0) }
            row.addView(vbox().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(View(context).apply { background = ovalBg(if (i == 0) C.GOLD else C.LINE) }, LinearLayout.LayoutParams(dp(12), dp(12)).apply { topMargin = dp(3) })
                if (i < remarks.length() - 1) addView(View(context).apply { setBackgroundColor(C.LINE) }, LinearLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT))
            }, LinearLayout.LayoutParams(dp(16), ViewGroup.LayoutParams.MATCH_PARENT))
            row.addView(vbox().apply {
                setPadding(dp(12), 0, 0, 0)
                addView(txt(listOf(r.optString("lead_status"), r.optString("emp_name")).filter { it.isNotBlank() }.joinToString("  •  "), 12f, C.NAVY, BOLD, 1))
                addView(txt(r.optString("remark_text"), 13f, C.TEXT, REGULAR, 6).apply { setPadding(0, dp(4), 0, dp(3)) })
                addView(txt(r.optString("time_ist"), 11f, C.HINT, MEDIUM))
            }, lpWeight(this))
            c.addView(row)
        }
        return c
    }

    private fun niceDate(s: String): String {
        if (s.isEmpty()) return ""
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val d = f.parse(s)!!
            val today = f.format(Date())
            val tomorrow = f.format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }.time)
            when (s) { today -> "Today"; tomorrow -> "Tomorrow"; else -> SimpleDateFormat("d MMM yyyy", Locale.US).format(d) }
        } catch (e: Exception) { s }
    }

    /** Cloud call: the office line rings the staff phone first, then connects the client. The number is never shown. */
    private var numbersDlg: AlertDialog? = null

    private fun altApi(body: JSONObject, done: (JSONObject) -> Unit) {
        lifecycleScope.launch { done(ApiClient.postJson(ApiClient.BASE + "/rsb_lead_alt_phone.php", body.put("lead_id", leadId))) }
    }

    // List of the client numbers (masked). Tap a choice to send WhatsApp / Calls to that number, or add another number.
    private fun showNumbers(note: String?) {
        if (leadId <= 0) return
        altApi(JSONObject().put("action", "list")) { d ->
            if (d.optString("status") != "ok") {
                Toast.makeText(this, d.optString("message", "Could not load numbers."), Toast.LENGTH_LONG).show(); return@altApi
            }
            numbersDlg?.dismiss()
            val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), dp(4)) }
            if (!note.isNullOrEmpty()) box.addView(txt(note, 13f, C.NAVY, BOLD).apply {
                background = roundBg(C.MINT, 12); setPadding(dp(10), dp(8), dp(10), dp(8))
            }, lpMW(0, 10, this))
            box.addView(txt("Numbers stay hidden. Choose which number gets WhatsApp and which gets Calls.", 12f, C.MUTED), lpMW(0, 8, this))
            val nums = d.optJSONArray("numbers") ?: JSONArray()
            for (i in 0 until nums.length()) {
                val n = nums.optJSONObject(i) ?: continue
                val id = n.optInt("id")
                val row = vbox().apply { background = roundBg(Color.parseColor("#F1F5F9"), 14); setPadding(dp(12), dp(10), dp(12), dp(10)) }
                row.addView(txt(n.optString("masked"), 15f, C.TEXT, BOLD, 1))
                val by = n.optString("by")
                row.addView(txt(n.optString("label") + (if (by.isNotEmpty()) " · added by $by" else ""), 11f, C.MUTED, MEDIUM, 2))
                val btns = hbox().apply { setPadding(0, dp(8), 0, 0) }
                val wa = n.optBoolean("wa"); val cl = n.optBoolean("call")
                btns.addView(chip(if (wa) "✓ WhatsApp here" else "WhatsApp here", wa).apply {
                    setOnClickListener { if (!wa) altApi(JSONObject().put("action", "use").put("alt_id", id).put("for", "wa")) { r -> showNumbers(r.optString("message")) } }
                })
                btns.addView(spacer(8, 1))
                btns.addView(chip(if (cl) "✓ Calls here" else "Calls here", cl).apply {
                    setOnClickListener { if (!cl) altApi(JSONObject().put("action", "use").put("alt_id", id).put("for", "call")) { r -> showNumbers(r.optString("message")) } }
                })
                if (n.optBoolean("can_remove")) {
                    btns.addView(spacer(8, 1))
                    btns.addView(chip("Remove", false).apply {
                        setOnClickListener {
                            AlertDialog.Builder(this@LeadDetailActivity).setTitle("Remove this number?")
                                .setPositiveButton("Remove") { _, _ -> altApi(JSONObject().put("action", "remove").put("alt_id", id)) { r -> showNumbers(r.optString("message")) } }
                                .setNegativeButton("Cancel", null).show()
                        }
                    })
                }
                row.addView(hScroll(btns))
                box.addView(row, lpMW(0, 8, this))
            }
            box.addView(txt("Add another number", 14f, C.TEXT, BOLD).apply { setPadding(0, dp(10), 0, dp(4)) })
            val ph = EditText(this).apply { hint = "10-digit mobile"; inputType = InputType.TYPE_CLASS_PHONE; filters = arrayOf(android.text.InputFilter.LengthFilter(14)) }
            val lb = EditText(this).apply { hint = "Note (e.g. WhatsApp, wife)"; filters = arrayOf(android.text.InputFilter.LengthFilter(40)) }
            val cbWa = CheckBox(this).apply { text = "Send WhatsApp to this number"; isChecked = true }
            val cbCall = CheckBox(this).apply { text = "Calls go to this number" }
            box.addView(ph); box.addView(lb); box.addView(cbWa); box.addView(cbCall)
            box.addView(pillBtn("Save number", C.WA, Color.WHITE, R.drawable.ic_check, 46).apply {
                setOnClickListener {
                    altApi(JSONObject().put("action", "add").put("phone", ph.text.toString()).put("label", lb.text.toString())
                        .put("use_wa", if (cbWa.isChecked) 1 else 0).put("use_call", if (cbCall.isChecked) 1 else 0)) { r ->
                        if (r.optString("status") == "ok") showNumbers(r.optString("message"))
                        else Toast.makeText(this@LeadDetailActivity, r.optString("message", "Could not save."), Toast.LENGTH_LONG).show()
                    }
                }
            }, lpMW(8, 8, this))
            numbersDlg = AlertDialog.Builder(this)
                .setTitle("Client numbers")
                .setView(ScrollView(this).apply { addView(box) })
                .setPositiveButton("Close", null)
                .show()
        }
    }

    private fun startCall() {
        if (calling || leadId <= 0) return
        calling = true
        val name = lead.optString("client_name", "Client").replace(" (Duplicate / Already Enquired)", "")
        val dlg = AlertDialog.Builder(this)
            .setTitle("Calling $name")
            .setMessage("Your phone will ring from the office line in a few seconds. Pick it up to talk to the client.")
            .setPositiveButton("OK", null)
            .create()
        dlg.show()
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.CALL_API_URL, JSONObject()
                .put("action", "initiate_virtual_call")
                .put("lead_id", leadId)
                .put("client_name", name))
            calling = false
            val ok = res.optString("status") == "success"
            if (dlg.isShowing) dlg.setMessage(if (ok) "Your phone will ring now from the office line. Pick it up to talk to the client."
                                              else res.optString("message", "Call could not start. Please try again."))
        }
    }
}
