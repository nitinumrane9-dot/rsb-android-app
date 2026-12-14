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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class WhatsAppChatActivity : AppCompatActivity() {

    private var leadId = 0
    private var openListMode = false
    private lateinit var session: SessionManager
    private lateinit var msgContainer: LinearLayout
    private lateinit var inboxContainer: LinearLayout
    private lateinit var headerTitleTxt: TextView
    private lateinit var scrollView: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        leadId = intent.getIntExtra("lead_id", 0)
        openListMode = intent.getBooleanExtra("open_list", false) || (leadId == 0)
        val cName = intent.getStringExtra("client_name") ?: "Messages & WhatsApp"

        val root = RelativeLayout(this).apply { setBackgroundColor(Color.parseColor("#EFEAE2")) }

        val topBar = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 28, 32, 24)
            setBackgroundColor(Color.parseColor("#075E54"))
        }
        topBar.addView(TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 22f
            setPadding(0, 0, 24, 0)
            setOnClickListener {
                if (!openListMode) {
                    openListMode = true
                    renderMode()
                } else {
                    finish()
                }
            }
        })
        headerTitleTxt = TextView(this).apply {
            text = if (openListMode) "Messages (WhatsApp)" else cName
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBar.addView(headerTitleTxt)

        val teamBtn = TextView(this).apply {
            text = "👥 Team"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(22, 10, 22, 10)
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4B942")); cornerRadius = 24f }
            setOnClickListener { startActivity(Intent(this@WhatsAppChatActivity, TeamChatActivity::class.java)) }
        }
        topBar.addView(teamBtn)
        root.addView(topBar, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        })

        // Persistent Bottom Footer Bar
        val bottomDock = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply { setColor(Color.parseColor("#0F172A")); cornerRadius = 72f }
        }
        val tabs = listOf(Pair("⊞", "Home"), Pair("👥", "Leads"), Pair("📞", "Calls"), Pair("💬", "Chats"))
        tabs.forEach { t ->
            val isChats = (t.second == "Chats")
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(if (isChats) Color.parseColor("#F4B942") else Color.TRANSPARENT)
                    cornerRadius = 48f
                }
                layoutParams = LinearLayout.LayoutParams(132, 108).apply { setMargins(8, 0, 8, 0) }
                setOnClickListener {
                    if (isChats) {
                        openListMode = true
                        renderMode()
                    } else {
                        finish()
                    }
                }
            }
            item.addView(TextView(this).apply {
                text = t.first; textSize = 14f; gravity = Gravity.CENTER
                setTextColor(if (isChats) Color.parseColor("#0F172A") else Color.WHITE)
            })
            item.addView(TextView(this).apply {
                text = t.second; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(if (isChats) Color.parseColor("#0F172A") else Color.parseColor("#CBD5E1"))
            })
            bottomDock.addView(item)
        }
        root.addView(bottomDock, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            setMargins(0, 0, 0, 18)
        })

        val bottomBar = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 14, 20, 14)
            setBackgroundColor(Color.parseColor("#F0F2F5"))
        }
        val input = EditText(this).apply {
            hint = "Type official WhatsApp message..."
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 14f
            setPadding(32, 20, 32, 20)
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 48f }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 16, 0) }
        }
        val sendBtn = Button(this).apply {
            text = "➤"
            setTextColor(Color.WHITE)
            textSize = 16f
            background = GradientDrawable().apply { setColor(Color.parseColor("#00A884")); cornerRadius = 60f }
            layoutParams = LinearLayout.LayoutParams(108, 108)
        }
        bottomBar.addView(input)
        bottomBar.addView(sendBtn)
        root.addView(bottomBar, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ABOVE, bottomDock.id)
        })

        scrollView = ScrollView(this)
        val stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inboxContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        msgContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 20, 24, 20) }
        stack.addView(inboxContainer)
        stack.addView(msgContainer)
        scrollView.addView(stack)
        root.addView(scrollView, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT).apply {
            addRule(RelativeLayout.BELOW, topBar.id)
            addRule(RelativeLayout.ABOVE, bottomBar.id)
        })

        setContentView(root)

        sendBtn.setOnClickListener {
            val txt = input.text.toString().trim()
            if (txt.isEmpty() || leadId == 0) return@setOnClickListener
            input.setText("")
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.WA_API_URL,
                    JSONObject()
                        .put("wa_action", "send_masked_wa_message")
                        .put("lead_id", leadId)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("send_mode", "text")
                        .put("message_text", txt)
                )
                refreshMessages()
            }
        }

        renderMode()
        lifecycleScope.launch {
            while (isActive) {
                refreshMessages()
                delay(4000)
            }
        }
    }

    private fun renderMode() {
        if (openListMode) {
            headerTitleTxt.text = "Messages (WhatsApp Inbox)"
            inboxContainer.visibility = View.VISIBLE
            msgContainer.visibility = View.GONE
        } else {
            inboxContainer.visibility = View.GONE
            msgContainer.visibility = View.VISIBLE
        }
    }

    private suspend fun refreshMessages() {
        val res = ApiClient.postJson(
            ApiClient.MAIN_API_URL,
            JSONObject()
                .put("sub", "wa_chat")
                .put("lead_id", leadId)
                .put("emp_id", session.getEmpId())
                .put("is_admin", session.isAdmin())
        )
        if (res.optString("status") == "success") {
            val contacts = res.optJSONArray("contacts") ?: JSONArray()
            inboxContainer.removeAllViews()
            inboxContainer.setBackgroundColor(Color.WHITE)
            for (i in 0 until contacts.length()) {
                val c = contacts.getJSONObject(i)
                val cid = c.optInt("id", 0)
                val cname = c.optString("client_name", "Buyer")
                val initials = cname.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "B" }

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(32, 26, 32, 26)
                    setOnClickListener {
                        leadId = cid
                        openListMode = false
                        headerTitleTxt.text = cname
                        renderMode()
                        lifecycleScope.launch { refreshMessages() }
                    }
                }
                row.addView(TextView(this).apply {
                    text = initials
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply { setColor(Color.parseColor("#00A884")); cornerRadius = 56f }
                    layoutParams = LinearLayout.LayoutParams(104, 104)
                })
                val col = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(24, 0, 12, 0)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                col.addView(TextView(this).apply {
                    text = cname; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.parseColor("#0F172A"))
                })
                col.addView(TextView(this).apply {
                    text = "${c.optString("masked_phone")} • Tap to open chat"
                    textSize = 12f; setTextColor(Color.parseColor("#64748B"))
                })
                row.addView(col)
                row.addView(TextView(this).apply {
                    text = c.optString("last_time")
                    textSize = 11f
                    setTextColor(Color.parseColor("#00A884"))
                })
                inboxContainer.addView(row)
            }

            if (leadId == 0 && res.optJSONObject("lead") != null) {
                leadId = res.getJSONObject("lead").optInt("id", 0)
            }
            val arr = res.optJSONArray("messages") ?: JSONArray()
            msgContainer.removeAllViews()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val isOut = m.optString("direction") == "OUTBOUND"
                val wrap = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = if (isOut) Gravity.END else Gravity.START
                    setPadding(0, 8, 0, 8)
                }
                val bubble = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(26, 18, 26, 18)
                    background = GradientDrawable().apply {
                        setColor(if (isOut) Color.parseColor("#D9FDD3") else Color.WHITE)
                        cornerRadius = 28f
                    }
                }
                bubble.addView(TextView(this).apply {
                    text = m.optString("message_text")
                    setTextColor(Color.parseColor("#0F172A"))
                    textSize = 14f
                })
                bubble.addView(TextView(this).apply {
                    text = m.optString("time_ist")
                    setTextColor(Color.parseColor("#64748B"))
                    textSize = 10f
                    gravity = Gravity.END
                })
                wrap.addView(bubble)
                msgContainer.addView(wrap)
            }
            if (!openListMode) {
                scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
            }
        }
    }
}