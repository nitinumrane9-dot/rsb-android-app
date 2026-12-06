package com.rsb.telecrm

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class TeamHubActivity : AppCompatActivity() {
    private lateinit var llMsgs: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F4F5F7")) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Color.parseColor("#050A30")); setPadding(32, 34, 32, 34) }
        val back = TextView(this).apply { text = "←"; setTextColor(Color.WHITE); textSize = 22f; setPadding(0, 0, 26, 0); setOnClickListener { finish() } }
        val ttl = TextView(this).apply { text = "👥 RSB All Staff Group Chat"; setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD) }
        hdr.addView(back); hdr.addView(ttl); root.addView(hdr)

        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        llMsgs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        scroll.addView(llMsgs); root.addView(scroll)

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE); setPadding(20, 16, 20, 16) }
        val et = EditText(this).apply { hint = "Message team..."; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val send = Button(this).apply {
            text = "Send"
            setBackgroundColor(Color.parseColor("#050A30"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) {
                    et.setText("")
                    val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
                    Thread {
                        ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                            put("sub", "send_team_message")
                            put("group_id", 1)
                            put("emp_id", prefs.getInt("emp_id", 0))
                            put("emp_name", prefs.getString("emp_name", "Advisor"))
                            put("message_text", t)
                        })
                        runOnUiThread { loadMsgs() }
                    }.start()
                }
            }
        }
        bar.addView(et); bar.addView(send); root.addView(bar)
        setContentView(root)
        loadMsgs()
    }

    private fun loadMsgs() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "team_chat_messages")
                put("group_id", 1)
            })
            runOnUiThread {
                llMsgs.removeAllViews()
                val arr = res.optJSONArray("messages") ?: return@runOnUiThread
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val tv = TextView(this).apply {
                        text = "${m.optString("sender_name")} • ${m.optString("time_ist")}\n${m.optString("message_text")}"
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(28, 20, 28, 20)
                        textSize = 13f
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 12) }
                    }
                    llMsgs.addView(tv)
                }
            }
        }.start()
    }
}