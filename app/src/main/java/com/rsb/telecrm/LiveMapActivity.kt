package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class LiveMapActivity : AppCompatActivity() {

    private lateinit var wvMap: WebView
    private lateinit var llEmpCards: LinearLayout
    private var mapLoaded = false
    private val mapPollHandler = Handler(Looper.getMainLooper())
    private var focusEmpId = 0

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
            setBackgroundColor(Color.parseColor("#F4F5F7"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#050A30"))
            setPadding(32, 34, 32, 34)
        }
        val btnBack = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 22f
            setPadding(0, 0, 28, 0)
            setOnClickListener { finish() }
        }
        val title = TextView(this).apply {
            text = "Google Maps Live GPS & Route Radar"
            setTextColor(Color.WHITE)
            textSize = 16.5f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSync = TextView(this).apply {
            text = "↻ Live"
            setTextColor(Color.parseColor("#050A30"))
            setBackgroundColor(Color.parseColor("#FACC15"))
            setPadding(24, 10, 24, 10)
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setOnClickListener { refreshRadarData() }
        }
        header.addView(btnBack)
        header.addView(title)
        header.addView(btnSync)
        root.addView(header)

        wvMap = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 860)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
        }
        root.addView(wvMap)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        llEmpCards = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 22, 28, 28)
        }
        scroll.addView(llEmpCards)
        root.addView(scroll)

        setContentView(root)
        mapPollHandler.post(mapPollRunnable)
    }

    private fun refreshRadarData() {
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "dashboard")
                put("emp_id", prefs.getInt("emp_id", 0))
                put("is_admin", true)
            })
            runOnUiThread {
                val geo = res.optJSONObject("office_geo")
                val oLat = geo?.optDouble("lat", 18.5569678) ?: 18.5569678
                val oLng = geo?.optDouble("lng", 73.9548516) ?: 73.9548516
                val oRad = geo?.optInt("radius", 100) ?: 100
                val emps = res.optJSONArray("employees") ?: JSONArray()

                if (!mapLoaded) {
                    mapLoaded = true
                    val html = """
                        <!DOCTYPE html><html><head>
                        <meta name="viewport" content="width=device-width, initial-scale=1.0">
                        <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
                        <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
                        <style>html,body,#map{margin:0;padding:0;width:100%;height:100%;}.leaflet-control-attribution{display:none!important;}</style>
                        </head><body><div id="map"></div><script>
                        var map = L.map('map', {attributionControl:false}).setView([$oLat, $oLng], 16);
                        L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}', {maxZoom: 20}).addTo(map);
                        L.circle([$oLat, $oLng], {radius: $oRad, color: '#16a34a', fillColor: '#22c55e', fillOpacity: 0.25}).addTo(map);
                        var markers = {}, polylines = {};
                        function updateEmps(list, focusId){
                            list.forEach(function(e){
                                if(e.last_lat && e.last_lng && Math.abs(e.last_lat) > 0.1){
                                    var color = e.is_online ? '#16a34a' : '#dc2626';
                                    var badge = e.emp_photo ? '<img src="'+e.emp_photo+'" style="width:40px;height:40px;border-radius:50%;object-fit:cover;border:3px solid '+color+';box-shadow:0 2px 8px rgba(0,0,0,0.4);">' : '<div style="width:40px;height:40px;border-radius:50%;background:'+color+';color:#fff;font-weight:bold;display:flex;align-items:center;justify-content:center;border:3px solid #fff;">'+e.emp_name.substring(0,2)+'</div>';
                                    var icon = L.divIcon({html: badge, className: '', iconSize: [42, 42]});
                                    if(markers[e.id]){
                                        markers[e.id].setLatLng([e.last_lat, e.last_lng]);
                                        markers[e.id].setIcon(icon);
                                        markers[e.id].setPopupContent('<b>'+e.emp_name+'</b><br>'+e.location_zone);
                                    } else {
                                        markers[e.id] = L.marker([e.last_lat, e.last_lng], {icon: icon}).addTo(map).bindPopup('<b>'+e.emp_name+'</b><br>'+e.location_zone);
                                    }
                                    if(Array.isArray(e.route_points) && e.route_points.length > 1){
                                        if(polylines[e.id]) polylines[e.id].setLatLngs(e.route_points);
                                        else polylines[e.id] = L.polyline(e.route_points, {color: '#38bdf8', weight: 5}).addTo(map);
                                    }
                                    if(focusId && Number(e.id) === Number(focusId)){
                                        map.setView([e.last_lat, e.last_lng], 17);
                                        markers[e.id].openPopup();
                                    }
                                }
                            });
                        }
                        function focusEmployee(lat, lng){ map.setView([lat, lng], 17); }
                        </script></body></html>
                    """.trimIndent()
                    wvMap.loadDataWithBaseURL("https://rsb.magnacitypune.com/", html, "text/html", "UTF-8", null)
                    Handler(Looper.getMainLooper()).postDelayed({
                        wvMap.evaluateJavascript("updateEmps($emps, $focusEmpId);", null)
                    }, 900)
                } else {
                    wvMap.evaluateJavascript("updateEmps($emps, 0);", null)
                }

                llEmpCards.removeAllViews()
                for (i in 0 until emps.length()) {
                    val e = emps.getJSONObject(i)
                    val name = e.optString("emp_name", "Staff")
                    val on = e.optBoolean("is_online", false)
                    val gps = e.optInt("gps_enabled", 0) == 1
                    val zone = e.optString("location_zone", "Offline")
                    val bat = e.optInt("battery_pct", -1)
                    val net = e.optString("network_status", "Offline")
                    val seen = e.optString("last_seen_ist", "")
                    val lat = e.optDouble("last_lat", 0.0)
                    val lng = e.optDouble("last_lng", 0.0)

                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(32, 24, 32, 24)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            setMargins(0, 0, 0, 16)
                        }
                        setOnClickListener {
                            if (lat != 0.0) wvMap.evaluateJavascript("focusEmployee($lat, $lng);", null)
                        }
                    }
                    val tv1 = TextView(this).apply {
                        text = "$name (${e.optString("emp_role", "Presales")})  •  ${if (on) "🟢 ONLINE" else "🔴 OFFLINE"}"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 14.5f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val batTxt = if (bat > 0) "🔋 $bat%" else "🔋 N/A"
                    val tv2 = TextView(this).apply {
                        text = "$zone  •  ${if (gps) "GPS ON" else "GPS OFF"}  •  $net  •  $batTxt  •  Seen $seen"
                        setTextColor(if (on) Color.parseColor("#15803D") else Color.parseColor("#DC2626"))
                        textSize = 11.5f
                        setPadding(0, 6, 0, 0)
                    }
                    card.addView(tv1)
                    card.addView(tv2)
                    llEmpCards.addView(card)
                }
            }
        }.start()
    }

    override fun onDestroy() {
        mapPollHandler.removeCallbacks(mapPollRunnable)
        super.onDestroy()
    }
}