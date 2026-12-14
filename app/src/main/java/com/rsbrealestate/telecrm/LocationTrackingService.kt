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
    private var locationUpdatesActive = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // [LOCATION FIX] Android 10+/14: foreground service must declare the "location" type, and
        // starting it without permission throws SecurityException (app crash) -> stop safely instead.
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(7001, buildNotification("RSB Official Line & Shift Active"), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(7001, buildNotification("RSB Official Line & Shift Active"))
            }
        } catch (e: Exception) {
            try { startForeground(7001, buildNotification("RSB Official Line & Shift Active")) } catch (e2: Exception) {
                stopSelf()
                return
            }
        }

        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                lastLat = loc.latitude
                lastLng = loc.longitude
                serviceScope.launch { try { sendTelemetryPing() } catch (e: Exception) { } }
            }
        }

        startHighAccuracyLocationUpdates()
        serviceScope.launch {
            while (isActive) {
                // [LOCATION FIX] Any error inside one ping must not kill the 15-second loop (or crash the app)
                try { sendTelemetryPing() } catch (e: Exception) { }
                delay(15000)
            }
        }
    }

    private fun startHighAccuracyLocationUpdates() {
        if (locationUpdatesActive || !::fusedClient.isInitialized) return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000L)
                .setMinUpdateIntervalMillis(5000L)
                .setMinUpdateDistanceMeters(5f)
                .build()
            fusedClient.requestLocationUpdates(req, locationCallback, Looper.getMainLooper())
            locationUpdatesActive = true
            // Send a first fix immediately instead of waiting for movement
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && lastLat == 0.0) {
                    lastLat = loc.latitude
                    lastLng = loc.longitude
                    serviceScope.launch { try { sendTelemetryPing() } catch (e: Exception) { } }
                }
            }
        } catch (e: SecurityException) {
            locationUpdatesActive = false
        }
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // [LOCATION FIX] Service was started before permission was granted -> retry GPS updates on every start
        startHighAccuracyLocationUpdates()
        return START_STICKY
    }
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        if (::fusedClient.isInitialized && ::locationCallback.isInitialized) {
            try { fusedClient.removeLocationUpdates(locationCallback) } catch (e: Exception) { }
        }
        serviceScope.cancel()
    }
}