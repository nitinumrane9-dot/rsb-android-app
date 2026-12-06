package com.rsb.telecrm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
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
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class DashboardActivity : AppCompatActivity() {

    private var allLeads = JSONArray()
    private var allEmployees = JSONArray()
    private var activeFilter = "ALL"
    private var isAdmin = false
    private var empId = 0
    private var officeLat = 18.5569678
    private var officeLng = 73.9548516
    private var officeRad = 100
    private val alertHandler = Handler(Looper.getMainLooper())
    private var lastAlertId = 0

    private val alertPollRunnable = object : Runnable {
        override fun run() {
            pollRealtimeAlerts()
            if (!isAdmin && empId > 0) sendDirectTelemetry()
            alertHandler.postDelayed(this, 10000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        val empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"
        val empRole = prefs.getString("emp_role", "Presales") ?: "Presales"
        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val photoUrl = prefs.getString("photo_url", "") ?: ""

        findViewById<TextView>(R.id.tvEmpName).text = empName
        findViewById<TextView>(R.id.tvEmpRoleLine).text = empRole
        findViewById<TextView>(R.id.tvEmpCompanyLine).text = "🎧 $vLine • RSB Real Estate"
        val parts = empName.trim().split(" ")
        val initStr = ((parts.getOrNull(0)?.take(1) ?: "R") + (parts.getOrNull(1)?.take(1) ?: "S")).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = initStr
        if (photoUrl.isNotEmpty()) loadProfileImage(photoUrl)

        requestRuntimePermissions()
        startLocationServiceSafely()

        val drawer = findViewById<DrawerLayout>(R.id.drawerLayout)
        findViewById<TextView>(R.id.btnOpenMenu).setOnClickListener { drawer.openDrawer(GravityCompat.START) }
        findViewById<TextView>(R.id.btnTopBell).setOnClickListener { startActivity(Intent(this, NotificationsActivity::class.java)) }
        findViewById<TextView>(R.id.btnTopSearch).setOnClickListener {
            findViewById<ScrollView>(R.id.mainScroll).smoothScrollTo(0, 700)
            findViewById<EditText>(R.id.etSearchLeads).requestFocus()
        }

        if (isAdmin) {
            findViewById<LinearLayout>(R.id.cardAdminNavyHero).visibility = View.VISIBLE
            findViewById<LinearLayout>(R.id.cardAdminLiveMap).visibility = View.VISIBLE
            findViewById<LinearLayout>(R.id.cardMyActivity).visibility = View.GONE
            findViewById<TextView>(R.id.lblBento1).text = "Today's follow-ups ↗"
            findViewById<TextView>(R.id.lblBento2).text = "Staff online ↗"
            findViewById<TextView>(R.id.lblBento3).text = "Overdue calls ↗"
            findViewById<TextView>(R.id.lblBento4).text = "Live projects ↗"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Team Status (Live GPS • Battery • Network)"
            findViewById<TextView>(R.id.tvEmpLiveBadge).text = "● Admin Live Radar Active"
            val wvMini = findViewById<WebView>(R.id.wvAdminMiniMap)
            wvMini.settings.javaScriptEnabled = true
            findViewById<TextView>(R.id.btnExpandLiveMap).setOnClickListener {
                startActivity(Intent(this, LiveMapActivity::class.java))
            }
            findViewById<TextView>(R.id.btnAdminOpenRadar).setOnClickListener {
                startActivity(Intent(this, LiveMapActivity::class.java))
            }
        }

        buildSideMenu(drawer)

        findViewById<LinearLayout>(R.id.cardHotLeads).setOnClickListener {
            activeFilter = if (isAdmin) "FOLLOWUP" else "HOT"
            findViewById<TextView>(R.id.tvSectionHeading).text = if (isAdmin) "Today's Follow-ups" else "Todays Hot Leads"
            renderDynamicCards()
        }
        findViewById<LinearLayout>(R.id.cardNewLeads).setOnClickListener {
            if (isAdmin) {
                startActivity(Intent(this, LiveMapActivity::class.java))
            } else {
                activeFilter = "NEW"
                findViewById<TextView>(R.id.tvSectionHeading).text = "Todays New Leads"
                renderDynamicCards()
            }
        }
        findViewById<LinearLayout>(R.id.cardCallDone).setOnClickListener {
            activeFilter = "DONE"
            findViewById<TextView>(R.id.tvSectionHeading).text = if (isAdmin) "Overdue / Pending Calls" else "Todays Call Done"
            renderDynamicCards()
        }
        findViewById<LinearLayout>(R.id.cardNotInterested).setOnClickListener {
            if (isAdmin) {
                openWebModule("21 Upper Kharadi Projects", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_website&subview=projects")
            } else {
                activeFilter = "NOT_INT"
                findViewById<TextView>(R.id.tvSectionHeading).text = "Not Interested Leads"
                renderDynamicCards()
            }
        }
        findViewById<LinearLayout>(R.id.cardTodaysFollowup).setOnClickListener {
            activeFilter = "FOLLOWUP"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Follow-up Schedule"
            renderDynamicCards()
        }
        findViewById<LinearLayout>(R.id.boxDueToday).setOnClickListener {
            activeFilter = "FOLLOWUP"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Follow-up Schedule"
            renderDynamicCards()
        }
        findViewById<TextView>(R.id.btnShowAllLeads).setOnClickListener {
            activeFilter = "ALL"
            findViewById<TextView>(R.id.tvSectionHeading).text = if (isAdmin) "All Property Leads" else "My Leads"
            renderDynamicCards()
        }

        findViewById<EditText>(R.id.etSearchLeads).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderDynamicCards() }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<TextView>(R.id.navHome).setOnClickListener {
            activeFilter = "ALL"
            findViewById<TextView>(R.id.tvSectionHeading).text = if (isAdmin) "Team Status (Live GPS • Battery • Network)" else "My Leads"
            renderDynamicCards()
        }
        findViewById<TextView>(R.id.navTeam).setOnClickListener { startActivity(Intent(this, TeamHubActivity::class.java)) }
        findViewById<TextView>(R.id.navCalls).setOnClickListener { startActivity(Intent(this, CallHistoryActivity::class.java)) }
        findViewById<TextView>(R.id.navRadarOrVisits).setOnClickListener {
            if (isAdmin) startActivity(Intent(this, LiveMapActivity::class.java))
            else startActivity(Intent(this, NotificationsActivity::class.java))
        }
        findViewById<TextView>(R.id.navWhatsApp).setOnClickListener { startActivity(Intent(this, WhatsAppListActivity::class.java)) }

        val swipe = findViewById<SwipeRefreshLayout>(R.id.swipeRefresh)
        swipe.setOnRefreshListener { loadDashboardData() }

        loadDashboardData()
        alertHandler.post(alertPollRunnable)
    }

    private fun startLocationServiceSafely() {
        if (isAdmin || empId <= 0) return
        val hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        try {
            val svc = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        } catch (_: Exception) {}
    }

    private fun sendDirectTelemetry() {
        val hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gpsOn = try {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }

        var lat = 0.0
        var lng = 0.0
        if (gpsOn && (hasFine || hasCoarse)) {
            try {
                val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (loc != null) {
                    lat = loc.latitude
                    lng = loc.longitude
                }
            } catch (_: Exception) {}
        }

        val batIntent = try { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) { null }
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netStatus = try {
            val nw = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(nw)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Online"
            }
        } catch (_: Exception) { "Online" }

        Thread {
            ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "ping")
                put("emp_id", empId)
                put("gps_enabled", if (gpsOn) 1 else 0)
                put("battery_pct", batPct)
                put("network_status", netStatus)
                if (gpsOn && lat != 0.0) {
                    put("lat", lat)
                    put("lng", lng)
                }
            })
        }.start()
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CALL_PHONE
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = perms.filter { ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
        } else {
            askBatteryWhitelistAndBackgroundLoc()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            startLocationServiceSafely()
            askBatteryWhitelistAndBackgroundLoc()
        }
    }

    private fun askBatteryWhitelistAndBackgroundLoc() {
        if (isAdmin) return
        if (Build.VERSION.SDK_INT >= 29 &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            try {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 1002)
            } catch (_: Exception) {}
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    })
                }
            } catch (_: Exception) {}
        }
    }

    private fun pollRealtimeAlerts() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "check_alerts")
                put("emp_id", empId)
                put("is_admin", isAdmin)
            })
            val arr = res.optJSONArray("notifications") ?: return@Thread
            if (arr.length() > 0) {
                val top = arr.getJSONObject(0)
                val sig = (top.optString("title") + top.optString("subtitle") + top.optString("time_ist")).hashCode()
                if (lastAlertId != 0 && sig != lastAlertId) {
                    runOnUiThread {
                        fireSystemNotification(top.optString("title", "RSB Alert"), top.optString("subtitle", "New update"))
                    }
                }
                lastAlertId = sig
            }
        }.start()
    }

    private fun fireSystemNotification(title: String, body: String) {
        val chId = "rsb_instant_alerts"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(chId, "RSB Real-Time Alerts", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, NotificationsActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, chId)
            .setSmallIcon(R.drawable.ic_rsb_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify((System.currentTimeMillis() % 10000).toInt(), notif)
    }

    private fun loadProfileImage(urlStr: String) {
        Thread {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val bmp = BitmapFactory.decodeStream(conn.inputStream)
                if (bmp != null) {
                    runOnUiThread {
                        findViewById<ImageView>(R.id.ivEmpAvatar).apply {
                            setImageBitmap(bmp)
                            visibility = View.VISIBLE
                        }
                        findViewById<TextView>(R.id.tvEmpInitials).visibility = View.GONE
                    }
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun openWebModule(title: String, url: String) {
        startActivity(Intent(this, WebAdminModuleActivity::class.java).apply {
            putExtra("title", title)
            putExtra("url", url)
        })
    }

    private fun buildSideMenu(drawer: DrawerLayout) {
        val box = findViewById<LinearLayout>(R.id.llDrawerMenuItems)
        box.removeAllViews()

        val items: List<Pair<String, () -> Unit>> = if (isAdmin) {
            listOf(
                "📊 Dashboard & Overview" to { drawer.closeDrawers() },
                "📍 Live Employee GPS Radar" to { drawer.closeDrawers(); startActivity(Intent(this, LiveMapActivity::class.java)) },
                "📘 Meta / FB Lead Ads" to { drawer.closeDrawers(); openWebModule("Meta / FB Lead Ads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=meta_ads") },
                "📈 Ads Manager Report" to { drawer.closeDrawers(); openWebModule("Ads Manager Report", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ads_manager_report") },
                "👥 Manage Employees" to { drawer.closeDrawers(); openWebModule("Manage Employees", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=employees") },
                "🎧 Manage Leads" to { drawer.closeDrawers(); openWebModule("Manage Leads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=crm_leads") },
                "🌐 Manage Landing Pages" to { drawer.closeDrawers(); openWebModule("Manage Landing Pages", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=landing_pages") },
                "🏦 Home Loan Leads" to { drawer.closeDrawers(); openWebModule("Home Loan Leads", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=home_loans") },
                "🏢 Department Management" to { drawer.closeDrawers(); openWebModule("Department Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=departments") },
                "🪪 Designation Management" to { drawer.closeDrawers(); openWebModule("Designation Management", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=designations") },
                "🌳 Employee Hierarchy" to { drawer.closeDrawers(); openWebModule("Employee Hierarchy", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees&subview=hierarchy") },
                "📅 Site Visit Calendar" to { drawer.closeDrawers(); openWebModule("Site Visit Calendar", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=site_visits") },
                "🏗️ Manage Website & Projects" to { drawer.closeDrawers(); openWebModule("Manage Website & Projects", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_website") },
                "🔐 My Account & Login Activity" to { drawer.closeDrawers(); openWebModule("My Account & Login Activity", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=login_activity") },
                "🏆 Top Closers & Reports" to { drawer.closeDrawers(); openWebModule("Top Closers & Reports", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=reports") },
                "🚨 Flagged Calls (Abuse / No Leak)" to { drawer.closeDrawers(); openWebModule("Flagged Calls", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=flagged_calls") },
                "🤖 AI Recorded Call Audit" to { drawer.closeDrawers(); openWebModule("AI Recorded Call Audit", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ai_call_audit") },
                "🎙️ All Call Recordings" to { drawer.closeDrawers(); startActivity(Intent(this, CallHistoryActivity::class.java)) },
                "💬 Team Group & Staff Chat" to { drawer.closeDrawers(); startActivity(Intent(this, TeamHubActivity::class.java)) },
                "🚪 Logout" to { logoutNow() }
            )
        } else {
            listOf(
                "🏠 Home Dashboard" to { drawer.closeDrawers() },
                "📋 My Leads" to { drawer.closeDrawers(); activeFilter = "ALL"; renderDynamicCards() },
                "📅 Todays Followup" to { drawer.closeDrawers(); activeFilter = "FOLLOWUP"; renderDynamicCards() },
                "📞 Cloud Call History" to { drawer.closeDrawers(); startActivity(Intent(this, CallHistoryActivity::class.java)) },
                "💬 WhatsApp Client Chats" to { drawer.closeDrawers(); startActivity(Intent(this, WhatsAppListActivity::class.java)) },
                "👥 Team Group & Staff Chat" to { drawer.closeDrawers(); startActivity(Intent(this, TeamHubActivity::class.java)) },
                "🔔 Notifications & Alerts" to { drawer.closeDrawers(); startActivity(Intent(this, NotificationsActivity::class.java)) },
                "🚪 Logout" to { logoutNow() }
            )
        }

        for ((label, action) in items) {
            val tv = TextView(this).apply {
                text = label
                setTextColor(if (label.contains("Logout")) Color.parseColor("#FCA5A5") else Color.WHITE)
                textSize = 13.5f
                setPadding(24, 24, 24, 24)
                setOnClickListener { action() }
            }
            box.addView(tv)
        }
    }

    private fun logoutNow() {
        getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE).edit().clear().apply()
        stopService(Intent(this, LocationTrackingService::class.java))
        Thread {
            if (!isAdmin && empId > 0) {
                ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                    put("sub", "logout")
                    put("emp_id", empId)
                })
            }
            runOnUiThread {
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
        }.start()
    }

    private fun loadDashboardData() {
        val swipe = findViewById<SwipeRefreshLayout>(R.id.swipeRefresh)
        swipe.isRefreshing = true
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "dashboard")
                put("emp_id", empId)
                put("is_admin", isAdmin)
            })
            runOnUiThread {
                swipe.isRefreshing = false
                if (res.optString("status") == "success") {
                    val geo = res.optJSONObject("office_geo")
                    if (geo != null) {
                        officeLat = geo.optDouble("lat", 18.5569678)
                        officeLng = geo.optDouble("lng", 73.9548516)
                        officeRad = geo.optInt("radius", 100)
                    }

                    val freshPhoto = res.optString("emp_photo", "")
                    if (freshPhoto.isNotEmpty()) loadProfileImage(freshPhoto)

                    if (!isAdmin) {
                        val zoneTxt = res.optString("emp_zone", "Acquiring GPS...")
                        val badge = findViewById<TextView>(R.id.tvEmpLiveBadge)
                        badge.text = "● $zoneTxt"
                        if (zoneTxt.contains("Out of Office", true)) {
                            badge.setBackgroundColor(Color.parseColor("#FEF3C7"))
                            badge.setTextColor(Color.parseColor("#B45309"))
                        } else {
                            badge.setBackgroundColor(Color.parseColor("#DCFCE7"))
                            badge.setTextColor(Color.parseColor("#15803D"))
                        }
                    }

                    val st = res.optJSONObject("stats")
                    if (st != null) {
                        findViewById<TextView>(R.id.tvAdminHeroLeads).text = st.optInt("valid_leads", 0).toString()
                        findViewById<TextView>(R.id.tvStatTotal).text = st.optInt("valid_leads", 0).toString()
                        findViewById<TextView>(R.id.tvStatDueToday).text = st.optInt("due_today", 0).toString()
                        findViewById<TextView>(R.id.tvTodaysFollowupBadge).text = st.optInt("due_today", 0).toString()
                        findViewById<TextView>(R.id.tvStatOverdue).text = st.optInt("overdue", 0).toString()
                        if (isAdmin) {
                            findViewById<TextView>(R.id.tvBentoHot).text = st.optInt("due_today", 0).toString()
                            findViewById<TextView>(R.id.tvBentoDone).text = st.optInt("overdue", 0).toString()
                            findViewById<TextView>(R.id.tvBentoNotInt).text = "21"
                        } else {
                            findViewById<TextView>(R.id.tvBentoHot).text = st.optInt("today_hot", 0).toString()
                            findViewById<TextView>(R.id.tvBentoNew).text = st.optInt("today_new", 0).toString()
                            findViewById<TextView>(R.id.tvBentoDone).text = st.optInt("today_call_done", 0).toString()
                            findViewById<TextView>(R.id.tvBentoNotInt).text = st.optInt("not_interested", 0).toString()
                        }
                    }

                    allLeads = res.optJSONArray("leads") ?: JSONArray()
                    allEmployees = res.optJSONArray("employees") ?: JSONArray()

                    if (isAdmin) {
                        var onCnt = 0
                        for (k in 0 until allEmployees.length()) {
                            if (allEmployees.getJSONObject(k).optBoolean("is_online", false)) onCnt++
                        }
                        findViewById<TextView>(R.id.tvBentoNew).text = "$onCnt/${allEmployees.length()}"
                        renderMiniGoogleMap()
                    }
                    renderDynamicCards()
                }
            }
        }.start()
    }

    private fun renderMiniGoogleMap() {
        val wv = findViewById<WebView>(R.id.wvAdminMiniMap)
        val empJson = allEmployees.toString()
        val html = """
            <!DOCTYPE html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
            <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
            <style>html,body,#map{margin:0;padding:0;width:100%;height:100%;}.leaflet-control-attribution{display:none!important;}</style>
            </head><body><div id="map"></div><script>
            var map = L.map('map', {zoomControl:false, attributionControl:false}).setView([$officeLat, $officeLng], 15);
            L.tileLayer('https://mt1.google.com/vt/lyrs=m&x={x}&y={y}&z={z}', {maxZoom: 20}).addTo(map);
            L.circle([$officeLat, $officeLng], {radius: $officeRad, color: '#16a34a', fillColor: '#22c55e', fillOpacity: 0.2}).addTo(map);
            var emps = $empJson;
            var bounds = [[$officeLat, $officeLng]];
            emps.forEach(function(e){
                if(e.last_lat && e.last_lng && Math.abs(e.last_lat) > 0.1){
                    bounds.push([e.last_lat, e.last_lng]);
                    var color = e.is_online ? '#16a34a' : '#dc2626';
                    var photoHtml = e.emp_photo ? '<img src="'+e.emp_photo+'" style="width:34px;height:34px;border-radius:50%;object-fit:cover;border:2.5px solid '+color+';">' : '<div style="width:34px;height:34px;border-radius:50%;background:'+color+';color:#fff;font-weight:bold;display:flex;align-items:center;justify-content:center;font-size:11px;">'+e.emp_name.substring(0,2)+'</div>';
                    var icon = L.divIcon({html: photoHtml, className: '', iconSize: [36, 36]});
                    L.marker([e.last_lat, e.last_lng], {icon: icon}).addTo(map).bindPopup('<b>'+e.emp_name+'</b><br>'+e.location_zone);
                    if(Array.isArray(e.route_points) && e.route_points.length > 1){
                        L.polyline(e.route_points, {color: '#2563eb', weight: 4}).addTo(map);
                    }
                }
            });
            if(bounds.length > 1) map.fitBounds(bounds, {padding:[25,25]});
            </script></body></html>
        """.trimIndent()
        wv.loadDataWithBaseURL("https://rsb.magnacitypune.com/", html, "text/html", "UTF-8", null)
    }

    private fun renderDynamicCards() {
        val container = findViewById<LinearLayout>(R.id.llDynamicCards)
        container.removeAllViews()
        val q = findViewById<EditText>(R.id.etSearchLeads).text.toString().trim().lowercase()

        if (isAdmin && activeFilter == "ALL") {
            for (i in 0 until allEmployees.length()) {
                val e = allEmployees.getJSONObject(i)
                val name = e.optString("emp_name", "Staff")
                if (q.isNotEmpty() && !name.lowercase().contains(q)) continue
                val on = e.optBoolean("is_online", false)
                val gps = e.optInt("gps_enabled", 0) == 1
                val zone = e.optString("location_zone", "Offline")
                val bat = e.optInt("battery_pct", -1)
                val net = e.optString("network_status", "Offline")
                val seen = e.optString("last_seen_ist", "")

                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.bg_white_card)
                    setPadding(36, 28, 36, 28)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, 0, 18)
                    }
                    setOnClickListener {
                        startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java).apply {
                            putExtra("focus_emp_id", e.optInt("id", 0))
                        })
                    }
                }
                val tv1 = TextView(this).apply {
                    text = "$name (${e.optString("emp_role", "Presales")})  •  ${if (on) "🟢 ONLINE" else "🔴 OFFLINE"}"
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 15f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                val batTxt = if (bat > 0) "🔋 $bat%" else "🔋 N/A"
                val gpsTxt = if (gps) "📍 GPS ON" else "📍 GPS OFF"
                val tv2 = TextView(this).apply {
                    text = "$zone\n$gpsTxt  •  📶 $net  •  $batTxt  •  Seen $seen"
                    setTextColor(if (on) Color.parseColor("#15803D") else Color.parseColor("#DC2626"))
                    textSize = 12f
                    setPadding(0, 8, 0, 0)
                }
                card.addView(tv1)
                card.addView(tv2)
                container.addView(card)
            }
            return
        }

        val todayStr = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        for (i in 0 until allLeads.length()) {
            val l = allLeads.getJSONObject(i)
            val leadId = l.optInt("id", 0)
            val cname = l.optString("client_name", "Buyer")
            val proj = l.optString("project_name", "Upper Kharadi")
            val st = l.optString("status", "New Lead")
            val prio = l.optString("priority", "Hot")
            val fDate = l.optString("followup_date", "")
            val last3 = l.optString("last_3_digits", "000")

            if (activeFilter == "HOT" && !prio.contains("Hot", true)) continue
            if (activeFilter == "NEW" && !st.contains("New", true)) continue
            if (activeFilter == "DONE" && st.contains("New", true)) continue
            if (activeFilter == "NOT_INT" && !st.contains("Not Interested", true)) continue
            if (activeFilter == "FOLLOWUP" && fDate != todayStr) continue

            if (q.isNotEmpty() && !cname.lowercase().contains(q) && !proj.lowercase().contains(q)) continue

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_white_card)
                setPadding(34, 28, 34, 28)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 18)
                }
                setOnClickListener {
                    startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).apply {
                        putExtra("lead_json", l.toString())
                    })
                }
            }

            val topMeta = TextView(this).apply {
                text = "$st   •   #LEAD-$leadId • ${l.optString("source", "Meta ads")}"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            card.addView(topMeta)

            val midRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 16, 0, 16)
            }
            val cParts = cname.trim().split(" ")
            val cInit = ((cParts.getOrNull(0)?.take(1) ?: "B") + (cParts.getOrNull(1)?.take(1) ?: "")).uppercase()
            val avatarBadge = TextView(this).apply {
                text = cInit
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#FDE68A"))
                setTextColor(Color.parseColor("#78350F"))
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(105, 105).apply { setMargins(0, 0, 24, 0) }
            }
            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = cname
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(this).apply {
                text = "$proj • ${l.optString("bhk", "2/3 BHK")} • ${l.optString("budget", "70 Lacs+")}"
                setTextColor(Color.parseColor("#64748B"))
                textSize = 12f
                setPadding(0, 4, 0, 0)
            }
            infoCol.addView(tvName)
            infoCol.addView(tvSub)
            midRow.addView(avatarBadge)
            midRow.addView(infoCol)
            card.addView(midRow)

            val actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val btnDirectCall = TextView(this).apply {
                text = "📞 Call ••$last3"
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#0F172A"))
                setTextColor(Color.WHITE)
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(20, 22, 20, 22)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener {
                    android.widget.Toast.makeText(this@DashboardActivity, "Connecting Official Line...", android.widget.Toast.LENGTH_SHORT).show()
                    Thread {
                        val r = ApiClient.postJson(ApiClient.CALL_URL, JSONObject().apply {
                            put("action", "initiate_virtual_call")
                            put("lead_id", leadId)
                            put("client_name", cname)
                        })
                        runOnUiThread {
                            android.widget.Toast.makeText(this@DashboardActivity, r.optString("message", "Call ringing"), android.widget.Toast.LENGTH_LONG).show()
                        }
                    }.start()
                }
            }
            val btnDirectWa = TextView(this).apply {
                text = "💬 WhatsApp"
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#DCFCE7"))
                setTextColor(Color.parseColor("#166534"))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(20, 22, 20, 22)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java).apply {
                        putExtra("lead_id", leadId)
                        putExtra("client_name", cname)
                    })
                }
            }
            actionRow.addView(btnDirectCall)
            actionRow.addView(btnDirectWa)
            card.addView(actionRow)

            container.addView(card)
        }
    }

    override fun onDestroy() {
        alertHandler.removeCallbacks(alertPollRunnable)
        super.onDestroy()
    }
}