package com.rsb.telecrm

import android.content.Context
import android.os.Bundle
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class LiveMapActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var layoutStaffList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_map)

        webView = findViewById(R.id.webViewLiveMap)
        layoutStaffList = findViewById(R.id.layoutMapStaffList)
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true

        findViewById<TextView>(R.id.btnBackMap).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnRefreshMap).setOnClickListener { loadMapLocations() }

        loadMapLocations()
    }

    private fun loadMapLocations() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                val emps = res.optJSONArray("employees") ?: JSONArray()
                layoutStaffList.removeAllViews()
                val markersJs = StringBuilder()

                for (i in 0 until emps.length()) {
                    val e = emps.getJSONObject(i)
                    val nm = e.optString("emp_name", "Staff")
                    val rl = e.optString("emp_role", "Presales")
                    val zn = e.optString("location_zone", "Location pending")
                    val lat = e.optDouble("last_lat", 0.0)
                    val lng = e.optDouble("last_lng", 0.0)
                    val online = e.optBoolean("is_online", false)
                    val gpsTxt = if (e.optInt("gps_enabled", 0) == 1) "GPS ON" else "GPS OFF"
                    val bat = e.optInt("battery_pct", -1)
                    val batStr = if (bat >= 0) "$bat%" else "N/A"

                    if (lat != 0.0 && lng != 0.0) {
                        val safeNm = nm.replace("'", "")
                        val safeZn = zn.replace("'", "")
                        markersJs.append("var m_$i = L.marker([$lat, $lng]).addTo(map).bindPopup('<b>$safeNm</b><br>$safeZn');\n")
                    }

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(30, 22, 30, 22)
                        setBackgroundResource(R.drawable.bg_card_white)
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.setMargins(0, 0, 0, 14)
                        layoutParams = lp
                        setOnClickListener {
                            if (lat != 0.0 && lng != 0.0) {
                                webView.evaluateJavascript("map.setView([$lat, $lng], 17); m_$i.openPopup();", null)
                            }
                        }
                    }

                    val av = TextView(this).apply {
                        text = nm.take(2).uppercase()
                        gravity = android.view.Gravity.CENTER
                        setTextColor(0xFF111834.toInt())
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setBackgroundResource(if (online) R.drawable.bg_bento_mint else R.drawable.bg_bento_peach)
                        layoutParams = LinearLayout.LayoutParams(96, 96)
                    }
                    row.addView(av)

                    val col = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(24, 0, 12, 0)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    col.addView(TextView(this).apply {
                        text = "$nm ($rl)"
                        setTextColor(0xFF111834.toInt())
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    })
                    col.addView(TextView(this).apply {
                        text = "📍 $zn\n◎ $gpsTxt • 🔋 $batStr • Seen ${e.optString("last_seen_ist")}"
                        setTextColor(0xFF475569.toInt())
                        textSize = 11f
                    })
                    row.addView(col)
                    layoutStaffList.addView(row)
                }

                val htmlMap = """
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
var officeLat = 18.5569678, officeLng = 73.9548516;
var map = L.map('map').setView([officeLat, officeLng], 15);
L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
L.circle([officeLat, officeLng], { color: '#059669', fillColor: '#10b981', fillOpacity: 0.25, radius: 35 }).addTo(map);
L.marker([officeLat, officeLng]).addTo(map).bindPopup('<b>RSB Head Office (30m Boundary)</b>').openPopup();
$markersJs
</script>
</body>
</html>
                """.trimIndent()
                webView.loadDataWithBaseURL("https://unpkg.com/", htmlMap, "text/html", "UTF-8", null)
            }
        }
    }
}