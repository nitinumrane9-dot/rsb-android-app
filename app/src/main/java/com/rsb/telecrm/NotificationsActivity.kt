package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class NotificationsActivity : AppCompatActivity() {
    private var empId = 0
    private var isAdmin = false
    private lateinit var layoutList: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        layoutList = findViewById(R.id.layoutNotifsList)

        findViewById<View>(R.id.btnBackNotifs).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnClearAllNotifs).setOnClickListener {
            layoutList.removeAllViews()
            Toast.makeText(this, "Notifications cleared", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnReadAllNotifs).setOnClickListener {
            Toast.makeText(this, "All notifications marked as read", Toast.LENGTH_SHORT).show()
        }

        loadNotifications()
    }

    private fun loadNotifications() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=check_alerts&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                layoutList.removeAllViews()
                val arr = res.optJSONArray("notifications") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = o.optString("type", "LEAD")
                    val leadId = o.optInt("lead_id", 0)
                    val title = o.optString("title", "Alert")
                    val subTag = o.optString("sub_tag", "")
                    val subText = o.optString("subtitle", "")
                    val timeIst = o.optString("time_ist", "")

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(36, 32, 36, 32)
                        setOnClickListener {
                            when (type) {
                                "GPS_ALERT" -> startActivity(Intent(this@NotificationsActivity, LiveMapActivity::class.java))
                                "TEAM" -> startActivity(Intent(this@NotificationsActivity, TeamHubActivity::class.java))
                                "WHATSAPP" -> {
                                    val it = Intent(this@NotificationsActivity, WhatsAppChatActivity::class.java)
                                    it.putExtra("lead_id", leadId)
                                    it.putExtra("client_name", title)
                                    startActivity(it)
                                }
                                else -> finish()
                            }
                        }
                    }

                    val icon = TextView(this).apply {
                        text = when (type) {
                            "GPS_ALERT" -> "📍"
                            "TEAM" -> "💬"
                            "WHATSAPP" -> "📱"
                            else -> "📄"
                        }
                        textSize = 22f
                        setTextColor(0xFF64748B.toInt())
                        layoutParams = LinearLayout.LayoutParams(90, 90)
                        gravity = Gravity.CENTER
                    }
                    row.addView(icon)

                    val mid = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(24, 0, 16, 0)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val tvTop = TextView(this).apply {
                        text = "$title $subTag"
                        setTextColor(0xFF111834.toInt())
                        textSize = 15f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val tvSub = TextView(this).apply {
                        text = subText
                        setTextColor(if (type == "GPS_ALERT") 0xFFB91C1C.toInt() else 0xFF64748B.toInt())
                        textSize = 13f
                    }
                    mid.addView(tvTop)
                    mid.addView(tvSub)
                    row.addView(mid)

                    val tvTime = TextView(this).apply {
                        text = timeIst
                        setTextColor(0xFF94A3B8.toInt())
                        textSize = 12f
                    }
                    row.addView(tvTime)

                    layoutList.addView(row)
                    val div = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                        setBackgroundColor(0xFFE2E8F0.toInt())
                    }
                    layoutList.addView(div)
                }
            }
        }
    }
}