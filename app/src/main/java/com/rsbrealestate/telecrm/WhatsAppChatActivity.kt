package com.rsbrealestate.telecrm

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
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
        val openListMode = intent.getBooleanExtra("open_list", activeLeadId == 0)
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
            text = if (openListMode) "←  💬 Messages & WhatsApp" else "←  $initName"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val teamBtn = TextView(this).apply {
            text = "Team Chat"
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(20, 10, 20, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#128C7E"))
                cornerRadius = 20f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 12, 0) }
            setOnClickListener { startActivity(Intent(this@WhatsAppChatActivity, TeamChatActivity::class.java)) }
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
            visibility = if (openListMode) View.GONE else View.VISIBLE
        }
        topBar.addView(titleTxt)
        topBar.addView(teamBtn)
        topBar.addView(tplBtn)
        root.addView(topBar)

        // Pane 1: Android Messages / WhatsApp Contact List
        val inboxScroll = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            visibility = if (openListMode) View.VISIBLE else View.GONE
        }
        val inboxBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inboxScroll.addView(inboxBox)
        root.addView(inboxScroll)

        // Pane 2: Active Conversation Thread
        val chatPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            visibility = if (openListMode) View.GONE else View.VISIBLE
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(24, 20, 24, 20)
        }
        val msgBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(msgBox)
        chatPane.addView(scroll)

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
        chatPane.addView(inputBar)
        root.addView(chatPane)
        setContentView(root)

        titleTxt.setOnClickListener {
            if (chatPane.visibility == View.VISIBLE && openListMode) {
                chatPane.visibility = View.GONE
                tplBtn.visibility = View.GONE
                inboxScroll.visibility = View.VISIBLE
                titleTxt.text = "←  💬 Messages & WhatsApp"
            } else {
                finish()
            }
        }

        fun loadChat() {
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.WA_API_URL,
                    JSONObject()
                        .put("wa_action", "get_lead_wa_chat")
                        .put("lead_id", activeLeadId)
                        .put("emp_id", session.getEmpId())
                )
                val contacts = res.optJSONArray("contacts") ?: JSONArray()
                inboxBox.removeAllViews()
                for (i in 0 until contacts.length()) {
                    val c = contacts.getJSONObject(i)
                    val cId = c.optInt("id", 0)
                    val cNm = c.optString("client_name", "Buyer")
                    val cMask = c.optString("masked_phone", "")
                    val cLast = c.optString("last_msg", "Tap to message")
                    val cTime = c.optString("last_time", "")
                    val unread = c.optInt("unread_cnt", 0)

                    val row = LinearLayout(this@WhatsAppChatActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(32, 24, 32, 24)
                        setOnClickListener {
                            activeLeadId = cId
                            inboxScroll.visibility = View.GONE
                            chatPane.visibility = View.VISIBLE
                            tplBtn.visibility = View.VISIBLE
                            titleTxt.text = "←  $cNm ($cMask)"
                            loadChat()
                        }
                    }
                    val ini = cNm.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }
                    row.addView(TextView(this@WhatsAppChatActivity).apply {
                        text = if (ini.isNotEmpty()) ini else "RS"
                        setTextColor(Color.WHITE)
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#075E54"))
                            cornerRadius = 56f
                        }
                        layoutParams = LinearLayout.LayoutParams(108, 108).apply { setMargins(0, 0, 24, 0) }
                    })
                    val midCol = LinearLayout(this@WhatsAppChatActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    midCol.addView(TextView(this@WhatsAppChatActivity).apply {
                        text = "$cNm  •  $cMask"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 14f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                    midCol.addView(TextView(this@WhatsAppChatActivity).apply {
                        text = cLast
                        setTextColor(Color.parseColor("#64748B"))
                        textSize = 12f
                        maxLines = 1
                        setPadding(0, 4, 0, 0)
                    })
                    row.addView(midCol)

                    val rightCol = LinearLayout(this@WhatsAppChatActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.END
                    }
                    rightCol.addView(TextView(this@WhatsAppChatActivity).apply {
                        text = cTime
                        setTextColor(Color.parseColor("#64748B"))
                        textSize = 10f
                    })
                    if (unread > 0) {
                        rightCol.addView(TextView(this@WhatsAppChatActivity).apply {
                            text = unread.toString()
                            setTextColor(Color.WHITE)
                            textSize = 10f
                            typeface = Typeface.DEFAULT_BOLD
                            gravity = Gravity.CENTER
                            background = GradientDrawable().apply {
                                setColor(Color.parseColor("#25D366"))
                                cornerRadius = 22f
                            }
                            layoutParams = LinearLayout.LayoutParams(42, 42).apply { setMargins(0, 6, 0, 0) }
                        })
                    }
                    row.addView(rightCol)
                    inboxBox.addView(row)
                    inboxBox.addView(View(this@WhatsAppChatActivity).apply {
                        setBackgroundColor(Color.parseColor("#F1F5F9"))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
                    })
                }

                val leadObj = res.optJSONObject("lead")
                if (leadObj != null && chatPane.visibility == View.VISIBLE) {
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