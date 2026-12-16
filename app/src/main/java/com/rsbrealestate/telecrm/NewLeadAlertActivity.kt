package com.rsbrealestate.telecrm

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONObject

/** Big full-screen "New lead" popup with the RSB ringtone. Opens even on the lock screen. */
class NewLeadAlertActivity : RsbActivity() {

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lead = JSONObject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = C.NAVY
        window.navigationBarColor = C.NAVY
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
        show(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    private fun show(i: Intent) {
        try { lead = JSONObject(i.getStringExtra("lead_json") ?: "{}") } catch (e: Exception) { }
        val lid = lead.optInt("id", 0)
        RsbNotify.cancel(this, RsbNotify.leadNotifId(lid)) // stop the notification sound, the popup plays it
        if (!SessionManager(this).isLoggedIn()) { finish(); return }

        val root = FrameLayout(this).apply { setBackgroundColor(C.NAVY) }
        val col = vbox().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(22), dp(40), dp(22), dp(28))
        }
        col.addView(logoView(84, 24))
        val assign = lead.optString("kind") == "assign"
        col.addView(pill(lead.optString("badge", "NEW LEAD"), C.NAVY, C.GOLD).apply { textSize = 13f; letterSpacing = 0.12f }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(22) })
        val name = lead.optString("client_name", "New buyer")
        col.addView(txt(name, 32f, Color.WHITE, BOLD, 2).apply { gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(6)) })
        col.addView(txt(lead.optString("masked_phone"), 16f, Color.parseColor("#C9CEDD"), MEDIUM).apply { gravity = Gravity.CENTER })
        if (assign && lid > 0) col.addView(txt(lead.optString("headline"), 14f, C.GOLD, BOLD, 2).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })

        val info = card(16, C.NAVY_2, 24)
        listOf(
            "Leads" to lead.optString("detail"),
            "Project" to lead.optString("project_name"),
            "BHK" to lead.optString("bhk"),
            "Budget" to lead.optString("budget"),
            "Source" to lead.optString("source"),
            "Time" to lead.optString("time_ist")
        ).filter { it.second.isNotBlank() }.forEach { (k, v) ->
            info.addView(hbox().apply {
                setPadding(0, dp(6), 0, dp(6))
                addView(txt(k, 13f, Color.parseColor("#AEB5CC"), MEDIUM), LinearLayout.LayoutParams(dp(90), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(txt(v, 14f, Color.WHITE, BOLD, 2), lpWeight(this@NewLeadAlertActivity))
            })
        }
        col.addView(info, lpMW(26, 0, this))
        col.addView(flexV())
        if (assign) {
            // Like a visitor alert: ringing popup stays until the employee taps Accept
            col.addView(pillBtn("Accept", C.GOLD, C.NAVY, R.drawable.ic_check, 64).apply {
                setOnClickListener { if (lid > 0) openLead(false) else openLeadsList() }
            }, lpMW(0, 12, this))
            if (lid > 0) col.addView(pillBtn("Accept & call now", Color.WHITE, C.NAVY, R.drawable.ic_call, 54).apply {
                setOnClickListener { openLead(true) }
            }, lpMW(0, 12, this))
        } else {
        col.addView(pillBtn("Call now", C.GOLD, C.NAVY, R.drawable.ic_call, 60).apply {
            setOnClickListener { openLead(true) }
        }, lpMW(0, 12, this))
        col.addView(pillBtn("Open lead", Color.WHITE, C.NAVY, R.drawable.ic_person, 54).apply {
            setOnClickListener { openLead(false) }
        }, lpMW(0, 12, this))
        col.addView(pillBtn("Later", C.NAVY_3, Color.WHITE, R.drawable.ic_close, 48).apply {
            setOnClickListener { stopAlarm(); finish() }
        })
        }
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        startAlarm()
    }

    private fun flexV() = android.view.View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) }

    private fun startAlarm() {
        stopAlarm()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@NewLeadAlertActivity,
                    if (lead.optString("kind") == "assign") RsbNotify.assignToneUri(this@NewLeadAlertActivity) else RsbNotify.toneUri(this@NewLeadAlertActivity))
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) { }
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 600, 400, 600, 400, 900, 1200)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            else { @Suppress("DEPRECATION") v.vibrate(pattern, 0) }
        } catch (e: Exception) { }
        handler.postDelayed({ stopAlarm() }, if (lead.optString("kind") == "assign") 60000L else 30000L) // assignment rings up to 1 minute or until Accept
    }

    private fun stopAlarm() {
        handler.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (e: Exception) { }
        try { player?.release() } catch (e: Exception) { }
        player = null
        try { (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel() } catch (e: Exception) { }
    }

    private fun openLeadsList() {
        stopAlarm()
        RsbNotify.cancel(this, RsbNotify.leadNotifId(0))
        startActivity(Intent(this, DashboardActivity::class.java).putExtra("tab", "LEADS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    // Back button does not close an assignment popup: it must be accepted
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (lead.optString("kind") == "assign") return
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    private fun openLead(call: Boolean) {
        stopAlarm()
        val lid = lead.optInt("id", 0)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val go = {
            startActivity(Intent(this, LeadDetailActivity::class.java)
                .putExtra("lead_id", lid)
                .putExtra("auto_call", call)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        if (km.isKeyguardLocked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { go() }
            })
        } else go()
    }

    override fun onDestroy() {
        stopAlarm()
        super.onDestroy()
    }
}
