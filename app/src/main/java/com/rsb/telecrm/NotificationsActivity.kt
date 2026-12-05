package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class NotificationsActivity : AppCompatActivity() {
    private lateinit var layoutRows: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications)

        layoutRows = findViewById(R.id.layoutNotifRows)
        findViewById<TextView>(R.id.btnBackNotif).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnClearAllNotifs).setOnClickListener {
            layoutRows.removeAllViews()
            Toast.makeText(this, "All notifications cleared", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnReadAllNotifs).setOnClickListener {
            Toast.makeText(this, "All notifications marked read", Toast.LENGTH_SHORT).show()
        }

        loadNotifications()
    }

    private fun loadNotifications() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=check_alerts&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                layoutRows.removeAllViews()
                val arr = res.optJSONArray("notifications") ?: JSONArray()
                if (arr.length() == 0) {
                    val empty = TextView(this).apply {
                        text = "No new notifications."
                        setTextColor(0xFF64748B.toInt())
                        setPadding(48, 48, 48, 48)
                    }
                    layoutRows.addView(empty)
                    return@runOnUiThread
                }

                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    val type = n.optString("type", "LEAD")
                    val lid = n.optInt("lead_id", 0)
                    val title = n.optString("title", "Notification")
                    val subTag = n.optString("sub_tag", "")
                    val subtitle = n.optString("subtitle", "")
                    val timeIst = n.optString("time_ist", "")

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(36, 30, 36, 30)
                        setOnClickListener {
                            when (type) {
                                "GPS_ALERT" -> startActivity(Intent(this@NotificationsActivity, LiveMapActivity::class.java))
                                "TEAM" -> startActivity(Intent(this@NotificationsActivity, TeamHubActivity::class.java))
                                "WHATSAPP" -> {
                                    val it = Intent(this@NotificationsActivity, WhatsAppChatActivity::class.java)
                                    it.putExtra("lead_id", lid)
                                    it.putExtra("client_name", title)
                                    startActivity(it)
                                }
                                else -> {
                                    val it = Intent(this@NotificationsActivity, LeadDetailActivity::class.java)
                                    it.putExtra("lead_id", lid)
                                    it.putExtra("client_name", title)
                                    startActivity(it)
                                }
                            }
                        }
                    }

                    val iconTv = TextView(this).apply {
                        text = when (type) {
                            "GPS_ALERT" -> "📍"
                            "TEAM" -> "👥"
                            "WHATSAPP" -> "💬"
                            else -> "👤"
                        }
                        textSize = 22f
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(96, 96)
                    }
                    row.addView(iconTv)

                    val midCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(24, 0, 12, 0)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val t1 = TextView(this).apply {
                        text = "$title $subTag"
                        setTextColor(0xFF111834.toInt())
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val t2 = TextView(this).apply {
                        text = subtitle
                        setTextColor(0xFF64748B.toInt())
                        textSize = 12f
                    }
                    midCol.addView(t1)
                    midCol.addView(t2)
                    row.addView(midCol)

                    val timeTv = TextView(this).apply {
                        text = timeIst
                        setTextColor(0xFF94A3B8.toInt())
                        textSize = 11f
                    }
                    row.addView(timeTv)

                    layoutRows.addView(row)

                    val div = android.view.View(this).apply {
                        setBackgroundColor(0xFFE2E8F0.toInt())
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
                    }
                    layoutRows.addView(div)
                }
            }
        }
    }
}