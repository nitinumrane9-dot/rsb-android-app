package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class WhatsAppListActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F4F5F7")) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Color.parseColor("#075E54")); setPadding(32, 34, 32, 34) }
        val back = TextView(this).apply { text = "←"; setTextColor(Color.WHITE); textSize = 22f; setPadding(0, 0, 26, 0); setOnClickListener { finish() } }
        val ttl = TextView(this).apply { text = "💬 WhatsApp Client Chats"; setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD) }
        hdr.addView(back); hdr.addView(ttl); root.addView(hdr)

        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        scroll.addView(box); root.addView(scroll)
        setContentView(root)

        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "wa_chat")
                put("emp_id", prefs.getInt("emp_id", 0))
                put("is_admin", prefs.getBoolean("is_admin", false))
            })
            runOnUiThread {
                val arr = res.optJSONArray("contacts") ?: return@runOnUiThread
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(32, 26, 32, 26)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 14) }
                        setOnClickListener {
                            startActivity(Intent(this@WhatsAppListActivity, WhatsAppChatActivity::class.java).apply {
                                putExtra("lead_id", c.optInt("id", 0))
                                putExtra("client_name", c.optString("client_name"))
                            })
                        }
                    }
                    card.addView(TextView(this).apply { text = c.optString("client_name"); textSize = 15f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.parseColor("#0F172A")) })
                    card.addView(TextView(this).apply { text = c.optString("masked_phone"); textSize = 12f; setTextColor(Color.parseColor("#15803D")) })
                    box.addView(card)
                }
            }
        }.start()
    }
}