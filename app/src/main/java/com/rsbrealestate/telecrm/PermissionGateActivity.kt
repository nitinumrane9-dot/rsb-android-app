package com.rsbrealestate.telecrm

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Employees only. The app cannot be used until every setting that keeps live location working is allowed:
 * Location, "Allow all the time", Notifications, Battery "No restrictions", Pop-up alerts, GPS on (+ Auto-start on some brands).
 */
class PermissionGateActivity : RsbActivity() {

    companion object {
        fun fineOk(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        fun bgOk(c: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        fun notifOk(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        fun batteryOk(c: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
        fun popupOk(c: Context) = Build.VERSION.SDK_INT < 34 ||
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canUseFullScreenIntent()
        fun gpsOk(c: Context): Boolean = try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) lm.isLocationEnabled
            else lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
        } catch (e: Exception) { true }

        fun powerSaveOk(c: Context): Boolean = try { !(c.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode } catch (e: Exception) { true }

        fun allRequiredOk(c: Context) = missing(c).isEmpty()

        /** Names of the required settings that are switched off right now (read live from the phone, cannot be faked). */
        fun missing(c: Context): List<String> {
            val m = ArrayList<String>()
            if (!fineOk(c)) m.add("Location")
            if (!bgOk(c)) m.add("Location: Allow all the time")
            if (!notifOk(c)) m.add("Notifications")
            if (!batteryOk(c)) m.add("Battery: No restrictions")
            if (!popupOk(c)) m.add("Pop-up alerts")
            if (!gpsOk(c)) m.add("Location (GPS) ON")
            if (!powerSaveOk(c)) m.add("Power saving OFF")
            return m
        }

        private val AUTOSTART_BRANDS = listOf("xiaomi", "redmi", "poco", "oppo", "realme", "vivo", "iqoo", "oneplus", "huawei", "honor", "asus", "letv", "infinix", "tecno")
        fun needsAutostart(): Boolean = Build.MANUFACTURER.lowercase().let { m -> AUTOSTART_BRANDS.any { m.contains(it) } }
    }

    private lateinit var list: LinearLayout
    private lateinit var continueBtn: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)
        if (!session.isEmployee()) { finish(); return }

        val scroll = ScrollView(this).apply { setBackgroundColor(C.BG); isFillViewport = true }
        val col = vbox().apply { setPadding(dp(18), dp(22), dp(18), dp(28)) }
        col.addView(txt("Hi ${session.getEmpName().split(" ").first()},", 15f, C.MUTED, MEDIUM))
        col.addView(txt("Set up your phone", 26f, C.TEXT, BOLD).apply { setPadding(0, dp(6), 0, dp(6)) })
        col.addView(txt("Company rule: the app opens only when every step below is allowed. If one is switched off later, the app locks again until it is allowed.", 13f, C.MUTED, REGULAR).apply { setLineSpacing(0f, 1.15f) })
        list = vbox()
        col.addView(list, lpMW(18, 18, this))
        continueBtn = pillBtn("Continue", C.NAVY, Color.WHITE, R.drawable.ic_chevron, 54)
        continueBtn.setOnClickListener {
            render()
            val miss = missing(this)
            if (miss.isEmpty()) {
                Background.ensureRunning(this)
                startActivity(Intent(this, DashboardActivity::class.java))
                finish()
            } else {
                Toast.makeText(this, "Still off: " + miss.joinToString(", "), Toast.LENGTH_LONG).show()
            }
        }
        col.addView(continueBtn)
        col.addView(pillBtn("Sign out", Color.TRANSPARENT, C.MUTED, 0, 44).apply {
            setOnClickListener {
                Background.stopAll(this@PermissionGateActivity)
                session.logout()
                startActivity(Intent(this@PermissionGateActivity, LoginActivity::class.java))
                finish()
            }
        }, lpMW(8, 0, this))
        scroll.addView(col)
        setContentView(scroll)
    }

    // Re-check every 2 seconds so the ticks always match the phone's real settings
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { render(); ticker.postDelayed(this, 2000) } }

    override fun onResume() {
        super.onResume()
        render()
        ticker.removeCallbacks(tick)
        ticker.postDelayed(tick, 2000)
    }

