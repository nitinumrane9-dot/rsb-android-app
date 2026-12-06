package com.rsb.telecrm

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class LiveMapActivity : AppCompatActivity() {
    private var empId = 0
    private var isAdmin = true
    private var mapInitialized = false
    private lateinit var webMap: WebView
    private lateinit var layoutCards: LinearLayout
    private val mapPollHandler = Handler(Looper.getMainLooper())
    private val mapPollTask = object : Runnable {
        override fun run() {
            loadMapAndStaff(false)
            mapPollHandler.postDelayed(this, 6000)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_map)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", true)

        webMap = findViewById(R.id.webLiveStaffMap)
        layoutCards = findViewById(R.id.layoutMapStaffCards)
        webMap.settings.javaScriptEnabled = true

        findViewById<View>(R.id.btnBackLiveMap).setOnClickListener { finish() }
        findViewById<View>(R.id.btnRefreshLiveMap).setOnClickListener {
            mapInitialized = false
            loadMapAndStaff(true)
        }

        loadMapAndStaff(true)
        mapPollHandler.postDelayed(mapPollTask, 6000)
    }

    override fun onDestroy() {
        mapPollHandler.removeCallbacks(mapPollTask)
        super.onDestroy()
    }

    private fun loadMapAndStaff(forceReloadMap: Boolean) {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=1&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                val emps = res.optJSONArray("employees") ?: JSONArray()
                val geoObj = res.optJSONObject("office_geo")
                val officeLat = geoObj?.optDouble("lat", 18.5569678) ?: 18.5569678
                val officeLng = geoObj?.optDouble("lng", 73.9548516) ?: 73.9548516
                val officeRad = geoObj?.optInt("radius", 100) ?: 100
                findViewById<TextView>(R.id.tvLiveMapSubtitle).text = "Live Swiggy-Style Tracking • ${officeRad}m Office Boundary"

                layoutCards.removeAllViews()
                val markersJs = StringBuilder()
                val liveUpdateJs = StringBuilder()

                for (i in 0 until emps.length()) {
                    val e = emps.getJSONObject(i)
                    val eid = e.optInt("id", i)
                    val nm = e.optString("emp_name", "Staff")
                    val rl = e.optString("emp_role", "Advisor")
                    val zn = e.optString("location_zone", "Location pending")
                    val sn = e.optString("last_seen_ist", "Never")
                    val lat = e.optDouble("last_lat", 0.0)
                    val lng = e.optDouble("last_lng", 0.0)
                    val online = e.optBoolean("is_online", false)
                    val photoUrl = e.optString("emp_photo", "")
                    val routeArr = e.optJSONArray("route_points")
                    val gpsTxt = if (online && e.optInt("gps_enabled", 0) == 1) "GPS ON" else "GPS OFF"
                    val bat = e.optInt("battery_pct", -1)
                    val batStr = if (bat >= 0) "$bat%" else "N/A"

                    if (lat != 0.0 && lng != 0.0) {
                        val safeNm = nm.replace("'", "")
                        val ini = safeNm.take(2).uppercase()
                        val safeZn = zn.replace("'", "")
                        val ringColor = if (online) "#10B981" else "#EF4444"
                        val stTag = if (online) "🟢 LIVE" else "🔴 OFFLINE"
                        val innerHtml = if (photoUrl.startsWith("http")) {
                            "<img src='$photoUrl' style='width:42px;height:42px;border-radius:50%;object-fit:cover;border:3px solid $ringColor;box-shadow:0 3px 10px rgba(0,0,0,0.45);'/>"
                        } else {
                            "<div style='width:42px;height:42px;border-radius:50%;background:#111834;color:#F5B841;font-weight:900;font-size:14px;display:flex;align-items:center;justify-content:center;border:3px solid $ringColor;box-shadow:0 3px 10px rgba(0,0,0,0.45);'>$ini</div>"
                        }
                        val routeStr = routeArr?.toString() ?: "[[$lat,$lng]]"

                        markersJs.append("var icon_$eid = L.divIcon({className:'', html:\"$innerHtml\", iconSize:[46,46], iconAnchor:[23,23]});\n")
                        markersJs.append("window.empMarkers[$eid] = L.marker([$lat, $lng], {icon: icon_$eid}).addTo(map).bindPopup('<b>$safeNm ($stTag)</b><br>$safeZn');\n")
                        markersJs.append("window.empRoutes[$eid] = L.polyline($routeStr, {color:'#2563EB', weight:5, opacity:0.9}).addTo(map);\n")

                        liveUpdateJs.append("if(window.empMarkers[$eid]){ window.empMarkers[$eid].setLatLng([$lat, $lng]); window.empMarkers[$eid].setPopupContent('<b>$safeNm ($stTag)</b><br>$safeZn'); } if(window.empRoutes[$eid]){ window.empRoutes[$eid].setLatLngs($routeStr); }\n")
                    }

                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(32, 24, 32, 24)
                        setBackgroundResource(R.drawable.bg_card_white)
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.setMargins(0, 0, 0, 16)
                        layoutParams = lp
                        setOnClickListener {
                            if (lat != 0.0 && lng != 0.0) {
                                webMap.evaluateJavascript("map.setView([$lat, $lng], 17);", null)
                            }
                        }
                    }

                    val av = TextView(this).apply {
                        text = nm.take(2).uppercase()
                        setTextColor(if (online) 0xFF065F46.toInt() else 0xFF991B1B.toInt())
                        setBackgroundResource(if (online) R.drawable.bg_bento_mint else R.drawable.bg_bento_peach)
                        gravity = Gravity.CENTER
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        layoutParams = LinearLayout.LayoutParams(104, 104)
                    }
                    card.addView(av)

                    val info = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(24, 0, 12, 0)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val t1 = TextView(this).apply {
                        text = "$nm ($rl)"
                        setTextColor(0xFF111834.toInt())
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val t2 = TextView(this).apply {
                        text = "📍 $zn\n◎ $gpsTxt • 🔋 $batStr • Seen $sn"
                        setTextColor(if (online) 0xFF475569.toInt() else 0xFFB91C1C.toInt())
                        textSize = 11f
                    }
                    info.addView(t1)
                    info.addView(t2)
                    card.addView(info)
                    layoutCards.addView(card)
                }

                if (!mapInitialized || forceReloadMap) {
                    mapInitialized = true
                    val html = """
                        <!DOCTYPE html>
                        <html>
                        <head>
                            <meta name="viewport" content="width=device-width, initial-scale=1.0">
                            <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
                            <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                            <style>html, body, #map { height: 100%; margin: 0; padding: 0; }</style>
                        </head>
                        <body>
                            <div id="map"></div>
                            <script>
                                window.empMarkers = {};
                                window.empRoutes = {};
                                var map = L.map('map').setView([$officeLat, $officeLng], 15);
                                L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}', { maxZoom: 20, attribution: 'Google Maps' }).addTo(map);
                                L.circle([$officeLat, $officeLng], { color: '#059669', fillColor: '#10B981', fillOpacity: 0.25, radius: $officeRad }).addTo(map).bindPopup('<b>RSB Office Boundary (${officeRad}m)</b>');
                                $markersJs
                            </script>
                        </body>
                        </html>
                    """.trimIndent()
                    webMap.loadDataWithBaseURL("https://unpkg.com", html, "text/html", "UTF-8", null)
                } else {
                    webMap.evaluateJavascript(liveUpdateJs.toString(), null)
                }
            }
        }
    }
}