package com.rsbrealestate.telecrm

import android.Manifest
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import kotlinx.coroutines.*
import org.json.JSONObject

/**
 * Employee phone only. Runs all day while the employee is logged in:
 *  - live location every ~10 s (also with screen locked / phone in pocket),
 *  - sends it to the server every 15 s (saved on the phone when there is no internet, sent later with real time),
 *  - reminds the employee when Location is turned off,
 *  - checks for new leads / WhatsApp replies and shows the big popup.
 * If Android stops it, the watchdog alarm / boot receiver start it again.
 */
class LocationTrackingService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var fused: FusedLocationProviderClient
    private lateinit var callback: LocationCallback
    @Volatile private var best: Location? = null
    @Volatile private var lastQueuedAt = 0L
    private var updatesOn = false
    private var loopsStarted = false
    private var wakeLock: PowerManager.WakeLock? = null

    private val providerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // GPS switched on/off: tell the server at once and (re)start updates
            startLocationUpdates()
            scope.launch { try { sendPing() } catch (e: Exception) { } }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
        goForeground()
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RSB:LiveLocation").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (e: Exception) { }

        fused = LocationServices.getFusedLocationProviderClient(this)
        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (loc in result.locations) onNewFix(loc)
            }
        }
        try {
            ContextCompat.registerReceiver(this, providerReceiver, IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (e: Exception) { }
    }

    private fun goForeground() {
        val n = RsbNotify.shiftNotification(this, "Shift is running • Location is shared with your office")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(RsbNotify.ID_SHIFT, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(RsbNotify.ID_SHIFT, n)
            }
        } catch (e: Exception) {
            // Location permission was taken away: stop quietly, the app will ask again when opened
            try { startForeground(RsbNotify.ID_SHIFT, n) } catch (e2: Exception) { stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val s = SessionManager(this)
        if (!s.isEmployee()) { stopSelf(); return START_NOT_STICKY }
        goForeground()
        startLocationUpdates()
        if (!loopsStarted) {
            loopsStarted = true
            scope.launch {
                while (isActive) {
                    try { sendPing() } catch (e: Exception) { }
                    delay(15000)
                }
            }
            scope.launch {
                delay(3000)
                while (isActive) {
                    try { AlertPoller.poll(this@LocationTrackingService) } catch (e: Exception) { }
                    delay(15000)
                }
            }
        }
        Background.scheduleWatchdog(this)
        return START_STICKY
    }

    private fun hasFine(): Boolean =
        ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun startLocationUpdates() {
        if (updatesOn || !::fused.isInitialized || !hasFine()) return
        try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000L)
                .setMinUpdateIntervalMillis(5000L)
                .setMinUpdateDistanceMeters(0f)
                .setMaxUpdateDelayMillis(15000L)
                .setGranularity(Granularity.GRANULARITY_FINE)
                .setWaitForAccurateLocation(false)
                .build()
            fused.requestLocationUpdates(req, callback, Looper.getMainLooper())
            updatesOn = true
            fused.lastLocation.addOnSuccessListener { loc -> if (loc != null && best == null) onNewFix(loc) }
        } catch (e: SecurityException) {
            updatesOn = false
        } catch (e: Exception) {
            updatesOn = false
        }
    }

    /** Keep the most useful fix: ignore very rough ones (> 100 m) unless we have nothing better that is recent. */
    private fun onNewFix(loc: Location) {
        val cur = best
        val acc = if (loc.hasAccuracy()) loc.accuracy else 50f
        val curOld = cur == null || (System.currentTimeMillis() - cur.time) > 120000L
        if (acc <= 100f || curOld) {
            best = loc
        }
        if (!isOnline() && acc <= 100f) {
            val now = System.currentTimeMillis()
            if (now - lastQueuedAt >= 30000L) {
                lastQueuedAt = now
                SessionManager(this).queuePoint(loc.latitude, loc.longitude, acc, loc.time)
            }
        }
    }

    private fun isOnline(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (e: Exception) { true }

    private fun gpsOn(): Boolean = try {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
        else lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    } catch (e: Exception) { true }

    private suspend fun sendPing() {
        val s = SessionManager(this)
        if (!s.isEmployee()) { stopSelf(); return }
        if (!updatesOn) withContext(Dispatchers.Main) { startLocationUpdates() }

        val on = gpsOn() && hasFine()
        RsbNotify.locationOff(this, !on)

        val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val bat = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val netLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi Online"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data Online"
            else -> "Online"
        }

        val payload = JSONObject()
            .put("sub", "ping")
            .put("emp_id", s.getEmpId())
            .put("battery_pct", bat)
            .put("network_status", netLabel)
            .put("gps_enabled", if (on) 1 else 0)
            .put("device_model", (Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL).trim())
        val loc = best
        if (loc != null && on && (System.currentTimeMillis() - loc.time) < 5 * 60 * 1000L) {
            payload.put("lat", loc.latitude).put("lng", loc.longitude)
            if (loc.hasAccuracy()) payload.put("accuracy", loc.accuracy.toDouble())
            if (loc.hasSpeed()) payload.put("speed_mps", loc.speed.toDouble())
            if (loc.hasBearing()) payload.put("bearing", loc.bearing.toDouble())
        }
        val queued = s.getQueue()
        if (queued.length() > 0) payload.put("queued", queued)

        val res = ApiClient.postJson(ApiClient.MAIN_API_URL, payload)
        if (res.optString("status") == "success") {
            if (queued.length() > 0) s.clearQueue()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // Employee swiped the app away from Recent apps -> come back in a few seconds
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (SessionManager(this).isEmployee()) Background.scheduleWatchdog(this, 3000L)
    }

    override fun onDestroy() {
        try { unregisterReceiver(providerReceiver) } catch (e: Exception) { }
        if (::fused.isInitialized && ::callback.isInitialized) {
            try { fused.removeLocationUpdates(callback) } catch (e: Exception) { }
        }
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (e: Exception) { }
        scope.cancel()
        // Android stopped us but the employee is still logged in -> start again soon
        if (SessionManager(this).isEmployee()) Background.scheduleWatchdog(this, 5000L)
        super.onDestroy()
    }
}