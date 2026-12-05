package com.rsb.realestate.crm

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

data class LeadItem(
    val id: Int,
    val clientName: String,
    val maskedPhone: String,
    val projectName: String,
    val bhk: String,
    val budget: String,
    val status: String,
    val source: String,
    val lastRemark: String,
    val ownerName: String
)

data class EmpOption(val id: Int, val name: String)

class DashboardActivity : AppCompatActivity() {

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var layoutHomeSection: LinearLayout
    private lateinit var layoutLeadsSection: LinearLayout
    private lateinit var tvEmpHeader: TextView
    private lateinit var tvEmpRole: TextView
    private lateinit var tvEmpEmail: TextView
    private lateinit var tvVirtualLine: TextView
    private lateinit var ivEmpPhoto: ImageView
    private lateinit var tvFormLeadCount: TextView
    private lateinit var tvFollowUpCount: TextView
    private lateinit var tvVisitCount: TextView
    private lateinit var tvCardLeadsBig: TextView
    private lateinit var tvCardSummaryBig: TextView
    private lateinit var tvCardVisitsBig: TextView
    private lateinit var recyclerView: RecyclerView
    private lateinit var etSearch: EditText

    private lateinit var tabHomePill: TextView
    private lateinit var tabLeadsPill: TextView
    private lateinit var tabChatPill: TextView

    private lateinit var chipAll: TextView
    private lateinit var chipNew: TextView
    private lateinit var chipFollow: TextView
    private lateinit var chipVisit: TextView

    private val allLeads = mutableListOf<LeadItem>()
    private val filteredLeads = mutableListOf<LeadItem>()
    private val empList = mutableListOf<EmpOption>()
    private lateinit var adapter: LeadsAdapter

    private var empId = 0
    private var empName = "Advisor"
    private var isAdmin = false
    private var activeStageFilter = "ALL"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"
        val savedRole = prefs.getString("emp_role", "Property Advisor") ?: "Property Advisor"
        val savedEmail = prefs.getString("emp_email", "") ?: ""
        val savedLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val savedPhoto = prefs.getString("photo_url", "") ?: ""

        swipeRefresh = findViewById(R.id.swipeDashboard)
        layoutHomeSection = findViewById(R.id.layoutHomeSection)
        layoutLeadsSection = findViewById(R.id.layoutLeadsSection)
        tvEmpHeader = findViewById(R.id.tvEmpHeader)
        tvEmpRole = findViewById(R.id.tvEmpRole)
        tvEmpEmail = findViewById(R.id.tvEmpEmail)
        tvVirtualLine = findViewById(R.id.tvVirtualLine)
        ivEmpPhoto = findViewById(R.id.ivEmpPhoto)
        tvFormLeadCount = findViewById(R.id.tvFormLeadCount)
        tvFollowUpCount = findViewById(R.id.tvFollowUpCount)
        tvVisitCount = findViewById(R.id.tvVisitCount)
        tvCardLeadsBig = findViewById(R.id.tvCardLeadsBig)
        tvCardSummaryBig = findViewById(R.id.tvCardSummaryBig)
        tvCardVisitsBig = findViewById(R.id.tvCardVisitsBig)
        recyclerView = findViewById(R.id.rvLeads)
        etSearch = findViewById(R.id.etSearchLeads)

        tabHomePill = findViewById(R.id.tabHomePill)
        tabLeadsPill = findViewById(R.id.tabLeadsPill)
        tabChatPill = findViewById(R.id.tabChatPill)

        chipAll = findViewById(R.id.chipAll)
        chipNew = findViewById(R.id.chipNew)
        chipFollow = findViewById(R.id.chipFollow)
        chipVisit = findViewById(R.id.chipVisit)

        tvEmpHeader.text = empName
        tvEmpRole.text = savedRole
        tvEmpEmail.text = savedEmail
        tvVirtualLine.text = savedLine
        if (savedPhoto.isNotEmpty()) loadProfileBitmap(savedPhoto)

        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            prefs.edit().clear().apply()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        findViewById<Button>(R.id.btnAddNewLead).setOnClickListener {
            showAddLeadDialog()
        }

