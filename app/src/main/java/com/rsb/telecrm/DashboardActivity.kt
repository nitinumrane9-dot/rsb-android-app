package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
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
    private var officeLat = 18.5569678
    private var officeLng = 73.9548516
    private var officeRad = 100
    private var activeFilter = "ALL"
    private var isAdmin = false
    private var empId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        val empName = prefs.getString("emp_name", "RSB Advisor") ?: "RSB Advisor"
        val empRole = prefs.getString("emp_role", "Presales") ?: "Presales"
        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val savedPhoto = prefs.getString("emp_photo", "") ?: ""

        if (!isAdmin && empId > 0) {
            val svcIntent = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svcIntent)
            } else {
                startService(svcIntent)
            }
        }

        val drawer = findViewById<DrawerLayout>(R.id.drawerLayout)
        findViewById<TextView>(R.id.btnOpenMenu).setOnClickListener {
            drawer.openDrawer(GravityCompat.START)
        }

        findViewById<TextView>(R.id.tvEmpName).text = empName
        findViewById<TextView>(R.id.tvEmpRoleLine).text = "$empRole • $vLine"
        findViewById<TextView>(R.id.tvDrawerHeaderName).text = if (isAdmin) "RSB REAL ESTATE" else empName
        findViewById<TextView>(R.id.tvDrawerHeaderSub).text = if (isAdmin) "Admin & Tele-CRM Panel" else "$empRole • $vLine"

        val parts = empName.trim().split(" ")
        val initials = ((parts.getOrNull(0)?.take(1) ?: "R") + (parts.getOrNull(1)?.take(1) ?: "S")).uppercase()
        findViewById<TextView>(R.id.tvEmpInitials).text = initials
        if (savedPhoto.isNotEmpty()) loadAvatarImage(savedPhoto)

        if (isAdmin) {
            findViewById<LinearLayout>(R.id.cardAdminLiveMap).visibility = View.VISIBLE
            findViewById<TextView>(R.id.tvActivityTitle).text = "Admin Overview"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Live Employee GPS & Field Status"
            findViewById<TextView>(R.id.tvEmpLiveBadge).text = "● Admin Live Radar Active"
            val wvMini = findViewById<WebView>(R.id.wvAdminMiniMap)
            wvMini.settings.javaScriptEnabled = true
            findViewById<TextView>(R.id.btnExpandLiveMap).setOnClickListener {
                startActivity(Intent(this, LiveMapActivity::class.java))
            }
        }

        buildSideDrawerMenu(drawer)

        findViewById<TextView>(R.id.btnTopBell).setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        val etSearch = findViewById<EditText>(R.id.etSearchLeads)
        val scroll = findViewById<ScrollView>(R.id.mainScroll)
        findViewById<TextView>(R.id.btnTopSearch).setOnClickListener {
            scroll.smoothScrollTo(0, etSearch.top)
            etSearch.requestFocus()
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { renderDynamicCards() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        findViewById<LinearLayout>(R.id.cardHotLeads).setOnClickListener {
            activeFilter = "HOT"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Hot Lead"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<LinearLayout>(R.id.cardNewLeads).setOnClickListener {
            activeFilter = "NEW"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays New Lead"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<LinearLayout>(R.id.cardCallDone).setOnClickListener {
            activeFilter = "DONE"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Call Done"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<LinearLayout>(R.id.cardNotInterested).setOnClickListener {
            activeFilter = "NOT_INT"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Not Interested"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<LinearLayout>(R.id.cardTodaysFollowup).setOnClickListener {
            activeFilter = "FOLLOWUP"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Follow-ups"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<LinearLayout>(R.id.boxDueToday).setOnClickListener {
            activeFilter = "FOLLOWUP"
            findViewById<TextView>(R.id.tvSectionHeading).text = "Todays Follow-ups"
            renderDynamicCards()
            scroll.smoothScrollTo(0, etSearch.top)
        }
        findViewById<TextView>(R.id.btnShowAllLeads).setOnClickListener {
            activeFilter = "ALL"
            findViewById<TextView>(R.id.tvSectionHeading).text = if (isAdmin) "Live Employee GPS & Field Status" else "My Leads"
            renderDynamicCards()
        }

        findViewById<TextView>(R.id.navHome).setOnClickListener {
            activeFilter = "ALL"
            loadDashboardData()
        }
        findViewById<TextView>(R.id.navTeam).setOnClickListener {
            startActivity(Intent(this, TeamHubActivity::class.java))
        }
        findViewById<TextView>(R.id.navCalls).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<TextView>(R.id.navRadarOrVisits).setOnClickListener {
            if (isAdmin) {
                startActivity(Intent(this, LiveMapActivity::class.java))
            } else {
                activeFilter = "FOLLOWUP"
                renderDynamicCards()
            }
        }
        findViewById<TextView>(R.id.navWhatsApp).setOnClickListener {
            startActivity(Intent(this, WhatsAppListActivity::class.java))
        }

        val swipe = findViewById<SwipeRefreshLayout>(R.id.swipeRefresh)
        swipe.setOnRefreshListener {
            loadDashboardData()
            swipe.isRefreshing = false
        }

        loadDashboardData()
    }

    override fun onResume() {
        super.onResume()
        loadDashboardData()
    }

    private fun buildSideDrawerMenu(drawer: DrawerLayout) {
        val box = findViewById<LinearLayout>(R.id.llDrawerMenuItems)
        box.removeAllViews()

        val items = if (isAdmin) {
            listOf(
                Triple("📊 Dashboard & Overview", "HOME", ""),
                Triple("📍 Live Employee GPS Radar", "MAP", ""),
                Triple("📘 Meta / FB Lead Ads", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=fb_leads"),
                Triple("📈 Ads Manager Report", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=ads_manager"),
                Triple("👥 Manage Employees", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_employees"),
                Triple("🎧 Manage Leads", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=crm_leads"),
                Triple("🌐 Manage Landing Pages", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=landing_pages"),
                Triple("🏦 Home Loan Leads", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=home_loans"),
                Triple("🏢 Department Management", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=departments"),
                Triple("🎖️ Designation Management", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=designations"),
                Triple("🌳 Employee Hierarchy", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=hierarchy"),
                Triple("📅 Site Visit Calendar", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=site_visits"),
                Triple("🖥️ Manage Website", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=manage_website"),
                Triple("🔐 My Account & Login Activity", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=login_activity"),
                Triple("📑 Reports, AI Audit & Kits", "WEB", "https://rsb.magnacitypune.com/admin_dashboard.php?tab=reports"),
                Triple("💬 WhatsApp Cloud Chats", "WA", ""),
                Triple("🔔 Live Radar Notifications", "NOTIF", ""),
                Triple("🚪 Logout", "LOGOUT", "")
            )
        } else {
            listOf(
                Triple("🏠 My Dashboard", "HOME", ""),
                Triple("📋 All My Leads", "ALL_LEADS", ""),
                Triple("📅 Todays Follow-up", "FOLLOWUP", ""),
                Triple("💬 WhatsApp Chats", "WA", ""),
                Triple("📞 Recent Call Logs", "CALLS", ""),
                Triple("👥 Team Group & Colleague Hub", "TEAM", ""),
                Triple("☎️ Staff Directory & Call", "STAFF", ""),
                Triple("🔔 Notifications", "NOTIF", ""),
                Triple("🚪 Logout", "LOGOUT", "")
            )
        }

        for ((label, act, url) in items) {
            val tv = TextView(this).apply {
                text = label
                setTextColor(if (act == "LOGOUT") Color.parseColor("#FCA5A5") else Color.WHITE)
                textSize = 13.5f
                setPadding(24, 24, 24, 24)
                setOnClickListener {
                    drawer.closeDrawer(GravityCompat.START)
                    when (act) {
                        "HOME" -> { activeFilter = "ALL"; renderDynamicCards() }
                        "ALL_LEADS" -> { activeFilter = "ALL"; renderDynamicCards() }
                        "FOLLOWUP" -> { activeFilter = "FOLLOWUP"; renderDynamicCards() }
                        "MAP" -> startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java))
                        "WA" -> startActivity(Intent(this@DashboardActivity, WhatsAppListActivity::class.java))
                        "CALLS" -> startActivity(Intent(this@DashboardActivity, CallHistoryActivity::class.java))
                        "TEAM" -> startActivity(Intent(this@DashboardActivity, TeamHubActivity::class.java))
                        "STAFF" -> startActivity(Intent(this@DashboardActivity, StaffDirectoryActivity::class.java))
                        "NOTIF" -> startActivity(Intent(this@DashboardActivity, NotificationsActivity::class.java))
                        "WEB" -> startActivity(Intent(this@DashboardActivity, WebAdminModuleActivity::class.java).apply {
                            putExtra("title", label)
                            putExtra("url", url)
                        })
                        "LOGOUT" -> performLogout()
                    }
                }
            }
            box.addView(tv)
        }
    }

    private fun performLogout() {
        stopService(Intent(this, LocationTrackingService::class.java))
        Thread {
            if (!isAdmin && empId > 0) {
                ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                    put("sub", "logout")
                    put("emp_id", empId)
                })
            }
            runOnUiThread {
                ApiClient.clearSession(this)
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
        }.start()
    }

    private fun loadAvatarImage(urlStr: String) {
        Thread {
            try {
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                val bmp = BitmapFactory.decodeStream(conn.inputStream)
                if (bmp != null) {
                    runOnUiThread {
                        val iv = findViewById<ImageView>(R.id.ivEmpAvatar)
                        iv.setImageBitmap(bmp)
                        iv.visibility = View.VISIBLE
                        findViewById<TextView>(R.id.tvEmpInitials).visibility = View.GONE
                    }
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun loadDashboardData() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "dashboard")
                put("emp_id", empId)
                put("is_admin", isAdmin)
            })
            runOnUiThread {
                if (res.optString("status") == "success") {
                    val geo = res.optJSONObject("office_geo")
                    if (geo != null) {
                        officeLat = geo.optDouble("lat", 18.5569678)
                        officeLng = geo.optDouble("lng", 73.9548516)
                        officeRad = geo.optInt("radius", 100)
                    }

                    val photo = res.optString("emp_photo", "")
                    if (photo.isNotEmpty()) loadAvatarImage(photo)

                    if (!isAdmin) {
                        val z = res.optString("emp_zone", "Acquiring GPS...")
                        val badge = findViewById<TextView>(R.id.tvEmpLiveBadge)
                        badge.text = "● $z"
                        if (z.contains("Out of Office", true)) {
                            badge.setBackgroundColor(Color.parseColor("#FEF3C7"))
                            badge.setTextColor(Color.parseColor("#B45309"))
                        } else {
                            badge.setBackgroundColor(Color.parseColor("#DCFCE7"))
                            badge.setTextColor(Color.parseColor("#15803D"))
                        }
                    }

                    val st = res.optJSONObject("stats")
                    if (st != null) {
                        findViewById<TextView>(R.id.tvStatTotal).text = st.optInt("valid_leads", 0).toString()
                        findViewById<TextView>(R.id.tvStatDueToday).text = st.optInt("due_today", 0).toString()
                        findViewById<TextView>(R.id.tvTodaysFollowupBadge).text = st.optInt("due_today", 0).toString()
                        findViewById<TextView>(R.id.tvStatOverdue).text = st.optInt("overdue", 0).toString()
                        findViewById<TextView>(R.id.tvBentoHot).text = st.optInt("today_hot", 0).toString()
                        findViewById<TextView>(R.id.tvBentoNew).text = st.optInt("today_new", 0).toString()
                        findViewById<TextView>(R.id.tvBentoDone).text = st.optInt("today_call_done", 0).toString()
                        findViewById<TextView>(R.id.tvBentoNotInt).text = st.optInt("not_interested", 0).toString()
                    }

                    allLeads = res.optJSONArray("leads") ?: JSONArray()
                    allEmployees = res.optJSONArray("employees") ?: JSONArray()

                    if (isAdmin) {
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
            <style>html,body,#map{margin:0;padding:0;width:100%;height:100%;}</style>
            </head><body><div id="map"></div><script>
            var map = L.map('map', {zoomControl:false}).setView([$officeLat, $officeLng], 15);
            L.tileLayer('https://mt1.google.com/vt/lyrs=m&x={x}&y={y}&z={z}', {maxZoom: 20}).addTo(map);
            L.circle([$officeLat, $officeLng], {radius: $officeRad, color: '#16a34a', fillColor: '#22c55e', fillOpacity: 0.2}).addTo(map);
            var emps = $empJson;
            var bounds = [[$officeLat, $officeLng]];
            emps.forEach(function(e){
                if(e.last_lat && e.last_lng && Math.abs(e.last_lat) > 0.1){
                    bounds.push([e.last_lat, e.last_lng]);
                    var color = e.is_online ? '#16a34a' : '#dc2626';
                    var photoHtml = e.emp_photo ? '<img src="'+e.emp_photo+'" style="width:32px;height:32px;border-radius:50%;object-fit:cover;border:2px solid '+color+';">' : '<div style="width:32px;height:32px;border-radius:50%;background:'+color+';color:#fff;font-weight:bold;display:flex;align-items:center;justify-content:center;font-size:11px;">'+e.emp_name.substring(0,2)+'</div>';
                    var icon = L.divIcon({html: photoHtml, className: '', iconSize: [34, 34]});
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
                val zone = e.optString("location_zone", "Offline")
                val bat = e.optInt("battery_pct", -1)
                val seen = e.optString("last_seen_ist", "")

                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundResource(R.drawable.bg_white_card)
                    setPadding(36, 30, 36, 30)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, 0, 0, 20)
                    }
                    setOnClickListener {
                        startActivity(Intent(this@DashboardActivity, LiveMapActivity::class.java).apply {
                            putExtra("focus_emp_id", e.optInt("id", 0))
                        })
                    }
                }
                val tv1 = TextView(this).apply {
                    text = "$name (${e.optString("emp_role", "Presales")})"
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 15f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                }
                val tv2 = TextView(this).apply {
                    text = (if (on) "🟢 ONLINE • " else "🔴 OFFLINE • ") + zone + (if (bat > 0) " • 🔋$bat%" else "") + " • Seen $seen"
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
            val cname = l.optString("client_name", "Buyer")
            val proj = l.optString("project_name", "Upper Kharadi")
            val st = l.optString("status", "New Lead")
            val prio = l.optString("priority", "Hot")
            val fDate = l.optString("followup_date", "")

            if (activeFilter == "HOT" && !prio.contains("Hot", true)) continue
            if (activeFilter == "NEW" && !st.contains("New", true)) continue
            if (activeFilter == "DONE" && st.contains("New", true)) continue
            if (activeFilter == "NOT_INT" && !st.contains("Not Interested", true)) continue
            if (activeFilter == "FOLLOWUP" && fDate != todayStr) continue

            if (q.isNotEmpty() && !cname.lowercase().contains(q) && !proj.lowercase().contains(q)) continue

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_white_card)
                setPadding(36, 30, 36, 30)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 20)
                }
                setOnClickListener {
                    startActivity(Intent(this@DashboardActivity, LeadDetailActivity::class.java).apply {
                        putExtra("lead_json", l.toString())
                    })
                }
            }
            val tvTop = TextView(this).apply {
                text = "$st  •  #LEAD-${l.optInt("id", 0)}"
                setTextColor(Color.parseColor("#15803D"))
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvName = TextView(this).apply {
                text = cname
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 6, 0, 4)
            }
            val tvSub = TextView(this).apply {
                text = "$proj • ${l.optString("bhk", "2/3 BHK")} • ${l.optString("budget", "70 Lacs+")}"
                setTextColor(Color.parseColor("#475569"))
                textSize = 12f
            }
            card.addView(tvTop)
            card.addView(tvName)
            card.addView(tvSub)
            container.addView(card)
        }
    }
}