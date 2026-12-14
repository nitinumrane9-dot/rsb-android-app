package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL

class DashboardActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var leadsContainer: LinearLayout
    private lateinit var avatarImg: ImageView
    private lateinit var empNameTxt: TextView
    private lateinit var empSubTxt: TextView
    private lateinit var totalLeadsTxt: TextView
    private lateinit var dueTodayTxt: TextView
    private lateinit var overdueTxt: TextView
    private lateinit var hotLeadTxt: TextView
    private lateinit var newLeadTxt: TextView
    private lateinit var callDoneTxt: TextView
    private lateinit var notIntTxt: TextView
    private lateinit var notifBadgeTxt: TextView

    private var allLeads = JSONArray()
    private var allEmployees = JSONArray()
    private var recentNotifications = JSONArray()
    private var currentFilter = "ALL"
    private var searchQuery = ""
    private var activeBottomTab = 0

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            uploadProfilePhoto(uri)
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

        val fineOk = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val bgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true
        if (!session.isAdmin() && (!fineOk || !bgOk)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        if (!session.isAdmin() && session.getEmpId() > 0) {
            val svc = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc) else startService(svc)
        }

        drawerLayout = DrawerLayout(this)
        val mainFrame = RelativeLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        // Persistent Top Header Bar (Menu + Brand + Notification Bell)
        val topHeader = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 28, 36, 20)
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        val menuBtn = TextView(this).apply {
            text = "☰"
            textSize = 20f
            setTextColor(Color.parseColor("#0F172A"))
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 48f
            }
            layoutParams = LinearLayout.LayoutParams(96, 96)
            setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }
        }

        val brandWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 0, 12, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        brandWrap.addView(TextView(this).apply {
            text = "RSB Real Estate"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        })
        brandWrap.addView(TextView(this).apply {
            text = "📞 ${session.getVirtualLine()}"
            setTextColor(Color.parseColor("#059669"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
        })

        // Admin-Only Top GPS Radar Shortcut (Hidden from Employees)
        if (session.isAdmin()) {
            val topMapBtn = TextView(this).apply {
                text = "📍"
                textSize = 17f
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = 48f
                }
                layoutParams = LinearLayout.LayoutParams(96, 96).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener { startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java)) }
            }
            topHeader.addView(menuBtn)
            topHeader.addView(brandWrap)
            topHeader.addView(topMapBtn)
        } else {
            topHeader.addView(menuBtn)
            topHeader.addView(brandWrap)
        }

        val bellFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(96, 96)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 48f
            }
            setOnClickListener { showFacebookStyleNotificationsPage() }
        }
        bellFrame.addView(TextView(this).apply {
            text = "🔔"
            textSize = 17f
            gravity = Gravity.CENTER
        })
        notifBadgeTxt = TextView(this).apply {
            text = "•"
            setTextColor(Color.WHITE)
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EF4444"))
                cornerRadius = 24f
            }
        }
        bellFrame.addView(notifBadgeTxt, FrameLayout.LayoutParams(34, 34, Gravity.TOP or Gravity.END))
        topHeader.addView(bellFrame)

        mainFrame.addView(topHeader, RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            RelativeLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        })

        // Persistent Bottom Floating Pill Navigation Bar (GPS tab shown ONLY to Admin)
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
                layoutParams = LinearLayout.LayoutParams(132, 114).apply { setMargins(8, 0, 8, 0) }
                setOnClickListener {
                    when (tabKey) {
                        "HOME" -> { activeBottomTab = idx; currentFilter = "ALL"; loadDashboardData() }
                        "LEADS" -> { activeBottomTab = idx; currentFilter = "ALL"; loadDashboardData() }
                        "CALLS" -> { showAndroidPhoneCallHistoryScreen() }
                        "GPS" -> { startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java)) }
                        "CHATS" -> { startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java).putExtra("open_list", true)) }
                    }
                }
            }
            itemWrap.addView(TextView(this).apply {
                text = tabTriple.first
                textSize = 15f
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

        mainFrame.addView(bottomDock, RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.WRAP_CONTENT,
            RelativeLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            setMargins(0, 0, 0, 24)
        })

        // Scrollable Dashboard Content strictly ABOVE Bottom Navigation Bar so Dock never gets clipped
        val scroll = ScrollView(this).apply {
            clipToPadding = false
            setPadding(36, 8, 36, 48)
        }
        val contentCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Profile Row
        val profileRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 28)
        }
        avatarImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E2E8F0"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(124, 124)
            setOnClickListener { pickPhotoLauncher.launch("image/*") }
        }
        loadAvatarImage(session.getPhotoUrl())

        val nameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        empNameTxt = TextView(this).apply {
            text = session.getEmpName()
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        empSubTxt = TextView(this).apply {
            text = "${session.getEmpRole()} • ${session.getVirtualLine()}"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
        }
        nameCol.addView(empNameTxt)
        nameCol.addView(empSubTxt)
        profileRow.addView(avatarImg)
        profileRow.addView(nameCol)
        contentCol.addView(profileRow)

        // My Activity Card
        val actCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 28, 36, 28)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 40f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 24)
            }
        }
        actCard.addView(TextView(this).apply {
            text = "My Activity"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 18)
        })
        val actRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        totalLeadsTxt = createMetricCol(actRow, "Total leads", "#0F172A") { currentFilter = "ALL"; renderLeads() }
        dueTodayTxt = createMetricCol(actRow, "Due today", "#2563EB") { currentFilter = "DUE"; renderLeads() }
        overdueTxt = createMetricCol(actRow, "Overdue", "#E11D48") { currentFilter = "OVERDUE"; renderLeads() }
        actCard.addView(actRow)
        contentCol.addView(actCard)

        // 2x2 Pastel KPI Grid
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hotLeadTxt = createPastelTile(row1, "Todays Hot Lead", "#DCFCE7") { currentFilter = "HOT"; renderLeads() }
        newLeadTxt = createPastelTile(row1, "Todays New Lead", "#D1FAE5") { currentFilter = "NEW"; renderLeads() }
        contentCol.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 18, 0, 28)
            }
        }
        callDoneTxt = createPastelTile(row2, "Todays Call Done", "#FFEDD5") { currentFilter = "DONE"; renderLeads() }
        notIntTxt = createPastelTile(row2, "Not Interested", "#E0F2FE") { currentFilter = "NOT_INT"; renderLeads() }
        contentCol.addView(row2)

        // My Leads Header + Search Bar
        val leadsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 4, 0, 16)
        }
        leadsHeader.addView(TextView(this).apply {
            text = "My Leads"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val allLeadsPill = TextView(this).apply {
            text = "All Leads"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(28, 12, 28, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 32f
            }
            setOnClickListener { currentFilter = "ALL"; renderLeads() }
        }
        leadsHeader.addView(allLeadsPill)
        contentCol.addView(leadsHeader)

        val searchBox = EditText(this).apply {
            hint = "🔍 Search name, phone or project..."
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 13f
            setPadding(32, 24, 32, 24)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 32f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 22)
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchQuery = s?.toString()?.trim()?.lowercase() ?: ""
                    renderLeads()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        contentCol.addView(searchBox)

        leadsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contentCol.addView(leadsContainer)

        scroll.addView(contentCol)
        mainFrame.addView(scroll, RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            RelativeLayout.LayoutParams.MATCH_PARENT
        ).apply {
            addRule(RelativeLayout.BELOW, topHeader.id)
            addRule(RelativeLayout.ABOVE, bottomDock.id)
        })

        // Left Navigation Drawer (GPS Map shown ONLY to Admin)
        val navDrawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B132B"))
            setPadding(44, 64, 44, 44)
        }
        navDrawer.addView(TextView(this).apply {
            text = session.getEmpName()
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        navDrawer.addView(TextView(this).apply {
            text = "${session.getEmpRole()} • ${session.getVirtualLine()}"
            setTextColor(Color.parseColor("#F4B942"))
            textSize = 12f
            setPadding(0, 4, 0, 36)
        })

        addDrawerItem(navDrawer, "🏠  Dashboard & My Leads") { drawerLayout.closeDrawers() }
        addDrawerItem(navDrawer, "🔔  Notifications (Facebook Style)") {
            drawerLayout.closeDrawers()
            showFacebookStyleNotificationsPage()
        }
        addDrawerItem(navDrawer, "💬  WhatsApp Customer Chats") {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, WhatsAppChatActivity::class.java).putExtra("open_list", true))
        }
        addDrawerItem(navDrawer, "👥  Team Group & Staff Chat") {
            drawerLayout.closeDrawers()
            startActivity(Intent(this, TeamChatActivity::class.java))
        }
        addDrawerItem(navDrawer, "📞  Call History & Recordings") {
            drawerLayout.closeDrawers()
            showAndroidPhoneCallHistoryScreen()
        }
        if (session.isAdmin()) {
            addDrawerItem(navDrawer, "📍  Live Employee GPS & Route Map") {
                drawerLayout.closeDrawers()
                startActivity(Intent(this, LiveMapActivity::class.java))
            }
        }
        addDrawerItem(navDrawer, "➕  Add New Lead") {
            drawerLayout.closeDrawers()
            showAddLeadDialog()
        }
        addDrawerItem(navDrawer, "📷  Update Profile Photo") {
            drawerLayout.closeDrawers()
            pickPhotoLauncher.launch("image/*")
        }
        addDrawerItem(navDrawer, "🚪  Logout & End Shift") { performLogout() }

        drawerLayout.addView(mainFrame, DrawerLayout.LayoutParams(
            DrawerLayout.LayoutParams.MATCH_PARENT,
            DrawerLayout.LayoutParams.MATCH_PARENT
        ))
        drawerLayout.addView(navDrawer, DrawerLayout.LayoutParams(760, DrawerLayout.LayoutParams.MATCH_PARENT, GravityCompat.START))
        setContentView(drawerLayout)

        loadDashboardData()
        startRealtimePolling()

        if (intent.getBooleanExtra("open_notifs", false)) {
            Handler(Looper.getMainLooper()).postDelayed({ showFacebookStyleNotificationsPage() }, 500)
        }
    }

    private fun createMetricCol(parent: LinearLayout, label: String, colorHex: String, onClick: () -> Unit): TextView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
        val num = TextView(this).apply {
            text = "0"
            setTextColor(Color.parseColor(colorHex))
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        }
        col.addView(num)
        col.addView(TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#64748B"))
            textSize = 11f
        })
        parent.addView(col)
        return num
    }

    private fun createPastelTile(parent: LinearLayout, title: String, bgHex: String, onClick: () -> Unit): TextView {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(30, 26, 30, 26)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(0, 0, 14, 0)
            }
            setOnClickListener { onClick() }
        }
        tile.addView(TextView(this).apply {
            text = "$title  ↗"
            setTextColor(Color.parseColor("#1E293B"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 14)
        })
        val pill = TextView(this).apply {
            text = "0"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(120, 76)
        }
        tile.addView(pill)
        parent.addView(tile)
        return pill
    }

    private fun addDrawerItem(parent: LinearLayout, label: String, onClick: () -> Unit) {
        parent.addView(TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 26, 0, 26)
            setOnClickListener { onClick() }
        })
    }

    private fun loadDashboardData() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.MAIN_API_URL,
                JSONObject()
                    .put("sub", "dashboard")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            if (res.optString("status") == "success") {
                val st = res.optJSONObject("stats") ?: JSONObject()
                totalLeadsTxt.text = st.optInt("valid_leads", 0).toString()
                dueTodayTxt.text = st.optInt("due_today", 0).toString()
                overdueTxt.text = st.optInt("overdue", 0).toString()
                hotLeadTxt.text = st.optInt("today_hot", 0).toString()
                newLeadTxt.text = st.optInt("today_new", 0).toString()
                callDoneTxt.text = st.optInt("today_call_done", 0).toString()
                notIntTxt.text = st.optInt("not_interested", 0).toString()

                val pUrl = res.optString("emp_photo", "")
                if (pUrl.isNotEmpty() && pUrl != session.getPhotoUrl()) {
                    session.updatePhotoUrl(pUrl)
                    loadAvatarImage(pUrl)
                }

                allEmployees = res.optJSONArray("employees") ?: JSONArray()
                allLeads = res.optJSONArray("leads") ?: JSONArray()
                renderLeads()
            }
        }
    }

    private fun renderLeads() {
        leadsContainer.removeAllViews()
        var shown = 0
        for (i in 0 until allLeads.length()) {
            val l = allLeads.getJSONObject(i)
            val name = l.optString("client_name", "Buyer")
            val proj = l.optString("project_name", "")
            val status = l.optString("status", "")
            val prio = l.optString("priority", "")

            if (searchQuery.isNotEmpty() && !name.lowercase().contains(searchQuery) && !proj.lowercase().contains(searchQuery)) {
                continue
            }
            val matchFilter = when (currentFilter) {
                "HOT" -> prio.contains("Hot", true) || status.contains("Hot", true)
                "NEW" -> status.contains("New", true)
                "DONE" -> !status.contains("New", true)
                "NOT_INT" -> status.contains("Not Interested", true)
                else -> true
            }
            if (!matchFilter) continue

            leadsContainer.addView(buildLeadCard(l))
            shown++
        }
        if (shown == 0) {
            leadsContainer.addView(TextView(this).apply {
                text = "No matching leads found."
                setTextColor(Color.parseColor("#64748B"))
                gravity = Gravity.CENTER
                setPadding(24, 48, 24, 48)
            })
        }
    }

    private fun buildLeadCard(lead: JSONObject): LinearLayout {
        val lid = lead.optInt("id", 0)
        val cName = lead.optString("client_name", "Buyer")
        val last3 = lead.optString("last_3_digits", "000")
        val isDup = lead.optBoolean("is_duplicate", false)
        val initials = cName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 28)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 40f
                if (isDup) setStroke(3, Color.parseColor("#F59E0B"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 22)
            }
        }

        card.addView(TextView(this).apply {
            text = "${lead.optString("status")} • #LEAD-$lid"
            setTextColor(if (isDup) Color.parseColor("#D97706") else Color.parseColor("#059669"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 14)
        })

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 22)
        }
        topRow.addView(TextView(this).apply {
            text = initials.ifEmpty { "RS" }
            setTextColor(Color.parseColor("#92400E"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FEF3C7"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(96, 96)
        })

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(this).apply {
            text = cName
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
        })
        infoCol.addView(TextView(this).apply {
            text = "${lead.optString("project_name")} • ${lead.optString("bhk")} • ${lead.optString("budget")}"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
        })
        topRow.addView(infoCol)
        card.addView(topRow)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val callBtn = Button(this).apply {
            text = "📞  Call ••$last3"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { setMargins(0, 0, 16, 0) }
            setOnClickListener { triggerMaskedCall(lid, cName, last3) }
        }
        val waBtn = Button(this).apply {
            text = "💬  WhatsApp"
            isAllCaps = false
            setTextColor(Color.parseColor("#065F46"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D1FAE5"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f)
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

    // Full-Screen Dark Softphone Dialer + Smartflo Bridge
    private fun triggerMaskedCall(leadId: Int, clientName: String, last3: String = "000") {
        val dlg = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = RelativeLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B132B"))
            setPadding(48, 56, 48, 56)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 24, 32, 24)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111C3A"))
                cornerRadius = 32f
            }
        }
        val topCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topCol.addView(TextView(this).apply {
            text = "Customer sees virtual number"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
        })
        topCol.addView(TextView(this).apply {
            text = session.getVirtualLine()
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        })
        topBar.addView(topCol)
        topBar.addView(TextView(this).apply {
            text = "Masked"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(24, 10, 24, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = 24f
            }
        })
        root.addView(topBar, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        })

        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val initials = clientName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "RS" }
        centerCol.addView(TextView(this).apply {
            text = initials
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 30f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5D0C5"))
                cornerRadius = 48f
            }
            layoutParams = LinearLayout.LayoutParams(210, 210)
        })
        centerCol.addView(TextView(this).apply {
            text = clientName
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 8)
        })
        centerCol.addView(TextView(this).apply {
            text = "+91 •••••••$last3"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24)
        })
        val statusPill = TextView(this).apply {
            text = "• Ringing..."
            setTextColor(Color.parseColor("#34D399"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(36, 12, 36, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#064E3B"))
                cornerRadius = 32f
            }
        }
        centerCol.addView(statusPill)
        val apiNoteTxt = TextView(this).apply {
            text = "Connecting your official line..."
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 0)
        }
        centerCol.addView(apiNoteTxt)
        root.addView(centerCol, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.CENTER_IN_PARENT)
        })

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val remarkBtn = Button(this).apply {
            text = "✎  Done • Add remark"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#059669"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(0, 128, 1f).apply { setMargins(0, 0, 20, 0) }
            setOnClickListener {
                dlg.dismiss()
                for (i in 0 until allLeads.length()) {
                    val item = allLeads.getJSONObject(i)
                    if (item.optInt("id") == leadId) {
                        startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).putExtra("lead_json", item.toString()))
                        break
                    }
                }
            }
        }
        val hangupBtn = TextView(this).apply {
            text = "📵"
            textSize = 20f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E11D48"))
                cornerRadius = 64f
            }
            layoutParams = LinearLayout.LayoutParams(128, 128)
            setOnClickListener { dlg.dismiss() }
        }
        bottomRow.addView(remarkBtn)
        bottomRow.addView(hangupBtn)
        root.addView(bottomRow, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
        })

        dlg.setContentView(root)
        dlg.show()

        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.CALL_API_URL,
                JSONObject()
                    .put("action", "initiate_virtual_call")
                    .put("lead_id", leadId)
                    .put("emp_id", session.getEmpId())
                    .put("client_name", clientName)
            )
            apiNoteTxt.text = res.optString("message", "Official line ringing...")
            if (res.optString("status") == "success") {
                statusPill.text = "• Official Line Active"
            }
        }
    }

    // Facebook-Style Full-Screen Notification Page
    private fun showFacebookStyleNotificationsPage() {
        notifBadgeTxt.visibility = View.GONE
        val dlg = android.app.Dialog(this, android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 32, 36, 24)
            setBackgroundColor(Color.WHITE)
        }
        header.addView(TextView(this).apply {
            text = "←"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 0, 28, 0)
            setOnClickListener { dlg.dismiss() }
        })
        header.addView(TextView(this).apply {
            text = "Notifications"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        root.addView(header)

        val scroll = ScrollView(this)
        val listCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 48)
        }
        listCol.addView(TextView(this).apply {
            text = "New & Recent"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(36, 16, 36, 16)
        })

        if (recentNotifications.length() == 0) {
            listCol.addView(TextView(this).apply {
                text = "No new notifications right now."
                setTextColor(Color.parseColor("#64748B"))
                gravity = Gravity.CENTER
                setPadding(36, 80, 36, 80)
            })
        } else {
            for (i in 0 until recentNotifications.length()) {
                val n = recentNotifications.getJSONObject(i)
                val nType = n.optString("type", "LEAD")
                val nLeadId = n.optInt("lead_id", 0)
                val nTitle = n.optString("title", "")

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(36, 24, 36, 24)
                    setBackgroundColor(if (i < 4) Color.parseColor("#E7F3FF") else Color.WHITE)
                    setOnClickListener {
                        dlg.dismiss()
                        if (nType == "TEAM") {
                            startActivity(Intent(this@DashboardActivity, TeamChatActivity::class.java))
                        } else if (nType == "WHATSAPP" && nLeadId > 0) {
                            startActivity(Intent(this@DashboardActivity, WhatsAppChatActivity::class.java).putExtra("lead_id", nLeadId).putExtra("client_name", nTitle))
                        } else if (nLeadId > 0) {
                            for (j in 0 until allLeads.length()) {
                                val ld = allLeads.getJSONObject(j)
                                if (ld.optInt("id") == nLeadId) {
                                    startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).putExtra("lead_json", ld.toString()))
                                    break
                                }
                            }
                        }
                    }
                }

                val iconBadge = TextView(this).apply {
                    text = when (nType) {
                        "WHATSAPP" -> "💬"
                        "TEAM" -> "👥"
                        "GPS_ALERT" -> "📍"
                        else -> "🏠"
                    }
                    textSize = 20f
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(when (nType) {
                            "WHATSAPP" -> Color.parseColor("#25D366")
                            "TEAM" -> Color.parseColor("#1877F2")
                            "GPS_ALERT" -> Color.parseColor("#F59E0B")
                            else -> Color.parseColor("#0F172A")
                        })
                        cornerRadius = 60f
                    }
                    layoutParams = LinearLayout.LayoutParams(112, 112)
                }

                val txtCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(28, 0, 16, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                txtCol.addView(TextView(this).apply {
                    text = "$nTitle ${n.optString("sub_tag")}"
                    textSize = 14f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#0F172A"))
                })
                txtCol.addView(TextView(this).apply {
                    text = n.optString("subtitle")
                    textSize = 13f
                    setTextColor(Color.parseColor("#334155"))
                    setPadding(0, 4, 0, 4)
                })
                txtCol.addView(TextView(this).apply {
                    text = n.optString("time_ist")
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(Color.parseColor("#1877F2"))
                })

                row.addView(iconBadge)
                row.addView(txtCol)
                if (i < 4) {
                    row.addView(View(this).apply {
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#1877F2"))
                            cornerRadius = 12f
                        }
                        layoutParams = LinearLayout.LayoutParams(22, 22)
                    })
                }
                listCol.addView(row)
            }
        }
        scroll.addView(listCol)
        root.addView(scroll)
        dlg.setContentView(root)
        dlg.show()
    }

    // Native Android Phone-Style Call History Screen
    private fun showAndroidPhoneCallHistoryScreen() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.MAIN_API_URL,
                JSONObject().put("sub", "call_history").put("emp_id", session.getEmpId()).put("is_admin", session.isAdmin())
            )
            val calls = res.optJSONArray("calls") ?: JSONArray()
            val dlg = android.app.Dialog(this@DashboardActivity, android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen)
            val root = LinearLayout(this@DashboardActivity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#F8FAFC"))
            }

            val header = LinearLayout(this@DashboardActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(36, 32, 36, 24)
                setBackgroundColor(Color.WHITE)
            }
            header.addView(TextView(this@DashboardActivity).apply {
                text = "←"
                textSize = 22f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(0, 0, 28, 0)
                setOnClickListener { dlg.dismiss() }
            })
            header.addView(TextView(this@DashboardActivity).apply {
                text = "Recents (Call History)"
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            root.addView(header)

            val scroll = ScrollView(this@DashboardActivity)
            val listCol = LinearLayout(this@DashboardActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24, 16, 24, 48)
            }
            if (calls.length() == 0) {
                listCol.addView(TextView(this@DashboardActivity).apply {
                    text = "No recent call logs found."
                    setTextColor(Color.parseColor("#64748B"))
                    gravity = Gravity.CENTER
                    setPadding(24, 80, 24, 80)
                })
            } else {
                for (i in 0 until calls.length()) {
                    val c = calls.getJSONObject(i)
                    val cName = c.optString("client_name", "Customer")
                    val cLid = c.optInt("lead_id", 0)
                    val mode = c.optString("call_mode", "OUTGOING_CALL")
                    val isIn = mode.contains("INCOMING", true)
                    val initials = cName.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "C" }

                    val card = LinearLayout(this@DashboardActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(28, 24, 28, 24)
                        background = GradientDrawable().apply {
                            setColor(Color.WHITE)
                            cornerRadius = 32f
                        }
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            setMargins(0, 0, 0, 14)
                        }
                    }
                    card.addView(TextView(this@DashboardActivity).apply {
                        text = initials
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            setColor(if (isIn) Color.parseColor("#059669") else Color.parseColor("#1E293B"))
                            cornerRadius = 48f
                        }
                        layoutParams = LinearLayout.LayoutParams(92, 92)
                    })

                    val info = LinearLayout(this@DashboardActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(24, 0, 12, 0)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    info.addView(TextView(this@DashboardActivity).apply {
                        text = cName
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.parseColor("#0F172A"))
                    })
                    info.addView(TextView(this@DashboardActivity).apply {
                        text = "${if (isIn) "↙ Incoming" else "↗ Outgoing"} • ${c.optString("masked_client_hash")} • ${c.optString("time_ist")}"
                        textSize = 11f
                        setTextColor(if (isIn) Color.parseColor("#059669") else Color.parseColor("#64748B"))
                    })
                    card.addView(info)

                    card.addView(TextView(this@DashboardActivity).apply {
                        text = "📞"
                        textSize = 18f
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#DCFCE7"))
                            cornerRadius = 44f
                        }
                        layoutParams = LinearLayout.LayoutParams(88, 88)
                        setOnClickListener {
                            dlg.dismiss()
                            triggerMaskedCall(cLid, cName, "000")
                        }
                    })
                    listCol.addView(card)
                }
            }
            scroll.addView(listCol)
            root.addView(scroll)
            dlg.setContentView(root)
            dlg.show()
        }
    }

    private fun showAddLeadDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }
        val nm = EditText(this).apply { hint = "Client Full Name" }
        val ph = EditText(this).apply { hint = "10-Digit Mobile Number" }
        val pr = EditText(this).apply { hint = "Project (e.g. Upper Kharadi)" }
        box.addView(nm); box.addView(ph); box.addView(pr)

        AlertDialog.Builder(this)
            .setTitle("Add New Lead")
            .setView(box)
            .setPositiveButton("Save Lead") { _, _ ->
                lifecycleScope.launch {
                    ApiClient.postJson(
                        ApiClient.MAIN_API_URL,
                        JSONObject()
                            .put("sub", "add_lead")
                            .put("client_name", nm.text.toString())
                            .put("phone", ph.text.toString())
                            .put("project_name", pr.text.toString())
                            .put("assigned_to", session.getEmpId())
                    )
                    loadDashboardData()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun startRealtimePolling() {
        lifecycleScope.launch {
            while (isActive) {
                val res = ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject()
                        .put("sub", "check_alerts")
                        .put("emp_id", session.getEmpId())
                        .put("is_admin", session.isAdmin())
                )
                if (res.optString("status") == "success") {
                    recentNotifications = res.optJSONArray("notifications") ?: JSONArray()
                    val latestLead = res.optJSONObject("latest_lead")
                    if (latestLead != null) {
                        val lid = latestLead.optInt("id", 0)
                        if (lid > 0 && session.getLastLeadId() in 1 until lid) {
                            notifBadgeTxt.visibility = View.VISIBLE
                            loadDashboardData()
                        }
                        if (lid > 0) session.setLastLeadId(lid)
                    }
                    val latestWa = res.optJSONObject("latest_wa")
                    if (latestWa != null) {
                        val wid = latestWa.optInt("id", 0)
                        if (wid > 0 && session.getLastWaId() in 1 until wid) {
                            notifBadgeTxt.visibility = View.VISIBLE
                        }
                        if (wid > 0) session.setLastWaId(wid)
                    }
                    val latestTeam = res.optJSONObject("latest_team")
                    if (latestTeam != null) {
                        val tid = latestTeam.optInt("id", 0)
                        val senderId = latestTeam.optInt("sender_id", 0)
                        if (tid > 0 && senderId != session.getEmpId() && session.getLastTeamId() in 1 until tid) {
                            notifBadgeTxt.visibility = View.VISIBLE
                        }
                        if (tid > 0) session.setLastTeamId(tid)
                    }
                }
                delay(15000)
            }
        }
    }

    private fun uploadProfilePhoto(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bmp = MediaStore.Images.Media.getBitmap(contentResolver, uri)
                val scaled = Bitmap.createScaledBitmap(bmp, 320, 320, true)
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 80, baos)
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                val res = ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject().put("sub", "upload_photo_b64").put("emp_id", session.getEmpId()).put("image_b64", b64)
                )
                val newUrl = res.optString("photo_url", "")
                if (newUrl.isNotEmpty()) {
                    session.updatePhotoUrl(newUrl)
                    withContext(Dispatchers.Main) { loadAvatarImage(newUrl) }
                }
            } catch (_: Exception) {}
        }
    }

    private fun loadAvatarImage(urlStr: String) {
        if (urlStr.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bmp = BitmapFactory.decodeStream(URL(urlStr).openStream())
                if (bmp != null) {
                    withContext(Dispatchers.Main) { avatarImg.setImageBitmap(bmp) }
                }
            } catch (_: Exception) {}
        }
    }

    private fun performLogout() {
        lifecycleScope.launch {
            if (!session.isAdmin() && session.getEmpId() > 0) {
                ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject().put("sub", "logout").put("emp_id", session.getEmpId())
                )
                stopService(Intent(this@DashboardActivity, LocationTrackingService::class.java))
            }
            session.logout()
            startActivity(Intent(this@DashboardActivity, LoginActivity::class.java))
            finish()
        }
    }
}