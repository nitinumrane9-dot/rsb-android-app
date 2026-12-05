package com.rsb.telecrm

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONArray
import org.json.JSONObject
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

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var layoutLeadsContainer: LinearLayout
    private lateinit var layoutAdminRadarRows: LinearLayout
    private lateinit var tvLeadsSectionTitle: TextView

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
        val extCode = if (empId > 0) "10$empId" else "100"
        findViewById<TextView>(R.id.tvTopUserName).text = empName
        findViewById<TextView>(R.id.tvTopUserRole).text = "${prefs.getString("emp_role", "Presales")} Executive"
        findViewById<TextView>(R.id.tvTopVirtualExt).text = "🎧 Ext #$extCode • ••${vLine.takeLast(4)}"
        findViewById<TextView>(R.id.tvTodayDate).text = SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(Date())

        val parts = empName.trim().split(" ")
        val ini = if (parts.size >= 2) "${parts[0].take(1)}${parts[1].take(1)}".uppercase() else empName.take(2).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = ini

        val photoUrl = prefs.getString("photo_url", "") ?: ""
        if (photoUrl.startsWith("http")) {
            val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
            val tvIni = findViewById<TextView>(R.id.tvEmpInitials)
            thread {
                try {
                    val bmp = BitmapFactory.decodeStream(URL(photoUrl).openStream())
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

        swipeRefresh = findViewById(R.id.swipeRefreshDash)
        layoutLeadsContainer = findViewById(R.id.layoutLeadsContainer)
        layoutAdminRadarRows = findViewById(R.id.layoutAdminRadarRows)
        tvLeadsSectionTitle = findViewById(R.id.tvLeadsSectionTitle)

        if (isAdmin) {
            findViewById<View>(R.id.topBarPresales).visibility = View.GONE
            findViewById<View>(R.id.topBarAdmin).visibility = View.VISIBLE
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
        }

        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        val logoutListener = View.OnClickListener {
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
        findViewById<View>(R.id.btnTopLogout).setOnClickListener(logoutListener)
        findViewById<View>(R.id.btnAdminBellLogout).setOnClickListener(logoutListener)

        findViewById<View>(R.id.btnTopMenu).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnAddLeadCircle).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnTopAddLead).setOnClickListener { showAddLeadDialog() }
        findViewById<View>(R.id.btnTopSearchCircle).setOnClickListener {
            findViewById<EditText>(R.id.etSearchLeads).requestFocus()
        }

        findViewById<View>(R.id.btnAdminFormRouting).setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://rsb.magnacitypune.com/rsb_complete_start_to_end_updater.php?action=meta_form_routing")))
        }
        findViewById<View>(R.id.btnAdminTeamHub).setOnClickListener {
            startActivity(Intent(this, TeamHubActivity::class.java))
        }

        findViewById<View>(R.id.cardTodayHot).setOnClickListener {
            activeCategoryFilter = "HOT"
            tvLeadsSectionTitle.text = "Todays Hot Lead"
            renderLeadsList()
        }
        findViewById<View>(R.id.cardTodayNew).setOnClickListener {
            activeCategoryFilter = "NEW"
            tvLeadsSectionTitle.text = "Todays New Lead"
            renderLeadsList()
        }
        findViewById<View>(R.id.cardTodayCallDone).setOnClickListener {
            activeCategoryFilter = "CALL_DONE"
            tvLeadsSectionTitle.text = "Todays Call Done"
            renderLeadsList()
        }
        findViewById<View>(R.id.cardNotInterested).setOnClickListener {
            activeCategoryFilter = "NOT_INTERESTED"
            tvLeadsSectionTitle.text = "Not Interested"
            renderLeadsList()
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
            updateBottomNavActive(R.id.navPreHome)
            if (isAdmin) {
                findViewById<View>(R.id.sectionAdminRadar).visibility = View.VISIBLE
            } else {
                findViewById<View>(R.id.sectionPresalesHome).visibility = View.VISIBLE
            }
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
        }
        findViewById<LinearLayout>(R.id.navPreLeads).setOnClickListener {
            updateBottomNavActive(R.id.navPreLeads)
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            activeCategoryFilter = "ALL"
            tvLeadsSectionTitle.text = "My Leads"
            renderLeadsList()
        }
        findViewById<LinearLayout>(R.id.navPreCall).setOnClickListener { openCallHistoryDialog() }
        findViewById<LinearLayout>(R.id.navPreVisits).setOnClickListener {
            updateBottomNavActive(R.id.navPreVisits)
            findViewById<View>(R.id.sectionPresalesHome).visibility = View.GONE
            activeCategoryFilter = "VISITS"
            tvLeadsSectionTitle.text = "Site Visits"
            renderLeadsList()
        }
        findViewById<LinearLayout>(R.id.navPreWhatsApp).setOnClickListener {
            updateBottomNavActive(R.id.navPreWhatsApp)
            val opts = arrayOf(
                "Client WhatsApp Chats (My Leads)",
                "Team Group & Colleague Chat / Call"
            )
            AlertDialog.Builder(this)
                .setTitle("RSB Messaging & Team Hub")
                .setItems(opts) { _, which ->
                    if (which == 0) {
                        val it = Intent(this, WhatsAppChatActivity::class.java)
                        it.putExtra("lead_id", allLeads.firstOrNull()?.id ?: 0)
                        it.putExtra("client_name", "My WhatsApp Chats")
                        it.putExtra("open_all_chats", true)
                        startActivity(it)
                    } else {
                        startActivity(Intent(this, TeamHubActivity::class.java))
                    }
                }
                .show()
        }

        requestPermissionsIfNeeded()
        loadDashboardData()
        liveHandler.post(liveSyncRunnable)
    }

    private fun updateBottomNavActive(activeId: Int) {
        val darkIds = listOf(R.id.navPreHome, R.id.navPreLeads, R.id.navPreVisits, R.id.navPreWhatsApp)
        for (id in darkIds) {
            findViewById<LinearLayout>(id).setBackgroundResource(if (id == activeId) R.drawable.bg_circle_white else R.drawable.bg_circle_dark)
        }
    }

    override fun onDestroy() {
        liveHandler.removeCallbacks(liveSyncRunnable)
        super.onDestroy()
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
                    val totLeads = stats.optInt("valid_leads", 0)
                    findViewById<TextView>(R.id.tvMyTotalLeads).text = totLeads.toString()
                    findViewById<TextView>(R.id.tvAdminHeroCount).text = totLeads.toString()
                    findViewById<TextView>(R.id.tvDueToday).text = stats.optInt("due_today", 0).toString()
                    findViewById<TextView>(R.id.tvOverdue).text = stats.optInt("overdue", 0).toString()
                    findViewById<TextView>(R.id.tvTodayHotCount).text = stats.optInt("today_hot", 0).toString()
                    findViewById<TextView>(R.id.tvTodayNewCount).text = stats.optInt("today_new", 0).toString()
                    findViewById<TextView>(R.id.tvTodayCallDoneCount).text = stats.optInt("today_call_done", 0).toString()
                    findViewById<TextView>(R.id.tvNotInterestedCount).text = stats.optInt("not_interested", 0).toString()
                    findViewById<TextView>(R.id.tvEmpMeetingsDone).text = "☆ ${stats.optInt("today_call_done", 0)} calls done today"
                }

                val freshPhoto = res.optString("emp_photo", "")
                if (freshPhoto.startsWith("http")) {
                    val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
                    val tvIni = findViewById<TextView>(R.id.tvEmpInitials)
                    thread {
                        try {
                            val bmp = BitmapFactory.decodeStream(URL("$freshPhoto?t=${System.currentTimeMillis()}").openStream())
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
                            status = o.optString("status", "New Lead"),
                            source = o.optString("source", "Meta Ads"),
                            lastRemark = o.optString("last_remark", ""),
                            ownerName = o.optString("owner_name", "Advisor")
                        )
                    )
                }

                val firstLead = allLeads.firstOrNull()
                if (firstLead != null) {
                    findViewById<TextView>(R.id.tvNextFollowupSub).text = "Next follow-up • ${firstLead.followupTime.ifEmpty { "Today" }}"
                    findViewById<TextView>(R.id.tvNextFollowupMain).text = "${firstLead.clientName} • ${firstLead.projectName}"
                    findViewById<View>(R.id.btnQuickCallNext).setOnClickListener {
                        val it = Intent(this, SoftphoneActivity::class.java)
                        it.putExtra("lead_id", firstLead.id)
                        it.putExtra("client_name", firstLead.clientName)
                        it.putExtra("masked_phone", firstLead.maskedPhone)
                        startActivity(it)
                    }
                }

                renderLeadsList()

                empListJson = res.optJSONArray("employees") ?: JSONArray()
                if (isAdmin) {
                    renderAdminRadar()
                }
            }
        }
    }

    private fun renderAdminRadar() {
        layoutAdminRadarRows.removeAllViews()
        var inOfficeCnt = 0
        for (i in 0 until empListJson.length()) {
            val e = empListJson.getJSONObject(i)
            val zone = e.optString("location_zone", "")
            if (zone.contains("In Office", ignoreCase = true)) inOfficeCnt++

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(36, 28, 36, 28)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 18)
                layoutParams = lp
            }
            val online = e.optBoolean("is_online", false)
            val gps = e.optInt("gps_enabled", 0) == 1
            val bat = e.optInt("battery_pct", -1)
            val didRaw = e.optString("smartflo_did_number", "").replace(Regex("[^0-9]"), "")
            val didDisp = if (didRaw.length >= 10) "+91 ${didRaw.takeLast(10)}" else "Not Set"

            val tv1 = TextView(this).apply {
                text = "${e.optString("emp_name")} (${e.optString("emp_role")}) • ${if (online) "In office / Online" else "Offline"}"
                setTextColor(0xFF111834.toInt())
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tv2 = TextView(this).apply {
                text = "Virtual Line: $didDisp  •  Leads: ${e.optInt("lead_count", 0)}\n◎ GPS ${if (gps) "on" else "off"}   •   📶 ${e.optString("network_status")}   •   🔋 ${if (bat >= 0) "$bat%" else "N/A"}\n${e.optString("location_zone")} (Seen: ${e.optString("last_seen_ist")})"
                setTextColor(0xFF475569.toInt())
                textSize = 11f
            }
            card.addView(tv1)
            card.addView(tv2)
            layoutAdminRadarRows.addView(card)
        }
        findViewById<TextView>(R.id.tvRadarSummaryPill).text = "$inOfficeCnt in office • ${empListJson.length()} staff"
    }

    private fun renderLeadsList() {
        val q = findViewById<EditText>(R.id.etSearchLeads).text.toString().trim().lowercase()
        layoutLeadsContainer.removeAllViews()

        val filtered = allLeads.filter { ld ->
            val matchSearch = q.isEmpty() || ld.clientName.lowercase().contains(q) || ld.projectName.lowercase().contains(q) || ld.maskedPhone.contains(q)
            val stLow = ld.status.lowercase()
            val prLow = ld.priority.lowercase()
            val matchCat = when (activeCategoryFilter) {
                "HOT" -> prLow == "hot" || stLow.contains("hot")
                "NEW" -> stLow.contains("new")
                "CALL_DONE" -> !stLow.contains("new") && !stLow.contains("not interested")
                "NOT_INTERESTED" -> stLow.contains("not interested") || stLow.contains("lost")
                "VISITS" -> stLow.contains("visit")
                else -> true
            }
            matchSearch && matchCat
        }

        if (filtered.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No leads found in this section."
                setTextColor(0xFF64748B.toInt())
                textSize = 13f
                setPadding(20, 30, 20, 30)
            }
            layoutLeadsContainer.addView(emptyTv)
            return
        }

        val avatarBgs = arrayOf(R.drawable.bg_bento_peach, R.drawable.bg_bento_sky, R.drawable.bg_bento_lavender, R.drawable.bg_bento_mint)
        for ((idx, ld) in filtered.take(80).withIndex()) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(36, 30, 36, 30)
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
                    it.putExtra("employees_json", empListJson.toString())
                    startActivity(it)
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val badgeStatus = TextView(this).apply {
                text = ld.status
                setTextColor(0xFF3F6212.toInt())
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(22, 8, 22, 8)
                setBackgroundResource(R.drawable.bg_bento_lime)
            }
            val tvMetaTag = TextView(this).apply {
                text = "#LEAD-${ld.id} • ${ld.source}"
                setTextColor(0xFF64748B.toInt())
                textSize = 10f
                gravity = android.view.Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            topRow.addView(badgeStatus)
            topRow.addView(tvMetaTag)
            card.addView(topRow)

            // Client Initial Square + Name + Hot Badge (03-My-Leads_3)
            val midRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 18, 0, 14)
            }
            val cParts = ld.clientName.trim().split(" ")
            val cIni = if (cParts.size >= 2) "${cParts[0].take(1)}${cParts[1].take(1)}".uppercase() else ld.clientName.take(2).uppercase()
            val avatarSq = TextView(this).apply {
                text = cIni
                setTextColor(0xFF111834.toInt())
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.CENTER
                setBackgroundResource(avatarBgs[idx % avatarBgs.size])
                val alp = LinearLayout.LayoutParams(106, 106)
                alp.setMargins(0, 0, 24, 0)
                layoutParams = alp
            }
            val nameCol = LinearLayout(this).apply {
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
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
            }
            nameCol.addView(tvTitle)
            nameCol.addView(tvSub)

            val prioBadge = TextView(this).apply {
                text = "☀ ${ld.priority}"
                setTextColor(0xFF9A3412.toInt())
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(20, 8, 20, 8)
                setBackgroundResource(R.drawable.bg_bento_peach)
            }
            midRow.addView(avatarSq)
            midRow.addView(nameCol)
            midRow.addView(prioBadge)
            card.addView(midRow)

            val tvTimePill = TextView(this).apply {
                text = if (ld.followupDate.isNotEmpty()) "🕒  Follow-up ${ld.followupDate} ${ld.followupTime}" else "📞  ${ld.maskedPhone}"
                setTextColor(0xFF111834.toInt())
                textSize = 11f
                setPadding(24, 14, 24, 14)
                setBackgroundResource(R.drawable.bg_pill_white)
                val tlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                tlp.setMargins(0, 0, 0, 16)
                layoutParams = tlp
            }
            card.addView(tvTimePill)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val btnCall = Button(this).apply {
                text = "📞  Call ••${ld.maskedPhone.takeLast(3)}"
                isAllCaps = false
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 12f
                setBackgroundResource(R.drawable.bg_pill_navy)
                val blp = LinearLayout.LayoutParams(0, 102, 1f)
                blp.setMargins(0, 0, 12, 0)
                layoutParams = blp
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
                setBackgroundResource(R.drawable.bg_bento_mint)
                val blp = LinearLayout.LayoutParams(0, 102, 1f)
                blp.setMargins(12, 0, 0, 0)
                layoutParams = blp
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

    private fun openCallHistoryDialog() {
        Toast.makeText(this, "Loading Call History...", Toast.LENGTH_SHORT).show()
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_history&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                val arr = res.optJSONArray("calls") ?: JSONArray()
                if (arr.length() == 0) {
                    Toast.makeText(this, "No call history found yet.", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val rows = Array(arr.length()) { idx ->
                    val c = arr.getJSONObject(idx)
                    val dir = if (c.optString("call_mode").contains("IN")) "↙ Incoming" else "↗ Outgoing"
                    "$dir • ${c.optString("client_name")} (${c.optString("masked_client_hash")})\n${c.optString("call_status")} • ${c.optString("duration_fmt")} • ${c.optString("time_ist")}"
                }
                AlertDialog.Builder(this)
                    .setTitle("Recent Call History")
                    .setItems(rows) { _, which ->
                        val chosen = arr.getJSONObject(which)
                        val it = Intent(this, SoftphoneActivity::class.java)
                        it.putExtra("lead_id", chosen.optInt("lead_id", 0))
                        it.putExtra("client_name", chosen.optString("client_name", "Client"))
                        it.putExtra("masked_phone", chosen.optString("masked_client_hash", "+91 ••••••••"))
                        startActivity(it)
                    }
                    .setNegativeButton("Close", null)
                    .show()
            }
        }
    }

    private fun showAddLeadDialog() {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 12)
        }
        val etName = EditText(this).apply { hint = "Client Full Name" }
        val etPhone = EditText(this).apply { hint = "10-Digit Mobile Number" }
        val etProj = EditText(this).apply { hint = "Interested Project (e.g. Upper Kharadi)" }
        wrap.addView(etName)
        wrap.addView(etPhone)
        wrap.addView(etProj)

        AlertDialog.Builder(this)
            .setTitle("Add New Lead")
            .setView(wrap)
            .setPositiveButton("Save & assign lead") { _, _ ->
                val nm = etName.text.toString().trim()
                val ph = etPhone.text.toString().trim()
                val pr = etProj.text.toString().trim()
                if (nm.isEmpty() || ph.length < 10) {
                    Toast.makeText(this, "Enter valid name & 10-digit mobile", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                thread {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "add_lead")
                        put("emp_id", empId)
                        put("client_name", nm)
                        put("phone", ph)
                        put("project_name", if (pr.isEmpty()) "Upper Kharadi" else pr)
                    }
                    val res = ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread {
                        Toast.makeText(this, res.optString("message", "Lead added!"), Toast.LENGTH_SHORT).show()
                        loadDashboardData()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}