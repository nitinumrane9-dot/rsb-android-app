package com.rsbrealestate.telecrm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.*

/** Admin phone only: checks for new leads / team updates in the background. It never uses location. */
class AlertService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var loop: Job? = null

    override fun onCreate() {
        super.onCreate()
        ApiClient.init(this)
        goForeground()
    }

    private fun goForeground() {
        val n = RsbNotify.shiftNotification(this, "Admin alerts are on")
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(RsbNotify.ID_ADMIN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(RsbNotify.ID_ADMIN, n)
            }
        } catch (e: Exception) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val s = SessionManager(this)
        if (!s.isLoggedIn() || !s.isAdmin()) { stopSelf(); return START_NOT_STICKY }
        goForeground()
        if (loop?.isActive != true) {
            loop = scope.launch {
                while (isActive) {
                    try { AlertPoller.poll(this@AlertService) } catch (e: Exception) { }
                    delay(15000)
                }
            }
        }
        Background.scheduleWatchdog(this)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
