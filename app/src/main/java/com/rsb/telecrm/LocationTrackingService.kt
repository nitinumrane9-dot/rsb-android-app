package com.rsb.telecrm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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
import android.os.SystemClock
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import org.json.JSONObject

class LocationTrackingService : Service(), LocationListener {

    private val handler = Handler(Looper.getMainLooper())
    private var locationManager: LocationManager? = null
    private var lastKnownLat = 0.0
    private var lastKnownLng = 0.0

    private val pingRunnable = object : Runnable {
        override fun run() {
            sendTelemetryPing()
            handler.postDelayed(this, 10000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!promoteToForegroundSafely()) {
            stopSelf()
            return
        }
        startGpsUpdates()
        handler.post(pingRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!promoteToForegroundSafely()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun promoteToForegroundSafely(): Boolean {
        val hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return false

        return try {
            val chId = "rsb_live_gps_channel"
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(chId, "RSB Live GPS Attendance", NotificationManager.IMPORTANCE_LOW)
                nm.createNotificationChannel(ch)
            }
            val notif = NotificationCompat.Builder(this, chId)
                .setSmallIcon(R.drawable.ic_rsb_launcher)
                .setContentTitle("RSB Live Attendance & GPS Active")
                .setContentText("Background location synced even when app is closed")
                .setOngoing(true)
                .build()

            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(101, notif)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun startGpsUpdates() {
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        try {
            if (hasFine) {
                locationManager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 3f, this, Looper.getMainLooper())
            }
            locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 5f, this, Looper.getMainLooper())
            val best = locationManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (best != null) {
                lastKnownLat = best.latitude
                lastKnownLng = best.longitude
            }
        } catch (_: Exception) {}
    }

    override fun onLocationChanged(location: Location) {
        lastKnownLat = location.latitude
        lastKnownLng = location.longitude
        sendTelemetryPing()
    }

    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) { sendTelemetryPing() }
    override fun onProviderDisabled(provider: String) { sendTelemetryPing() }

    private fun sendTelemetryPing() {
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)
        if (empId <= 0 || isAdmin) return

        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gpsOn = try {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }

        val hasFine = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (gpsOn && (hasFine || hasCoarse)) {
            try {
                val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (loc != null) {
                    lastKnownLat = loc.latitude
                    lastKnownLng = loc.longitude
                }
            } catch (_: Exception) {}
        }

        val batIntent = try { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) { null }
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batPct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val netStatus = try {
            val nw = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(nw)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Online"
            }
        } catch (_: Exception) { "Online" }

        Thread {
            ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "ping")
                put("emp_id", empId)
                put("gps_enabled", if (gpsOn) 1 else 0)
                put("battery_pct", batPct)
                put("network_status", netStatus)
                if (gpsOn && lastKnownLat != 0.0) {
                    put("lat", lastKnownLat)
                    put("lng", lastKnownLng)
                }
            })
        }.start()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        scheduleSelfRestart()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(pingRunnable)
        try { locationManager?.removeUpdates(this) } catch (_: Exception) {}
        scheduleSelfRestart()
        super.onDestroy()
    }

    private fun scheduleSelfRestart() {
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("logged_in", false) || prefs.getBoolean("is_admin", false)) return
        try {
            val restartIntent = Intent(applicationContext, BootAndRestartReceiver::class.java).apply {
                action = "com.rsb.telecrm.RESTART_TRACKING"
            }
            val pi = PendingIntent.getBroadcast(
                applicationContext, 991, restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 2000L, pi)
        } catch (_: Exception) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null
}