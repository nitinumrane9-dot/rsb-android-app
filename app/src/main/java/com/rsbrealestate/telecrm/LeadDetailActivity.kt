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
            // [v10.20] every option of the website lead card (site visits + team, brochure, recordings, multi-assign)
            c.addView(pillBtn("All website options (site visit, team, brochure)", C.BG, C.NAVY, R.drawable.ic_place, 46).apply {
                setOnClickListener {
                    startActivity(Intent(this@LeadDetailActivity, HrWebActivity::class.java)
                        .putExtra("path", "employee_dashboard.php?focus=$leadId").putExtra("title", "Lead #$leadId"))
                }
            }, lpMW(12, 0, this@LeadDetailActivity))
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
