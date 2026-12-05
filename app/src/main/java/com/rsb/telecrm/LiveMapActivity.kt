package com.rsb.telecrm

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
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
    private lateinit var webMap: WebView
    private lateinit var layoutCards: LinearLayout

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
        findViewById<View>(R.id.btnRefreshLiveMap).setOnClickListener { loadMapAndStaff() }

        loadMapAndStaff()
    }

    private fun loadMapAndStaff() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=1&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                val emps = res.optJSONArray("employees") ?: JSONArray()
                layoutCards.removeAllViews()
                val markersJs = StringBuilder()
                val officeLat = 18.5569678
                val officeLng = 73.9548516

                for (i in 0 until emps.length()) {
                    val e = emps.getJSONObject(i)
                    val nm = e.optString("emp_name", "Staff")
                    val rl = e.optString("emp_role", "Advisor")
                    val zn = e.optString("location_zone", "Location pending")
                    val sn = e.optString("last_seen_ist", "Never")
                    val lat = e.optDouble("last_lat", 0.0)
                    val lng = e.optDouble("last_lng", 0.0)
                    val online = e.optBoolean("is_online", false)
                    val gpsTxt = if (online && e.optInt("gps_enabled", 0) == 1) "GPS ON" else "GPS OFF"
                    val bat = e.optInt("battery_pct", -1)
                    val batStr = if (bat >= 0) "$bat%" else "N/A"

                    if (online && lat != 0.0 && lng != 0.0) {
                        val safeNm = nm.replace("'", "")
                        val safeZn = zn.replace("'", "")
                        markersJs.append("var m_$i = L.marker([$lat, $lng]).addTo(map).bindPopup('<b>$safeNm</b><br>$safeZn');\n")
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
                            var map = L.map('map').setView([$officeLat, $officeLng], 15);
                            L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
                            L.circle([$officeLat, $officeLng], { color: '#059669', fillColor: '#10B981', fillOpacity: 0.25, radius: 30 }).addTo(map).bindPopup('<b>RSB Office Boundary (30m)</b>');
                            $markersJs
                        </script>
                    </body>
                    </html>
                """.trimIndent()
                webMap.loadDataWithBaseURL("https://unpkg.com", html, "text/html", "UTF-8", null)
            }
        }
    }
}