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

class WhatsAppChatActivity : AppCompatActivity() {
    private var leadId = 0
    private lateinit var llMsgs: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EFEAE2"))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#075E54"))
            setPadding(32, 34, 32, 34)
        }
        val btnBack = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(0, 0, 24, 0)
            setOnClickListener { finish() }
        }
        val tvTitle = TextView(this).apply {
            text = cName
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        header.addView(btnBack)
        header.addView(tvTitle)
        root.addView(header)

        llMsgs = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(llMsgs)
        }
        root.addView(scroll)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            setPadding(16, 12, 16, 12)
        }
        val etMsg = EditText(this).apply {
            hint = "Type message..."
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSend = Button(this).apply {
            text = "Send"
            setBackgroundColor(Color.parseColor("#00A884"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val txt = etMsg.text.toString().trim()
                if (txt.isEmpty()) return@setOnClickListener
                etMsg.setText("")
                Thread {
                    ApiClient.postJson(ApiClient.WA_URL, JSONObject().apply {
                        put("wa_action", "send_masked_wa_message")
                        put("lead_id", leadId)
                        put("emp_id", empId)
                        put("emp_name", empName)
                        put("send_mode", "text")
                        put("message_text", txt)
                    })
                    loadChat()
                }.start()
            }
        }
        bar.addView(etMsg)
        bar.addView(btnSend)
        root.addView(bar)
        setContentView(root)
        loadChat()
    }

    private fun loadChat() {
        Thread {
            val res = ApiClient.getJson("${ApiClient.WA_URL}?wa_action=get_lead_wa_chat&lead_id=$leadId")
            runOnUiThread {
                llMsgs.removeAllViews()
                val msgs = res.optJSONArray("messages") ?: JSONArray()
                for (i in 0 until msgs.length()) {
                    val m = msgs.getJSONObject(i)
                    val isOut = m.optString("direction") == "OUTBOUND"
                    val tv = TextView(this).apply {
                        text = "${m.optString("emp_name")}\n${m.optString("message_text")}\n${m.optString("time_ist")}"
                        setBackgroundColor(if (isOut) Color.parseColor("#D9FDD3") else Color.WHITE)
                        setTextColor(Color.parseColor("#0F172A"))
                        setPadding(28, 20, 28, 20)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            setMargins(if (isOut) 80 else 0, 0, if (isOut) 0 else 80, 16)
                        }
                    }
                    llMsgs.addView(tv)
                }
            }
        }.start()
    }
}