    override fun onPause() {
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    private fun render() {
        list.removeAllViews()
        var n = 1
        fun step(title: String, sub: String, ok: Boolean, action: () -> Unit) {
            list.addView(row(n++, title, sub, ok, action), lpMW(0, 10, this))
        }
        step("Location", "Tap Allow → \"While using the app\" or \"Precise\"", fineOk(this)) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 201)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            step("Location: Allow all the time", "Needed so location works when the screen is locked", bgOk(this)) {
                if (!fineOk(this)) {
                    Toast.makeText(this, "First allow step 1", Toast.LENGTH_SHORT).show()
                } else {
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 202)
                }
            }
        }
        step("Notifications", "New leads and client replies", notifOk(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 203)
            } else openAppNotificationSettings()
        }
        step("Battery: No restrictions", "Stops the phone from closing the app in the background", batteryOk(this)) {
            try {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).setData(Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e2: Exception) { openAppSettings() }
            }
        }
        if (Build.VERSION.SDK_INT >= 34) {
            step("Pop-up alerts", "Shows a new lead in big on the screen, even when locked", popupOk(this)) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).setData(Uri.parse("package:$packageName")))
                } catch (e: Exception) { openAppSettings() }
            }
        }
        step("Turn on Location (GPS)", "Keep Location ON during your shift", gpsOk(this)) {
            try { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } catch (e: Exception) { }
        }
        step("Power saving OFF", "Power saving stops location when the screen is locked", powerSaveOk(this)) {
            try { startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)) } catch (e: Exception) {
                try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (e2: Exception) { }
            }
        }
        if (needsAutostart()) {
            val s = SessionManager(this)
            step("Auto-start (${Build.MANUFACTURER})", "Turn ON \"Auto-start\" for RSB Real Estate, then come back", s.isAutostartConfirmed()) {
                openAutostart()
                s.setAutostartConfirmed()
            }
        }
        val ok = allRequiredOk(this)
        continueBtn.alpha = if (ok) 1f else 0.45f
    }

    private fun row(num: Int, title: String, sub: String, ok: Boolean, action: () -> Unit): LinearLayout {
        val r = card(14, Color.WHITE, 22).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (ok) r.addView(circleBtn(R.drawable.ic_check, C.GREEN_BG, C.GREEN, 40, 20))
        else r.addView(txt(num.toString(), 15f, C.NAVY, BOLD).apply {
            gravity = Gravity.CENTER
            background = ovalBg(C.BUTTER)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        })
        val c = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
        c.addView(txt(title, 14f, C.TEXT, BOLD))
        c.addView(txt(if (ok) "Done" else sub, 12f, if (ok) C.GREEN else C.MUTED, REGULAR).apply { setPadding(0, dp(3), 0, 0) })
        r.addView(c, lpWeight(this))
        if (!ok) {
            r.addView(txt("Allow", 12f, Color.WHITE, BOLD).apply {
                background = roundBg(C.NAVY, 99)
                setPadding(dp(14), dp(8), dp(14), dp(8))
            })
            r.isClickable = true
            r.setOnClickListener { action() }
        }
        return r
    }

    private fun openAppSettings() {
        try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.fromParts("package", packageName, null))) } catch (e: Exception) { }
    }

    private fun openAppNotificationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (e: Exception) { openAppSettings() }
    }

    /** Brand-specific "Auto-start" screens (Xiaomi, Oppo, Vivo, ...). Falls back to the app's settings page. */
    private fun openAutostart() {
        val intents = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            ComponentName("com.asus.mobilemanager", "com.asus.mobilemanager.MainActivity"),
            ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity")
        )
        for (cn in intents) {
            try {
                startActivity(Intent().setComponent(cn).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: Exception) { }
        }
        openAppSettings()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 201 && !fineOk(this) && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.ACCESS_FINE_LOCATION)) {
            // "Don't ask again" was chosen -> only the settings page can fix it
            Toast.makeText(this, "Open Permissions → Location → Allow all the time", Toast.LENGTH_LONG).show()
            openAppSettings()
        }
        if (requestCode == 202 && !bgOk(this)) {
            Toast.makeText(this, "Choose \"Allow all the time\"", Toast.LENGTH_LONG).show()
        }
        render()
    }
}
