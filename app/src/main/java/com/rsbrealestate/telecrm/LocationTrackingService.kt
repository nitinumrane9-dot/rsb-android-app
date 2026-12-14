package com.rsbrealestate.telecrm

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import org.json.JSONObject

class LocationTrackingService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private var lastLat = 0.0
    private var lastLng = 0.0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(7001, buildNotification("RSB Official Line & Shift Active"))

        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                lastLat = loc.latitude
                lastLng = loc.longitude
                serviceScope.launch { sendTelemetryPing() }
            }
        }

        startHighAccuracyLocationUpdates()
        serviceScope.launch {
            while (isActive) {
                sendTelemetryPing()
                delay(15000)
            }
        }
    }

    private fun startHighAccuracyLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000L)
            .setMinUpdateIntervalMillis(5000L)
            .setMinUpdateDistanceMeters(5f)
            .build()
        fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
    }

    private suspend fun sendTelemetryPing() {
        val session = SessionManager(this)
        if (!session.isLoggedIn() || session.isAdmin() || session.getEmpId() <= 0) return

        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val gpsOn = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) 1 else 0

        if (lastLat == 0.0 && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val cached = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (cached != null) {
                lastLat = cached.latitude
                lastLng = cached.longitude
            }
        }

        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val netLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/5G Online"
            else -> "Online"
        }

        val payload = JSONObject()
            .put("sub", "ping")
            .put("emp_id", session.getEmpId())
            .put("battery_pct", bat)
            .put("network_status", netLabel)
            .put("gps_enabled", gpsOn)
        if (lastLat != 0.0 && lastLng != 0.0) {
            payload.put("lat", lastLat).put("lng", lastLng)
        }
        ApiClient.postJson(ApiClient.MAIN_API_URL, payload)
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, "rsb_tracking_channel")
            .setContentTitle("RSB Real Estate Buyers")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("rsb_tracking_channel", "RSB Shift Service", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        fusedClient.removeLocationUpdates(locationCallback)
        serviceScope.cancel()
    }
}