        // Bottom Floating Pill Tabs
        tabHomePill.setOnClickListener { switchMainTab(0) }
        tabLeadsPill.setOnClickListener { switchMainTab(1) }
        tabChatPill.setOnClickListener {
            val intent = Intent(this, WhatsAppChatActivity::class.java)
            intent.putExtra("lead_id", if (allLeads.isNotEmpty()) allLeads[0].id else 0)
            intent.putExtra("client_name", if (allLeads.isNotEmpty()) allLeads[0].clientName else "Messages")
            intent.putExtra("masked_phone", if (allLeads.isNotEmpty()) allLeads[0].maskedPhone else "+91 ••••••••")
            startActivity(intent)
        }

        // Pastel Cards on Home Screen
        findViewById<LinearLayout>(R.id.cardPastelLeads).setOnClickListener {
            switchMainTab(1)
            setStageChip("ALL")
        }
        findViewById<LinearLayout>(R.id.cardPastelFollow).setOnClickListener {
            switchMainTab(1)
            setStageChip("FOLLOW")
        }
        findViewById<LinearLayout>(R.id.cardPastelVisits).setOnClickListener {
            switchMainTab(1)
            setStageChip("VISIT")
        }
        findViewById<LinearLayout>(R.id.cardPastelMessages).setOnClickListener {
            tabChatPill.performClick()
        }

        // Filter Chips on My Leads Screen
        chipAll.setOnClickListener { setStageChip("ALL") }
        chipNew.setOnClickListener { setStageChip("NEW") }
        chipFollow.setOnClickListener { setStageChip("FOLLOW") }
        chipVisit.setOnClickListener { setStageChip("VISIT") }

        adapter = LeadsAdapter(filteredLeads,
            onCallClick = { lead -> triggerCloudCall(lead) },
            onWhatsAppClick = { lead ->
                val intent = Intent(this, WhatsAppChatActivity::class.java)
                intent.putExtra("lead_id", lead.id)
                intent.putExtra("client_name", lead.clientName)
                intent.putExtra("masked_phone", lead.maskedPhone)
                startActivity(intent)
            },
            onManageClick = { lead -> showManageLeadDialog(lead) }
        )

        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { applySearchFilter() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        swipeRefresh.setOnRefreshListener { loadDashboardData() }
        switchMainTab(0)
        loadDashboardData()
    }

    private fun switchMainTab(idx: Int) {
        if (idx == 0) {
            layoutHomeSection.visibility = View.VISIBLE
            layoutLeadsSection.visibility = View.GONE
            tabHomePill.setBackgroundResource(R.drawable.bg_pill_active)
            tabHomePill.setTextColor(0xFF111827.toInt())
            tabLeadsPill.setBackgroundColor(0x00000000)
            tabLeadsPill.setTextColor(0xFFFFFFFF.toInt())
        } else {
            layoutHomeSection.visibility = View.GONE
            layoutLeadsSection.visibility = View.VISIBLE
            tabLeadsPill.setBackgroundResource(R.drawable.bg_pill_active)
            tabLeadsPill.setTextColor(0xFF111827.toInt())
            tabHomePill.setBackgroundColor(0x00000000)
            tabHomePill.setTextColor(0xFFFFFFFF.toInt())
        }
    }

