package com.rsb.telecrm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import kotlin.concurrent.thread

class LocationTrackingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastLoc: Location? = null

    private val locListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            lastLoc = location
            pushTelemetry()
        }
        override fun onProviderEnabled(provider: String) { pushTelemetry() }
        override fun onProviderDisabled(provider: String) { pushTelemetry() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            pushTelemetry()
            handler.postDelayed(this, 15000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("rsb_gps_bg", "RSB Live GPS Service", NotificationManager.IMPORTANCE_LOW))
        }
        val notif = NotificationCompat.Builder(this, "rsb_gps_bg")
            .setSmallIcon(R.drawable.ic_rsb_launcher)
            .setContentTitle("RSB Tele-CRM Active")
            .setContentText("Live attendance & GPS sync running")
            .setOngoing(true)
            .build()
        startForeground(101, notif)

        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10000L, 5f, locListener)
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000L, 5f, locListener)
                }
            }
        } catch (_: Exception) {}

        handler.post(ticker)
    }

    private fun pushTelemetry() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        if (empId <= 0 || !prefs.getBoolean("logged_in", false)) return

        thread {
            try {
                val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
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
                var loc = lastLoc
                if (loc == null && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                }
                val body = JSONObject().apply {
                    put("action", "native_mobile_api")
                    put("sub", "ping")
                    put("emp_id", empId)
                    put("battery_pct", bat)
                    put("network_status", netStr)
                    put("gps_enabled", if (gpsOn) 1 else 0)
                    if (loc != null) {
                        put("lat", loc.latitude)
                        put("lng", loc.longitude)
                    }
                }
                ApiClient.postJson(ApiClient.CRM_API, body)
            } catch (_: Exception) {}
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.removeUpdates(locListener)
        } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}