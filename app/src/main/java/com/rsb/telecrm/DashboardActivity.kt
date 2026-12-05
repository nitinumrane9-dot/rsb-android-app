package com.rsb.telecrm

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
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
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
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
import java.io.ByteArrayOutputStream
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

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var scrollMainDash: ScrollView
    private lateinit var layoutLeadsContainer: LinearLayout
    private lateinit var layoutAdminRadarRows: LinearLayout
    private lateinit var tvLeadsSectionTitle: TextView
    private lateinit var sectionLeadsList: LinearLayout

    private val pickAvatarLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && empId > 0) {
            uploadSelectedEmployeePhoto(uri)
        }
    }

    private val liveHandler = Handler(Looper.getMainLooper())
    private val liveSyncRunnable = object : Runnable {
        override fun run() {
            sendLiveTelemetryAndCheckAlerts()
            liveHandler.postDelayed(this, 12000)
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

        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val eRole = prefs.getString("emp_role", "Presales") ?: "Presales"
        val last4 = vLine.takeLast(4)
        findViewById<TextView>(R.id.tvTopUserName).text = empName
        findViewById<TextView>(R.id.tvTopUserRole).text = "$eRole Executive"
        findViewById<TextView>(R.id.tvTopVirtualExt).text = "🎧 Ext #10${empId.coerceAtLeast(1)} • ••$last4"
        findViewById<TextView>(R.id.tvDrawerUserName).text = empName
        findViewById<TextView>(R.id.tvDrawerUserSub).text = "$eRole • $vLine"

        val parts = empName.trim().split(" ")
        val ini = if (parts.size >= 2) "${parts[0].take(1)}${parts[1].take(1)}".uppercase() else empName.take(2).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = ini

        findViewById<View>(R.id.boxEmpPhoto).setOnClickListener {
            if (empId > 0) {
                Toast.makeText(this, "Select your profile photo...", Toast.LENGTH_SHORT).show()
                pickAvatarLauncher.launch("image/*")
            }
        }

        val photoUrl = prefs.getString("photo_url", "") ?: ""
        if (photoUrl.startsWith("http")) {
            loadAvatarFromUrl(photoUrl)
        }

        drawerLayout = findViewById(R.id.drawerLayoutRoot)
        swipeRefresh = findViewById(R.id.swipeRefreshDash)
        scrollMainDash = findViewById(R.id.scrollMainDash)
        layoutLeadsContainer = findViewById(R.id.layoutLeadsContainer)
        layoutAdminRadarRows = findViewById(R.id.layoutAdminRadarRows)
        tvLeadsSectionTitle = findViewById(R.id.tvLeadsSectionTitle)
        sectionLeadsList = findViewById(R.id.sectionLeadsList)

        if (isAdmin) {
            findViewById<View>(R.id.topBarPresales).visibility = View.GONE
            findViewById<View>(R.id.topBarAdmin).visibility = View.VISIBLE
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
        }

        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        val doLogout = View.OnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            AlertDialog.Builder(this)
                .setTitle("Logout RSB Tele-CRM?")
                .setPositiveButton("Logout") { _, _ ->
                    prefs.edit().clear().apply()
                    startActivity(Intent(this, LoginActivity::class.java))
                    finish()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        findViewById<View>(R.id.btnTopMenu).setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        findViewById<View>(R.id.btnAdminDrawerMenu).setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }

        findViewById<View>(R.id.drawerItemHome).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            if (isAdmin) {
                findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
            } else {
                findViewById<View>(R.id.sectionPresalesHome).visibility = View.VISIBLE
            }
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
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
            if (empId > 0) pickAvatarLauncher.launch("image/*")
        }
        findViewById<View>(R.id.drawerItemLogout).setOnClickListener(doLogout)

        findViewById<View>(R.id.btnTopLogout).setOnClickListener { startActivity(Intent(this, NotificationsActivity::class.java)) }
        findViewById<View>(R.id.btnAdminBellLogout).setOnClickListener { startActivity(Intent(this, NotificationsActivity::class.java)) }

        findViewById<View>(R.id.btnAddLeadCircle).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnTopSearchCircle).setOnClickListener {
            val etSearch = findViewById<EditText>(R.id.etSearchLeads)
            scrollMainDash.post {
                scrollMainDash.smoothScrollTo(0, sectionLeadsList.top)
                etSearch.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT)
            }
        }

        findViewById<View>(R.id.btnAdminFormRouting).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=meta_form_routing")))
        }
        findViewById<View>(R.id.btnAdminTeamHub).setOnClickListener {
            startActivity(Intent(this, StaffDirectoryActivity::class.java))
        }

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
        findViewById<View>(R.id.btnShowAllLeadsFilter).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
        }

        findViewById<EditText>(R.id.etSearchLeads).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderLeadsList() }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<LinearLayout>(R.id.navPreHome).setOnClickListener {
            if (isAdmin) {
                findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
                findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            } else {
                findViewById<View>(R.id.sectionPresalesHome).visibility = View.VISIBLE
            }
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
        }
        findViewById<LinearLayout>(R.id.navPreLeads).setOnClickListener {
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<LinearLayout>(R.id.navPreCall).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<LinearLayout>(R.id.navPreVisits).setOnClickListener {
            activeCategoryFilter = "VISITS"
            tvLeadsSectionTitle.text = "Site Visits"
            renderLeadsList()
            scrollMainDash.post { scrollMainDash.smoothScrollTo(0, sectionLeadsList.top) }
        }
        findViewById<LinearLayout>(R.id.navPreWhatsApp).setOnClickListener {
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }

        requestPermissionsIfNeeded()
        loadDashboardData()
        liveHandler.post(liveSyncRunnable)
    }

    override fun onDestroy() {
        liveHandler.removeCallbacks(liveSyncRunnable)
        super.onDestroy()
    }

    private fun loadAvatarFromUrl(urlStr: String) {
        val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
        val tvIni = findViewById<TextView>(R.id.tvEmpInitials)
        thread {
            try {
                val sep = if (urlStr.contains("?")) "&" else "?"
                val bmp = BitmapFactory.decodeStream(URL("$urlStr${sep}t=${System.currentTimeMillis()}").openStream())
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

    private fun uploadSelectedEmployeePhoto(uri: Uri) {
        thread {
            try {
                val bmp = MediaStore.Images.Media.getBitmap(contentResolver, uri)
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                val imgBytes = baos.toByteArray()

                val boundary = "----RSBBoundary${System.currentTimeMillis()}"
                val conn = (URL("${ApiClient.CRM_API}?action=upload_emp_photo").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                }
                DataOutputStream(conn.outputStream).use { dos ->
                    dos.writeBytes("--$boundary\r\n")
                    dos.writeBytes("Content-Disposition: form-data; name=\"emp_id\"\r\n\r\n$empId\r\n")
                    dos.writeBytes("--$boundary\r\n")
                    dos.writeBytes("Content-Disposition: form-data; name=\"photo\"; filename=\"avatar.jpg\"\r\n")
                    dos.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                    dos.write(imgBytes)
                    dos.writeBytes("\r\n--$boundary--\r\n")
                }
                val respStr = conn.inputStream.bufferedReader().use { it.readText() }
                val res = JSONObject(respStr)
                val newUrl = res.optString("photo_url", "")
                if (newUrl.startsWith("http")) {
                    getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", newUrl).apply()
                    loadAvatarFromUrl(newUrl)
                    runOnUiThread { Toast.makeText(this, "Profile photo updated!", Toast.LENGTH_SHORT).show() }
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
                var bestLoc: Location? = null
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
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
                        val pi = PendingIntent.getActivity(this, 7000 + tid, Intent(this, TeamHubActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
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
                    val validCnt = stats.optInt("valid_leads", 0).toString()
                    findViewById<TextView>(R.id.tvMyTotalLeads).text = validCnt
                    findViewById<TextView>(R.id.tvAdminTotalValid).text = validCnt
                    findViewById<TextView>(R.id.tvDueToday).text = stats.optInt("due_today", 0).toString()
                    findViewById<TextView>(R.id.tvOverdue).text = stats.optInt("overdue", 0).toString()
                    findViewById<TextView>(R.id.tvTodayHotCount).text = stats.optInt("today_hot", 0).toString()
                    findViewById<TextView>(R.id.tvTodayNewCount).text = stats.optInt("today_new", 0).toString()
                    findViewById<TextView>(R.id.tvTodayCallDoneCount).text = stats.optInt("today_call_done", 0).toString()
                    findViewById<TextView>(R.id.tvNotInterestedCount).text = stats.optInt("not_interested", 0).toString()
                }

                val freshPhoto = res.optString("emp_photo", "")
                if (freshPhoto.startsWith("http")) {
                    getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).edit().putString("photo_url", freshPhoto).apply()
                    loadAvatarFromUrl(freshPhoto)
                }

                empListJson = res.optJSONArray("employees") ?: JSONArray()
                renderAdminRadar()

                allLeads.clear()
                val lArr = res.optJSONArray("leads") ?: JSONArray()
                for (i in 0 until lArr.length()) {
                    val o = lArr.getJSONObject(i)
                    allLeads.add(
                        LeadItem(
                            id = o.optInt("id"),
                            clientName = o.optString("client_name"),
                            maskedPhone = o.optString("masked_phone"),
                            projectName = o.optString("project_name"),
                            bhk = o.optString("bhk"),
                            budget = o.optString("budget"),
                            priority = o.optString("priority"),
                            followupDate = o.optString("followup_date"),
                            followupTime = o.optString("followup_time"),
                            siteVisitDate = o.optString("site_visit_date"),
                            status = o.optString("status"),
                            source = o.optString("source"),
                            lastRemark = o.optString("last_remark"),
                            ownerName = o.optString("owner_name")
                        )
                    )
                }

                val firstLead = allLeads.firstOrNull()
                if (firstLead != null) {
                    findViewById<TextView>(R.id.tvNextFollowupSub).text = "Next follow-up • ${firstLead.followupTime.ifEmpty { "Today" }}"
                    findViewById<TextView>(R.id.tvNextFollowupMain).text = "${firstLead.clientName} • ${firstLead.projectName}"
                    findViewById<View>(R.id.btnNextFollowupCall).setOnClickListener {
                        val it = Intent(this, SoftphoneActivity::class.java)
                        it.putExtra("lead_id", firstLead.id)
                        it.putExtra("client_name", firstLead.clientName)
                        it.putExtra("masked_phone", firstLead.maskedPhone)
                        it.putExtra("project_name", firstLead.projectName)
                        startActivity(it)
                    }
                }
                renderLeadsList()
            }
        }
    }

    private fun renderAdminRadar() {
        layoutAdminRadarRows.removeAllViews()
        for (i in 0 until empListJson.length()) {
            val e = empListJson.getJSONObject(i)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(30, 24, 30, 24)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 18)
                layoutParams = lp
            }

            val picUrl = e.optString("emp_photo", "")
            val eNameStr = e.optString("emp_name", "Staff")
            val avIv = ImageView(this).apply {
                val alp = LinearLayout.LayoutParams(108, 108)
                alp.setMargins(0, 0, 24, 0)
                layoutParams = alp
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundResource(R.drawable.bg_bento_sky)
            }
            if (picUrl.startsWith("http")) {
                thread {
                    try {
                        val bmp = BitmapFactory.decodeStream(URL("$picUrl?t=${System.currentTimeMillis()}").openStream())
                        if (bmp != null) runOnUiThread { avIv.setImageBitmap(bmp) }
                    } catch (_: Exception) {}
                }
            }
            card.addView(avIv)

            val online = e.optBoolean("is_online", false)
            val gpsOn = e.optInt("gps_enabled", 0) == 1
            val bat = e.optInt("battery_pct", -1)
            val batStr = if (bat >= 0) "$bat%" else "N/A"
            val didRaw = e.optString("smartflo_did_number", "")
            val didDisp = if (didRaw.length >= 10) "+91 ${didRaw.takeLast(10)}" else "Not Set"

            val tv = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = "$eNameStr (${e.optString("emp_role")}) • ${if (online) "In office / Online" else "Offline"}\n" +
                    "Virtual Line: $didDisp | Valid Leads: ${e.optInt("lead_count")}\n" +
                    "◎ ${if (gpsOn) "GPS on" else "GPS off"}  •  📶 ${e.optString("network_status")}  •  🔋 $batStr"
                setTextColor(0xFF111834.toInt())
                textSize = 12f
            }
            card.addView(tv)
            layoutAdminRadarRows.addView(card)
        }
    }

    private fun renderLeadsList() {
        val q = findViewById<EditText>(R.id.etSearchLeads).text.toString().trim().lowercase()
        layoutLeadsContainer.removeAllViews()

        val filtered = allLeads.filter { ld ->
            val catOk = when (activeCategoryFilter) {
                "HOT" -> ld.priority.equals("Hot", true) || ld.status.contains("Hot", true)
                "NEW" -> ld.status.contains("New", true)
                "CALL_DONE" -> !ld.status.contains("New", true) && !ld.status.contains("Not Interested", true)
                "NOT_INTERESTED" -> ld.status.contains("Not Interested", true) || ld.status.contains("Lost", true)
                "VISITS" -> ld.status.contains("Visit", true)
                else -> true
            }
            val searchOk = q.isEmpty() || ld.clientName.lowercase().contains(q) || ld.projectName.lowercase().contains(q) || ld.maskedPhone.contains(q)
            catOk && searchOk
        }

        if (filtered.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No leads found in this section."
                setTextColor(0xFF64748B.toInt())
                setPadding(24, 36, 24, 36)
            }
            layoutLeadsContainer.addView(emptyTv)
            return
        }

        val avatarBgs = intArrayOf(
            R.drawable.bg_bento_peach,
            R.drawable.bg_bento_sky,
            R.drawable.bg_bento_lavender,
            R.drawable.bg_bento_mint
        )

        for ((idx, ld) in filtered.take(80).withIndex()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(34, 28, 34, 28)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 20)
                layoutParams = lp
                setOnClickListener {
                    val it = Intent(this@DashboardActivity, LeadDetailActivity::class.java)
                    it.putExtra("lead_id", ld.id)
                    it.putExtra("client_name", ld.clientName)
                    it.putExtra("masked_phone", ld.maskedPhone)
                    it.putExtra("project_name", ld.projectName)
                    it.putExtra("followup_date", ld.followupDate)
                    it.putExtra("followup_time", ld.followupTime)
                    it.putExtra("site_visit_date", ld.siteVisitDate)
                    it.putExtra("client_budget", ld.budget)
                    it.putExtra("preferred_bhk", ld.bhk)
                    it.putExtra("employees_json", empListJson.toString())
                    startActivity(it)
                }
            }

            val badgeRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val statusChip = TextView(this).apply {
                text = ld.status
                setTextColor(0xFF365314.toInt())
                setBackgroundResource(R.drawable.bg_bento_lime)
                setPadding(22, 7, 22, 7)
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val metaIdTv = TextView(this).apply {
                text = "#LEAD-${ld.id} • ${ld.source}"
                setTextColor(0xFF64748B.toInt())
                textSize = 10f
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            badgeRow.addView(statusChip)
            badgeRow.addView(metaIdTv)
            card.addView(badgeRow)

            val midRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 20, 0, 16)
            }
            val cParts = ld.clientName.trim().split(" ")
            val cIni = if (cParts.size >= 2) "${cParts[0].take(1)}${cParts[1].take(1)}".uppercase() else ld.clientName.take(2).uppercase()
            val iniBox = TextView(this).apply {
                text = cIni
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(avatarBgs[idx % avatarBgs.size])
                val ilp = LinearLayout.LayoutParams(104, 104)
                ilp.setMargins(0, 0, 24, 0)
                layoutParams = ilp
            }
            val titleCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvTitle = TextView(this).apply {
                text = ld.clientName
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(this).apply {
                text = "${ld.projectName} • ${ld.bhk} • ${ld.budget}"
                setTextColor(0xFF475569.toInt())
                textSize = 12f
            }
            titleCol.addView(tvTitle)
            titleCol.addView(tvSub)

            val prioChip = TextView(this).apply {
                text = "☀ ${ld.priority}"
                setTextColor(0xFF9A3412.toInt())
                setBackgroundResource(R.drawable.bg_bento_peach)
                setPadding(20, 7, 20, 7)
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            midRow.addView(iniBox)
            midRow.addView(titleCol)
            midRow.addView(prioChip)
            card.addView(midRow)

            val strip = TextView(this).apply {
                text = "🕒  Follow-up ${ld.followupDate} ${ld.followupTime}"
                setTextColor(0xFF111834.toInt())
                setBackgroundResource(R.drawable.bg_pill_soft)
                setPadding(26, 14, 26, 14)
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                val slp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                slp.setMargins(0, 0, 0, 18)
                layoutParams = slp
            }
            card.addView(strip)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val last3 = ld.maskedPhone.takeLast(3)
            val btnCall = TextView(this).apply {
                text = "📞  Call ••$last3"
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundResource(R.drawable.bg_pill_navy)
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                val blp = LinearLayout.LayoutParams(0, 96, 1f)
                blp.setMargins(0, 0, 12, 0)
                layoutParams = blp
                setOnClickListener {
                    val it = Intent(this@DashboardActivity, SoftphoneActivity::class.java)
                    it.putExtra("lead_id", ld.id)
                    it.putExtra("client_name", ld.clientName)
                    it.putExtra("masked_phone", ld.maskedPhone)
                    it.putExtra("project_name", ld.projectName)
                    startActivity(it)
                }
            }
            val btnWa = TextView(this).apply {
                text = "💬  WhatsApp"
                setTextColor(0xFF065F46.toInt())
                setBackgroundResource(R.drawable.bg_pill_mint)
                gravity = Gravity.CENTER
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                val wlp = LinearLayout.LayoutParams(0, 96, 1f)
                wlp.setMargins(12, 0, 0, 0)
                layoutParams = wlp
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

    private fun showAddLeadDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 24, 44, 12)
        }
        val etName = EditText(this).apply { hint = "Client Full Name" }
        val etPhone = EditText(this).apply { hint = "10-Digit Mobile Number" }
        val etProj = EditText(this).apply { hint = "Project Name (e.g. Upper Kharadi 2 BHK)" }
        box.addView(etName)
        box.addView(etPhone)
        box.addView(etProj)

        AlertDialog.Builder(this)
            .setTitle("+ Add New Lead")
            .setView(box)
            .setPositiveButton("Save Lead") { _, _ ->
                thread {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "add_lead")
                        put("client_name", etName.text.toString().trim())
                        put("phone", etPhone.text.toString().trim())
                        put("project_name", etProj.text.toString().trim())
                        put("assigned_to", empId)
                    }
                    val res = ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Lead Saved!"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}