    private fun setStageChip(stage: String) {
        activeStageFilter = stage
        val chips = mapOf("ALL" to chipAll, "NEW" to chipNew, "FOLLOW" to chipFollow, "VISIT" to chipVisit)
        chips.forEach { (k, tv) ->
            if (k == stage) {
                tv.setBackgroundResource(R.drawable.bg_chip_dark)
                tv.setTextColor(0xFFFFFFFF.toInt())
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_light)
                tv.setTextColor(0xFF1E293B.toInt())
            }
        }
        applySearchFilter()
    }

    private fun loadProfileBitmap(urlStr: String) {
        thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                if (bmp != null) {
                    runOnUiThread { ivEmpPhoto.setImageBitmap(bmp) }
                }
            } catch (_: Exception) {}
        }
    }

    private fun showManageLeadDialog(lead: LeadItem) {
        val stages = arrayOf(
            "New Lead",
            "Ringing / Not Picked",
            "Call Connected - Follow-up",
            "Interested - Hot Lead",
            "Qualified - Assigned to Sales",
            "Site Visit Scheduled",
            "Site Visit Done",
            "Negotiation / Cost Sheet Shared",
            "Booked / Closed Won",
            "Not Interested / Lost",
            "Invalid / Wrong Number"
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val lblStage = TextView(this).apply { text = "Update Lead Status / Stage:" }
        val spStage = Spinner(this)
        spStage.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, stages)
        val curIdx = stages.indexOfFirst { it.equals(lead.status, ignoreCase = true) }
        if (curIdx >= 0) spStage.setSelection(curIdx)

        val lblAssign = TextView(this).apply {
            text = "Assign / Transfer to Team Member:"
            setPadding(0, 24, 0, 4)
        }
        val spAssign = Spinner(this)
        val empOptions = mutableListOf(EmpOption(0, "-- Keep Current (${lead.ownerName}) --"))
        empOptions.addAll(empList)
        spAssign.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, empOptions.map { it.name })

        val etDate = EditText(this).apply {
            hint = "Next Follow-up Date (YYYY-MM-DD)"
        }
        val etRemark = EditText(this).apply {
            hint = "Enter call / site visit remark..."
            setText(lead.lastRemark)
        }

        container.addView(lblStage)
        container.addView(spStage)
        container.addView(lblAssign)
        container.addView(spAssign)
        container.addView(etDate)
        container.addView(etRemark)

        AlertDialog.Builder(this)
            .setTitle("Update Lead: ${lead.clientName}")
            .setView(container)
            .setPositiveButton("Save Updates") { _, _ ->
                val chosenStage = stages[spStage.selectedItemPosition]
                val chosenEmpId = empOptions[spAssign.selectedItemPosition].id
                val fDate = etDate.text.toString().trim()
                val rem = etRemark.text.toString().trim()

                Toast.makeText(this, "Updating lead...", Toast.LENGTH_SHORT).show()
                thread {
                    val payload = JSONObject()
                        .put("action", "native_mobile_api")
                        .put("sub", "update_lead")
                        .put("lead_id", lead.id)
                        .put("emp_id", empId)
                        .put("emp_name", empName)
                        .put("lead_status", chosenStage)
                        .put("assigned_to", chosenEmpId)
                        .put("followup_date", fDate)
                        .put("remark", rem)
                    val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Lead updated!"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showAddLeadDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val etName = EditText(this).apply { hint = "Client Full Name *" }
        val etPhone = EditText(this).apply { hint = "10-Digit Mobile Number *" }
        val etProj = EditText(this).apply { hint = "Project Name (e.g. Upper Kharadi)" }
        val etBhk = EditText(this).apply { hint = "Configuration (e.g. 2 BHK / 3 BHK)" }

        container.addView(etName)
        container.addView(etPhone)
        container.addView(etProj)
        container.addView(etBhk)

        AlertDialog.Builder(this)
            .setTitle("Add New Client Lead")
            .setView(container)
            .setPositiveButton("Save Lead") { _, _ ->
                thread {
                    val payload = JSONObject()
                        .put("action", "native_mobile_api")
                        .put("sub", "add_lead")
                        .put("client_name", etName.text.toString().trim())
                        .put("phone", etPhone.text.toString().trim())
                        .put("project_name", etProj.text.toString().trim().ifEmpty { "Upper Kharadi" })
                        .put("bhk", etBhk.text.toString().trim().ifEmpty { "2 BHK" })
                        .put("emp_id", empId)
                    val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Saved"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applySearchFilter() {
        val q = etSearch.text.toString().trim().lowercase()
        filteredLeads.clear()
        for (item in allLeads) {
            val stLow = item.status.lowercase()
            val stageMatch = when (activeStageFilter) {
                "NEW" -> stLow.contains("new")
                "FOLLOW" -> stLow.contains("follow") || stLow.contains("hot") || stLow.contains("ringing")
                "VISIT" -> stLow.contains("visit") || stLow.contains("booked")
                else -> true
            }
            val textMatch = q.isEmpty() ||
                item.clientName.lowercase().contains(q) ||
                item.projectName.lowercase().contains(q) ||
                stLow.contains(q) ||
                item.ownerName.lowercase().contains(q)

            if (stageMatch && textMatch) filteredLeads.add(item)
        }
        adapter.notifyDataSetChanged()
    }

    private fun loadDashboardData() {
        swipeRefresh.isRefreshing = true
        thread {
            val url = "${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}"
            val res = ApiClient.getJson(url)
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (res.optString("status") == "success") {
                    val vLine = res.optString("virtual_line", "")
                    if (vLine.isNotEmpty()) tvVirtualLine.text = vLine
                    val pUrl = res.optString("photo_url", "")
                    if (pUrl.isNotEmpty()) loadProfileBitmap(pUrl)

                    val stats = res.optJSONObject("stats")
                    if (stats != null) {
                        val vCnt = stats.optInt("valid_leads", 0).toString()
                        val fCnt = stats.optInt("follow_ups", 0).toString()
                        val sCnt = stats.optInt("site_visits", 0).toString()
                        tvFormLeadCount.text = vCnt
                        tvFollowUpCount.text = fCnt
                        tvVisitCount.text = sCnt
                        tvCardLeadsBig.text = vCnt
                        tvCardSummaryBig.text = fCnt
                        tvCardVisitsBig.text = sCnt
                    }
                    val eArr = res.optJSONArray("employees")
                    empList.clear()
                    if (eArr != null) {
                        for (i in 0 until eArr.length()) {
                            val eo = eArr.getJSONObject(i)
                            empList.add(EmpOption(eo.optInt("id"), eo.optString("emp_name")))
                        }
                    }
                    val arr = res.optJSONArray("leads")
                    allLeads.clear()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            allLeads.add(LeadItem(
                                id = o.optInt("id"),
                                clientName = o.optString("client_name", "Valued Buyer"),
                                maskedPhone = o.optString("masked_phone", "+91 ••••••••"),
                                projectName = o.optString("project_name", "Upper Kharadi"),
                                bhk = o.optString("bhk", "2/3 BHK"),
                                budget = o.optString("budget", ""),
                                status = o.optString("status", "New Lead"),
                                source = o.optString("source", "Lead Form"),
                                lastRemark = o.optString("last_remark", ""),
                                ownerName = o.optString("owner_name", "")
                            ))
                        }
                    }
                    applySearchFilter()
                }
            }
        }
    }

    private fun triggerCloudCall(lead: LeadItem) {
        Toast.makeText(this, "Connecting Official Line to ${lead.clientName}...", Toast.LENGTH_SHORT).show()
        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "trigger_call")
                .put("lead_id", lead.id)
                .put("emp_id", empId)
            val res = ApiClient.postJson(ApiClient.CRM_API, payload)
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Call Ringing on your mobile!"), Toast.LENGTH_LONG).show()
            }
        }
    }
}

