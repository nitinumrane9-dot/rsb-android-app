package com.rsbrealestate.telecrm

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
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
import android.os.*
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import org.json.JSONObject

class LocationTrackingService : Service(), LocationListener {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private var locationManager: LocationManager? = null
    private var latestLat: Double = 0.0
    private var latestLng: Double = 0.0
    private val pingHandler = Handler(Looper.getMainLooper())

    private val pingRunnable = object : Runnable {
        override fun run() {
            sendTelemetryPing()
            pingHandler.postDelayed(this, 10_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = SessionManager(this)
        if (!session.isLoggedIn() || session.isAdmin()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = NotificationCompat.Builder(this, "rsb_gps_channel")
            .setContentTitle("RSB Real Estate • Live Attendance & GPS")
            .setContentText("Background office attendance & route tracking active")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(101, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(101, notif)
            }
        } catch (e: Exception) {
            try { startForeground(101, notif) } catch (_: Exception) {}
        }

        startLocationUpdates()
        pingHandler.removeCallbacks(pingRunnable)
        pingHandler.post(pingRunnable)
        scheduleWatchdogAlarm()
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        try {
            val fineOk = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val coarseOk = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!fineOk && !coarseOk) return

            locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            locationManager?.let { lm ->
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 2f, this, Looper.getMainLooper())
                    lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let {
                        latestLat = it.latitude
                        latestLng = it.longitude
                    }
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 2f, this, Looper.getMainLooper())
                    if (latestLat == 0.0) {
                        lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let {
                            latestLat = it.latitude
                            latestLng = it.longitude
                        }
                    }
                }
            }
        } catch (_: Exception) {}
    }

    override fun onLocationChanged(location: Location) {
        if (location.latitude != 0.0 && location.longitude != 0.0) {
            latestLat = location.latitude
            latestLng = location.longitude
        }
    }

    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {
        sendTelemetryPing()
    }

    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    private fun sendTelemetryPing() {
        val session = SessionManager(this)
        if (!session.isLoggedIn() || session.isAdmin()) return
        val empId = session.getEmpId()
        if (empId <= 0) return

        val batPct = getBatteryPercentage()
        val netStatus = getNetworkStateLabel()
        val gpsEnabled = isGpsSystemEnabled()

        serviceScope.launch {
            try {
                val payload = JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "ping")
                    .put("emp_id", empId)
                    .put("battery_pct", batPct)
                    .put("network_status", netStatus)
                    .put("gps_enabled", if (gpsEnabled) 1 else 0)
                if (latestLat != 0.0 && latestLng != 0.0) {
                    payload.put("lat", latestLat).put("lng", latestLng)
                }
                ApiClient.postJson(ApiClient.BASE_BACKEND_URL, payload)
            } catch (_: Exception) {}
        }
    }

    private fun getBatteryPercentage(): Int {
        return try {
            val ifilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = registerReceiver(null, ifilter)
            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        } catch (_: Exception) { -1 }
    }

    private fun getNetworkStateLabel(): String {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return "Offline"
            val caps = cm.getNetworkCapabilities(net) ?: return "Offline"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                else -> "Online"
            }
        } catch (_: Exception) { "Online" }
    }

    private fun isGpsSystemEnabled(): Boolean {
        return try {
            val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }
    }

    private fun scheduleWatchdogAlarm() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(this, BootAndRestartReceiver::class.java).apply {
                action = "com.rsbrealestate.telecrm.RESTART_TRACKING"
            }
            val pi = PendingIntent.getBroadcast(
                this, 707, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 60_000L, 60_000L, pi)
        } catch (_: Exception) {}
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        try {
            val restartIntent = Intent(applicationContext, BootAndRestartReceiver::class.java).apply {
                action = "com.rsbrealestate.telecrm.RESTART_TRACKING"
            }
            val pi = PendingIntent.getBroadcast(
                applicationContext, 708, restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 2000L, pi)
        } catch (_: Exception) {}
        super.onTaskRemoved(rootIntent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val chan = NotificationChannel("rsb_gps_channel", "RSB Live Attendance & GPS", NotificationManager.IMPORTANCE_LOW)
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(chan)
        }
    }

    override fun onDestroy() {
        pingHandler.removeCallbacks(pingRunnable)
        try { locationManager?.removeUpdates(this) } catch (_: Exception) {}
        serviceJob.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}