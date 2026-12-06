package com.rsb.telecrm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import org.json.JSONObject

class LocationTrackingService : Service(), LocationListener {

    private var locManager: LocationManager? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastLat = 0.0
    private var lastLng = 0.0

    private val pingRunnable = object : Runnable {
        override fun run() {
            sendTelemetryPing()
            handler.postDelayed(this, 10000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        locManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        startGpsUpdates()
        handler.post(pingRunnable)
    }

    private fun startForegroundNotification() {
        val channelId = "rsb_gps_service"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "RSB Live GPS & Attendance", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val notif = NotificationCompat.Builder(this, channelId)
            .setContentTitle("RSB Tele-CRM Live Radar")
            .setContentText("Attendance & live field GPS active")
            .setSmallIcon(R.drawable.ic_rsb_launcher)
            .setOngoing(true)
            .build()
        startForeground(1001, notif)
    }

    private fun startGpsUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            locManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 3f, this)
            locManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 3f, this)
            val lastG = locManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (lastG != null) {
                lastLat = lastG.latitude
                lastLng = lastG.longitude
            }
        } catch (_: Exception) {}
    }

    override fun onLocationChanged(location: Location) {
        lastLat = location.latitude
        lastLng = location.longitude
        sendTelemetryPing()
    }

    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) { sendTelemetryPing() }
    override fun onProviderDisabled(provider: String) { sendTelemetryPing() }

    private fun sendTelemetryPing() {
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)
        if (empId <= 0 || isAdmin) return

        val gpsOn = try {
            (locManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true) ||
            (locManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true)
        } catch (_: Exception) { false }

        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nw = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(nw)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Online"
            }
        } else "Online"

        Thread {
            val payload = JSONObject().apply {
                put("sub", "ping")
                put("emp_id", empId)
                put("gps_enabled", if (gpsOn) 1 else 0)
                put("battery_pct", batPct)
                put("network_status", netStatus)
                if (lastLat != 0.0 && lastLng != 0.0) {
                    put("lat", lastLat)
                    put("lng", lastLng)
                }
            }
            ApiClient.postJson(ApiClient.BASE_URL, payload)
        }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(pingRunnable)
        try { locManager?.removeUpdates(this) } catch (_: Exception) {}
        super.onDestroy()
    }
}