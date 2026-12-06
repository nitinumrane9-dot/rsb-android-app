package com.rsbrealestate.telecrm

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class LiveMapActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var mapWebView: WebView
    private lateinit var staffListBox: LinearLayout
    private var mapLoaded = false
    private val mapPollHandler = Handler(Looper.getMainLooper())

    private val mapPollRunnable = object : Runnable {
        override fun run() {
            fetchAndUpdateRadar()
            mapPollHandler.postDelayed(this, 6000L)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 24, 32, 24)
            setBackgroundColor(Color.parseColor("#0F172A"))
        }
        val backBtn = TextView(this).apply {
            text = "←   Google Maps Live GPS & Route Radar"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { finish() }
        }
        val livePill = TextView(this).apply {
            text = "● LIVE"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(20, 8, 20, 8)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F4B942"))
                cornerRadius = 24f
            }
        }
        header.addView(backBtn)
        header.addView(livePill)
        root.addView(header)

        mapWebView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 760)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    mapLoaded = true
                    fetchAndUpdateRadar()
                }
            }
        }
        mapWebView.loadDataWithBaseURL("https://rsb.magnacitypune.com/", buildGoogleMapHtml(), "text/html", "UTF-8", null)
        root.addView(mapWebView)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(28, 20, 28, 28)
        }
        staffListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(staffListBox)
        root.addView(scroll)

        setContentView(root)
        mapPollHandler.postDelayed(mapPollRunnable, 5000L)
    }

    private fun fetchAndUpdateRadar() {
        lifecycleScope.launch {
            val res = ApiClient.postJson(
                ApiClient.BASE_BACKEND_URL,
                JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "dashboard")
                    .put("emp_id", session.getEmpId())
                    .put("is_admin", session.isAdmin())
            )
            if (res.optString("status") == "success") {
                val geo = res.optJSONObject("office_geo") ?: JSONObject()
                val emps = res.optJSONArray("employees") ?: JSONArray()
                renderStaffCards(emps)
                if (mapLoaded) {
                    val jsCall = "window.updateRsbGoogleRadar(${geo.toString()}, ${emps.toString()});"
                    mapWebView.evaluateJavascript(jsCall, null)
                }
            }
        }
    }

    private fun renderStaffCards(emps: JSONArray) {
        staffListBox.removeAllViews()
        for (i in 0 until emps.length()) {
            val e = emps.getJSONObject(i)
            val isOnline = e.optBoolean("is_online", false)
            val gpsOn = e.optInt("gps_enabled", 0) == 1
            val bat = e.optInt("battery_pct", -1)
            val net = e.optString("network_status", "Offline")
            val zone = e.optString("location_zone", "Offline")
            val seen = e.optString("last_seen_ist", "Not Active")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 22, 28, 22)
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = 32f
                }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, 14)
                }
            }
            card.addView(TextView(this).apply {
                text = "${e.optString("emp_name")} (${e.optString("emp_role")})  •  " + if (isOnline) "🟢 ONLINE" else "🔴 OFFLINE"
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
            })
            val batStr = if (bat >= 0) "$bat%" else "N/A"
            val gpsStr = if (gpsOn) "GPS ON" else "GPS OFF"
            card.addView(TextView(this).apply {
                text = "$zone • $gpsStr • $net • 🔋 $batStr • Seen $seen"
                setTextColor(if (isOnline) Color.parseColor("#059669") else Color.parseColor("#DC2626"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, 6, 0, 0)
            })
            staffListBox.addView(card)
        }
    }

    private fun buildGoogleMapHtml(): String {
        return """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>
  html, body, #map { margin:0; padding:0; width:100%; height:100%; background:#0f172a; }
  .leaflet-control-attribution { display:none !important; }
  .emp-pin-wrap { position:relative; width:46px; height:46px; border-radius:50%; border:3px solid #10b981; background:#0f172a; box-shadow:0 4px 12px rgba(0,0,0,0.45); overflow:hidden; display:flex; align-items:center; justify-content:center; color:#fff; font-family:sans-serif; font-weight:800; font-size:14px; }
  .emp-pin-wrap.off { border-color:#ef4444; }
  .emp-pin-wrap img { width:100%; height:100%; object-fit:cover; }
</style>
</head>
<body>
<div id="map"></div>
<script>
  var map = L.map('map', { zoomControl: true, attributionControl: false }).setView([18.5569678, 73.9548516], 16);
  L.tileLayer('https://mt1.google.com/vt/lyrs=y&x={x}&y={y}&z={z}', { maxZoom: 21 }).addTo(map);
  var officeCircle = null;
  var officeMarker = null;
  var markers = {};
  var polylines = {};
  var didInitialFit = false;

  window.updateRsbGoogleRadar = function(geo, emps) {
    var oLat = parseFloat(geo.lat || 18.5569678);
    var oLng = parseFloat(geo.lng || 73.9548516);
    var oRad = parseInt(geo.radius || 100, 10);

    if (!officeCircle) {
      officeCircle = L.circle([oLat, oLng], { radius: oRad, color: '#10b981', fillColor: '#10b981', fillOpacity: 0.22, weight: 2 }).addTo(map);
      officeMarker = L.marker([oLat, oLng]).addTo(map).bindPopup('<b>RSB Office Boundary (' + oRad + 'm)</b>');
    } else {
      officeCircle.setLatLng([oLat, oLng]);
      officeCircle.setRadius(oRad);
    }

    var bounds = [[oLat, oLng]];
    (emps || []).forEach(function(e) {
      var lat = parseFloat(e.last_lat || 0);
      var lng = parseFloat(e.last_lng || 0);
      if (!lat || !lng) return;
      bounds.push([lat, lng]);

      var id = e.id;
      var initials = (e.emp_name || 'RS').split(' ').map(function(p){ return p[0] || ''; }).join('').substring(0,2).toUpperCase();
      var inner = e.emp_photo ? ('<img src="' + e.emp_photo + '" />') : initials;
      var iconHtml = '<div class="emp-pin-wrap ' + (e.is_online ? '' : 'off') + '">' + inner + '</div>';
      var divIcon = L.divIcon({ html: iconHtml, className: '', iconSize: [46, 46], iconAnchor: [23, 23] });

      var popupTxt = '<b>' + e.emp_name + '</b><br>' + e.location_zone + '<br>Battery: ' + (e.battery_pct >= 0 ? e.battery_pct + '%' : 'N/A') + ' • ' + e.network_status;
      if (!markers[id]) {
        markers[id] = L.marker([lat, lng], { icon: divIcon }).addTo(map).bindPopup(popupTxt);
      } else {
        markers[id].setLatLng([lat, lng]);
        markers[id].setIcon(divIcon);
        markers[id].setPopupContent(popupTxt);
      }

      if (Array.isArray(e.route_points) && e.route_points.length > 1) {
        if (!polylines[id]) {
          polylines[id] = L.polyline(e.route_points, { color: '#2563eb', weight: 5, opacity: 0.85 }).addTo(map);
        } else {
          polylines[id].setLatLngs(e.route_points);
        }
      }
    });

    if (!didInitialFit && bounds.length > 1) {
      map.fitBounds(bounds, { padding: [45, 45], maxZoom: 16 });
      didInitialFit = true;
    }
  };
</script>
</body>
</html>
        """.trimIndent()
    }

    override fun onDestroy() {
        mapPollHandler.removeCallbacks(mapPollRunnable)
        super.onDestroy()
    }
}