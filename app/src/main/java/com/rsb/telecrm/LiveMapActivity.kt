package com.rsb.telecrm

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class LiveMapActivity : AppCompatActivity() {

    private lateinit var wvMap: WebView
    private lateinit var llEmpCards: LinearLayout
    private var focusEmpId = 0
    private val mapPollHandler = Handler(Looper.getMainLooper())

    private val mapPollRunnable = object : Runnable {
        override fun run() {
            refreshRadarData()
            mapPollHandler.postDelayed(this, 6000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        focusEmpId = intent.getIntExtra("focus_emp_id", 0)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F8FAFC"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#050A30"))
            setPadding(32, 36, 32, 36)
        }
        val btnBack = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(0, 0, 28, 0)
            setOnClickListener { finish() }
        }
        val tvTitle = TextView(this).apply {
            text = "Live Employee GPS & Route Radar"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        header.addView(btnBack)
        header.addView(tvTitle)
        root.addView(header)

        wvMap = WebView(this).apply {
            settings.javaScriptEnabled = true
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 780)
        }
        root.addView(wvMap)

        llEmpCards = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 24, 28, 24)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(llEmpCards) }
        root.addView(scroll)

        setContentView(root)
        mapPollHandler.post(mapPollRunnable)
    }

    override fun onDestroy() {
        mapPollHandler.removeCallbacks(mapPollRunnable)
        super.onDestroy()
    }

    private fun refreshRadarData() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "dashboard")
                put("is_admin", true)
            })
            runOnUiThread {
                if (res.optString("status") == "success") {
                    val geo = res.optJSONObject("office_geo") ?: JSONObject()
                    val oLat = geo.optDouble("lat", 18.5569678)
                    val oLng = geo.optDouble("lng", 73.9548516)
                    val oRad = geo.optInt("radius", 100)
                    val emps = res.optJSONArray("employees") ?: JSONArray()
                    renderFullMap(oLat, oLng, oRad, emps)
                    renderStaffList(emps)
                }
            }
        }.start()
    }

    private fun renderFullMap(oLat: Double, oLng: Double, oRad: Int, emps: JSONArray) {
        val empJson = emps.toString()
        val html = """
            <!DOCTYPE html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0">
            <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
            <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
            <style>html,body,#map{margin:0;padding:0;width:100%;height:100%;}</style>
            </head><body><div id="map"></div><script>
            var map = L.map('map').setView([$oLat, $oLng], 15);
            L.tileLayer('https://mt1.google.com/vt/lyrs=m&x={x}&y={y}&z={z}', {maxZoom: 20}).addTo(map);
            L.circle([$oLat, $oLng], {radius: $oRad, color: '#16a34a', fillColor: '#22c55e', fillOpacity: 0.2}).addTo(map);
            L.marker([$oLat, $oLng]).addTo(map).bindPopup('<b>RSB Head Office (${oRad}m Boundary)</b>');
            var emps = $empJson;
            var focusId = $focusEmpId;
            var bounds = [[$oLat, $oLng]];
            emps.forEach(function(e){
                if(e.last_lat && e.last_lng && Math.abs(e.last_lat) > 0.1){
                    bounds.push([e.last_lat, e.last_lng]);
                    var color = e.is_online ? '#16a34a' : '#dc2626';
                    var photoHtml = e.emp_photo ? '<img src="'+e.emp_photo+'" style="width:38px;height:38px;border-radius:50%;object-fit:cover;border:3px solid '+color+';box-shadow:0 2px 6px rgba(0,0,0,0.4);">' : '<div style="width:38px;height:38px;border-radius:50%;background:'+color+';color:#fff;font-weight:bold;display:flex;align-items:center;justify-content:center;font-size:12px;border:2px solid #fff;">'+e.emp_name.substring(0,2)+'</div>';
                    var icon = L.divIcon({html: photoHtml, className: '', iconSize: [40, 40]});
                    var mk = L.marker([e.last_lat, e.last_lng], {icon: icon}).addTo(map).bindPopup('<b>'+e.emp_name+'</b><br>'+e.location_zone);
                    if(focusId === e.id){ map.setView([e.last_lat, e.last_lng], 17); mk.openPopup(); }
                    if(Array.isArray(e.route_points) && e.route_points.length > 1){
                        L.polyline(e.route_points, {color: '#2563eb', weight: 5, opacity: 0.85}).addTo(map);
                    }
                }
            });
            if(focusId === 0 && bounds.length > 1) map.fitBounds(bounds, {padding:[30,30]});
            </script></body></html>
        """.trimIndent()
        wvMap.loadDataWithBaseURL("https://rsb.magnacitypune.com/", html, "text/html", "UTF-8", null)
    }

    private fun renderStaffList(emps: JSONArray) {
        llEmpCards.removeAllViews()
        for (i in 0 until emps.length()) {
            val e = emps.getJSONObject(i)
            val on = e.optBoolean("is_online", false)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_white_card)
                setPadding(32, 24, 32, 24)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 16)
                }
                setOnClickListener {
                    focusEmpId = e.optInt("id", 0)
                    refreshRadarData()
                }
            }
            val t1 = TextView(this).apply {
                text = "${e.optString("emp_name")} (${e.optString("emp_role")})"
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val t2 = TextView(this).apply {
                text = (if (on) "🟢 ONLINE • " else "🔴 OFFLINE • ") + e.optString("location_zone") + " • Seen ${e.optString("last_seen_ist")}"
                setTextColor(if (on) Color.parseColor("#15803D") else Color.parseColor("#DC2626"))
                textSize = 12f
                setPadding(0, 6, 0, 0)
            }
            card.addView(t1)
            card.addView(t2)
            llEmpCards.addView(card)
        }
    }
}