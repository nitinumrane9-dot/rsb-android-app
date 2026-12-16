package com.rsbrealestate.telecrm

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Keeps the right background work running:
 *  - Employee: LocationTrackingService (live location + alerts) — never stops while logged in.
 *  - Admin: AlertService (alerts only, NO location).
 * A watchdog alarm checks every few minutes and restarts it if the phone killed it.
 */
object Background {
    private const val WATCHDOG_MS = 4 * 60 * 1000L

    fun hasLocation(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun ensureRunning(ctx: Context) {
        val s = SessionManager(ctx)
        if (!s.isLoggedIn()) return
        try {
            val svc = if (s.isAdmin()) Intent(ctx, AlertService::class.java)
            else {
                if (!hasLocation(ctx)) return
                Intent(ctx, LocationTrackingService::class.java)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(svc) else ctx.startService(svc)
        } catch (e: Exception) { }
        scheduleWatchdog(ctx)
    }

    fun scheduleWatchdog(ctx: Context, delayMs: Long = WATCHDOG_MS) {
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(ctx, 7100, Intent(ctx, WatchdogReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = SystemClock.elapsedRealtime() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi)
            }
        } catch (e: Exception) { }
    }

    fun stopAll(ctx: Context) {
        try { ctx.stopService(Intent(ctx, LocationTrackingService::class.java)) } catch (e: Exception) { }
        try { ctx.stopService(Intent(ctx, AlertService::class.java)) } catch (e: Exception) { }
        try {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(PendingIntent.getBroadcast(ctx, 7100, Intent(ctx, WatchdogReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } catch (e: Exception) { }
        RsbNotify.locationOff(ctx, false)
    }
}

class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Background.ensureRunning(context)
    }
}

class BootRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Phone restarted / app updated -> start again automatically
        Background.ensureRunning(context)
    }
}
