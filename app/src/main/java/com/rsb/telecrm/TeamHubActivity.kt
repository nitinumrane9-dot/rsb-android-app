package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class TeamHubActivity : AppCompatActivity() {
    private lateinit var llMsgs: LinearLayout
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#EFEAE2")) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.parseColor("#050A30")); setPadding(32, 34, 32, 34) }
        val btnBack = TextView(this).apply { text = "←  RSB All Staff Group"; setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD); setOnClickListener { finish() } }
        header.addView(btnBack)
        root.addView(header)

        llMsgs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
        root.addView(ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f); addView(llMsgs) })

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE); setPadding(16, 12, 16, 12) }
        val et = EditText(this).apply { hint = "Message group..."; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val btn = Button(this).apply {
            text = "Send"
            setBackgroundColor(Color.parseColor("#050A30"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val t = et.text.toString().trim()
                if (t.isEmpty()) return@setOnClickListener
                et.setText("")
                Thread {
                    ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                        put("sub", "send_team_message"); put("group_id", 1); put("emp_id", empId); put("emp_name", empName); put("message_text", t)
                    })
                    loadGroup()
                }.start()
            }
        }
        bar.addView(et); bar.addView(btn); root.addView(bar)
        setContentView(root)
        loadGroup()
    }

    private fun loadGroup() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply { put("sub", "team_chat_messages"); put("group_id", 1) })
            runOnUiThread {
                llMsgs.removeAllViews()
                val arr = res.optJSONArray("messages") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val tv = TextView(this).apply {
                        text = "${m.optString("sender_name")} • ${m.optString("time_ist")}\n${m.optString("message_text")}"
                        setBackgroundColor(Color.WHITE)
                        setPadding(24, 18, 24, 18)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 12) }
                    }
                    llMsgs.addView(tv)
                }
            }
        }.start()
    }
}