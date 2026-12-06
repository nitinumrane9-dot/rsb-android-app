package com.rsb.telecrm

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
import android.util.Base64
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    private var latestKnownLocation: Location? = null

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var scrollDashboardRoot: ScrollView
    private lateinit var layoutLeadsContainer: LinearLayout
    private lateinit var layoutAdminRadarRows: LinearLayout
    private lateinit var tvLeadsSectionTitle: TextView
    private lateinit var etSearchLeads: EditText
    private lateinit var webAdminInlineMap: WebView

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 902 && resultCode == Activity.RESULT_OK && data?.data != null) {
            uploadSelectedPhotoUri(data.data!!)
        }
    }

    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            sendLiveTelemetryAndCheckAlerts()
        }
    }

    private val gpsLocationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            latestKnownLocation = location
            sendLiveTelemetryAndCheckAlerts()
        }
        override fun onProviderEnabled(provider: String) {
            sendLiveTelemetryAndCheckAlerts()
        }
        override fun onProviderDisabled(provider: String) {
            sendLiveTelemetryAndCheckAlerts()
        }
    }

    private val liveHandler = Handler(Looper.getMainLooper())
    private val liveSyncRunnable = object : Runnable {
        override fun run() {
            sendLiveTelemetryAndCheckAlerts()
            liveHandler.postDelayed(this, 10000)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)
        createNotifChannels()

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        drawerLayout = findViewById(R.id.drawerLayoutRoot)
        swipeRefresh = findViewById(R.id.swipeRefreshDash)
        scrollDashboardRoot = findViewById(R.id.scrollDashboardRoot)
        layoutLeadsContainer = findViewById(R.id.layoutLeadsContainer)
        layoutAdminRadarRows = findViewById(R.id.layoutAdminRadarRows)
        tvLeadsSectionTitle = findViewById(R.id.tvLeadsSectionTitle)
        etSearchLeads = findViewById(R.id.etSearchLeads)
        webAdminInlineMap = findViewById(R.id.webAdminInlineMap)
        webAdminInlineMap.settings.javaScriptEnabled = true

        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val roleStr = prefs.getString("emp_role", "Presales") ?: "Presales"
        val todayStr = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date())
        findViewById<TextView>(R.id.tvTodayDate).text = todayStr

        findViewById<TextView>(R.id.tvTopUserName).text = empName
        findViewById<TextView>(R.id.tvTopUserRole).text = "$roleStr Executive"
        findViewById<TextView>(R.id.tvTopVirtualExt).text = "🎧 Ext #10${empId} • ••${vLine.takeLast(4)}"
        findViewById<TextView>(R.id.tvDrawerEmpName).text = empName
        findViewById<TextView>(R.id.tvDrawerEmpSub).text = "$roleStr • $vLine"

        val parts = empName.trim().split(" ")
        val ini = if (parts.size >= 2) "${parts[0].take(1)}${parts[1].take(1)}".uppercase() else empName.take(2).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = ini

        val cachedPhoto = prefs.getString("photo_url", "") ?: ""
        if (cachedPhoto.startsWith("http")) {
            loadPhotoIntoViews(cachedPhoto)
        }

        findViewById<View>(R.id.boxEmpAvatarTap).setOnClickListener { openGalleryForPhoto() }

        if (isAdmin) {
            findViewById<View>(R.id.sectionStaffProfileHeader).visibility = View.GONE
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
            findViewById<View>(R.id.menuGroupStaff).visibility = View.GONE
            findViewById<View>(R.id.menuGroupAdmin).visibility = View.VISIBLE
            findViewById<TextView>(R.id.tvNavSecondIcon).text = "📍"
            tvLeadsSectionTitle.text = "Manage Leads"
        }

        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        findViewById<View>(R.id.btnTopMenu).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        findViewById<View>(R.id.btnTopSearch).setOnClickListener {
            scrollDashboardRoot.post {
                scrollDashboardRoot.smoothScrollTo(0, etSearchLeads.top)
                etSearchLeads.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(etSearchLeads, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        findViewById<View>(R.id.btnTopBell).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        findViewById<View>(R.id.btnOpenFullLiveMap).setOnClickListener {
            startActivity(Intent(this, LiveMapActivity::class.java))
        }
        findViewById<View>(R.id.btnExpandAdminMap).setOnClickListener {
            startActivity(Intent(this, LiveMapActivity::class.java))
        }

        // Staff Side Drawer Items
        findViewById<View>(R.id.drawerItemHome).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
        }
        findViewById<View>(R.id.drawerItemLeads).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            scrollDashboardRoot.smoothScrollTo(0, findViewById<View>(R.id.sectionLeadsList).top)
        }
        findViewById<View>(R.id.drawerItemCalls).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemWhatsApp).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemStaff).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, StaffDirectoryActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemTeamHub).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, TeamHubActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemNotifs).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
        findViewById<View>(R.id.drawerItemPhoto).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            openGalleryForPhoto()
        }
        findViewById<View>(R.id.drawerItemLogout).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            val logoutEmpId = empId
            thread {
                try {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "logout")
                        put("emp_id", logoutEmpId)
                    }
                    ApiClient.postJson(ApiClient.CRM_API, body)
                } catch (_: Exception) {}
            }
            prefs.edit().clear().apply()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        // Exact Admin Web Panel Options in Android App
        findViewById<View>(R.id.admMenuOverview).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            scrollDashboardRoot.smoothScrollTo(0, 0)
        }
        findViewById<View>(R.id.admMenuRadar).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, LiveMapActivity::class.java))
        }
        findViewById<View>(R.id.admMenuMetaAds).setOnClickListener {
            openWebAdminModule("Meta / FB Lead Ads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=meta_ads")
        }
        findViewById<View>(R.id.admMenuAdsReport).setOnClickListener {
            openWebAdminModule("Ads Manager Report", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ads_report")
        }
        findViewById<View>(R.id.admMenuEmployees).setOnClickListener {
            openWebAdminModule("Manage Employees", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=employees")
        }
        findViewById<View>(R.id.admMenuManageLeads).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            scrollDashboardRoot.smoothScrollTo(0, findViewById<View>(R.id.sectionLeadsList).top)
        }
        findViewById<View>(R.id.admMenuLanding).setOnClickListener {
            openWebAdminModule("Manage Landing Pages", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=landing_pages")
        }
        findViewById<View>(R.id.admMenuHomeLoan).setOnClickListener {
            openWebAdminModule("Home Loan Leads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=home_loan_leads")
        }
        findViewById<View>(R.id.admMenuDept).setOnClickListener {
            openWebAdminModule("Department Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=departments")
        }
        findViewById<View>(R.id.admMenuDesig).setOnClickListener {
            openWebAdminModule("Designation Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=designations")
        }
        findViewById<View>(R.id.admMenuHierarchy).setOnClickListener {
            openWebAdminModule("Employee Hierarchy", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=hierarchy")
        }
        findViewById<View>(R.id.admMenuVisits).setOnClickListener {
            openWebAdminModule("Site Visit Calendar", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=site_visits")
        }
        findViewById<View>(R.id.admMenuWebsite).setOnClickListener {
            openWebAdminModule("Manage Website (21 Projects)", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_website")
        }
        findViewById<View>(R.id.admMenuDevices).setOnClickListener {
            openWebAdminModule("My Account & Login Activity", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=login_activity")
        }
        findViewById<View>(R.id.admMenuReports).setOnClickListener {
            openWebAdminModule("Reports, AI Audit & Kits", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=reports")
        }
        findViewById<View>(R.id.admMenuClosers).setOnClickListener {
            openWebAdminModule("Top Closers & Reports", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=top_closers")
        }
        findViewById<View>(R.id.admMenuFlagged).setOnClickListener {
            openWebAdminModule("Flagged Calls (Abuse / No Leak)", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=flagged_calls")
        }
        findViewById<View>(R.id.admMenuAiAudit).setOnClickListener {
            openWebAdminModule("AI Recorded Call Audit", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ai_audit")
        }
        findViewById<View>(R.id.admMenuRecordings).setOnClickListener {
            openWebAdminModule("All Call Recordings", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=call_recordings")
        }
        findViewById<View>(R.id.admMenuFormRouting).setOnClickListener {
            openWebAdminModule("Meta Form-Wise Routing", "https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=meta_form_routing")
        }
        findViewById<View>(R.id.admMenuTeamHub).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, TeamHubActivity::class.java))
        }

        findViewById<View>(R.id.btnTopAddLead).setOnClickListener { showAddLeadDialog() }

        findViewById<View>(R.id.btnAdminFormRouting).setOnClickListener {
            openWebAdminModule("Manage Employees", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=employees")
        }
        findViewById<View>(R.id.btnAdminTeamHub).setOnClickListener {
            openWebAdminModule("Meta / FB Lead Ads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=meta_ads")
        }

        // Filter Cards
        findViewById<View>(R.id.colTotalLeads).setOnClickListener { applyCategoryAndScroll("ALL", "All Total Leads") }
        findViewById<View>(R.id.colDueToday).setOnClickListener { applyCategoryAndScroll("DUE_TODAY", "Todays Follow-up Leads") }
        findViewById<View>(R.id.colOverdue).setOnClickListener { applyCategoryAndScroll("OVERDUE", "Overdue Follow-up Leads") }
        findViewById<View>(R.id.cardNextFollowupStrip).setOnClickListener { applyCategoryAndScroll("DUE_TODAY", "Todays Follow-up Leads") }
        findViewById<View>(R.id.cardAdminFollowups).setOnClickListener { applyCategoryAndScroll("DUE_TODAY", "Today's Follow-up Leads") }
        findViewById<View>(R.id.cardAdminStaffOnline).setOnClickListener { startActivity(Intent(this, LiveMapActivity::class.java)) }

        findViewById<View>(R.id.cardTodayHot).setOnClickListener { applyCategoryAndScroll("HOT", "Todays Hot Leads") }
        findViewById<View>(R.id.cardTodayNew).setOnClickListener { applyCategoryAndScroll("NEW", "Todays New Leads") }
        findViewById<View>(R.id.cardTodayCallDone).setOnClickListener { applyCategoryAndScroll("CALL_DONE", "Todays Call Done") }
        findViewById<View>(R.id.cardNotInterested).setOnClickListener { applyCategoryAndScroll("NOT_INTERESTED", "Not Interested Leads") }
        findViewById<View>(R.id.btnShowAllLeadsFilter).setOnClickListener { applyCategoryAndScroll("ALL", if (isAdmin) "Manage Leads" else "All Leads") }

        etSearchLeads.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderLeadsList() }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Bottom Floating Pill Nav
        findViewById<LinearLayout>(R.id.navPreHome).setOnClickListener {
            if (!isAdmin) findViewById<View>(R.id.sectionPresalesHome).visibility = View.VISIBLE
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = if (isAdmin) "Manage Leads" else "My Leads"
            renderLeadsList()
            scrollDashboardRoot.smoothScrollTo(0, 0)
        }
        findViewById<LinearLayout>(R.id.navPreLeads).setOnClickListener {
            if (isAdmin) {
                startActivity(Intent(this, LiveMapActivity::class.java))
            } else {
                activeCategoryFilter = "ALL"
                tvLeadsSectionTitle.text = "All Assigned Leads"
                renderLeadsList()
                scrollDashboardRoot.smoothScrollTo(0, findViewById<View>(R.id.sectionLeadsList).top)
            }
        }
        findViewById<LinearLayout>(R.id.navPreCall).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<LinearLayout>(R.id.navPreVisits).setOnClickListener {
            if (isAdmin) {
                startActivity(Intent(this, StaffDirectoryActivity::class.java))
            } else {
                applyCategoryAndScroll("VISITS", "Scheduled Site Visits")
            }
        }
        findViewById<LinearLayout>(R.id.navPreWhatsApp).setOnClickListener {
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }

        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
        }
        ContextCompat.registerReceiver(this, systemStateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        requestPermissionsAndStartLocation()
        loadDashboardData()
        liveHandler.post(liveSyncRunnable)
    }

    private fun openWebAdminModule(title: String, url: String) {
        drawerLayout.closeDrawer(GravityCompat.START)
        val it = Intent(this, WebAdminModuleActivity::class.java)
        it.putExtra("page_title", title)
        it.putExtra("page_url", url)
        startActivity(it)
    }

    private fun applyCategoryAndScroll(cat: String, title: String) {
        activeCategoryFilter = cat
        tvLeadsSectionTitle.text = title
        renderLeadsList()
        scrollDashboardRoot.post {
            scrollDashboardRoot.smoothScrollTo(0, findViewById<View>(R.id.sectionLeadsList).top)
        }
    }

    private fun loadPhotoIntoViews(photoUrl: String) {
        val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
        val tvIni = findViewById<TextView>(R.id.tvEmpInitials)
        val ivDrawer = findViewById<ImageView>(R.id.ivDrawerEmpPhoto)
        thread {
            try {
                val sep = if (photoUrl.contains("?")) "&" else "?"
                val conn = (URL("$photoUrl${sep}t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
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
                        ivDrawer.setImageBitmap(bmp)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun openGalleryForPhoto() {
        val it = Intent(Intent.ACTION_PICK)
        it.type = "image/*"
        @Suppress("DEPRECATION")
        startActivityForResult(it, 902)
    }

    private fun uploadSelectedPhotoUri(uri: Uri) {
        Toast.makeText(this, "Uploading profile photo...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val stream = contentResolver.openInputStream(uri)
                val bmp = BitmapFactory.decodeStream(stream)
                if (bmp != null) {
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.JPEG, 80, baos)
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "upload_photo_b64")
                        put("emp_id", empId)
                        put("image_b64", b64)
                    }
                    val res = ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread {
                        if (res.optString("status") == "success") {
                            val newUrl = res.optString("photo_url")
                            getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", newUrl).apply()
                            loadPhotoIntoViews(newUrl)
                            Toast.makeText(this, "Profile Photo Updated!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        liveHandler.removeCallbacks(liveSyncRunnable)
        try {
            unregisterReceiver(systemStateReceiver)
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(gpsLocationListener)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun createNotifChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("rsb_alerts", "RSB Live Alerts", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private fun requestPermissionsAndStartLocation() {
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
        startActiveGpsTracking()
        try {
            val svcIt = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svcIt)
            } else {
                startService(svcIt)
            }
        } catch (_: Exception) {}
    }

    private fun startActiveGpsTracking() {
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 8000L, 5f, gpsLocationListener)
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 8000L, 5f, gpsLocationListener)
                }
            }
        } catch (_: Exception) {}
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
                var bestLoc: Location? = latestKnownLocation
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
                        val pi = PendingIntent.getActivity(this, lid, Intent(this, DashboardActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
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
                            .setPriority(NotificationCompat.PRIORITY_MAX)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(7000 + tid, n)
                        try {
                            val rTone = RingtoneManager.getRingtone(applicationContext, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                            rTone?.play()
                        } catch (_: Exception) {}
                        runOnUiThread { loadDashboardData() }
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
                    val vCnt = stats.optInt("valid_leads", 0).toString()
                    val dCnt = stats.optInt("due_today", 0).toString()
                    findViewById<TextView>(R.id.tvMyTotalLeads).text = vCnt
                    findViewById<TextView>(R.id.tvDueToday).text = dCnt
                    findViewById<TextView>(R.id.tvOverdue).text = stats.optInt("overdue", 0).toString()
                    findViewById<TextView>(R.id.tvTodayHotCount).text = stats.optInt("today_hot", 0).toString()
                    findViewById<TextView>(R.id.tvTodayNewCount).text = stats.optInt("today_new", 0).toString()
                    findViewById<TextView>(R.id.tvTodayCallDoneCount).text = stats.optInt("today_call_done", 0).toString()
                    findViewById<TextView>(R.id.tvNotInterestedCount).text = stats.optInt("not_interested", 0).toString()

                    findViewById<TextView>(R.id.tvAdminTotalValidLeads).text = vCnt
                    findViewById<TextView>(R.id.tvAdminFollowupsCount).text = dCnt
                }

                val empZone = res.optString("emp_zone", "Location pending")
                val empGps = res.optInt("emp_gps", 0)
                val badgeTv = findViewById<TextView>(R.id.tvEmpLiveBadge)
                if (empGps == 1) {
                    badgeTv.text = "● $empZone • Live GPS"
                    badgeTv.setTextColor(0xFF065F46.toInt())
                    badgeTv.setBackgroundResource(R.drawable.bg_pill_mint)
                } else {
                    badgeTv.text = "● GPS OFF • Turn ON Location"
                    badgeTv.setTextColor(0xFF9A3412.toInt())
                    badgeTv.setBackgroundResource(R.drawable.bg_bento_peach)
                }

                val freshPhoto = res.optString("emp_photo", "")
                if (freshPhoto.startsWith("http")) {
                    getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", freshPhoto).apply()
                    loadPhotoIntoViews(freshPhoto)
                }

                empListJson = res.optJSONArray("employees") ?: JSONArray()
                val geoObj = res.optJSONObject("office_geo")
                val offLat = geoObj?.optDouble("lat", 18.5569678) ?: 18.5569678
                val offLng = geoObj?.optDouble("lng", 73.9548516) ?: 73.9548516
                val offRad = geoObj?.optInt("radius", 100) ?: 100
                findViewById<TextView>(R.id.tvAdminMapHeaderLabel).text = "📍 All Staff Live Google Map (${offRad}m Office Boundary)"
                renderAdminRadar()
                renderAdminInlineMap(offLat, offLng, offRad)

                allLeads.clear()
                val lArr = res.optJSONArray("leads") ?: JSONArray()
                for (i in 0 until lArr.length()) {
                    val o = lArr.getJSONObject(i)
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
                if (allLeads.isNotEmpty()) {
                    val first = allLeads[0]
                    findViewById<TextView>(R.id.tvNextFollowupLabel).text = "Todays Follow-up • ${first.followupTime}"
                    findViewById<TextView>(R.id.tvNextFollowupClient).text = "${first.clientName} • ${first.projectName}"
                    findViewById<View>(R.id.btnNextFollowupCall).setOnClickListener {
                        val it = Intent(this, SoftphoneActivity::class.java)
                        it.putExtra("lead_id", first.id)
                        it.putExtra("client_name", first.clientName)
                        it.putExtra("masked_phone", first.maskedPhone)
                        startActivity(it)
                    }
                }
                renderLeadsList()
            }
        }
    }

    private fun renderAdminInlineMap(officeLat: Double, officeLng: Double, officeRad: Int) {
        if (!isAdmin) return
        val markersJs = StringBuilder()
        var centerLat = officeLat
        var centerLng = officeLng
        for (i in 0 until empListJson.length()) {
            val e = empListJson.getJSONObject(i)
            val lat = e.optDouble("last_lat", 0.0)
            val lng = e.optDouble("last_lng", 0.0)
            val online = e.optBoolean("is_online", false)
            val photoUrl = e.optString("emp_photo", "")
            val routeArr = e.optJSONArray("route_points")
            if (lat != 0.0 && lng != 0.0) {
                if (online) {
                    centerLat = lat
                    centerLng = lng
                }
                val nm = e.optString("emp_name", "Staff").replace("'", "")
                val ini = nm.take(2).uppercase()
                val zn = e.optString("location_zone", "").replace("'", "")
                val ringColor = if (online) "#10B981" else "#EF4444"
                val stTag = if (online) "🟢 LIVE" else "🔴 OFFLINE"
                val innerHtml = if (photoUrl.startsWith("http")) {
                    "<img src='$photoUrl' style='width:38px;height:38px;border-radius:50%;object-fit:cover;border:3px solid $ringColor;box-shadow:0 3px 10px rgba(0,0,0,0.45);'/>"
                } else {
                    "<div style='width:38px;height:38px;border-radius:50%;background:#111834;color:#F5B841;font-weight:900;font-size:13px;display:flex;align-items:center;justify-content:center;border:3px solid $ringColor;box-shadow:0 3px 10px rgba(0,0,0,0.45);'>$ini</div>"
                }
                markersJs.append("var icon_$i = L.divIcon({className:'', html:\"$innerHtml\", iconSize:[42,42], iconAnchor:[21,21]});\n")
                markersJs.append("L.marker([$lat, $lng], {icon: icon_$i}).addTo(map).bindPopup('<b>$nm ($stTag)</b><br>$zn');\n")
                if (routeArr != null && routeArr.length() > 1) {
                    markersJs.append("L.polyline(${routeArr.toString()}, {color:'#2563EB', weight:4, opacity:0.85}).addTo(map);\n")
                }
            }
        }
        val html = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
            <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
            <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
            <style>html,body,#map{height:100%;margin:0;padding:0;}</style></head>
            <body><div id="map"></div><script>
            var map = L.map('map').setView([$centerLat, $centerLng], 15);
            L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}',{maxZoom:20,attribution:'Google Maps'}).addTo(map);
            L.circle([$officeLat, $officeLng], {color:'#059669',fillColor:'#10B981',fillOpacity:0.25,radius:$officeRad}).addTo(map).bindPopup('RSB Office (${officeRad}m)');
            $markersJs
            </script></body></html>
        """.trimIndent()
        webAdminInlineMap.loadDataWithBaseURL("https://unpkg.com", html, "text/html", "UTF-8", null)
    }

    private fun renderAdminRadar() {
        layoutAdminRadarRows.removeAllViews()
        var onlineCnt = 0
        for (i in 0 until empListJson.length()) {
            val e = empListJson.getJSONObject(i)
            val online = e.optBoolean("is_online", false)
            if (online) onlineCnt++
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(36, 30, 36, 30)
                setBackgroundResource(R.drawable.bg_card_white)
                gravity = android.view.Gravity.CENTER_VERTICAL
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 20)
                layoutParams = lp
                setOnClickListener {
                    startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java))
                }
            }

            val eName = e.optString("emp_name", "Staff")
            val av = TextView(this).apply {
                text = eName.take(2).uppercase()
                setTextColor(if (online) 0xFF3730A3.toInt() else 0xFF991B1B.toInt())
                setBackgroundResource(if (online) R.drawable.bg_bento_sky else R.drawable.bg_bento_peach)
                gravity = android.view.Gravity.CENTER
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(110, 110)
            }
            card.addView(av)

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 0, 14, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val gpsTxt = if (online && e.optInt("gps_enabled", 0) == 1) "GPS ON" else "GPS OFF"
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
                setTextColor(if (online) 0xFF475569.toInt() else 0xFFB91C1C.toInt())
                textSize = 11f
            }
            info.addView(t1)
            info.addView(t2)
            card.addView(info)

            val badge = TextView(this).apply {
                text = if (online) (if (e.optString("location_zone").contains("In Office", true)) "In office" else "Online") else "Offline"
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
    }

    private fun renderLeadsList() {
        val q = etSearchLeads.text.toString().trim().lowercase()
        val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        layoutLeadsContainer.removeAllViews()

        val filtered = allLeads.filter { ld ->
            val catOk = when (activeCategoryFilter) {
                "DUE_TODAY" -> ld.followupDate == todayIso || ld.followupDate.isEmpty()
                "OVERDUE" -> ld.followupDate.isNotEmpty() && ld.followupDate < todayIso
                "HOT" -> ld.priority.equals("Hot", true) || ld.status.contains("Hot", true)
                "NEW" -> ld.status.contains("New", true)
                "CALL_DONE" -> !ld.status.contains("New", true)
                "NOT_INTERESTED" -> ld.status.contains("Not Interested", true) || ld.status.contains("Lost", true)
                "VISITS" -> ld.status.contains("Visit", true)
                else -> true
            }
            val qOk = q.isEmpty() || ld.clientName.lowercase().contains(q) || ld.maskedPhone.lowercase().contains(q) || ld.projectName.lowercase().contains(q)
            catOk && qOk
        }

        if (filtered.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No leads found in this filter."
                setTextColor(0xFF64748B.toInt())
                setPadding(24, 48, 24, 48)
                gravity = android.view.Gravity.CENTER
            }
            layoutLeadsContainer.addView(emptyTv)
            return
        }

        for (ld in filtered) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(38, 34, 38, 34)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 24)
                layoutParams = lp
                setOnClickListener { openLeadDetail(ld) }
            }

            val topMeta = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val badgeStatus = TextView(this).apply {
                text = ld.status
                setTextColor(0xFF3F6212.toInt())
                setBackgroundResource(R.drawable.bg_bento_lime)
                setPadding(22, 6, 22, 6)
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val idMeta = TextView(this).apply {
                text = "#LEAD-${ld.id} • ${ld.source}"
                setTextColor(0xFF64748B.toInt())
                textSize = 10f
                gravity = android.view.Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            topMeta.addView(badgeStatus)
            topMeta.addView(idMeta)
            card.addView(topMeta)

            val midRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 22, 0, 18)
            }
            val sqAvatar = TextView(this).apply {
                text = ld.clientName.take(2).uppercase()
                setTextColor(0xFF7C2D12.toInt())
                setBackgroundResource(R.drawable.bg_bento_peach)
                gravity = android.view.Gravity.CENTER
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(112, 112)
            }
            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val titleTv = TextView(this).apply {
                text = ld.clientName
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val subTv = TextView(this).apply {
                text = "${ld.projectName} • ${ld.bhk} • ${ld.budget}"
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
            }
            infoCol.addView(titleTv)
            infoCol.addView(subTv)

            val prioBadge = TextView(this).apply {
                text = "☀ ${ld.priority}"
                setTextColor(0xFF9A3412.toInt())
                setBackgroundResource(R.drawable.bg_bento_peach)
                setPadding(20, 8, 20, 8)
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            midRow.addView(sqAvatar)
            midRow.addView(infoCol)
            midRow.addView(prioBadge)
            card.addView(midRow)

            if (ld.followupDate.isNotEmpty()) {
                val strip = TextView(this).apply {
                    text = "🕒  Follow-up ${ld.followupDate} ${ld.followupTime}"
                    setTextColor(0xFF111834.toInt())
                    setBackgroundColor(0xFFF1F5F9)
                    setPadding(24, 14, 24, 14)
                    textSize = 11f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                card.addView(strip)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 22, 0, 0)
            }
            val btnCall = Button(this).apply {
                text = "📞  Call ••${ld.maskedPhone.takeLast(3)}"
                isAllCaps = false
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundResource(R.drawable.bg_pill_navy)
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(16, 24, 16, 24)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 12, 0) }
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
                setBackgroundResource(R.drawable.bg_pill_mint)
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(16, 24, 16, 24)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(12, 0, 0, 0) }
                setOnClickListener {
                    val it = Intent(this@DashboardActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", ld.id)
                    it.putExtra("client_name", ld.clientName)
                    startActivity(it)
                }
            }
            btnRow.addView(btnCall)
            btnRow.addView(btnWa)
            card.addView(btnRow)
            layoutLeadsContainer.addView(card)
        }
    }

    private fun openLeadDetail(ld: LeadItem) {
        val it = Intent(this, LeadDetailActivity::class.java)
        it.putExtra("lead_id", ld.id)
        it.putExtra("client_name", ld.clientName)
        it.putExtra("masked_phone", ld.maskedPhone)
        it.putExtra("project_name", ld.projectName)
        it.putExtra("bhk", ld.bhk)
        it.putExtra("budget", ld.budget)
        it.putExtra("priority", ld.priority)
        it.putExtra("followup_date", ld.followupDate)
        it.putExtra("followup_time", ld.followupTime)
        it.putExtra("site_visit_date", ld.siteVisitDate)
        it.putExtra("status", ld.status)
        it.putExtra("source", ld.source)
        it.putExtra("employees_json", empListJson.toString())
        startActivity(it)
    }

    private fun showAddLeadDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val etName = EditText(this).apply { hint = "Client Full Name" }
        val etPhone = EditText(this).apply { hint = "10-digit Mobile Number" }
        val etProj = EditText(this).apply { hint = "Project (e.g. Upper Kharadi 2 BHK)" }
        box.addView(etName)
        box.addView(etPhone)
        box.addView(etProj)

        AlertDialog.Builder(this)
            .setTitle("Add New Lead")
            .setView(box)
            .setPositiveButton("Save & Assign") { _, _ ->
                thread {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "add_lead")
                        put("client_name", etName.text.toString().trim())
                        put("phone", etPhone.text.toString().trim())
                        put("project_name", etProj.text.toString().trim())
                        put("assigned_to", if (isAdmin) 0 else empId)
                    }
                    ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread { loadDashboardData() }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}