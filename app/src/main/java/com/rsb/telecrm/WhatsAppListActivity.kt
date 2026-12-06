package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class WhatsAppListActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#075E54"))
            setPadding(32, 36, 32, 36)
        }
        val btnBack = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(0, 0, 28, 0)
            setOnClickListener { finish() }
        }
        val tvTitle = TextView(this).apply {
            text = "WhatsApp Chats"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        header.addView(btnBack)
        header.addView(tvTitle)
        root.addView(header)

        val llList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(llList) }
        root.addView(scroll)
        setContentView(root)

        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "wa_chat")
                put("emp_id", empId)
                put("is_admin", isAdmin)
            })
            runOnUiThread {
                val arr = res.optJSONArray("contacts") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(36, 28, 36, 28)
                        setOnClickListener {
                            startActivity(Intent(this@WhatsAppListActivity, WhatsAppChatActivity::class.java).apply {
                                putExtra("lead_id", c.optInt("id", 0))
                                putExtra("client_name", c.optString("client_name", "Buyer"))
                            })
                        }
                    }
                    val t1 = TextView(this).apply {
                        text = c.optString("client_name", "Buyer")
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 16f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    val t2 = TextView(this).apply {
                        text = c.optString("masked_phone", "+91 ••••••••")
                        setTextColor(Color.parseColor("#059669"))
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