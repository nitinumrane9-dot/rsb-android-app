package com.rsbrealestate.telecrm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject

/** All phone notifications of the app: new lead (big popup + RSB ringtone), WhatsApp, team updates, location off. */
object RsbNotify {
    const val CH_SHIFT = "rsb_shift"
    const val CH_LEAD = "rsb_new_lead_v2"
    const val CH_WA = "rsb_whatsapp"
    const val CH_TEAM = "rsb_team_updates"
    const val CH_GPS = "rsb_location_off"
    const val CH_STAFF = "rsb_staff_alerts"

    const val ID_SHIFT = 7001
    const val ID_ADMIN = 7003
    const val ID_GPS_OFF = 7010
    const val ID_SETUP = 7012

    fun toneUri(ctx: Context): Uri = Uri.parse("android.resource://" + ctx.packageName + "/" + R.raw.rsb_lead_tone)
    /** RSB's own "lead assigned" ringtone (rising marimba ding-ding-ding-dong). */
    fun assignToneUri(ctx: Context): Uri = Uri.parse("android.resource://" + ctx.packageName + "/" + R.raw.rsb_assign_tone)
    const val CH_ASSIGN = "rsb_lead_assigned_v1"

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH_SHIFT, "Shift running", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Shown while your shift is running"
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_LEAD, "New lead (ringtone)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Big popup with the RSB ringtone when a new lead comes"
            val aa = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            setSound(toneUri(ctx), aa)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 700)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CH_ASSIGN, "Lead assigned (RSB ringtone)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Big popup with the RSB ringtone when Admin assigns you a lead"
            setSound(assignToneUri(ctx), AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 700)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        nm.createNotificationChannel(NotificationChannel(CH_WA, "WhatsApp replies", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "When a client replies on WhatsApp"
        })
        nm.createNotificationChannel(NotificationChannel(CH_TEAM, "Team updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Team messages and staff office in / out"
        })
        nm.createNotificationChannel(NotificationChannel(CH_STAFF, "Staff alerts (office out, location off, logout)", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Admin: employee left office, turned location off, went offline or logged out"
            enableVibration(true)
        })
        nm.createNotificationChannel(NotificationChannel(CH_GPS, "Location is off", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Reminder to turn location back on"
        })
    }

    /** Colour RSB logo shown inside every notification (the small status-bar icon is the white RSB mark). */
    private var logoBmp: Bitmap? = null
    fun logo(ctx: Context): Bitmap? {
        if (logoBmp == null) logoBmp = try {
            val b = BitmapFactory.decodeResource(ctx.resources, R.drawable.rsb_logo)
            if (b != null) Bitmap.createScaledBitmap(b, 192, 192, true) else null
        } catch (e: Exception) { null }
        return logoBmp
    }

    private fun canPost(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openAppPi(ctx: Context, req: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(ctx, req, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun shiftNotification(ctx: Context, text: String): Notification {
        ensureChannels(ctx)
        return NotificationCompat.Builder(ctx, CH_SHIFT)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.NAVY)
            .setContentTitle("RSB Real Estate")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPi(ctx, 7101, Intent(ctx, LoginActivity::class.java)))
            .build()
    }

    /** New lead: full-screen popup (even on the lock screen) + RSB ringtone that repeats until it is seen. */
    fun newLead(ctx: Context, lead: JSONObject) {
        ensureChannels(ctx)
        val lid = lead.optInt("id", 0)
        val name = lead.optString("client_name", "New buyer")
        val proj = lead.optString("project_name", "")
        val popup = Intent(ctx, NewLeadAlertActivity::class.java)
            .putExtra("lead_json", lead.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(ctx, 9000 + (lid % 1000), popup, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        if (AppState.inForeground()) {
            try { ctx.startActivity(popup); return } catch (e: Exception) { }
        }
        if (!canPost(ctx)) return
        val isAssign = lead.optString("kind") == "assign"
        val n = NotificationCompat.Builder(ctx, if (isAssign) CH_ASSIGN else CH_LEAD)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.GOLD)
            .setContentTitle(if (lead.optString("kind") == "assign") lead.optString("headline") + ": " + name else "New lead: $name")
            .setContentText(listOf(proj, lead.optString("source", "")).filter { it.isNotBlank() }.joinToString(" • "))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(if (isAssign) assignToneUri(ctx) else toneUri(ctx))
            .setVibrate(longArrayOf(0, 500, 250, 500, 250, 700))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        try { NotificationManagerCompat.from(ctx).notify(leadNotifId(lid), n) } catch (e: SecurityException) { }
    }

    fun leadNotifId(leadId: Int): Int = 50000 + (leadId % 40000)

    /** Lead(s) assigned by Admin: same big popup + ringtone as a new lead, with an "Accept" button. */
    fun assignPopup(ctx: Context, item: JSONObject) {
        val lid = item.optInt("lead_id", 0)
        val sub = item.optString("subtitle")
        val bulk = lid <= 0
        val lead = JSONObject()
            .put("id", lid)
            .put("kind", "assign")
            .put("badge", if (bulk) "LEADS ASSIGNED" else "LEAD ASSIGNED")
            .put("headline", item.optString("title", "New lead assigned"))
            .put("client_name", if (bulk) item.optString("title") else sub.substringBefore(" • ").ifBlank { "New buyer" })
            .put("project_name", if (bulk) "" else (if (sub.contains(" • ")) sub.substringAfter(" • ") else ""))
            .put("detail", if (bulk) sub else "")
            .put("time_ist", item.optString("time_ist"))
        newLead(ctx, lead)
    }

    fun cancel(ctx: Context, id: Int) {
        try { NotificationManagerCompat.from(ctx).cancel(id) } catch (e: Exception) { }
    }

    fun whatsapp(ctx: Context, m: JSONObject) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val lid = m.optInt("lead_id", 0)
        val name = m.optString("client_name", "Client")
        val pi = openAppPi(ctx, 8000 + (lid % 1000), Intent(ctx, WhatsAppChatActivity::class.java).putExtra("lead_id", lid).putExtra("client_name", name))
        val n = NotificationCompat.Builder(ctx, CH_WA)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.WA)
            .setContentTitle("$name replied on WhatsApp")
            .setContentText(m.optString("message_text", ""))
            .setStyle(NotificationCompat.BigTextStyle().bigText(m.optString("message_text", "")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(60000 + (lid % 30000), n) } catch (e: SecurityException) { }
    }

    /** Team message / staff movement update. */
    fun update(ctx: Context, item: JSONObject) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val type = item.optString("type")
        val target = when (type) {
            "GPS_ALERT" -> Intent(ctx, LiveMapActivity::class.java)
            "TEAM" -> Intent(ctx, TeamChatActivity::class.java)
            "ASSIGN", "VISIT" -> if (item.optInt("lead_id", 0) > 0) Intent(ctx, LeadDetailActivity::class.java).putExtra("lead_id", item.optInt("lead_id")) else Intent(ctx, NotificationsActivity::class.java)
            "HR" -> { val s = SessionManager(ctx); if (s.isAdmin() || s.isHr()) Intent(ctx, HrActivity::class.java).putExtra("tab", HrUi.tabFor(item.optString("title"))) else Intent(ctx, MyHrActivity::class.java) }
            else -> Intent(ctx, NotificationsActivity::class.java)
        }
        val key = item.optString("key", type + item.optLong("ts"))
        val pi = openAppPi(ctx, 8500 + (key.hashCode() and 0x3ff), target)
        val staff = type == "GPS_ALERT"
        val n = NotificationCompat.Builder(ctx, if (staff) CH_STAFF else CH_TEAM)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.NAVY)
            .setContentTitle(item.optString("title"))
            .setContentText(item.optString("subtitle"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.optString("subtitle")))
            .setPriority(if (staff) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setGroup("rsb_updates")
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(70000 + (key.hashCode() and 0x7fff), n) } catch (e: SecurityException) { }
    }

    fun updatesSummary(ctx: Context, count: Int) {
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val pi = openAppPi(ctx, 8499, Intent(ctx, NotificationsActivity::class.java))
        val n = NotificationCompat.Builder(ctx, CH_TEAM)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.NAVY)
            .setContentTitle("$count new team updates")
            .setContentText("Tap to see all updates")
            .setAutoCancel(true)
            .setGroup("rsb_updates")
            .setGroupSummary(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(69999, n) } catch (e: SecurityException) { }
    }

    /** Employee switched off a required setting: keep reminding until the setup screen is complete. */
    fun setupNeeded(ctx: Context, why: String) {
        if (!SessionManager(ctx).isEmployee()) return
        if (PermissionGateActivity.allRequiredOk(ctx)) { cancel(ctx, ID_SETUP); return }
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_GPS)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.RED)
            .setContentTitle("RSB app is locked")
            .setContentText(if (why.isNotBlank()) "Allow again: $why" else "Open the app and allow all steps")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppPi(ctx, 7012, Intent(ctx, PermissionGateActivity::class.java)))
            .build()
        try { NotificationManagerCompat.from(ctx).notify(ID_SETUP, n) } catch (e: SecurityException) { }
    }

    /** Employee turned GPS off: keep reminding until it is on again. */
    fun locationOff(ctx: Context, show: Boolean) {
        if (!show) { cancel(ctx, ID_GPS_OFF); return }
        ensureChannels(ctx)
        if (!canPost(ctx)) return
        val pi = PendingIntent.getActivity(ctx, 7011,
            Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CH_GPS)
            .setSmallIcon(R.drawable.ic_stat_rsb)
            .setLargeIcon(logo(ctx))
            .setColor(C.RED)
            .setContentTitle("Location is OFF")
            .setContentText("Please turn on Location. Your manager can't see you right now.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(ID_GPS_OFF, n) } catch (e: SecurityException) { }
    }
}
