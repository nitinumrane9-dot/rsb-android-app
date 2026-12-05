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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

data class LeadItem(
    val id: Int,
    val clientName: String,
    val maskedPhone: String,
    val projectName: String,
    val bhk: String,
    val budget: String,
    val priority: String,
    val followupDate: String,
    val followupTime: String,
    val visitDate: String,
    val status: String,
    val source: String,
    val lastRemark: String,
    val ownerName: String,
    val timeLabel: String
)

data class EmpItem(
    val id: Int,
    val name: String,
    val role: String,
    val leadCount: Int,
    val did: String,
    val batteryPct: Int,
    val networkStatus: String,
    val gpsEnabled: Boolean,
    val isOnline: Boolean,
    val lastSeen: String,
    val locationZone: String
)

class DashboardActivity : AppCompatActivity() {

    private lateinit var swipeRefresh: SwipeRefreshLayout

    // Presales / Sales Views (Screens 02, 03, 06)
    private lateinit var viewPresalesHome: View
    private lateinit var viewMyLeads: View
    private lateinit var viewSiteVisits: View

    // Admin / Manager Views (Screens 07, 08, 09, Team, Reports)
    private lateinit var viewAdminHome: View
    private lateinit var viewAdminGps: View
    private lateinit var viewAdminAds: View
    private lateinit var viewAdminTeam: View
    private lateinit var viewAdminReports: View

    // Nav Bars
    private lateinit var navPresalesBar: LinearLayout
    private lateinit var navAdminBar: LinearLayout

    // Presales Home Widgets
    private lateinit var tvEmpHeader: TextView
    private lateinit var tvEmpRole: TextView
    private lateinit var tvVirtualLine: TextView
    private lateinit var tvMeetingsDone: TextView
    private lateinit var ivEmpPhoto: ImageView
    private lateinit var tvTodayDatePill: TextView
    private lateinit var tvActTotal: TextView
    private lateinit var tvActDue: TextView
    private lateinit var tvActOverdue: TextView
    private lateinit var tvBentoNew: TextView
    private lateinit var tvBentoFollow: TextView
    private lateinit var tvBentoVisits: TextView
    private lateinit var tvBentoSales: TextView
    private lateinit var tvNextFollowClient: TextView

    // My Leads Widgets
    private lateinit var rvLeads: RecyclerView
    private lateinit var etSearchLeads: EditText
    private lateinit var chipAll: TextView
    private lateinit var chipToday: TextView
    private lateinit var chipOverdue: TextView
    private lateinit var chipHot: TextView
    private lateinit var chipVisits: TextView

    // Site Visits Widgets
    private lateinit var rvVisits: RecyclerView

    // Admin Widgets
    private lateinit var tvAdmTotalValid: TextView
    private lateinit var tvAdmInquiries: TextView
    private lateinit var tvAdmStageLine: TextView
    private lateinit var tvAdmFollow: TextView
    private lateinit var tvAdmOverdue: TextView
    private lateinit var tvAdmStaff: TextView
    private lateinit var tvAdmProjects: TextView
    private lateinit var tvMetaFunds: TextView
    private lateinit var tvPodium1Name: TextView
    private lateinit var tvPodium1Cnt: TextView
    private lateinit var tvPodium2Name: TextView
    private lateinit var tvPodium2Cnt: TextView
    private lateinit var tvPodium3Name: TextView
    private lateinit var tvPodium3Cnt: TextView
    private lateinit var tvReportTotal: TextView
    private lateinit var tvReportBreakdown: TextView
    private lateinit var layoutTeamRows: LinearLayout
    private lateinit var layoutGpsRows: LinearLayout

    private val allLeads = mutableListOf<LeadItem>()
    private val filteredLeads = mutableListOf<LeadItem>()
    private val visitLeads = mutableListOf<LeadItem>()
    private val employees = mutableListOf<EmpItem>()

    private lateinit var leadsAdapter: LeadsAdapter
    private lateinit var visitsAdapter: VisitsAdapter

    private var empId = 0
    private var isAdmin = false
    private var empName = "Advisor"
    private var virtualLine = "+91 8065882811"
    private var activeFilter = "ALL"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"
        val role = prefs.getString("emp_role", "Presales Executive") ?: "Presales Executive"
        virtualLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val photoUrl = prefs.getString("photo_url", "") ?: ""

