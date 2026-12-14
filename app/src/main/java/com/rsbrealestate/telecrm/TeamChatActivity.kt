package com.rsbrealestate.telecrm

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class TeamChatActivity : AppCompatActivity() {

    private lateinit var session: SessionManager
    private lateinit var msgList: LinearLayout
    private var groupId = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)

        val root = RelativeLayout(this).apply { setBackgroundColor(Color.parseColor("#F1F5F9")) }
        val topBar = LinearLayout(this).apply {
            id = android.view.View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 32, 36, 28)
            setBackgroundColor(Color.parseColor("#0B132B"))
        }
        topBar.addView(TextView(this).apply {
            text = "←  RSB Staff Group Chat"
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { finish() }
        })
        root.addView(topBar, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        })

        val bottomBar = LinearLayout(this).apply {
            id = android.view.View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 16, 24, 16)
            setBackgroundColor(Color.WHITE)
        }
        val input = EditText(this).apply {
            hint = "Message team..."
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sendBtn = Button(this).apply {
            text = "Send"
            setTextColor(Color.parseColor("#0B132B"))
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4B942")); cornerRadius = 24f }
        }
        bottomBar.addView(input)
        bottomBar.addView(sendBtn)
        root.addView(bottomBar, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
        })

        val scroll = ScrollView(this)
        msgList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 20, 28, 20) }
        scroll.addView(msgList)
        root.addView(scroll, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT).apply {
            addRule(RelativeLayout.BELOW, topBar.id)
            addRule(RelativeLayout.ABOVE, bottomBar.id)
        })
        setContentView(root)

        sendBtn.setOnClickListener {
            val txt = input.text.toString().trim()
            if (txt.isEmpty()) return@setOnClickListener
            input.setText("")
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject()
                        .put("sub", "send_team_message")
                        .put("group_id", groupId)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("message_text", txt)
                )
                loadTeamMsgs()
            }
        }

        lifecycleScope.launch {
            while (isActive) {
                loadTeamMsgs()
                delay(4000)
            }
        }
    }

    private suspend fun loadTeamMsgs() {
        val res = ApiClient.postJson(
            ApiClient.MAIN_API_URL,
            JSONObject().put("sub", "team_chat_messages").put("group_id", groupId).put("emp_id", session.getEmpId())
        )
        val arr = res.optJSONArray("messages") ?: JSONArray()
        msgList.removeAllViews()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24, 18, 24, 18)
                background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 24f }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 12) }
            }
            card.addView(TextView(this).apply {
                text = "${m.optString("sender_name")} • ${m.optString("time_ist")}"
                setTextColor(Color.parseColor("#2563EB"))
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
            })
            card.addView(TextView(this).apply {
                text = m.optString("message_text")
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 14f
            })
            msgList.addView(card)
        }
    }
}