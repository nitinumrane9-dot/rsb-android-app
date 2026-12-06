package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class NotificationsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#2B2B2B"))
            setPadding(28, 32, 28, 32)
        }
        val btnBack = TextView(this).apply {
            text = "←  NOTIFICATIONS"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setOnClickListener { finish() }
        }
        top.addView(btnBack)
        root.addView(top)

        val llList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val actBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 18, 24, 18)
        }
        val btnClear = Button(this).apply {
            text = "CLEAR ALL"
            setOnClickListener { llList.removeAllViews() }
        }
        actBar.addView(btnClear)
        root.addView(actBar)

        val scroll = ScrollView(this).apply { addView(llList) }
        root.addView(scroll)
        setContentView(root)

        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "check_alerts")
                put("emp_id", empId)
                put("is_admin", isAdmin)
            })
            runOnUiThread {
                val arr = res.optJSONArray("notifications") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val n = arr.getJSONObject(i)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(32, 24, 32, 24)
                    }
                    val t1 = TextView(this).apply {
                        text = "${n.optString("title")} ${n.optString("sub_tag")}  •  ${n.optString("time_ist")}"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val t2 = TextView(this).apply {
                        text = n.optString("subtitle")
                        setTextColor(Color.parseColor("#475569"))
                        textSize = 13f
                    }
                    row.addView(t1)
                    row.addView(t2)
                    llList.addView(row)
                }
            }
        }.start()
    }
}