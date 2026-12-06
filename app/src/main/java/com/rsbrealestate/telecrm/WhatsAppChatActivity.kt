package com.rsbrealestate.telecrm

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class WhatsAppChatActivity : AppCompatActivity() {

    private var activeLeadId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)
        activeLeadId = intent.getIntExtra("lead_id", 0)
        val initName = intent.getStringExtra("client_name") ?: "WhatsApp Chats"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EFEAE2"))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 24, 32, 24)
            setBackgroundColor(Color.parseColor("#075E54"))
        }
        val titleTxt = TextView(this).apply {
            text = "←  💬 $initName"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { finish() }
        }
        val tplBtn = TextView(this).apply {
            text = "Welcome"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(22, 10, 22, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F4B942"))
                cornerRadius = 20f
            }
        }
        topBar.addView(titleTxt)
        topBar.addView(tplBtn)
        root.addView(topBar)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(24, 20, 24, 20)
        }
        val msgBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(msgBox)
        root.addView(scroll)

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(20, 16, 20, 16)
            setBackgroundColor(Color.parseColor("#F0F2F5"))
        }
        val msgInput = EditText(this).apply {
            hint = "Type WhatsApp message..."
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(28, 18, 28, 18)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 40f
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 14, 0) }
        }
        val sendBtn = Button(this).apply {
            text = "➤"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00A884"))
                cornerRadius = 48f
            }
            layoutParams = LinearLayout.LayoutParams(108, 108)
        }
        inputBar.addView(msgInput)
        inputBar.addView(sendBtn)
        root.addView(inputBar)
        setContentView(root)

        fun loadChat() {
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.WA_API_URL,
                    JSONObject()
                        .put("wa_action", "get_lead_wa_chat")
                        .put("lead_id", activeLeadId)
                        .put("emp_id", session.getEmpId())
                )
                val leadObj = res.optJSONObject("lead")
                if (leadObj != null) {
                    if (activeLeadId == 0) activeLeadId = leadObj.optInt("id", 0)
                    titleTxt.text = "←  ${leadObj.optString("client_name")} (${leadObj.optString("masked_phone")})"
                }
                msgBox.removeAllViews()
                val msgs = res.optJSONArray("messages") ?: JSONArray()
                for (i in 0 until msgs.length()) {
                    val m = msgs.getJSONObject(i)
                    val isOut = m.optString("direction") == "OUTBOUND"
                    val row = LinearLayout(this@WhatsAppChatActivity).apply {
                        gravity = if (isOut) Gravity.END else Gravity.START
                        setPadding(0, 0, 0, 12)
                    }
                    val bubble = TextView(this@WhatsAppChatActivity).apply {
                        text = "${m.optString("message_text")}\n${m.optString("time_ist")}"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 13f
                        setPadding(24, 16, 24, 16)
                        background = GradientDrawable().apply {
                            setColor(if (isOut) Color.parseColor("#D9FDD3") else Color.WHITE)
                            cornerRadius = 28f
                        }
                    }
                    row.addView(bubble)
                    msgBox.addView(row)
                }
            }
        }
        loadChat()

        sendBtn.setOnClickListener {
            val txt = msgInput.text.toString().trim()
            if (txt.isEmpty() || activeLeadId <= 0) return@setOnClickListener
            msgInput.setText("")
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.WA_API_URL,
                    JSONObject()
                        .put("wa_action", "send_masked_wa_message")
                        .put("lead_id", activeLeadId)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("send_mode", "text")
                        .put("message_text", txt)
                )
                loadChat()
            }
        }

        tplBtn.setOnClickListener {
            if (activeLeadId <= 0) return@setOnClickListener
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.WA_API_URL,
                    JSONObject()
                        .put("wa_action", "send_masked_wa_message")
                        .put("lead_id", activeLeadId)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("send_mode", "template")
                )
                loadChat()
            }
        }
    }
}