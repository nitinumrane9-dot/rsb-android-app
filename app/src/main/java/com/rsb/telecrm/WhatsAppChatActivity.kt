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

class WhatsAppChatActivity : AppCompatActivity() {
    private var leadId = 0
    private lateinit var llMsgs: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Buyer"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#EFEAE2")) }
        val hdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Color.parseColor("#075E54")); setPadding(32, 34, 32, 34) }
        val back = TextView(this).apply { text = "←"; setTextColor(Color.WHITE); textSize = 22f; setPadding(0, 0, 26, 0); setOnClickListener { finish() } }
        val ttl = TextView(this).apply { text = cName; setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, android.graphics.Typeface.BOLD); layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val btnTpl = TextView(this).apply {
            text = "Welcome"
            setBackgroundColor(Color.parseColor("#FACC15"))
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(22, 12, 22, 12)
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setOnClickListener { sendMsg("template", "") }
        }
        hdr.addView(back); hdr.addView(ttl); hdr.addView(btnTpl); root.addView(hdr)

        val scroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        llMsgs = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        scroll.addView(llMsgs); root.addView(scroll)

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE); setPadding(20, 16, 20, 16) }
        val et = EditText(this).apply { hint = "Type WhatsApp message..."; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        val send = Button(this).apply {
            text = "Send"
            setBackgroundColor(Color.parseColor("#00A884"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) { et.setText(""); sendMsg("text", t) }
            }
        }
        bar.addView(et); bar.addView(send); root.addView(bar)
        setContentView(root)
        loadChat()
    }

    private fun sendMsg(mode: String, txt: String) {
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        Thread {
            ApiClient.postJson(ApiClient.WA_URL, JSONObject().apply {
                put("wa_action", "send_masked_wa_message")
                put("lead_id", leadId)
                put("emp_id", prefs.getInt("emp_id", 0))
                put("emp_name", prefs.getString("emp_name", "Advisor"))
                put("send_mode", mode)
                put("message_text", txt)
            })
            runOnUiThread { loadChat() }
        }.start()
    }

    private fun loadChat() {
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "wa_chat")
                put("lead_id", leadId)
                put("emp_id", prefs.getInt("emp_id", 0))
                put("is_admin", prefs.getBoolean("is_admin", false))
            })
            runOnUiThread {
                llMsgs.removeAllViews()
                val arr = res.optJSONArray("messages") ?: return@runOnUiThread
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val isOut = m.optString("direction") == "OUTBOUND"
                    val tv = TextView(this).apply {
                        text = "${m.optString("emp_name")} (${m.optString("time_ist")})\n${m.optString("message_text")}"
                        setBackgroundColor(if (isOut) Color.parseColor("#D9FDD3") else Color.WHITE)
                        setTextColor(Color.parseColor("#0F172A"))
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