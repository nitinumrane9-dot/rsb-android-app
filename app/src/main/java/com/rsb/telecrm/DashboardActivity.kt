package com.rsb.telecrm

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class DashboardActivity : AppCompatActivity() {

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
        val siteVisitDate: String,
        val status: String,
        val source: String,
        val lastRemark: String,
        val ownerName: String
    )

    private var empId = 0
    private var isAdmin = false
    private var empName = "Advisor"
    private val allLeads = mutableListOf<LeadItem>()
    private var empListJson = JSONArray()
    private var activeCategoryFilter = "ALL"
    private var latestKnownLoc: Location? = null

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var scrollMainDash: ScrollView
    private lateinit var sectionLeadsList: LinearLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var layoutLeadsContainer: LinearLayout
    private lateinit var layoutAdminRadarRows: LinearLayout
    private lateinit var tvLeadsSectionTitle: TextView
    private lateinit var etSearchLeads: EditText

    private val photoPickerLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && empId > 0) uploadSelectedProfilePhoto(uri)
    }

    private val gpsNetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            sendLiveTelemetryAndCheckAlerts()
        }
    }

    private val locListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            latestKnownLoc = loc
            sendLiveTelemetryAndCheckAlerts()
        }
        override fun onProviderEnabled(provider: String) { sendLiveTelemetryAndCheckAlerts() }
        override fun onProviderDisabled(provider: String) { sendLiveTelemetryAndCheckAlerts() }
    }

    private val liveHandler = Handler(Looper.getMainLooper())
    private val liveSyncRunnable = object : Runnable {
        override fun run() {
            sendLiveTelemetryAndCheckAlerts()
            liveHandler.postDelayed(this, 10000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)
        createNotifChannels()

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"
        val empRole = prefs.getString("emp_role", "Presales") ?: "Presales"
        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"

        drawerLayout = findViewById(R.id.drawerLayoutDash)
        scrollMainDash = findViewById(R.id.scrollMainDash)
        sectionLeadsList = findViewById(R.id.sectionLeadsList)
        swipeRefresh = findViewById(R.id.swipeRefreshDash)
        layoutLeadsContainer = findViewById(R.id.layoutLeadsContainer)
        layoutAdminRadarRows = findViewById(R.id.layoutAdminRadarRows)
        tvLeadsSectionTitle = findViewById(R.id.tvLeadsSectionTitle)
        etSearchLeads = findViewById(R.id.etSearchLeads)

        findViewById<TextView>(R.id.tvTopUserName).text = empName
        findViewById<TextView>(R.id.tvTopUserRole).text = "$empRole Executive"
        findViewById<TextView>(R.id.tvTopVirtualExt).text = "🎧 Ext #101 • ••${vLine.takeLast(4)}"
        findViewById<TextView>(R.id.tvDrawerName).text = empName
        findViewById<TextView>(R.id.tvDrawerSub).text = "$empRole • $vLine"

        val parts = empName.trim().split(" ")
        val ini = if (parts.size >= 2) "${parts[0].take(1)}${parts[1].take(1)}".uppercase() else empName.take(2).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = ini

        val photoUrl = prefs.getString("photo_url", "") ?: ""
        if (photoUrl.startsWith("http")) {
            loadAvatarFromUrl(photoUrl)
        }

        findViewById<View>(R.id.frameEmpPhoto).setOnClickListener {
            if (empId > 0) photoPickerLauncher.launch("image/*")
        }

        if (isAdmin) {
            findViewById<View>(R.id.topBarPresales).visibility = View.GONE
            findViewById<View>(R.id.topBarAdmin).visibility = View.VISIBLE
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
            findViewById<View>(R.id.drawerStaffAllOptions).visibility = View.GONE
            findViewById<View>(R.id.drawerAdminAllOptions).visibility = View.VISIBLE
            tvLeadsSectionTitle.text = "Manage Leads"
        }

        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        // Slide-In Drawer Menu Handlers
        findViewById<View>(R.id.btnTopMenu).setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        findViewById<View>(R.id.btnAdminMenu).setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }

        findViewById<View>(R.id.drawerItemHome).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, 0) }
        }
        findViewById<View>(R.id.drawerItemLeads).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.drawerItemAddLead).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            showAddLeadDialog()
        }
        findViewById<View>(R.id.drawerItemCalls).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemWhatsApp).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemStaffCall).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, StaffDirectoryActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemTeamGroup).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, TeamHubActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemNotifs).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemPhoto).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            if (empId > 0) photoPickerLauncher.launch("image/*")
        }
        findViewById<View>(R.id.drawerItemLogout).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            prefs.edit().clear().apply()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        // Exact Admin Web Panel Options in Android App
        findViewById<View>(R.id.btnExpandAdminMap).setOnClickListener {
            startActivity(Intent(this, LiveMapActivity::class.java))
        }
        findViewById<View>(R.id.admOptDashboardOverview).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, 0) }
        }
        findViewById<View>(R.id.admOptLiveMap).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, LiveMapActivity::class.java))
        }
        findViewById<View>(R.id.admOptMetaAds).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Meta / FB Lead Ads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=meta_ads")
        }
        findViewById<View>(R.id.admOptAdsReport).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Ads Manager Report", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ads_report")
        }
        findViewById<View>(R.id.admOptFormRouting).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Meta Form Routing", "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=meta_form_routing")
        }
        findViewById<View>(R.id.admOptEmployees).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Manage Employees", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees")
        }
        findViewById<View>(R.id.admOptManageLeads).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            tvLeadsSectionTitle.text = "Manage Leads"
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.admOptHomeLoan).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Home Loan Leads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=home_loan")
        }
        findViewById<View>(R.id.admOptDepartments).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Department Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=departments")
        }
        findViewById<View>(R.id.admOptDesignations).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Designation Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=designations")
        }
        findViewById<View>(R.id.admOptHierarchy).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Employee Hierarchy", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=hierarchy")
        }
        findViewById<View>(R.id.admOptLandingPages).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Manage Landing Pages", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=landing_pages")
        }
        findViewById<View>(R.id.admOptManageWebsite).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Manage Website", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_website")
        }
        findViewById<View>(R.id.admOptLoginActivity).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("My Account & Login Activity", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=login_activity")
        }
        findViewById<View>(R.id.admOptSiteVisits).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Site Visit Calendar", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=site_visits")
        }
        findViewById<View>(R.id.admOptReports).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Reports, AI Audit & Kits", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=reports")
        }
        findViewById<View>(R.id.admOptTopClosers).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Top Closers & Reports", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=top_closers")
        }
        findViewById<View>(R.id.admOptFlaggedCalls).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("Flagged Calls", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=flagged_calls")
        }
        findViewById<View>(R.id.admOptAiAudit).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("AI Recorded Call Audit", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ai_audit")
        }
        findViewById<View>(R.id.admOptAllRecordings).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openAdminPortal("All Call Recordings", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=call_recordings")
        }

        // Top Search Icon Focus & Keyboard
        findViewById<View>(R.id.btnTopSearchIcon).setOnClickListener {
            scrollMainDash.post {
                scrollMainDash.smoothScrollTo(0, sectionLeadsList.top)
                etSearchLeads.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(etSearchLeads, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        // Bell Icon -> Full Notification Activity
        findViewById<View>(R.id.btnTopBellIcon).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        findViewById<View>(R.id.btnAdminBell).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        findViewById<View>(R.id.btnTopAddLead).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnAdminFormRouting).setOnClickListener {
            openAdminPortal("Meta Form Routing", "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=meta_form_routing")
        }
        findViewById<View>(R.id.btnAdminTeamHub).setOnClickListener {
            startActivity(Intent(this, StaffDirectoryActivity::class.java))
        }

        // 4 Bento Filter Cards + Todays Follow-up Filter
        findViewById<View>(R.id.cardTodayHot).setOnClickListener {
            activeCategoryFilter = "HOT"
            tvLeadsSectionTitle.text = "Todays Hot Lead"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardTodayNew).setOnClickListener {
            activeCategoryFilter = "NEW"
            tvLeadsSectionTitle.text = "Todays New Lead"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardTodayCallDone).setOnClickListener {
            activeCategoryFilter = "CALL_DONE"
            tvLeadsSectionTitle.text = "Todays Call Done"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardNotInterested).setOnClickListener {
            activeCategoryFilter = "NOT_INTERESTED"
            tvLeadsSectionTitle.text = "Not Interested"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.boxDueTodayTap).setOnClickListener {
            activeCategoryFilter = "FOLLOWUP"
            tvLeadsSectionTitle.text = "Todays Follow-up Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardNextFollowup).setOnClickListener {
            activeCategoryFilter = "FOLLOWUP"
            tvLeadsSectionTitle.text = "Todays Follow-up Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardAdminFollowups).setOnClickListener {
            activeCategoryFilter = "FOLLOWUP"
            tvLeadsSectionTitle.text = "Today's Follow-ups"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardAdminOverdue).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "Overdue & Pending Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<View>(R.id.cardAdminLiveAlerts).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        findViewById<View>(R.id.btnShowAllLeadsFilter).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = if (isAdmin) "Manage Leads" else "My Leads"
            renderLeadsList()
        }

        etSearchLeads.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderLeadsList() }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Floating Dark Navy Pill Bottom Navigation
        findViewById<LinearLayout>(R.id.navPreHome).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = if (isAdmin) "Manage Leads" else "My Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, 0) }
        }
        findViewById<LinearLayout>(R.id.navPreLeads).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = if (isAdmin) "Manage Leads" else "My Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<LinearLayout>(R.id.navPreCall).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<LinearLayout>(R.id.navPreVisits).setOnClickListener {
            if (isAdmin) {
                startActivity(Intent(this, LiveMapActivity::class.java))
            } else {
                activeCategoryFilter = "VISITS"
                tvLeadsSectionTitle.text = "Site Visits"
                renderLeadsList()
                scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
            }
        }
        findViewById<LinearLayout>(R.id.navPreWhatsApp).setOnClickListener {
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }

        requestPermissionsIfNeeded()
        startActiveLocationTracking()
        try {
            val flt = IntentFilter().apply {
                addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
                addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            }
            registerReceiver(gpsNetReceiver, flt)
        } catch (_: Exception) {}

        loadDashboardData()
        liveHandler.post(liveSyncRunnable)
    }

    override fun onDestroy() {
        liveHandler.removeCallbacks(liveSyncRunnable)
        try { unregisterReceiver(gpsNetReceiver) } catch (_: Exception) {}
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(locListener)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun startActiveLocationTracking() {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 8000L, 5f, locListener)
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 8000L, 5f, locListener)
                }
            }
        } catch (_: Exception) {}
    }

    private fun loadAvatarFromUrl(photoUrl: String) {
        val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
        val tvIni = findViewById<TextView>(R.id.tvEmpInitials)
        thread {
            try {
                val conn = (URL("$photoUrl?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val bmp = BitmapFactory.decodeStream(conn.inputStream)
                if (bmp != null) {
                    runOnUiThread {
                        iv.setImageBitmap(bmp)
                        iv.visibility = View.VISIBLE
                        tvIni.visibility = View.GONE
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun uploadSelectedProfilePhoto(uri: Uri) {
        Toast.makeText(this, "Uploading profile photo...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.readBytes() ?: return@thread
                val boundary = "----RSBBoundary${System.currentTimeMillis()}"
                val conn = (URL(ApiClient.CRM_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                }
                DataOutputStream(conn.outputStream).use { out ->
                    out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"action\"\r\n\r\nupload_emp_photo\r\n")
                    out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"emp_id\"\r\n\r\n$empId\r\n")
                    out.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"emp.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n")
                    out.write(bytes)
                    out.writeBytes("\r\n--$boundary--\r\n")
                }
                val resp = conn.inputStream.bufferedReader().readText()
                val js = JSONObject(resp)
                if (js.optString("status") == "success") {
                    val newUrl = js.optString("photo_url")
                    getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", newUrl).apply()
                    runOnUiThread {
                        Toast.makeText(this, "Profile photo updated!", Toast.LENGTH_SHORT).show()
                        loadAvatarFromUrl(newUrl)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun createNotifChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("rsb_alerts", "RSB Live Alerts", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private fun requestPermissionsIfNeeded() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 901)
        }
    }

    private fun sendLiveTelemetryAndCheckAlerts() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        thread {
            try {
                val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val batPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)

                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                val netStr = when {
                    caps == null -> "Offline"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/5G Data"
                    else -> "Online"
                }

                val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                var bestLoc: Location? = latestKnownLoc
                if (bestLoc == null && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    bestLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                }

                if (empId > 0) {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "ping")
                        put("emp_id", empId)
                        put("battery_pct", batPct)
                        put("network_status", netStr)
                        put("gps_enabled", if (gpsOn) 1 else 0)
                        if (bestLoc != null) {
                            put("lat", bestLoc.latitude)
                            put("lng", bestLoc.longitude)
                        }
                    }
                    ApiClient.postJson(ApiClient.CRM_API, body)
                }

                val alertRes = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=check_alerts&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                val leadObj = alertRes.optJSONObject("latest_lead")
                if (leadObj != null) {
                    val lid = leadObj.optInt("id", 0)
                    val lastSeenLead = prefs.getInt("last_alert_lead_id", 0)
                    if (lid > 0 && lastSeenLead > 0 && lid > lastSeenLead) {
                        prefs.edit().putInt("last_alert_lead_id", lid).apply()
                        val pi = PendingIntent.getActivity(this, lid, Intent(this, NotificationsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_alerts")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle("New Lead: ${leadObj.optString("client_name")}")
                            .setContentText("${leadObj.optString("project_name")} • ${leadObj.optString("lead_source")}")
                            .setPriority(NotificationCompat.PRIORITY_MAX)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(2000 + lid, n)
                        try {
                            val rTone = RingtoneManager.getRingtone(applicationContext, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                            rTone?.play()
                            liveHandler.postDelayed({ try { rTone?.stop() } catch (_: Exception) {} }, 5000)
                        } catch (_: Exception) {}
                        runOnUiThread { loadDashboardData() }
                    } else if (lid > 0 && lastSeenLead == 0) {
                        prefs.edit().putInt("last_alert_lead_id", lid).apply()
                    }
                }

                val waObj = alertRes.optJSONObject("latest_wa")
                if (waObj != null) {
                    val wid = waObj.optInt("id", 0)
                    val lastWa = prefs.getInt("last_alert_wa_id", 0)
                    if (wid > 0 && lastWa > 0 && wid > lastWa) {
                        prefs.edit().putInt("last_alert_wa_id", wid).apply()
                        val chatIt = Intent(this, WhatsAppChatActivity::class.java).apply {
                            putExtra("lead_id", waObj.optInt("lead_id", 0))
                            putExtra("client_name", waObj.optString("client_name", "Client"))
                        }
                        val pi = PendingIntent.getActivity(this, 5000 + wid, chatIt, PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_alerts")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle("WhatsApp from ${waObj.optString("client_name")}")
                            .setContentText(waObj.optString("message_text"))
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(5000 + wid, n)
                    } else if (wid > 0 && lastWa == 0) {
                        prefs.edit().putInt("last_alert_wa_id", wid).apply()
                    }
                }

                val tmObj = alertRes.optJSONObject("latest_team")
                if (tmObj != null) {
                    val tid = tmObj.optInt("id", 0)
                    val senderId = tmObj.optInt("sender_id", 0)
                    val recId = tmObj.optInt("receiver_id", 0)
                    val grpId = tmObj.optInt("group_id", 0)
                    val lastTm = prefs.getInt("last_alert_team_id", 0)
                    val relevant = (senderId != empId) && (grpId > 0 || recId == empId || (recId == 0 && isAdmin))
                    if (tid > 0 && lastTm > 0 && tid > lastTm && relevant) {
                        prefs.edit().putInt("last_alert_team_id", tid).apply()
                        val targetIt = if (grpId == 0 && recId == 0) Intent(this, NotificationsActivity::class.java) else Intent(this, TeamHubActivity::class.java)
                        val pi = PendingIntent.getActivity(this, 7000 + tid, targetIt, PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_alerts")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle(tmObj.optString("sender_name"))
                            .setContentText(tmObj.optString("message_text"))
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(7000 + tid, n)
                    } else if (tid > 0 && lastTm == 0) {
                        prefs.edit().putInt("last_alert_team_id", tid).apply()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun loadDashboardData() {
        swipeRefresh.isRefreshing = true
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (res.optString("status") != "success") return@runOnUiThread

                val stats = res.optJSONObject("stats")
                if (stats != null) {
                    findViewById<TextView>(R.id.tvMyTotalLeads).text = stats.optInt("valid_leads", 0).toString()
                    findViewById<TextView>(R.id.tvDueToday).text = stats.optInt("due_today", 0).toString()
                    findViewById<TextView>(R.id.tvOverdue).text = stats.optInt("overdue", 0).toString()
                    findViewById<TextView>(R.id.tvTodayHotCount).text = stats.optInt("today_hot", 0).toString()
                    findViewById<TextView>(R.id.tvTodayNewCount).text = stats.optInt("today_new", 0).toString()
                    findViewById<TextView>(R.id.tvTodayCallDoneCount).text = stats.optInt("today_call_done", 0).toString()
                    findViewById<TextView>(R.id.tvNotInterestedCount).text = stats.optInt("not_interested", 0).toString()

                    findViewById<TextView>(R.id.tvAdminTotalValid).text = stats.optInt("valid_leads", 0).toString()
                    findViewById<TextView>(R.id.tvAdminFollowupsCount).text = stats.optInt("due_today", 0).toString()
                    findViewById<TextView>(R.id.tvAdminOverdueCount).text = stats.optInt("overdue", 0).toString()
                }

                val freshPhoto = res.optString("emp_photo", "")
                if (freshPhoto.startsWith("http")) {
                    getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", freshPhoto).apply()
                    loadAvatarFromUrl(freshPhoto)
                }

                val liveZone = res.optString("emp_zone", "Location pending")
                val liveGpsOn = res.optInt("emp_gps", 0) == 1
                val badgeTv = findViewById<TextView>(R.id.tvEmpLiveBadge)
                badgeTv.text = "● $liveZone • ${if (liveGpsOn) "Live GPS" else "GPS OFF"}"
                badgeTv.setTextColor(if (liveZone.contains("In Office", true)) 0xFF065F46.toInt() else 0xFF9A3412.toInt())
                badgeTv.setBackgroundResource(if (liveZone.contains("In Office", true)) R.drawable.bg_pill_mint else R.drawable.bg_bento_peach)

                empListJson = res.optJSONArray("employees") ?: JSONArray()
                renderAdminRadar()

                allLeads.clear()
                val arr = res.optJSONArray("leads") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    allLeads.add(
                        LeadItem(
                            id = o.optInt("id", 0),
                            clientName = o.optString("client_name", "Client"),
                            maskedPhone = o.optString("masked_phone", "+91 ••••••••"),
                            projectName = o.optString("project_name", "Upper Kharadi"),
                            bhk = o.optString("bhk", "2/3 BHK"),
                            budget = o.optString("budget", "70 Lacs+"),
                            priority = o.optString("priority", "Hot"),
                            followupDate = o.optString("followup_date", ""),
                            followupTime = o.optString("followup_time", ""),
                            siteVisitDate = o.optString("site_visit_date", ""),
                            status = o.optString("status", "New Lead"),
                            source = o.optString("source", "Meta Ads"),
                            lastRemark = o.optString("last_remark", ""),
                            ownerName = o.optString("owner_name", "Advisor")
                        )
                    )
                }

                val firstFup = allLeads.firstOrNull { it.followupDate.isNotEmpty() } ?: allLeads.firstOrNull()
                if (firstFup != null) {
                    findViewById<TextView>(R.id.tvNextFollowupMeta).text = "Todays Follow-up • ${firstFup.followupTime.ifEmpty { "Scheduled" }}"
                    findViewById<TextView>(R.id.tvNextFollowupTitle).text = "${firstFup.clientName} • ${firstFup.projectName}"
                    findViewById<View>(R.id.btnNextFollowupCall).setOnClickListener {
                        val it = Intent(this, SoftphoneActivity::class.java)
                        it.putExtra("lead_id", firstFup.id)
                        it.putExtra("client_name", firstFup.clientName)
                        it.putExtra("masked_phone", firstFup.maskedPhone)
                        startActivity(it)
                    }
                }
                renderLeadsList()
            }
        }
    }

    private fun renderAdminRadar() {
        layoutAdminRadarRows.removeAllViews()
        var onlineCnt = 0
        val markersJs = StringBuilder()
        for (i in 0 until empListJson.length()) {
            val e = empListJson.getJSONObject(i)
            val online = e.optBoolean("is_online", false)
            if (online) onlineCnt++
            val eLat = e.optDouble("last_lat", 0.0)
            val eLng = e.optDouble("last_lng", 0.0)
            if (eLat != 0.0 && eLng != 0.0) {
                val eNmSafe = e.optString("emp_name", "Staff").replace("'", "")
                val eZnSafe = e.optString("location_zone", "").replace("'", "")
                markersJs.append("L.marker([$eLat, $eLng]).addTo(map).bindPopup('<b>$eNmSafe</b><br>$eZnSafe');\n")
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(36, 28, 36, 28)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 20)
                layoutParams = lp
            }
            val eName = e.optString("emp_name", "Staff")
            val av = TextView(this).apply {
                text = eName.take(2).uppercase()
                gravity = android.view.Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(if (online) R.drawable.bg_bento_lavender else R.drawable.bg_bento_peach)
                layoutParams = LinearLayout.LayoutParams(108, 108)
            }
            card.addView(av)

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val gpsTxt = if (e.optInt("gps_enabled", 0) == 1) "GPS on" else "GPS off"
            val bat = e.optInt("battery_pct", -1)
            val batTxt = if (bat >= 0) "$bat%" else "N/A"
            val t1 = TextView(this).apply {
                text = eName
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val t2 = TextView(this).apply {
                text = "${e.optString("emp_role")} • seen ${e.optString("last_seen_ist")}\n📍 ${e.optString("location_zone")}\n◎ $gpsTxt  •  📶 ${e.optString("network_status")}  •  🔋 $batTxt"
                setTextColor(0xFF475569.toInt())
                textSize = 11f
            }
            info.addView(t1)
            info.addView(t2)
            card.addView(info)

            val badge = TextView(this).apply {
                text = if (online) "In office" else "Offline"
                setTextColor(if (online) 0xFF065F46.toInt() else 0xFFB91C1C.toInt())
                setBackgroundResource(if (online) R.drawable.bg_pill_mint else R.drawable.bg_bento_peach)
                setPadding(24, 10, 24, 10)
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            card.addView(badge)
            layoutAdminRadarRows.addView(card)
        }
        findViewById<TextView>(R.id.tvAdminStaffOnlineCount).text = "$onlineCnt/${empListJson.length()}"
        if (isAdmin) {
            try {
                val miniWv = findViewById<WebView>(R.id.wvAdminMiniMap)
                miniWv.settings.javaScriptEnabled = true
                miniWv.settings.domStorageEnabled = true
                val mapHtml = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1.0">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#map{height:100%;margin:0;padding:0;}</style></head>
<body><div id="map"></div><script>
var officeLat=18.5569678, officeLng=73.9548516;
var map=L.map('map').setView([officeLat, officeLng], 14);
L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19}).addTo(map);
L.circle([officeLat, officeLng],{color:'#059669',fillColor:'#10b981',fillOpacity:0.25,radius:35}).addTo(map);
L.marker([officeLat, officeLng]).addTo(map).bindPopup('<b>RSB Head Office (30m)</b>');
$markersJs
</script></body></html>
                """.trimIndent()
                miniWv.loadDataWithBaseURL("https://unpkg.com/", mapHtml, "text/html", "UTF-8", null)
            } catch (_: Exception) {}
        }
    }

    private fun openAdminPortal(title: String, url: String) {
        val it = Intent(this, AdminWebPortalActivity::class.java)
        it.putExtra("title", title)
        it.putExtra("url", url)
        startActivity(it)
    }

    private fun renderLeadsList() {
        layoutLeadsContainer.removeAllViews()
        val q = etSearchLeads.text.toString().trim().lowercase()
        val filtered = allLeads.filter { ld ->
            val matchText = q.isEmpty() || ld.clientName.lowercase().contains(q) || ld.projectName.lowercase().contains(q) || ld.maskedPhone.lowercase().contains(q)
            val matchCat = when (activeCategoryFilter) {
                "HOT" -> ld.priority.equals("Hot", true) || ld.status.contains("Hot", true)
                "NEW" -> ld.status.contains("New", true)
                "CALL_DONE" -> !ld.status.contains("New", true)
                "NOT_INTERESTED" -> ld.status.contains("Not Interested", true) || ld.status.contains("Lost", true)
                "VISITS" -> ld.status.contains("Visit", true)
                "FOLLOWUP" -> ld.followupDate.isNotEmpty() || ld.status.contains("Follow-up", true)
                else -> true
            }
            matchText && matchCat
        }

        if (filtered.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No leads found in this filter."
                setTextColor(0xFF64748B.toInt())
                setPadding(24, 32, 24, 32)
            }
            layoutLeadsContainer.addView(emptyTv)
            return
        }

        val avatarBgs = arrayOf(R.drawable.bg_bento_peach, R.drawable.bg_bento_sky, R.drawable.bg_bento_lavender, R.drawable.bg_bento_mint)
        for ((idx, ld) in filtered.take(80).withIndex()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(38, 32, 38, 32)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 26)
                layoutParams = lp
            }

            val topMeta = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val statusChip = TextView(this).apply {
                text = ld.status
                setTextColor(0xFF365314.toInt())
                setBackgroundResource(R.drawable.bg_bento_lime)
                setPadding(22, 7, 22, 7)
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val srcText = TextView(this).apply {
                text = "#LEAD-${ld.id} • ${ld.source}"
                setTextColor(0xFF64748B.toInt())
                textSize = 10f
                gravity = android.view.Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            topMeta.addView(statusChip)
            topMeta.addView(srcText)
            card.addView(topMeta)

            val midRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 22, 0, 18)
            }
            val iniParts = ld.clientName.trim().split(" ")
            val cIni = if (iniParts.size >= 2) "${iniParts[0].take(1)}${iniParts[1].take(1)}".uppercase() else ld.clientName.take(2).uppercase()
            val cAvatar = TextView(this).apply {
                text = cIni
                gravity = android.view.Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(avatarBgs[idx % avatarBgs.size])
                layoutParams = LinearLayout.LayoutParams(104, 104)
            }
            midRow.addView(cAvatar)

            val nameCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(26, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val title = TextView(this).apply {
                text = ld.clientName
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val sub = TextView(this).apply {
                text = "${ld.projectName} • ${ld.bhk} • ${ld.budget}"
                setTextColor(0xFF64748B.toInt())
                textSize = 11f
            }
            nameCol.addView(title)
            nameCol.addView(sub)
            midRow.addView(nameCol)

            val prioBadge = TextView(this).apply {
                text = "☀ ${ld.priority}"
                setTextColor(0xFF9A3412.toInt())
                setBackgroundResource(R.drawable.bg_bento_peach)
                setPadding(20, 7, 20, 7)
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            midRow.addView(prioBadge)
            card.addView(midRow)

            if (ld.followupDate.isNotEmpty()) {
                val fupStrip = TextView(this).apply {
                    text = "🕒  Follow-up ${ld.followupDate} ${ld.followupTime}"
                    setTextColor(0xFF111834.toInt())
                    setBackgroundResource(R.drawable.bg_pill_soft_gray)
                    setPadding(26, 14, 26, 14)
                    textSize = 11f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    val flp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    flp.setMargins(0, 0, 0, 18)
                    layoutParams = flp
                }
                card.addView(fupStrip)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            val btnCall = Button(this).apply {
                text = "📞  Call ••${ld.maskedPhone.takeLast(3)}"
                isAllCaps = false
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_pill_navy)
                layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener {
                    val it = Intent(this@DashboardActivity, SoftphoneActivity::class.java)
                    it.putExtra("lead_id", ld.id)
                    it.putExtra("client_name", ld.clientName)
                    it.putExtra("masked_phone", ld.maskedPhone)
                    startActivity(it)
                }
            }

            val btnWa = Button(this).apply {
                text = "💬  WhatsApp"
                isAllCaps = false
                setTextColor(0xFF065F46.toInt())
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_pill_mint)
                layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener {
                    val it = Intent(this@DashboardActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", ld.id)
                    it.putExtra("client_name", ld.clientName)
                    startActivity(it)
                }
            }

            val btnMore = TextView(this).apply {
                text = "•••"
                gravity = android.view.Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_pill_soft_gray)
                layoutParams = LinearLayout.LayoutParams(108, 108)
                setOnClickListener { openLeadDetail(ld) }
            }

            btnRow.addView(btnCall)
            btnRow.addView(btnWa)
            btnRow.addView(btnMore)
            card.addView(btnRow)

            card.setOnClickListener { openLeadDetail(ld) }
            layoutLeadsContainer.addView(card)
        }
    }

    private fun openLeadDetail(ld: LeadItem) {
        val it = Intent(this, LeadDetailActivity::class.java).apply {
            putExtra("lead_id", ld.id)
            putExtra("client_name", ld.clientName)
            putExtra("masked_phone", ld.maskedPhone)
            putExtra("project_name", ld.projectName)
            putExtra("followup_date", ld.followupDate)
            putExtra("followup_time", ld.followupTime)
            putExtra("site_visit_date", ld.siteVisitDate)
            putExtra("client_budget", ld.budget)
            putExtra("preferred_bhk", ld.bhk)
            putExtra("employees_json", empListJson.toString())
        }
        startActivity(it)
    }

    private fun showAddLeadDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val etName = EditText(this).apply { hint = "Client Full Name" }
        val etPhone = EditText(this).apply { hint = "10-Digit Mobile Number" }
        val etProj = EditText(this).apply { hint = "Interested Project (e.g. Upper Kharadi 2 BHK)" }
        box.addView(etName)
        box.addView(etPhone)
        box.addView(etProj)

        AlertDialog.Builder(this)
            .setTitle("Add New Lead")
            .setView(box)
            .setPositiveButton("Save Lead") { _, _ ->
                val cName = etName.text.toString().trim()
                val cPhone = etPhone.text.toString().trim()
                val cProj = etProj.text.toString().trim().ifEmpty { "Upper Kharadi 2 BHK" }
                if (cName.isEmpty() || cPhone.length < 10) {
                    Toast.makeText(this, "Enter valid name & 10-digit mobile", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                thread {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "add_lead")
                        put("client_name", cName)
                        put("phone", cPhone)
                        put("project_name", cProj)
                        put("assigned_to", if (isAdmin) 0 else empId)
                    }
                    val res = ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Lead Added!"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}