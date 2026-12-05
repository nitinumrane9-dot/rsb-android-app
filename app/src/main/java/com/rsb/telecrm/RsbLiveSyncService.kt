package com.rsb.telecrm

import android.Manifest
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
import android.location.LocationManager
import android.media.RingtoneManager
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

class RsbLiveSyncService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    private val syncRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            performBackgroundTelemetryAndAlerts()
            handler.postDelayed(this, 12000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        val notif = NotificationCompat.Builder(this, "rsb_sync_bg")
            .setContentTitle("RSB Tele-CRM Live Desk Active")
            .setContentText("Real-time Lead Ring & Office Attendance Sync")
            .setSmallIcon(R.drawable.ic_rsb_launcher)
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1001, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(1001, notif)
            }
        } catch (_: Exception) {
            try { startForeground(1001, notif) } catch (_: Exception) {}
        }
        running = true
        handler.post(syncRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(syncRunnable)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("rsb_sync_bg", "RSB Live Sync", NotificationManager.IMPORTANCE_LOW))

            val leadCh = NotificationChannel("rsb_new_lead_ring", "New Lead Incoming Ring", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), null)
            }
            nm.createNotificationChannel(leadCh)

            val msgCh = NotificationChannel("rsb_msg_alerts", "WhatsApp & Office Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
            }
            nm.createNotificationChannel(msgCh)
        }
    }

    private fun performBackgroundTelemetryAndAlerts() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("logged_in", false)) return
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        thread {
            try {
                // 1. Send GPS + Battery + Network Ping
                val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
                var batPct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                if (batPct < 0) {
                    val bIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val lv = bIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val sc = bIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                    if (lv >= 0 && sc > 0) batPct = (lv * 100) / sc
                }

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
                var bestLoc: Location? = null
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    bestLoc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                        ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                }

                if (empId > 0) {
                    val pBody = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "ping")
                        put("emp_id", empId)
                        put("battery_pct", batPct)
                        put("network_status", netStr)
                        put("gps_enabled", if (gpsOn) 1 else 0)
                        if (bestLoc != null) {
                            put("lat", bestLoc.latitude)
                            put("lng", bestLoc.longitude)
                        }
                    }
                    ApiClient.postJson(ApiClient.CRM_API, pBody)
                }

                // 2. Check Real-Time New Lead Ring, WhatsApp Message & Office Entry Alerts
                val alertRes = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=check_alerts&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                val leadObj = alertRes.optJSONObject("latest_lead")
                if (leadObj != null) {
                    val lid = leadObj.optInt("id", 0)
                    val lastSeenLead = prefs.getInt("last_alert_lead_id", 0)
                    if (lid > 0 && lastSeenLead > 0 && lid > lastSeenLead) {
                        prefs.edit().putInt("last_alert_lead_id", lid).apply()
                        val pi = PendingIntent.getActivity(this, lid, Intent(this, DashboardActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_new_lead_ring")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle("🔔 New Lead Assigned: ${leadObj.optString("client_name")}")
                            .setContentText("${leadObj.optString("project_name")} • ${leadObj.optString("lead_source")}")
                            .setPriority(NotificationCompat.PRIORITY_MAX)
                            .setCategory(NotificationCompat.CATEGORY_CALL)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(2000 + lid, n)
                        try {
                            val rTone = RingtoneManager.getRingtone(applicationContext, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                            rTone?.play()
                            handler.postDelayed({ try { rTone?.stop() } catch (_: Exception) {} }, 5000)
                        } catch (_: Exception) {}
                    } else if (lid > 0 && lastSeenLead == 0) {
                        prefs.edit().putInt("last_alert_lead_id", lid).apply()
                    }
                }

                val waObj = alertRes.optJSONObject("latest_wa")
                if (waObj != null) {
                    val wid = waObj.optInt("id", 0)
                    val lastWa = prefs.getInt("last_alert_wa_id", 0)
                    if (wid > 0 && lastWa > 0 && wid > lastWa) {
                        prefs.edit().putInt("last_alert_wa_id", wid).apply()
                        val chatIt = Intent(this, WhatsAppChatActivity::class.java).apply {
                            putExtra("lead_id", waObj.optInt("lead_id", 0))
                            putExtra("client_name", waObj.optString("client_name", "Client"))
                        }
                        val pi = PendingIntent.getActivity(this, 5000 + wid, chatIt, PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_msg_alerts")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle("💬 WhatsApp from ${waObj.optString("client_name")}")
                            .setContentText(waObj.optString("message_text"))
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(5000 + wid, n)
                    } else if (wid > 0 && lastWa == 0) {
                        prefs.edit().putInt("last_alert_wa_id", wid).apply()
                    }
                }

                val tmObj = alertRes.optJSONObject("latest_team")
                if (tmObj != null) {
                    val tid = tmObj.optInt("id", 0)
                    val senderId = tmObj.optInt("sender_id", 0)
                    val recId = tmObj.optInt("receiver_id", 0)
                    val grpId = tmObj.optInt("group_id", 0)
                    val lastTm = prefs.getInt("last_alert_team_id", 0)
                    val relevant = (senderId != empId) && (grpId > 0 || recId == empId || (recId == 0 && isAdmin))
                    if (tid > 0 && lastTm > 0 && tid > lastTm && relevant) {
                        prefs.edit().putInt("last_alert_team_id", tid).apply()
                        val pi = PendingIntent.getActivity(this, 7000 + tid, Intent(this, TeamHubActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                        val n = NotificationCompat.Builder(this, "rsb_msg_alerts")
                            .setSmallIcon(R.drawable.ic_rsb_launcher)
                            .setContentTitle("👥 ${tmObj.optString("sender_name")}")
                            .setContentText(tmObj.optString("message_text"))
                            .setPriority(NotificationCompat.PRIORITY_HIGH)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build()
                        nm.notify(7000 + tid, n)
                    } else if (tid > 0 && lastTm == 0) {
                        prefs.edit().putInt("last_alert_team_id", tid).apply()
                    }
                }
            } catch (_: Exception) {}
        }
    }
}