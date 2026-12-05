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
    private lateinit var rowsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_notifications)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        rowsBox = findViewById(R.id.layoutNotificationRows)

        findViewById<View>(R.id.btnBackNotifs).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnClearAllNotifs).setOnClickListener {
            rowsBox.removeAllViews()
            Toast.makeText(this, "All notifications cleared", Toast.LENGTH_SHORT).show()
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
                rowsBox.removeAllViews()
                val arr = res.optJSONArray("notifications") ?: JSONArray()
                if (arr.length() == 0) {
                    val empty = TextView(this).apply {
                        text = "No notifications yet."
                        setTextColor(0xFF64748B.toInt())
                        setPadding(36, 48, 36, 48)
                    }
                    rowsBox.addView(empty)
                    return@runOnUiThread
                }

                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    val type = n.optString("type", "LEAD")
                    val iconChar = when (type) {
                        "TEAM" -> "👥"
                        "WHATSAPP" -> "💬"
                        else -> "👤"
                    }

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(32, 28, 32, 28)
                        setOnClickListener {
                            val lid = n.optInt("lead_id", 0)
                            when (type) {
                                "TEAM" -> startActivity(Intent(this@NotificationsActivity, TeamHubActivity::class.java))
                                "WHATSAPP" -> {
                                    val it = Intent(this@NotificationsActivity, WhatsAppChatActivity::class.java)
                                    it.putExtra("lead_id", lid)
                                    it.putExtra("client_name", n.optString("title"))
                                    startActivity(it)
                                }
                                else -> {
                                    val it = Intent(this@NotificationsActivity, LeadDetailActivity::class.java)
                                    it.putExtra("lead_id", lid)
                                    it.putExtra("client_name", n.optString("title"))
                                    startActivity(it)
                                }
                            }
                        }
                    }

                    val icTv = TextView(this).apply {
                        text = iconChar
                        textSize = 22f
                        gravity = Gravity.CENTER
                        val ilp = LinearLayout.LayoutParams(96, 96)
                        ilp.setMargins(0, 0, 24, 0)
                        layoutParams = ilp
                    }

                    val midCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val titleTv = TextView(this).apply {
                        text = "${n.optString("title")} ${n.optString("sub_tag")}"
                        setTextColor(0xFF111834.toInt())
                        textSize = 15f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val subTv = TextView(this).apply {
                        text = n.optString("subtitle")
                        setTextColor(0xFF64748B.toInt())
                        textSize = 13f
                    }
                    midCol.addView(titleTv)
                    midCol.addView(subTv)

                    val timeTv = TextView(this).apply {
                        text = n.optString("time_ist")
                        setTextColor(0xFF94A3B8.toInt())
                        textSize = 11f
                        gravity = Gravity.END
                    }

                    row.addView(icTv)
                    row.addView(midCol)
                    row.addView(timeTv)
                    rowsBox.addView(row)

                    val divider = View(this).apply {
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
                        setBackgroundColor(0xFFE2E8F0.toInt())
                    }
                    rowsBox.addView(divider)
                }
            }
        }
    }
}