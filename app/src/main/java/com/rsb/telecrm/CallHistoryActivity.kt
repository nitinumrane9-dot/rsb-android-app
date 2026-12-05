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
import kotlin.concurrent.thread

class CallHistoryActivity : AppCompatActivity() {
    private var empId = 0
    private var isAdmin = false
    private var callsArr = JSONArray()
    private lateinit var layoutRows: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_call_history)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)

        layoutRows = findViewById(R.id.layoutCallLogRows)
        etSearch = findViewById(R.id.etSearchCallLog)

        findViewById<View>(R.id.btnBackCallHistory).setOnClickListener { finish() }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderCalls() }
            override fun afterTextChanged(s: Editable?) {}
        })

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_history&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                callsArr = res.optJSONArray("calls") ?: JSONArray()
                renderCalls()
            }
        }
    }

    private fun renderCalls() {
        val q = etSearch.text.toString().trim().lowercase()
        layoutRows.removeAllViews()
        val colors = arrayOf(R.drawable.bg_bento_sky, R.drawable.bg_bento_lime, R.drawable.bg_bento_peach, R.drawable.bg_bento_mint)

        for (i in 0 until callsArr.length()) {
            val c = callsArr.getJSONObject(i)
            val name = c.optString("client_name", "Buyer")
            val mask = c.optString("masked_client_hash", "+91 ••••••••")
            val mode = c.optString("call_mode", "OUTGOING_CALL")
            val status = c.optString("call_status", "COMPLETED")
            val time = c.optString("time_ist", "")
            val dur = c.optString("duration_fmt", "00:00")
            val leadId = c.optInt("lead_id", 0)
            if (q.isNotEmpty() && !name.lowercase().contains(q) && !mask.lowercase().contains(q)) continue

            val isMissed = status.contains("MISSED", true)
            val isIncoming = mode.contains("INCOMING", true)
            val arrow = when {
                isMissed -> "↙ Missed"
                isIncoming -> "↙ Incoming"
                else -> "↗ Outgoing"
            }

            val outer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(36, 24, 36, 24)
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val circle = TextView(this).apply {
                text = name.take(1).uppercase()
                setTextColor(0xFF111834.toInt())
                setBackgroundResource(colors[i % colors.size])
                gravity = Gravity.CENTER
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(120, 120)
            }
            row.addView(circle)

            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 0, 16, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = name
                setTextColor(if (isMissed) 0xFFDC2626.toInt() else 0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(this).apply {
                text = "$arrow • Official Line ($dur) • $time"
                setTextColor(if (isMissed) 0xFFDC2626.toInt() else 0xFF64748B.toInt())
                textSize = 12f
            }
            mid.addView(tvName)
            mid.addView(tvSub)
            row.addView(mid)

            val btnDial = TextView(this).apply {
                text = "📞"
                textSize = 20f
                setPadding(24, 16, 24, 16)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, SoftphoneActivity::class.java)
                    it.putExtra("lead_id", leadId)
                    it.putExtra("client_name", name)
                    it.putExtra("masked_phone", mask)
                    startActivity(it)
                }
            }
            row.addView(btnDial)
            outer.addView(row)

            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(144, 16, 0, 4)
                visibility = View.GONE
            }
            val actMsg = TextView(this).apply {
                text = "💬 Message"
                setTextColor(0xFF047857.toInt())
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 8, 48, 8)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", leadId)
                    it.putExtra("client_name", name)
                    startActivity(it)
                }
            }
            val actDetail = TextView(this).apply {
                text = "🕒 Lead History"
                setTextColor(0xFF1E3A8A.toInt())
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 8, 24, 8)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, LeadDetailActivity::class.java)
                    it.putExtra("lead_id", leadId)
                    it.putExtra("client_name", name)
                    it.putExtra("masked_phone", mask)
                    startActivity(it)
                }
            }
            actions.addView(actMsg)
            actions.addView(actDetail)
            outer.addView(actions)

            row.setOnClickListener {
                actions.visibility = if (actions.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }

            layoutRows.addView(outer)
            val div = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply { setMargins(170, 0, 0, 0) }
                setBackgroundColor(0xFFF1F5F9.toInt())
            }
            layoutRows.addView(div)
        }
    }
}