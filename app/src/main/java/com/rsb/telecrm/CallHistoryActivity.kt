package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class CallHistoryActivity : AppCompatActivity() {
    private val callsList = mutableListOf<JSONObject>()
    private lateinit var layoutContainer: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_call_history)

        layoutContainer = findViewById(R.id.layoutCallLogsContainer)
        etSearch = findViewById(R.id.etSearchCallLogs)
        findViewById<TextView>(R.id.btnBackCallLog).setOnClickListener { finish() }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderCalls() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadCalls()
    }

    private fun loadCalls() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_history&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                callsList.clear()
                val arr = res.optJSONArray("calls") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    callsList.add(arr.getJSONObject(i))
                }
                renderCalls()
            }
        }
    }

    private fun renderCalls() {
        layoutContainer.removeAllViews()
        val q = etSearch.text.toString().trim().lowercase()
        val filtered = callsList.filter { c ->
            q.isEmpty() || c.optString("client_name").lowercase().contains(q) || c.optString("masked_client_hash").lowercase().contains(q)
        }

        if (filtered.isEmpty()) {
            val tv = TextView(this).apply {
                text = "No call history found."
                setTextColor(0xFF64748B.toInt())
                setPadding(48, 48, 48, 48)
            }
            layoutContainer.addView(tv)
            return
        }

        val circleBgs = arrayOf(R.drawable.bg_bento_sky, R.drawable.bg_bento_yellow, R.drawable.bg_bento_peach, R.drawable.bg_bento_mint)

        for ((idx, c) in filtered.withIndex()) {
            val cName = c.optString("client_name", "Client")
            val mPhone = c.optString("masked_client_hash", "+91 ••••••••")
            val lid = c.optInt("lead_id", 0)
            val mode = c.optString("call_mode", "OUTGOING_CALL")
            val isInc = mode.contains("INCOMING", true)
            val arrowTxt = if (isInc) "↙ Incoming" else "↗ Outgoing"
            val timeTxt = c.optString("time_ist", "")
            val durTxt = c.optString("duration_fmt", "00:00")

            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(40, 26, 40, 26)
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val avatar = TextView(this).apply {
                text = cName.take(1).uppercase()
                gravity = Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(circleBgs[idx % circleBgs.size])
                layoutParams = LinearLayout.LayoutParams(112, 112)
            }
            topRow.addView(avatar)

            val centerCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 0, 16, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = "$cName ($mPhone)"
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(this).apply {
                text = "$arrowTxt • Official Line ($durTxt) • $timeTxt"
                setTextColor(if (isInc) 0xFF059669.toInt() else 0xFF475569.toInt())
                textSize = 12f
            }
            centerCol.addView(tvName)
            centerCol.addView(tvSub)
            topRow.addView(centerCol)

            val btnDial = TextView(this).apply {
                text = "📞"
                gravity = Gravity.CENTER
                textSize = 18f
                layoutParams = LinearLayout.LayoutParams(104, 104)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, SoftphoneActivity::class.java)
                    it.putExtra("lead_id", lid)
                    it.putExtra("client_name", cName)
                    it.putExtra("masked_phone", mPhone)
                    startActivity(it)
                }
            }
            topRow.addView(btnDial)
            wrapper.addView(topRow)

            val expandBox = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                visibility = View.GONE
                setBackgroundResource(R.drawable.bg_pill_soft_gray)
                setPadding(16, 18, 16, 18)
                val elp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                elp.setMargins(0, 18, 0, 0)
                layoutParams = elp
            }

            val actMsg = TextView(this).apply {
                text = "💬\nMessage"
                gravity = Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", lid)
                    it.putExtra("client_name", cName)
                    startActivity(it)
                }
            }
            val actHist = TextView(this).apply {
                text = "🕒\nLead Details"
                gravity = Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, LeadDetailActivity::class.java)
                    it.putExtra("lead_id", lid)
                    it.putExtra("client_name", cName)
                    it.putExtra("masked_phone", mPhone)
                    startActivity(it)
                }
            }
            expandBox.addView(actMsg)
            expandBox.addView(actHist)
            wrapper.addView(expandBox)

            wrapper.setOnClickListener {
                expandBox.visibility = if (expandBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }

            layoutContainer.addView(wrapper)
        }
    }
}