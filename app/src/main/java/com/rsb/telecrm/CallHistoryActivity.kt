package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class CallHistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F8FAFC")) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.parseColor("#050A30")); setPadding(32, 34, 32, 34) }
        header.addView(TextView(this).apply { text = "←  Recent Call Logs"; setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD); setOnClickListener { finish() } })
        root.addView(header)

        val ll = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        root.addView(ScrollView(this).apply { addView(ll) })
        setContentView(root)

        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply { put("sub", "call_history"); put("emp_id", empId); put("is_admin", isAdmin) })
            runOnUiThread {
                val arr = res.optJSONArray("calls") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    val tv = TextView(this).apply {
                        text = "${c.optString("client_name")} (${c.optString("masked_client_hash")})\n${c.optString("call_status")} • ${c.optString("duration_fmt")} • ${c.optString("time_ist")}"
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(28, 24, 28, 24)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 14) }
                    }
                    ll.addView(tv)
                }
            }
        }.start()
    }
}