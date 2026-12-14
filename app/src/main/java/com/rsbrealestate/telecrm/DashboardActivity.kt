package com.rsbrealestate.telecrm

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL

class DashboardActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var mainContent: LinearLayout
    private lateinit var empPhotoView: ImageView
    private lateinit var empZoneBadge: TextView

    private var allLeadsArray = JSONArray()
    private var allEmpsArray = JSONArray()
    private var currentFilter = "ALL"
    private var searchQuery = ""
    private var activeBottomTab = 0

    private val pollHandler = Handler(Looper.getMainLooper())
    private val pollRunnable = object : Runnable {
        override fun run() {
            pollRealtimeAlertsAndPing()
            pollHandler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        createAlertChannel()
        buildLayout()
        requestAllLocationAndBatteryPermissions()
        loadDashboardData()
        pollHandler.postDelayed(pollRunnable, 4000L)
    }

    private fun requestAllLocationAndBatteryPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 501)
        } else {
            ensureBackgroundLocationAndService()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 501) {
            ensureBackgroundLocationAndService()
        }
    }

    private fun ensureBackgroundLocationAndService() {
        if (session.isAdmin()) return

        // Start foreground location service safely
        try {
            val svc = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        } catch (_: Exception) {}

        // Request Background ("Allow all the time") Location on Android 10+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bgGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!bgGranted) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 502)
            }
        }

        // Request Battery Optimization exemption so Vivo/Xiaomi/Samsung never kill background GPS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(i)
                }
            } catch (_: Exception) {}
        }
    }

    private fun buildLayout() {
        drawerLayout = DrawerLayout(this)

        val rootFrame = RelativeLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        // Top Header Bar
        val topBar = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 28, 36, 20)
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        val menuBtn = createCircleIconBtn("☰", Color.WHITE, Color.parseColor("#0F172A"))
        menuBtn.setOnClickListener { drawerLayout.openDrawer(Gravity.START) }
        topBar.addView(menuBtn)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 0, 12, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = if (session.isAdmin()) "Admin Panel" else "RSB Real Estate"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        titleCol.addView(TextView(this).apply {
            text = if (session.isAdmin()) "🟢 Live Telemetry & Leads Sync" else "📞 ${session.getVirtualLine()}"
            setTextColor(Color.parseColor("#059669"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
        })
        topBar.addView(titleCol)

        if (session.isAdmin()) {
            val mapBtn = createCircleIconBtn("📍", Color.WHITE, Color.parseColor("#DC2626"))
            mapBtn.layoutParams = LinearLayout.LayoutParams(104, 104).apply { setMargins(0, 0, 14, 0) }
            mapBtn.setOnClickListener { startActivity(Intent(this, LiveMapActivity::class.java)) }
            topBar.addView(mapBtn)
        }

        val bellBtn = createCircleIconBtn("🔔", Color.WHITE, Color.parseColor("#D97706"))
        bellBtn.setOnClickListener { showNotificationsDialog() }
        topBar.addView(bellBtn)

        val topParams = RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        }
        rootFrame.addView(topBar, topParams)

        // Bottom Floating Pill Navigation Bar (GPS Icon Shown ONLY to Admin; Hidden from Employee)
        val bottomDock = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 72f
            }
        }
        val tabItems = if (session.isAdmin()) {
            listOf(
                Triple("⊞", "Home", "HOME"),
                Triple("👥", "Leads", "LEADS"),
                Triple("📞", "Calls", "CALLS"),
                Triple("📍", "GPS", "GPS"),
                Triple("💬", "Chats", "CHATS")
            )
        } else {
            listOf(
                Triple("⊞", "Home", "HOME"),
                Triple("👥", "Leads", "LEADS"),
                Triple("📞", "Calls", "CALLS"),
                Triple("💬", "Chats", "CHATS")
            )
        }
        tabItems.forEachIndexed { idx, tabTriple ->
            val tabKey = tabTriple.third
            val isCenter = (tabKey == "CALLS")
            val isSel = (idx == activeBottomTab)
            val itemWrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(
                        when {
                            isCenter -> Color.parseColor("#F4B942")
                            isSel -> Color.WHITE
                            else -> Color.TRANSPARENT
                        }
                    )
                    cornerRadius = 48f
                }
                layoutParams = LinearLayout.LayoutParams(132, 118).apply { setMargins(8, 0, 8, 0) }
                setOnClickListener {
                    when (tabKey) {
                        "HOME" -> { activeBottomTab = idx; currentFilter = "ALL"; loadDashboardData() }
                        "LEADS" -> { activeBottomTab = idx; currentFilter = "ALL"; loadDashboardData() }
                        "CALLS" -> { showCallHistoryDialog() }
                        "GPS" -> { startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java)) }
                        "CHATS" -> { startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java).putExtra("open_list", true)) }
                    }
                }
            }
            itemWrap.addView(TextView(this).apply {
                text = tabTriple.first
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(if (isCenter || isSel) Color.parseColor("#0F172A") else Color.WHITE)
            })
            itemWrap.addView(TextView(this).apply {
                text = tabTriple.second
                textSize = 9f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (isCenter || isSel) Color.parseColor("#0F172A") else Color.parseColor("#CBD5E1"))
            })
            bottomDock.addView(itemWrap)
        }

        val dockParams = RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            setMargins(0, 0, 0, 24)
        }
        rootFrame.addView(bottomDock, dockParams)

        // Scrollable Content Area (Extra bottom padding so last lead card Call/WhatsApp buttons are always visible)
        swipeRefresh = SwipeRefreshLayout(this)
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            setPadding(36, 8, 36, 300)
        }
        mainContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(mainContent)
        swipeRefresh.addView(scroll)
        swipeRefresh.setOnRefreshListener { loadDashboardData() }

        val scrollParams = RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT).apply {
            addRule(RelativeLayout.BELOW, topBar.id)
        }
        rootFrame.addView(swipeRefresh, scrollParams)

        // Left Navigation Drawer (Admin Web Parity + Staff Menus)
        val navDrawer = buildLeftDrawer()
        val drawerParams = DrawerLayout.LayoutParams(780, DrawerLayout.LayoutParams.MATCH_PARENT).apply {
            gravity = Gravity.START
        }
        drawerLayout.addView(rootFrame)
        drawerLayout.addView(navDrawer, drawerParams)
        setContentView(drawerLayout)
    }

    private fun buildLeftDrawer(): ScrollView {
        val sv = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0F172A")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 64, 44, 64)
        }
        col.addView(TextView(this).apply {
            text = session.getEmpName()
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        })
        col.addView(TextView(this).apply {
            text = "${session.getEmpRole()} • ${session.getVirtualLine()}"
            setTextColor(Color.parseColor("#F4B942"))
            textSize = 12f
            setPadding(0, 6, 0, 36)
        })

        val menus = if (session.isAdmin()) {
            listOf(
                Pair("1. Live Employee GPS Radar", "MAP"),
                Pair("2. Team Group & Staff Chat", "TEAM"),
                Pair("3. WhatsApp Business Inbox", "WA"),
                Pair("4. All Leads & Call Audit", "WEB:admin_dashboard.php?tab=crm_leads"),
                Pair("5. Meta Ads & Facebook Leads", "WEB:admin_dashboard.php?tab=meta_ads"),
                Pair("6. Office Geofence & Settings", "WEB:admin_dashboard.php?tab=settings"),
                Pair("7. Staff Management & Roles", "WEB:admin_dashboard.php?tab=employees"),
                Pair("8. Reports & Analytics", "WEB:admin_dashboard.php?tab=reports"),
                Pair("🚪 Logout", "LOGOUT")
            )
        } else {
            listOf(
                Pair("🏠 Home & My Leads", "HOME"),
                Pair("💬 WhatsApp Client Inbox", "WA"),
                Pair("👥 Team Group & Advisor Chat", "TEAM"),
                Pair("📞 Official Call History", "CALLS"),
                Pair("📸 Upload / Update Profile Photo", "PHOTO"),
                Pair("🚪 Logout", "LOGOUT")
            )
        }

        menus.forEach { item ->
            val btn = TextView(this).apply {
                text = item.first
                setTextColor(if (item.second == "LOGOUT") Color.parseColor("#FCA5A5") else Color.WHITE)
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(24, 26, 24, 26)
                setOnClickListener {
                    drawerLayout.closeDrawer(Gravity.START)
                    when {
                        item.second == "HOME" -> { currentFilter = "ALL"; loadDashboardData() }
                        item.second == "MAP" -> startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java))
                        item.second == "WA" -> startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java))
                        item.second == "TEAM" -> startActivity(Intent(this@DashboardActivity, TeamChatActivity::class.java))
                        item.second == "CALLS" -> showCallHistoryDialog()
                        item.second == "PHOTO" -> pickProfilePhoto()
                        item.second.startsWith("WEB:") -> {
                            val target = "https://rsb.magnacitypune.com/" + item.second.removePrefix("WEB:")
                            startActivity(Intent(this@DashboardActivity, WebPortalActivity::class.java).putExtra("url", target))
                        }
                        item.second == "LOGOUT" -> performLogout()
                    }
                }
            }
            col.addView(btn)
        }
        sv.addView(col)
        return sv
    }

    private fun performLogout() {
        val eid = session.getEmpId()
        lifecycleScope.launch {
            if (eid > 0) {
                ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject().put("action", "native_mobile_api").put("sub", "logout").put("emp_id", eid)
                )
            }
            try { stopService(Intent(this@DashboardActivity, LocationTrackingService::class.java)) } catch (_: Exception) {}
            session.logout()
            startActivity(Intent(this@DashboardActivity, LoginActivity::class.java))
            finish()
        }
    }

    private fun loadDashboardData() {
        swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.BASE_BACKEND_URL,
                JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "dashboard")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            swipeRefresh.isRefreshing = false
            if (res.optString("status") == "success") {
                allLeadsArray = res.optJSONArray("leads") ?: JSONArray()
                allEmpsArray = res.optJSONArray("employees") ?: JSONArray()
                val newPhoto = res.optString("emp_photo", "")
                if (newPhoto.isNotEmpty()) session.updatePhotoUrl(newPhoto)
                renderDashboard(res)
            }
        }
    }

    private fun renderDashboard(data: JSONObject) {
        mainContent.removeAllViews()
        val stats = data.optJSONObject("stats") ?: JSONObject()

        if (session.isAdmin()) {
            // Exact 07-Admin-Overview.jpg Hero Card
            val hero = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(44, 40, 44, 40)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0F172A"))
                    cornerRadius = 48f
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 8, 0, 24)
                }
            }
            hero.addView(TextView(this).apply {
                text = "Total valid leads"
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 13f
            })
            hero.addView(TextView(this).apply {
                text = stats.optInt("valid_leads", 0).toString()
                setTextColor(Color.WHITE)
                textSize = 36f
                typeface = Typeface.DEFAULT_BOLD
            })
            hero.addView(TextView(this).apply {
                text = "• New ${stats.optInt("today_new", 0)}   • Hot ${stats.optInt("today_hot", 0)}   • Overdue ${stats.optInt("overdue", 0)}"
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 12f
                setPadding(0, 12, 0, 0)
            })
            mainContent.addView(hero)

            // Staff Online + Live Radar Button Card
            var onlineCnt = 0
            for (i in 0 until allEmpsArray.length()) {
                if (allEmpsArray.getJSONObject(i).optBoolean("is_online", false)) onlineCnt++
            }
            val radarBtn = Button(this).apply {
                text = "📍 Open Google Maps Live Employee Radar ($onlineCnt/${allEmpsArray.length()} Online)"
                isAllCaps = false
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#F4B942"))
                    cornerRadius = 36f
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 128).apply {
                    setMargins(0, 0, 0, 24)
                }
                setOnClickListener { startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java)) }
            }
            mainContent.addView(radarBtn)
        } else {
            // Exact 02-Presales-Home.jpg Profile Card
            val profRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 8, 0, 24)
            }
            empPhotoView = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#E2E8F0"))
                    cornerRadius = 40f
                }
                clipToOutline = true
                layoutParams = LinearLayout.LayoutParams(176, 176).apply { setMargins(0, 0, 28, 0) }
                setOnClickListener { pickProfilePhoto() }
            }
            loadRemoteImage(session.getPhotoUrl(), empPhotoView)
            profRow.addView(empPhotoView)

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            infoCol.addView(TextView(this).apply {
                text = session.getEmpName()
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
            })
            infoCol.addView(TextView(this).apply {
                text = "${session.getEmpRole()} • ${session.getVirtualLine()}"
                setTextColor(Color.parseColor("#64748B"))
                textSize = 12f
                setPadding(0, 4, 0, 10)
            })
            empZoneBadge = TextView(this).apply {
                text = "• Active Advisor"
                setTextColor(Color.parseColor("#065F46"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(24, 10, 24, 10)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#D1FAE5"))
                    cornerRadius = 32f
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            infoCol.addView(empZoneBadge)
            profRow.addView(infoCol)
            mainContent.addView(profRow)
        }

        // My Activity Summary Card
        val actCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 28, 36, 28)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 40f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 22)
            }
        }
        actCard.addView(TextView(this).apply {
            text = "My Activity"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 16)
        })
        val metricsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metricsRow.addView(createMetricCol(stats.optInt("valid_leads", 0).toString(), "Total leads", "#0F172A"))
        metricsRow.addView(createMetricCol(stats.optInt("due_today", 0).toString(), "Due today", "#2563EB"))
        metricsRow.addView(createMetricCol(stats.optInt("overdue", 0).toString(), "Overdue", "#DC2626"))
        actCard.addView(metricsRow)
        mainContent.addView(actCard)

        // 2x2 Pastel Bento Grid (Exact 02-Presales-Home.jpg)
        val gridRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 18)
            }
        }
        gridRow1.addView(createBentoCard("Todays Hot Lead", stats.optInt("today_hot", 0), "#ECFCCB", "HOT", true))
        gridRow1.addView(createBentoCard("Todays New Lead", stats.optInt("today_new", 0), "#D1FAE5", "NEW", false))
        mainContent.addView(gridRow1)

        val gridRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 24)
            }
        }
        gridRow2.addView(createBentoCard("Todays Call Done", stats.optInt("today_call_done", 0), "#FFE4D6", "CALL_DONE", true))
        gridRow2.addView(createBentoCard("Not Interested", stats.optInt("not_interested", 0), "#DBEAFE", "NOT_INT", false))
        mainContent.addView(gridRow2)

        // My Leads Header + Search Box
        val leadsHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 16)
        }
        leadsHdr.addView(TextView(this).apply {
            text = if (currentFilter == "ALL") "My Leads" else "Filtered: $currentFilter"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val allBtn = TextView(this).apply {
            text = "All Leads"
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 32f
            }
            setOnClickListener {
                currentFilter = "ALL"
                renderLeadsList()
            }
        }
        leadsHdr.addView(allBtn)
        mainContent.addView(leadsHdr)

        val searchBox = EditText(this).apply {
            hint = "🔍  Search name, phone or project..."
            setText(searchQuery)
            setTextColor(Color.parseColor("#0F172A"))
            setHintTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(36, 26, 36, 26)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 20)
            }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString()?.trim()?.lowercase() ?: ""
                    renderLeadsList()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            })
        }
        mainContent.addView(searchBox)

        val leadsListHolder = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.VERTICAL
            tag = "LEADS_HOLDER"
        }
        mainContent.addView(leadsListHolder)
        renderLeadsList()
    }

    private fun renderLeadsList() {
        val holder = mainContent.findViewWithTag<LinearLayout>("LEADS_HOLDER") ?: return
        holder.removeAllViews()

        var shown = 0
        for (i in 0 until allLeadsArray.length()) {
            val lead = allLeadsArray.getJSONObject(i)
            val cName = lead.optString("client_name", "Buyer")
            val proj = lead.optString("project_name", "Upper Kharadi")
            val st = lead.optString("status", "New Lead")
            val prio = lead.optString("priority", "Hot")

            val matchFilter = when (currentFilter) {
                "HOT" -> prio.equals("Hot", true) || st.contains("Hot", true)
                "NEW" -> st.contains("New", true)
                "CALL_DONE" -> !st.contains("New", true)
                "NOT_INT" -> st.contains("Not Interested", true) || st.contains("Lost", true)
                else -> true
            }
            val matchSearch = searchQuery.isEmpty() ||
                cName.lowercase().contains(searchQuery) ||
                proj.lowercase().contains(searchQuery) ||
                lead.optString("last_3_digits").contains(searchQuery)

            if (!matchFilter || !matchSearch) continue
            shown++
            holder.addView(createLeadCard(lead))
        }

        if (shown == 0) {
            holder.addView(TextView(this).apply {
                text = "No leads matching current filter."
                setTextColor(Color.parseColor("#64748B"))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(24, 48, 24, 48)
            })
        }
    }

    // Exact 03-My-Leads.jpg Card Layout (Initial Avatar + Second-Name Initial + Call ••317 + WhatsApp)
    private fun createLeadCard(lead: JSONObject): LinearLayout {
        val lid = lead.optInt("id", 0)
        val cName = lead.optString("client_name", "Buyer")
        val last3 = lead.optString("last_3_digits", "000")
        val proj = lead.optString("project_name", "Upper Kharadi")
        val bhk = lead.optString("bhk", "2/3 BHK")
        val budget = lead.optString("budget", "70 Lacs+")
        val st = lead.optString("status", "New Lead")

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(34, 28, 34, 28)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 42f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 20)
            }
        }

        card.addView(TextView(this).apply {
            text = "$st  •  #LEAD-$lid"
            setTextColor(Color.parseColor("#059669"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 14)
        })

        val midRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 20)
        }
        val initials = cName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
        val avatar = TextView(this).apply {
            text = if (initials.isNotEmpty()) initials else "RS"
            setTextColor(Color.parseColor("#78350F"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FDE68A"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(104, 104).apply { setMargins(0, 0, 24, 0) }
        }
        midRow.addView(avatar)

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = cName
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        })
        textCol.addView(TextView(this).apply {
            text = "$proj • $bhk • $budget"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            setPadding(0, 4, 0, 0)
        })
        midRow.addView(textCol)
        card.addView(midRow)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val callBtn = Button(this).apply {
            text = "📞 Call ••$last3"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(0, 104, 1f).apply { setMargins(0, 0, 14, 0) }
            setOnClickListener { triggerMaskedCall(lid, cName) }
        }
        val waBtn = Button(this).apply {
            text = "💬 WhatsApp"
            isAllCaps = false
            setTextColor(Color.parseColor("#065F46"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D1FAE5"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(0, 104, 1f)
            setOnClickListener {
                startActivity(
                    Intent(this@DashboardActivity, WhatsAppChatActivity::class.java)
                        .putExtra("lead_id", lid)
                        .putExtra("client_name", cName)
                )
            }
        }
        btnRow.addView(callBtn)
        btnRow.addView(waBtn)
        card.addView(btnRow)

        card.setOnClickListener {
            startActivity(
                Intent(this, LeadDetailActivity::class.java)
                    .putExtra("lead_json", lead.toString())
            )
        }
        return card
    }

    private fun triggerMaskedCall(leadId: Int, clientName: String) {
        val last3 = (0 until allLeadsArray.length())
            .map { allLeadsArray.getJSONObject(it) }
            .firstOrNull { it.optInt("id", 0) == leadId }
            ?.optString("last_3_digits", "020") ?: "020"

        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.parseColor("#0B132B"))
            setPadding(44, 60, 44, 60)
        }

        // Top Virtual Masked Number Banner
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(28, 22, 28, 22)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16213E"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 72)
            }
        }
        val bCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        bCol.addView(TextView(this).apply {
            text = "Customer sees virtual number"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        })
        bCol.addView(TextView(this).apply {
            text = session.getVirtualLine()
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        })
        banner.addView(bCol)
        banner.addView(TextView(this).apply {
            text = "Masked"
            setTextColor(Color.parseColor("#6EE7B7"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(20, 8, 20, 8)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = 20f
            }
        })
        root.addView(banner)

        // Avatar + Client Name + Ringing Status
        val initials = clientName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
        root.addView(TextView(this).apply {
            text = if (initials.isNotEmpty()) initials else "RS"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5D0C5"))
                cornerRadius = 48f
            }
            layoutParams = LinearLayout.LayoutParams(196, 196).apply { setMargins(0, 0, 0, 32) }
        })

        root.addView(TextView(this).apply {
            text = clientName
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "+91 •••••••$last3"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 14f
            setPadding(0, 8, 0, 20)
        })

        val statusPill = TextView(this).apply {
            text = "• Ringing Agent Mobile..."
            setTextColor(Color.parseColor("#6EE7B7"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(28, 10, 28, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = 24f
            }
        }
        root.addView(statusPill)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, 0, 1f)
        }
        root.addView(spacer)

        // Bottom Done + Hang Up Row
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val doneBtn = Button(this).apply {
            text = "✎  Done • Add remark"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#10B981"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(0, 128, 1f).apply { setMargins(0, 0, 20, 0) }
            setOnClickListener {
                dialog.dismiss()
                for (i in 0 until allLeadsArray.length()) {
                    val lObj = allLeadsArray.getJSONObject(i)
                    if (lObj.optInt("id", 0) == leadId) {
                        startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).putExtra("lead_json", lObj.toString()))
                        break
                    }
                }
            }
        }
        val hangBtn = Button(this).apply {
            text = "📵"
            setTextColor(Color.WHITE)
            textSize = 18f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EF4444"))
                cornerRadius = 64f
            }
            layoutParams = LinearLayout.LayoutParams(128, 128)
            setOnClickListener { dialog.dismiss() }
        }
        actionRow.addView(doneBtn)
        actionRow.addView(hangBtn)
        root.addView(actionRow)

        dialog.setContentView(root)
        dialog.show()

        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.CALL_API_URL,
                JSONObject()
                    .put("action", "initiate_virtual_call")
                    .put("lead_id", leadId)
                    .put("emp_id", session.getEmpId())
                    .put("client_name", clientName)
            )
            statusPill.text = "• " + res.optString("message", "Ringing...")
        }
    }

    private fun createMetricCol(num: String, label: String, colorHex: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@DashboardActivity).apply {
                text = num
                setTextColor(Color.parseColor(colorHex))
                textSize = 22f
                typeface = Typeface.DEFAULT_BOLD
            })
            addView(TextView(this@DashboardActivity).apply {
                text = label
                setTextColor(Color.parseColor("#64748B"))
                textSize = 11f
            })
        }
    }

    private fun createBentoCard(title: String, count: Int, bgHex: String, filterKey: String, isLeft: Boolean): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 24)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (isLeft) setMargins(0, 0, 14, 0)
            }
            addView(TextView(this@DashboardActivity).apply {
                text = "$title  ↗"
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 0, 0, 16)
            })
            addView(TextView(this@DashboardActivity).apply {
                text = count.toString()
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(24, 8, 24, 8)
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = 24f
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            setOnClickListener {
                currentFilter = filterKey
                renderLeadsList()
            }
        }
    }

    private fun createCircleIconBtn(label: String, bg: Int, fg: Int): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(fg)
            textSize = 16f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = 52f
            }
            layoutParams = LinearLayout.LayoutParams(104, 104)
        }
    }

    private fun loadRemoteImage(urlStr: String, target: ImageView) {
        if (urlStr.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                withContext(Dispatchers.Main) {
                    if (bmp != null) target.setImageBitmap(bmp)
                }
            } catch (_: Exception) {}
        }
    }

    private fun pickProfilePhoto() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(Intent.createChooser(i, "Select Profile Photo"), 902)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 902 && resultCode == Activity.RESULT_OK && data?.data != null) {
            val uri = data.data!!
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    val rawBmp = BitmapFactory.decodeStream(contentResolver.openInputStream(uri)) ?: return@launch
                    val scaled = Bitmap.createScaledBitmap(rawBmp, 320, 320, true)
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    val res = ApiClient.postJson(
                        ApiClient.BASE_BACKEND_URL,
                        JSONObject()
                            .put("action", "native_mobile_api")
                            .put("sub", "upload_photo_b64")
                            .put("emp_id", session.getEmpId())
                            .put("image_b64", b64)
                    )
                    val pUrl = res.optString("photo_url", "")
                    if (pUrl.isNotEmpty()) {
                        session.updatePhotoUrl(pUrl)
                        withContext(Dispatchers.Main) {
                            loadRemoteImage(pUrl, empPhotoView)
                            Toast.makeText(this@DashboardActivity, "Profile Photo Updated!", Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    // Real-Time Polling for Notifications (New Lead, WhatsApp, Team Chat, Office Entry/Exit/GPS/Battery/Network Alerts)
    private fun pollRealtimeAlertsAndPing() {
        lifecycleScope.launch {
            // Also send direct foreground telemetry backup ping if staff
            if (!session.isAdmin() && session.getEmpId() > 0) {
                sendDirectTelemetryBackup()
            }

            val res = ApiClient.postJson(
                ApiClient.BASE_BACKEND_URL,
                JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "check_alerts")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            if (res.optString("status") == "success") {
                val notifs = res.optJSONArray("notifications") ?: return@launch
                if (notifs.length() > 0) {
                    val top = notifs.getJSONObject(0)
                    val key = "${top.optString("type")}_${top.optString("title")}_${top.optString("subtitle")}_${top.optString("time_ist")}"
                    val prev = session.getLastAlertKey("top_notif")
                    if (prev.isNotEmpty() && prev != key) {
                        triggerSystemNotification(
                            "${top.optString("title")} ${top.optString("sub_tag")}",
                            top.optString("subtitle")
                        )
                    }
                    session.setLastAlertKey("top_notif", key)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun sendDirectTelemetryBackup() = withContext(Dispatchers.IO) {
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val gpsOn = lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            var lat = 0.0
            var lng = 0.0
            if (ActivityCompat.checkSelfPermission(this@DashboardActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (loc != null) {
                    lat = loc.latitude
                    lng = loc.longitude
                }
            }
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val bs = registerReceiver(null, ifilter)
            val lvl = bs?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scl = bs?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val bat = if (lvl >= 0 && scl > 0) (lvl * 100) / scl else -1

            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork
            val caps = if (net != null) cm.getNetworkCapabilities(net) else null
            val netLabel = when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Online"
            }

            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "ping")
                .put("emp_id", session.getEmpId())
                .put("battery_pct", bat)
                .put("network_status", netLabel)
                .put("gps_enabled", if (gpsOn) 1 else 0)
            if (lat != 0.0 && lng != 0.0) {
                payload.put("lat", lat).put("lng", lng)
            }
            ApiClient.postJson(ApiClient.BASE_BACKEND_URL, payload)
        } catch (_: Exception) {}
    }

    private fun triggerSystemNotification(title: String, msg: String) {
        try {
            val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val pi = PendingIntent.getActivity(
                this, 401, Intent(this, DashboardActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(this, "rsb_alerts_channel")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(msg)
                .setAutoCancel(true)
                .setSound(soundUri)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .build()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify((System.currentTimeMillis() % 99999).toInt(), notif)
        } catch (_: Exception) {}
    }

    private fun createAlertChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel("rsb_alerts_channel", "RSB Real-Time Alerts", NotificationManager.IMPORTANCE_HIGH)
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(chan)
        }
    }

    private fun showNotificationsDialog() {
        val dlg = Dialog(this, android.R.style.Theme_Light_NoTitleBar)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F0F2F5"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 28, 36, 24)
            setBackgroundColor(Color.WHITE)
        }
        val backBtn = TextView(this).apply {
            text = "←"
            setTextColor(Color.parseColor("#050505"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 28, 0)
            setOnClickListener { dlg.dismiss() }
        }
        val hdrTitle = TextView(this).apply {
            text = "Notifications"
            setTextColor(Color.parseColor("#050505"))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val markReadPill = TextView(this).apply {
            text = "All Alerts"
            setTextColor(Color.parseColor("#1877F2"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(24, 10, 24, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E7F3FF"))
                cornerRadius = 32f
            }
        }
        topBar.addView(backBtn)
        topBar.addView(hdrTitle)
        topBar.addView(markReadPill)
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 36)
        }
        listCol.addView(TextView(this).apply {
            text = "New & Recent"
            setTextColor(Color.parseColor("#050505"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(36, 16, 36, 12)
        })
        scroll.addView(listCol)
        root.addView(scroll)
        dlg.setContentView(root)
        dlg.show()

        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.BASE_BACKEND_URL,
                JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "check_alerts")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            val list = res.optJSONArray("notifications") ?: JSONArray()
            if (list.length() == 0) {
                listCol.addView(TextView(this@DashboardActivity).apply {
                    text = "No notifications yet."
                    setTextColor(Color.parseColor("#65676B"))
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setPadding(32, 64, 32, 64)
                })
                return@launch
            }
            for (idx in 0 until list.length()) {
                val o = list.getJSONObject(idx)
                val nType = o.optString("type", "LEAD")
                val nLeadId = o.optInt("lead_id", 0)
                val nTitle = o.optString("title", "Alert")
                val nTag = o.optString("sub_tag", "")
                val nSub = o.optString("subtitle", "")
                val nTime = o.optString("time_ist", "")

                val row = LinearLayout(this@DashboardActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(32, 22, 32, 22)
                    setBackgroundColor(if (idx < 4) Color.parseColor("#E7F3FF") else Color.WHITE)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, 0, 2)
                    }
                    setOnClickListener {
                        dlg.dismiss()
                        when (nType) {
                            "WHATSAPP" -> startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java).putExtra("lead_id", nLeadId).putExtra("client_name", nTitle))
                            "TEAM" -> startActivity(Intent(this@DashboardActivity, TeamChatActivity::class.java))
                            "GPS_ALERT" -> startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java))
                            else -> if (nLeadId > 0) {
                                for (k in 0 until allLeadsArray.length()) {
                                    val lObj = allLeadsArray.getJSONObject(k)
                                    if (lObj.optInt("id", 0) == nLeadId) {
                                        startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).putExtra("lead_json", lObj.toString()))
                                        break
                                    }
                                }
                            }
                        }
                    }
                }

                val avatarWrap = FrameLayout(this@DashboardActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(124, 124).apply { setMargins(0, 0, 24, 0) }
                }
                val initials = nTitle.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
                val mainCircle = TextView(this@DashboardActivity).apply {
                    text = if (initials.isNotEmpty()) initials else "RS"
                    setTextColor(Color.WHITE)
                    textSize = 17f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(
                            when (nType) {
                                "WHATSAPP" -> Color.parseColor("#00A884")
                                "TEAM" -> Color.parseColor("#1877F2")
                                "GPS_ALERT" -> Color.parseColor("#D97706")
                                else -> Color.parseColor("#0F172A")
                            }
                        )
                        cornerRadius = 62f
                    }
                    layoutParams = FrameLayout.LayoutParams(116, 116)
                }
                val badgeCircle = TextView(this@DashboardActivity).apply {
                    text = when (nType) {
                        "WHATSAPP" -> "💬"
                        "TEAM" -> "👥"
                        "GPS_ALERT" -> "📍"
                        else -> "🔥"
                    }
                    textSize = 10f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = 22f
                    }
                    layoutParams = FrameLayout.LayoutParams(44, 44).apply {
                        gravity = Gravity.BOTTOM or Gravity.END
                    }
                }
                avatarWrap.addView(mainCircle)
                avatarWrap.addView(badgeCircle)
                row.addView(avatarWrap)

                val textCol = LinearLayout(this@DashboardActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                textCol.addView(TextView(this@DashboardActivity).apply {
                    text = "$nTitle $nTag: $nSub"
                    setTextColor(Color.parseColor("#050505"))
                    textSize = 13f
                    typeface = if (idx < 4) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    maxLines = 3
                })
                textCol.addView(TextView(this@DashboardActivity).apply {
                    text = nTime
                    setTextColor(if (idx < 4) Color.parseColor("#1877F2") else Color.parseColor("#65676B"))
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 6, 0, 0)
                })
                row.addView(textCol)

                if (idx < 4) {
                    row.addView(View(this@DashboardActivity).apply {
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#1877F2"))
                            cornerRadius = 12f
                        }
                        layoutParams = LinearLayout.LayoutParams(22, 22).apply { setMargins(16, 0, 0, 0) }
                    })
                }
                listCol.addView(row)
            }
        }
    }

    private fun showCallHistoryDialog() {
        val dlg = Dialog(this, android.R.style.Theme_Light_NoTitleBar)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 28, 36, 24)
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        topBar.addView(TextView(this).apply {
            text = "←   Recents • Official Call Logs"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { dlg.dismiss() }
        })
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 36)
        }
        scroll.addView(listCol)
        root.addView(scroll)
        dlg.setContentView(root)
        dlg.show()

        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.BASE_BACKEND_URL,
                JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "call_history")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            val calls = res.optJSONArray("calls") ?: JSONArray()
            if (calls.length() == 0) {
                listCol.addView(TextView(this@DashboardActivity).apply {
                    text = "No recent calls logged yet."
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setPadding(24, 64, 24, 64)
                })
                return@launch
            }
            for (idx in 0 until calls.length()) {
                val c = calls.getJSONObject(idx)
                val cName = c.optString("client_name", "Buyer")
                val masked = c.optString("masked_client_hash", "+91 ••••••••")
                val mode = c.optString("call_mode", "OUTGOING_CALL")
                val dur = c.optString("duration_fmt", "00:00:00")
                val timeStr = c.optString("time_ist", "")
                val lid = c.optInt("lead_id", 0)
                val isMissed = c.optString("call_status", "").contains("MISSED", true)
                val isInc = mode.contains("INCOMING", true)

                val card = LinearLayout(this@DashboardActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(28, 22, 28, 22)
                    background = GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = 32f
                    }
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, 0, 14)
                    }
                }

                val initials = cName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
                card.addView(TextView(this@DashboardActivity).apply {
                    text = if (initials.isNotEmpty()) initials else "RS"
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#E2E8F0"))
                        cornerRadius = 48f
                    }
                    layoutParams = LinearLayout.LayoutParams(96, 96).apply { setMargins(0, 0, 22, 0) }
                })

                val infoCol = LinearLayout(this@DashboardActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                infoCol.addView(TextView(this@DashboardActivity).apply {
                    text = cName
                    setTextColor(if (isMissed) Color.parseColor("#DC2626") else Color.parseColor("#0F172A"))
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                })
                val arrow = when {
                    isMissed -> "✕ Missed"
                    isInc -> "↙ Incoming"
                    else -> "↗ Outgoing"
                }
                infoCol.addView(TextView(this@DashboardActivity).apply {
                    text = "$arrow • $masked\n$timeStr • Duration $dur"
                    setTextColor(if (isMissed) Color.parseColor("#DC2626") else Color.parseColor("#64748B"))
                    textSize = 11f
                    setPadding(0, 4, 0, 0)
                })
                card.addView(infoCol)

                val dialBtn = TextView(this@DashboardActivity).apply {
                    text = "📞"
                    textSize = 16f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#D1FAE5"))
                        cornerRadius = 48f
                    }
                    layoutParams = LinearLayout.LayoutParams(92, 92)
                    setOnClickListener {
                        dlg.dismiss()
                        triggerMaskedCall(lid, cName)
                    }
                }
                card.addView(dialBtn)
                listCol.addView(card)
            }
        }
    }

    override fun onDestroy() {
        pollHandler.removeCallbacks(pollRunnable)
        super.onDestroy()
    }
}