class LeadsAdapter(
    private val items: List<LeadItem>,
    private val onCallClick: (LeadItem) -> Unit,
    private val onWhatsAppClick: (LeadItem) -> Unit,
    private val onManageClick: (LeadItem) -> Unit
) : RecyclerView.Adapter<LeadsAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tvCardClientName)
        val tvStatus: TextView = v.findViewById(R.id.tvCardStatus)
        val tvProject: TextView = v.findViewById(R.id.tvCardProject)
        val tvPhone: TextView = v.findViewById(R.id.tvCardMaskedPhone)
        val tvRemark: TextView = v.findViewById(R.id.tvCardRemark)
        val btnCall: Button = v.findViewById(R.id.btnCardCall)
        val btnWa: Button = v.findViewById(R.id.btnCardWhatsApp)
        val btnManage: Button = v.findViewById(R.id.btnCardManage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_lead_card, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = items[pos]
        h.tvName.text = item.clientName
        h.tvStatus.text = item.status
        h.tvProject.text = "${item.projectName} • ${item.bhk}"
        h.tvPhone.text = "${item.maskedPhone}  •  ${item.ownerName}"
        h.tvRemark.text = item.lastRemark
        h.tvStatus.setOnClickListener { onManageClick(item) }
        h.btnCall.setOnClickListener { onCallClick(item) }
        h.btnWa.setOnClickListener { onWhatsAppClick(item) }
        h.btnManage.setOnClickListener { onManageClick(item) }
    }
}