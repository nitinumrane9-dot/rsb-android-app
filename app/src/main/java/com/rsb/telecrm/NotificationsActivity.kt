package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class NotificationsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F4F5F7")) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Color.parseColor("#050A30")); setPadding(32, 34, 32, 34) }
        val back = TextView(this).apply { text = "←"; setTextColor(Color.WHITE); textSize = 22f; setPadding(0, 0, 26, 0); setOnClickListener { finish() } }
        val ttl = TextView(this).apply { text = "🔔 Live Alerts & Notifications"; setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD) }
        hdr.addView(back); hdr.addView(ttl); root.addView(hdr)

        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        scroll.addView(box); root.addView(scroll)
        setContentView(root)

        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "check_alerts")
                put("emp_id", prefs.getInt("emp_id", 0))
                put("is_admin", prefs.getBoolean("is_admin", false))
            })
            runOnUiThread {
                val arr = res.optJSONArray("notifications") ?: return@runOnUiThread
                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    val tv = TextView(this).apply {
                        text = "${n.optString("title")} ${n.optString("sub_tag")} • ${n.optString("time_ist")}\n${n.optString("subtitle")}"
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(30, 24, 30, 24)
                        textSize = 13f
                        setTextColor(Color.parseColor("#0F172A"))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 14) }
                    }
                    box.addView(tv)
                }
            }
        }.start()
    }
}