package com.rsbrealestate.telecrm

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class TeamChatActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }

        val header = TextView(this).apply {
            text = "←   RSB All Staff Group"
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(32, 26, 32, 26)
            setBackgroundColor(Color.parseColor("#0F172A"))
            setOnClickListener { finish() }
        }
        root.addView(header)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            setPadding(24, 20, 24, 20)
        }
        val msgBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(msgBox)
        root.addView(scroll)

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(20, 16, 20, 16)
            setBackgroundColor(Color.WHITE)
        }
        val inp = EditText(this).apply {
            hint = "Message team group..."
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btn = Button(this).apply {
            text = "Send"
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#0F172A")); cornerRadius = 24f }
        }
        bar.addView(inp)
        bar.addView(btn)
        root.addView(bar)
        setContentView(root)

        fun loadMsgs() {
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject().put("action", "native_mobile_api").put("sub", "team_chat_messages").put("group_id", 1)
                )
                msgBox.removeAllViews()
                val arr = res.optJSONArray("messages") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    msgBox.addView(TextView(this@TeamChatActivity).apply {
                        text = "${m.optString("sender_name")} (${m.optString("time_ist")})\n${m.optString("message_text")}"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 13f
                        setPadding(24, 16, 24, 16)
                        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 24f }
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 12) }
                    })
                }
            }
        }
        loadMsgs()

        btn.setOnClickListener {
            val t = inp.text.toString().trim()
            if (t.isEmpty()) return@setOnClickListener
            inp.setText("")
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject()
                        .put("action", "native_mobile_api")
                        .put("sub", "send_team_message")
                        .put("group_id", 1)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("message_text", t)
                )
                loadMsgs()
            }
        }
    }
}