        bindViews()

        tvEmpHeader.text = empName
        tvEmpRole.text = role
        tvVirtualLine.text = "Ext #101 • ${virtualLine.takeLast(6)}"
        tvTodayDatePill.text = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date())
        if (photoUrl.isNotEmpty()) loadProfileBitmap(photoUrl)

        leadsAdapter = LeadsAdapter(filteredLeads,
            onCall = { lead -> openSoftphone(lead) },
            onWa = { lead -> openWhatsApp(lead) },
            onDetail = { lead -> openLeadDetail(lead) }
        )
        rvLeads.layoutManager = LinearLayoutManager(this)
        rvLeads.adapter = leadsAdapter

        visitsAdapter = VisitsAdapter(visitLeads) { lead -> openLeadDetail(lead) }
        rvVisits.layoutManager = LinearLayoutManager(this)
        rvVisits.adapter = visitsAdapter

        setupNavigation()

        etSearchLeads.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { applyLeadFilter() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        requestLocationPermissionAndSync()

        if (isAdmin) {
            navAdminBar.visibility = View.VISIBLE
            navPresalesBar.visibility = View.GONE
            showAdminTab(0)
        } else {
            navPresalesBar.visibility = View.VISIBLE
            navAdminBar.visibility = View.GONE
            showPresalesTab(0)
        }
    }

    private val telemetryHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val telemetryRunnable = object : Runnable {
        override fun run() {
            pushDeviceTelemetry()
            telemetryHandler.postDelayed(this, 30000)
        }
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
        telemetryHandler.removeCallbacks(telemetryRunnable)
        telemetryHandler.post(telemetryRunnable)
    }

    override fun onPause() {
        telemetryHandler.removeCallbacks(telemetryRunnable)
        super.onPause()
    }

    private fun requestLocationPermissionAndSync() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION),
                101
            )
        }
    }

    private fun pushDeviceTelemetry() {
        if (empId <= 0) return
        val bm = getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val batPct = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val netCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val netStatus = when {
            netCaps == null -> "Offline"
            netCaps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            netCaps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            else -> "Online"
        }

        val lm = getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
        val gpsOn = try {
            (lm?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) == true) ||
            (lm?.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) == true)
        } catch (_: Exception) { false }

        var latVal: Double? = null
        var lngVal: Double? = null
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                val loc = lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                    ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                if (loc != null) {
                    latVal = loc.latitude
                    lngVal = loc.longitude
                }
            }
        } catch (_: Exception) {}

        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "ping")
                .put("emp_id", empId)
                .put("battery_pct", batPct)
                .put("network_status", netStatus)
                .put("gps_enabled", if (gpsOn) 1 else 0)
            if (latVal != null && lngVal != null) {
                payload.put("lat", latVal).put("lng", lngVal)
            }
            ApiClient.postJson(ApiClient.CRM_API, payload)
        }
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
    }

    private fun bindViews() {
        swipeRefresh = findViewById(R.id.swipeDashboard)
        viewPresalesHome = findViewById(R.id.viewPresalesHome)
        viewMyLeads = findViewById(R.id.viewMyLeads)
        viewSiteVisits = findViewById(R.id.viewSiteVisits)

        viewAdminHome = findViewById(R.id.viewAdminHome)
        viewAdminGps = findViewById(R.id.viewAdminGps)
        viewAdminAds = findViewById(R.id.viewAdminAds)
        viewAdminTeam = findViewById(R.id.viewAdminTeam)
        viewAdminReports = findViewById(R.id.viewAdminReports)

        navPresalesBar = findViewById(R.id.navPresalesBar)
        navAdminBar = findViewById(R.id.navAdminBar)

        tvEmpHeader = findViewById(R.id.tvEmpHeader)
        tvEmpRole = findViewById(R.id.tvEmpRole)
        tvVirtualLine = findViewById(R.id.tvVirtualLine)
        tvMeetingsDone = findViewById(R.id.tvMeetingsDone)
        ivEmpPhoto = findViewById(R.id.ivEmpPhoto)
        tvTodayDatePill = findViewById(R.id.tvTodayDatePill)
        tvActTotal = findViewById(R.id.tvActTotal)
        tvActDue = findViewById(R.id.tvActDue)
        tvActOverdue = findViewById(R.id.tvActOverdue)
        tvBentoNew = findViewById(R.id.tvBentoNew)
        tvBentoFollow = findViewById(R.id.tvBentoFollow)
        tvBentoVisits = findViewById(R.id.tvBentoVisits)
        tvBentoSales = findViewById(R.id.tvBentoSales)
        tvNextFollowClient = findViewById(R.id.tvNextFollowClient)

        rvLeads = findViewById(R.id.rvLeads)
        etSearchLeads = findViewById(R.id.etSearchLeads)
        chipAll = findViewById(R.id.chipAll)
        chipToday = findViewById(R.id.chipToday)
        chipOverdue = findViewById(R.id.chipOverdue)
        chipHot = findViewById(R.id.chipHot)
        chipVisits = findViewById(R.id.chipVisits)

        rvVisits = findViewById(R.id.rvVisits)

        tvAdmTotalValid = findViewById(R.id.tvAdmTotalValid)
        tvAdmInquiries = findViewById(R.id.tvAdmInquiries)
        tvAdmStageLine = findViewById(R.id.tvAdmStageLine)
        tvAdmFollow = findViewById(R.id.tvAdmFollow)
        tvAdmOverdue = findViewById(R.id.tvAdmOverdue)
        tvAdmStaff = findViewById(R.id.tvAdmStaff)
        tvAdmProjects = findViewById(R.id.tvAdmProjects)
        tvMetaFunds = findViewById(R.id.tvMetaFunds)
        tvPodium1Name = findViewById(R.id.tvPodium1Name)
        tvPodium1Cnt = findViewById(R.id.tvPodium1Cnt)
        tvPodium2Name = findViewById(R.id.tvPodium2Name)
        tvPodium2Cnt = findViewById(R.id.tvPodium2Cnt)
        tvPodium3Name = findViewById(R.id.tvPodium3Name)
        tvPodium3Cnt = findViewById(R.id.tvPodium3Cnt)
        tvReportTotal = findViewById(R.id.tvReportTotal)
        tvReportBreakdown = findViewById(R.id.tvReportBreakdown)
        layoutTeamRows = findViewById(R.id.layoutTeamRows)
        layoutGpsRows = findViewById(R.id.layoutGpsRows)
    }

    private fun setupNavigation() {
        // Presales 5-Item Labeled Floating Pill (Home | Leads | Call | Visits | WhatsApp)
        findViewById<LinearLayout>(R.id.navPreHome).setOnClickListener { showPresalesTab(0) }
        findViewById<LinearLayout>(R.id.navPreLeads).setOnClickListener { showPresalesTab(1) }
        findViewById<LinearLayout>(R.id.navPreCall).setOnClickListener {
            val first = allLeads.firstOrNull()
            if (first != null) openSoftphone(first) else Toast.makeText(this, "No leads available", Toast.LENGTH_SHORT).show()
        }
        findViewById<LinearLayout>(R.id.navPreVisits).setOnClickListener { showPresalesTab(2) }
        findViewById<LinearLayout>(R.id.navPreWhatsApp).setOnClickListener {
            val it = Intent(this, WhatsAppChatActivity::class.java)
            it.putExtra("lead_id", allLeads.firstOrNull()?.id ?: 0)
            it.putExtra("client_name", "WhatsApp Chats")
            it.putExtra("open_all_chats", true)
            startActivity(it)
        }

        // Bento Cards Clicks
        findViewById<View>(R.id.bentoNewLeads).setOnClickListener { showPresalesTab(1); setChip("ALL") }
        findViewById<View>(R.id.bentoFollowUps).setOnClickListener { showPresalesTab(1); setChip("TODAY") }
        findViewById<View>(R.id.bentoSiteVisits).setOnClickListener { showPresalesTab(2) }
        findViewById<View>(R.id.bentoToSales).setOnClickListener { showPresalesTab(1); setChip("HOT") }
        findViewById<View>(R.id.btnNextFollowCall).setOnClickListener {
            allLeads.firstOrNull()?.let { openSoftphone(it) }
        }

        // Leads Header & Filter Chips
        findViewById<View>(R.id.btnLeadsBack).setOnClickListener { showPresalesTab(0) }
        findViewById<View>(R.id.btnLeadsAddPlus).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnVisitsBack).setOnClickListener { showPresalesTab(0) }
        findViewById<View>(R.id.btnVisitsAddPlus).setOnClickListener { showAddLeadDialog() }

        chipAll.setOnClickListener { setChip("ALL") }
        chipToday.setOnClickListener { setChip("TODAY") }
        chipOverdue.setOnClickListener { setChip("OVERDUE") }
        chipHot.setOnClickListener { setChip("HOT") }
        chipVisits.setOnClickListener { setChip("VISITS") }

        // Admin 5-Icon Floating Pill
        findViewById<ImageView>(R.id.navAdmDash).setOnClickListener { showAdminTab(0) }
        findViewById<ImageView>(R.id.navAdmGps).setOnClickListener { showAdminTab(1) }
        findViewById<ImageView>(R.id.navAdmAds).setOnClickListener { showAdminTab(2) }
        findViewById<ImageView>(R.id.navAdmTeam).setOnClickListener { showAdminTab(3) }
        findViewById<ImageView>(R.id.navAdmReports).setOnClickListener { showAdminTab(4) }

        // Admin Quick Actions
        findViewById<View>(R.id.qaAddLead).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.qaImport).setOnClickListener {
            navAdminBar.visibility = View.GONE
            navPresalesBar.visibility = View.VISIBLE
            showPresalesTab(1)
        }
        findViewById<View>(R.id.qaProject).setOnClickListener { showAdminTab(2) }
        findViewById<View>(R.id.qaCallAudit).setOnClickListener { showAdminTab(4) }

        findViewById<View>(R.id.btnAdmLogout).setOnClickListener { showLogoutPrompt() }
        findViewById<View>(R.id.btnPreLogout).setOnClickListener { showLogoutPrompt() }
        findViewById<View>(R.id.btnGpsBack).setOnClickListener { showAdminTab(0) }
        findViewById<View>(R.id.btnAdsBack).setOnClickListener { showAdminTab(0) }
        findViewById<View>(R.id.btnTeamBack).setOnClickListener { showAdminTab(0) }
        findViewById<View>(R.id.btnReportsBack).setOnClickListener { showAdminTab(0) }
    }

    private fun hideAllScreens() {
        viewPresalesHome.visibility = View.GONE
        viewMyLeads.visibility = View.GONE
        viewSiteVisits.visibility = View.GONE
        viewAdminHome.visibility = View.GONE
        viewAdminGps.visibility = View.GONE
        viewAdminAds.visibility = View.GONE
        viewAdminTeam.visibility = View.GONE
        viewAdminReports.visibility = View.GONE
    }

    private fun showPresalesTab(idx: Int) {
        hideAllScreens()
        val pHome = findViewById<ImageView>(R.id.iconPreHome)
        val pLeads = findViewById<ImageView>(R.id.iconPreLeads)
        val pVisits = findViewById<ImageView>(R.id.iconPreVisits)

        pHome.setBackgroundResource(0); pHome.setColorFilter(0xFFFFFFFF.toInt())
        pLeads.setBackgroundResource(0); pLeads.setColorFilter(0xFFFFFFFF.toInt())
        pVisits.setBackgroundResource(0); pVisits.setColorFilter(0xFFFFFFFF.toInt())

        when (idx) {
            0 -> {
                viewPresalesHome.visibility = View.VISIBLE
                pHome.setBackgroundResource(R.drawable.bg_circle_white)
                pHome.setColorFilter(0xFF111834.toInt())
            }
            1 -> {
                viewMyLeads.visibility = View.VISIBLE
                pLeads.setBackgroundResource(R.drawable.bg_circle_white)
                pLeads.setColorFilter(0xFF111834.toInt())
            }
            2 -> {
                viewSiteVisits.visibility = View.VISIBLE
                pVisits.setBackgroundResource(R.drawable.bg_circle_white)
                pVisits.setColorFilter(0xFF111834.toInt())
            }
        }
    }

    private fun showAdminTab(idx: Int) {
        hideAllScreens()
        val icons = listOf(
            findViewById<ImageView>(R.id.navAdmDash),
            findViewById<ImageView>(R.id.navAdmGps),
            findViewById<ImageView>(R.id.navAdmAds),
            findViewById<ImageView>(R.id.navAdmTeam),
            findViewById<ImageView>(R.id.navAdmReports)
        )
        icons.forEachIndexed { i, iv ->
            if (i == idx) {
                iv.setBackgroundResource(R.drawable.bg_circle_white)
                iv.setColorFilter(0xFF111834.toInt())
            } else {
                iv.setBackgroundResource(0)
                iv.setColorFilter(0xFFFFFFFF.toInt())
            }
        }
        when (idx) {
            0 -> viewAdminHome.visibility = View.VISIBLE
            1 -> viewAdminGps.visibility = View.VISIBLE
            2 -> viewAdminAds.visibility = View.VISIBLE
            3 -> viewAdminTeam.visibility = View.VISIBLE
            4 -> viewAdminReports.visibility = View.VISIBLE
        }
    }

    private fun setChip(code: String) {
        activeFilter = code
        val map = mapOf("ALL" to chipAll, "TODAY" to chipToday, "OVERDUE" to chipOverdue, "HOT" to chipHot, "VISITS" to chipVisits)
        map.forEach { (k, tv) ->
            if (k == code) {
                tv.setBackgroundResource(R.drawable.bg_chip_navy)
                tv.setTextColor(0xFFFFFFFF.toInt())
            } else {
                tv.setBackgroundResource(R.drawable.bg_chip_white)
                tv.setTextColor(0xFF111834.toInt())
            }
        }
        applyLeadFilter()
    }

    private fun applyLeadFilter() {
        val q = etSearchLeads.text.toString().trim().lowercase()
        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        filteredLeads.clear()
        for (ld in allLeads) {
            val st = ld.status.lowercase()
            val chipOk = when (activeFilter) {
                "TODAY" -> ld.followupDate == todayStr
                "OVERDUE" -> ld.followupDate.isNotEmpty() && ld.followupDate < todayStr
                "HOT" -> ld.priority.lowercase().contains("hot")
                "VISITS" -> st.contains("visit")
                else -> true
            }
            val textOk = q.isEmpty() ||
                ld.clientName.lowercase().contains(q) ||
                ld.projectName.lowercase().contains(q) ||
                ld.maskedPhone.lowercase().contains(q)
            if (chipOk && textOk) filteredLeads.add(ld)
        }
        leadsAdapter.notifyDataSetChanged()
    }

    private fun openLeadDetail(lead: LeadItem) {
        val it = Intent(this, LeadDetailActivity::class.java)
        it.putExtra("lead_id", lead.id)
        it.putExtra("client_name", lead.clientName)
        it.putExtra("masked_phone", lead.maskedPhone)
        it.putExtra("project_name", lead.projectName)
        it.putExtra("bhk", lead.bhk)
        it.putExtra("budget", lead.budget)
        it.putExtra("priority", lead.priority)
        it.putExtra("followup_date", lead.followupDate)
        it.putExtra("followup_time", lead.followupTime)
        it.putExtra("status", lead.status)
        it.putExtra("source", lead.source)
        it.putExtra("last_remark", lead.lastRemark)
        it.putExtra("owner_name", lead.ownerName)
        startActivity(it)
    }

    private fun openSoftphone(lead: LeadItem) {
        val it = Intent(this, SoftphoneActivity::class.java)
        it.putExtra("lead_id", lead.id)
        it.putExtra("client_name", lead.clientName)
        it.putExtra("project_name", lead.projectName)
        it.putExtra("bhk", lead.bhk)
        it.putExtra("virtual_line", virtualLine)
        startActivity(it)
    }

    private fun openWhatsApp(lead: LeadItem) {
        val it = Intent(this, WhatsAppChatActivity::class.java)
        it.putExtra("lead_id", lead.id)
        it.putExtra("client_name", lead.clientName)
        it.putExtra("masked_phone", lead.maskedPhone)
        startActivity(it)
    }

    private fun showAddLeadDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 12)
        }
        val etName = EditText(this).apply { hint = "Client full name *" }
        val etPhone = EditText(this).apply { hint = "10-digit mobile number *" }
        val etProj = EditText(this).apply { hint = "Interested project (e.g. Godrej Kharadi 70L)" }
        val spAssign = Spinner(this)
        val empOpts = mutableListOf(Pair(0, "Equal presales split (Auto-assign)"))
        employees.forEach { empOpts.add(Pair(it.id, "Assign manually: ${it.name}")) }
        spAssign.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, empOpts.map { it.second })
        val etRem = EditText(this).apply { hint = "Requirement note..." }

        box.addView(etName)
        box.addView(etPhone)
        box.addView(etProj)
        box.addView(spAssign)
        box.addView(etRem)

        AlertDialog.Builder(this)
            .setTitle("Add Lead")
            .setView(box)
            .setPositiveButton("✓ Save & assign lead") { _, _ ->
                thread {
                    val payload = JSONObject()
                        .put("action", "native_mobile_api")
                        .put("sub", "add_lead")
                        .put("client_name", etName.text.toString().trim())
                        .put("phone", etPhone.text.toString().trim())
                        .put("project_name", etProj.text.toString().trim().ifEmpty { "Godrej Kharadi 70L" })
                        .put("assigned_to", empOpts[spAssign.selectedItemPosition].first)
                        .put("remark", etRem.text.toString().trim())
                        .put("emp_id", empId)
                    val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Lead saved"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showLogoutPrompt() {
        AlertDialog.Builder(this)
            .setTitle("Sign Out")
            .setMessage("Do you want to sign out of RSB Tele-CRM?")
            .setPositiveButton("Sign Out") { _, _ ->
                getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().clear().apply()
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadProfileBitmap(urlStr: String) {
        thread {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                if (bmp != null) runOnUiThread { ivEmpPhoto.setImageBitmap(bmp) }
            } catch (_: Exception) {}
        }
    }

    private fun loadDashboardData() {
        swipeRefresh.isRefreshing = true
        thread {
            val url = "${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}"
            val res = ApiClient.getJson(url)
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (res.optString("status") != "success") return@runOnUiThread

                val vLine = res.optString("virtual_line", "")
                if (vLine.isNotEmpty()) {
                    virtualLine = vLine
                    tvVirtualLine.text = "Ext #101 • ${vLine.takeLast(6)}"
                }
                val pUrl = res.optString("photo_url", "")
                if (pUrl.isNotEmpty()) loadProfileBitmap(pUrl)

                val stats = res.optJSONObject("stats") ?: JSONObject()
                val totalCnt = stats.optInt("valid_leads", 0)
                val followCnt = stats.optInt("follow_ups", 0)
                val visitCnt = stats.optInt("site_visits", 0)
                val bookedCnt = stats.optInt("booked", 0)
                val dueToday = stats.optInt("due_today", 0)
                val overdueCnt = stats.optInt("overdue", 0)

                tvActTotal.text = totalCnt.toString()
                tvActDue.text = dueToday.toString()
                tvActOverdue.text = overdueCnt.toString()
                tvBentoNew.text = totalCnt.toString()
                tvBentoFollow.text = followCnt.toString()
                tvBentoVisits.text = visitCnt.toString()
                tvBentoSales.text = bookedCnt.toString()
                tvMeetingsDone.text = "$visitCnt site visits done"

                // Admin KPIs
                tvAdmTotalValid.text = totalCnt.toString()
                tvAdmInquiries.text = "↗ ${stats.optInt("raw_inquiries", totalCnt)} inquiries"
                tvAdmStageLine.text = "• New $totalCnt   • Follow-up $followCnt   • Visit $visitCnt   • Booked $bookedCnt"
                tvAdmFollow.text = dueToday.toString()
                tvAdmOverdue.text = overdueCnt.toString()
                tvMetaFunds.text = stats.optString("wa_wallet", "₹4,850.00")
                tvReportTotal.text = "$totalCnt\nleads"
                tvReportBreakdown.text = "New: $totalCnt  •  Follow-up: $followCnt  •  Site Visit: $visitCnt  •  Booked: $bookedCnt"

                // Employees & Team Podium
                val eArr = res.optJSONArray("employees")
                employees.clear()
                if (eArr != null) {
                    for (i in 0 until eArr.length()) {
                        val eo = eArr.getJSONObject(i)
                        employees.add(EmpItem(
                            id = eo.optInt("id"),
                            name = eo.optString("emp_name"),
                            role = eo.optString("emp_role", "Presales"),
                            leadCount = eo.optInt("lead_count", 0),
                            did = eo.optString("smartflo_did_number", "918065882811"),
                            batteryPct = eo.optInt("battery_pct", -1),
                            networkStatus = eo.optString("network_status", "Offline"),
                            gpsEnabled = eo.optInt("gps_enabled", 0) == 1,
                            isOnline = eo.optBoolean("is_online", false),
                            lastSeen = eo.optString("last_seen_ist", "—"),
                            locationZone = eo.optString("location_zone", "Location pending")
                        ))
                    }
                }
                val onlineCnt = employees.count { it.isOnline }
                tvAdmStaff.text = "$onlineCnt/${employees.size}"
                renderTeamAndGps()

                // Leads
                val arr = res.optJSONArray("leads")
                allLeads.clear()
                visitLeads.clear()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val item = LeadItem(
                            id = o.optInt("id"),
                            clientName = o.optString("client_name", "Valued Client"),
                            maskedPhone = o.optString("masked_phone", "+91 ••••••••"),
                            projectName = o.optString("project_name", "Godrej Kharadi"),
                            bhk = o.optString("bhk", "2 BHK"),
                            budget = o.optString("budget", "70 Lacs"),
                            priority = o.optString("priority", "Hot"),
                            followupDate = o.optString("followup_date", ""),
                            followupTime = o.optString("followup_time", "11:30 AM"),
                            visitDate = o.optString("visit_date", ""),
                            status = o.optString("status", "New lead"),
                            source = o.optString("source", "Meta ads"),
                            lastRemark = o.optString("last_remark", ""),
                            ownerName = o.optString("owner_name", "Advisor"),
                            timeLabel = o.optString("time_label", "Today")
                        )
                        allLeads.add(item)
                        if (item.status.lowercase().contains("visit") || item.visitDate.isNotEmpty()) {
                            visitLeads.add(item)
                        }
                    }
                }

                allLeads.firstOrNull()?.let {
                    tvNextFollowClient.text = "${it.clientName} • ${it.projectName}"
                }

                chipAll.text = "All ${allLeads.size}"
                chipToday.text = "Today $dueToday"
                chipOverdue.text = "Overdue $overdueCnt"
                applyLeadFilter()
                visitsAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun renderTeamAndGps() {
        val sorted = employees.sortedByDescending { it.leadCount }
        if (sorted.isNotEmpty()) {
            tvPodium1Name.text = sorted[0].name
            tvPodium1Cnt.text = sorted[0].leadCount.toString()
        }
        if (sorted.size > 1) {
            tvPodium2Name.text = sorted[1].name
            tvPodium2Cnt.text = sorted[1].leadCount.toString()
        }
        if (sorted.size > 2) {
            tvPodium3Name.text = sorted[2].name
            tvPodium3Cnt.text = sorted[2].leadCount.toString()
        }

        layoutTeamRows.removeAllViews()
        layoutGpsRows.removeAllViews()
        employees.forEach { emp ->
            val initials = emp.name.split(" ").take(2).joinToString("") { it.take(1).uppercase() }
            val row = TextView(this).apply {
                text = "[$initials]  ${emp.name} (${emp.role})  •  ${emp.leadCount} Leads  •  Active"
                textSize = 13f
                setTextColor(0xFF111834.toInt())
                setBackgroundColor(0xFFFFFFFF.toInt())
                setPadding(32, 28, 32, 28)
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            val batTxt = if (emp.batteryPct >= 0) "🔋 ${emp.batteryPct}%" else "🔋 N/A"
            val gpsTxt = if (emp.gpsEnabled) "🎯 GPS ON" else "⚠️ GPS OFF"
            val netTxt = if (emp.isOnline) "📶 ${emp.networkStatus}" else "🔴 Offline"
            val gpsRow = TextView(this).apply {
                text = "[$initials]  ${emp.name} (${emp.role}) • ${emp.locationZone}\n$gpsTxt  •  $netTxt  •  $batTxt  •  Seen: ${emp.lastSeen}"
                textSize = 12f
                setTextColor(0xFF111834.toInt())
                setBackgroundColor(0xFFFFFFFF.toInt())
                setPadding(32, 26, 32, 26)
            }
            layoutGpsRows.addView(gpsRow, lp)
        }
    }
}

class LeadsAdapter(
    private val items: List<LeadItem>,
    private val onCall: (LeadItem) -> Unit,
    private val onWa: (LeadItem) -> Unit,
    private val onDetail: (LeadItem) -> Unit
) : RecyclerView.Adapter<LeadsAdapter.VH>() {

    private val avatarColors = intArrayOf(0xFFFDE0D4.toInt(), 0xFFD8E9FC.toInt(), 0xFFE5DEFF.toInt(), 0xFFC8F1E1.toInt())

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvStatusPill: TextView = v.findViewById(R.id.tvCardStatusPill)
        val tvLeadMeta: TextView = v.findViewById(R.id.tvCardLeadMeta)
        val tvAvatar: TextView = v.findViewById(R.id.tvCardAvatar)
        val tvName: TextView = v.findViewById(R.id.tvCardName)
        val tvProj: TextView = v.findViewById(R.id.tvCardProj)
        val tvHotPill: TextView = v.findViewById(R.id.tvCardHotPill)
        val tvFollowStrip: TextView = v.findViewById(R.id.tvCardFollowStrip)
        val btnCall: Button = v.findViewById(R.id.btnCardCall)
        val btnWa: Button = v.findViewById(R.id.btnCardWa)
        val btnMore: TextView = v.findViewById(R.id.btnCardMore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        return VH(LayoutInflater.from(parent.context).inflate(R.layout.item_lead_card, parent, false))
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = items[pos]
        h.tvStatusPill.text = item.status
        h.tvLeadMeta.text = "#LEAD-${item.id} • ${item.source}"
        val initials = item.clientName.split(" ").take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "RS" }
        h.tvAvatar.text = initials
        h.tvAvatar.setBackgroundColor(avatarColors[pos % avatarColors.size])
        h.tvName.text = item.clientName
        h.tvProj.text = "${item.projectName} • ${item.bhk}${if (item.budget.isNotEmpty()) " • ${item.budget}" else ""}"
        h.tvHotPill.text = "✺ ${item.priority.substringBefore(" ")}"
        h.tvFollowStrip.text = "🕒 Follow-up ${item.followupDate} ${item.followupTime}"
        h.btnCall.text = "📞 Call ••${item.maskedPhone.takeLast(3)}"

        h.itemView.setOnClickListener { onDetail(item) }
        h.btnMore.setOnClickListener { onDetail(item) }
        h.btnCall.setOnClickListener { onCall(item) }
        h.btnWa.setOnClickListener { onWa(item) }
    }
}

class VisitsAdapter(
    private val items: List<LeadItem>,
    private val onTap: (LeadItem) -> Unit
) : RecyclerView.Adapter<VisitsAdapter.VVH>() {
    class VVH(v: View) : RecyclerView.ViewHolder(v) {
        val tvTime: TextView = v.findViewById(R.id.tvVisitTime)
        val tvBadge: TextView = v.findViewById(R.id.tvVisitBadge)
        val tvProj: TextView = v.findViewById(R.id.tvVisitProj)
        val tvClient: TextView = v.findViewById(R.id.tvVisitClient)
        val cardBox: LinearLayout = v.findViewById(R.id.visitCardBox)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VVH {
        return VVH(LayoutInflater.from(parent.context).inflate(R.layout.item_site_visit, parent, false))
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VVH, pos: Int) {
        val item = items[pos]
        h.tvTime.text = item.followupTime
        h.tvBadge.text = item.status
        h.tvProj.text = item.projectName
        h.tvClient.text = "${item.clientName} • with ${item.ownerName}"
        h.cardBox.setBackgroundColor(if (pos % 2 == 0) 0xFFFDE0D4.toInt() else 0xFFD8E9FC.toInt())
        h.itemView.setOnClickListener { onTap(item) }
    }
}