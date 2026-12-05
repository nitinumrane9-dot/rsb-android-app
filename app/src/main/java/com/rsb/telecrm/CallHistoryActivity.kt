package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class CallHistoryActivity : AppCompatActivity() {
    private var empId = 0
    private var isAdmin = false
    private var callsArr = JSONArray()
    private var expandedIdx = -1
    private lateinit var rowsBox: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_call_history)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)

        rowsBox = findViewById(R.id.layoutCallHistoryRows)
        etSearch = findViewById(R.id.etSearchCallLog)

        findViewById<View>(R.id.btnBackCallLog).setOnClickListener { finish() }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderCallRows() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadCallLogs()
    }

    private fun loadCallLogs() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_history&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                callsArr = res.optJSONArray("calls") ?: JSONArray()
                renderCallRows()
            }
        }
    }

    private fun renderCallRows() {
        val q = etSearch.text.toString().trim().lowercase()
        rowsBox.removeAllViews()
        val circleColors = intArrayOf(
            0xFF38BDF8.toInt(),
            0xFFFACC15.toInt(),
            0xFFF87171.toInt(),
            0xFF4ADE80.toInt(),
            0xFFA78BFA.toInt(),
            0xFFFB923C.toInt()
        )

        for (i in 0 until callsArr.length()) {
            val c = callsArr.getJSONObject(i)
            val cName = c.optString("client_name", "Client")
            val mPhone = c.optString("masked_client_hash", "+91 ••••••••")
            if (q.isNotEmpty() && !cName.lowercase().contains(q) && !mPhone.contains(q)) continue

            val mode = c.optString("call_mode", "OUTGOING_CALL")
            val status = c.optString("call_status", "")
            val isMissed = status.contains("MISS", true) || status.contains("NO_ANSWER", true) || status.contains("CANCEL", true)
            val isIncoming = mode.contains("IN", true)
            val arrowStr = when {
                isMissed -> "↙ Missed"
                isIncoming -> "↙ Incoming"
                else -> "↗ Mobile"
            }

            val isExp = (expandedIdx == i)
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 22, 28, 22)
                if (isExp) {
                    setBackgroundResource(R.drawable.bg_card_white)
                }
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 4, 0, 4)
                layoutParams = lp
                setOnClickListener {
                    expandedIdx = if (expandedIdx == i) -1 else i
                    renderCallRows()
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val ini = cName.trim().take(1).uppercase().ifEmpty { "C" }
            val avatarTv = TextView(this).apply {
                text = ini
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                val gd = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(circleColors[i % circleColors.size])
                }
                background = gd
                val alp = LinearLayout.LayoutParams(112, 112)
                alp.setMargins(0, 0, 28, 0)
                layoutParams = alp
            }

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = "$cName  [HD]"
                setTextColor(if (isMissed) 0xFFDC2626.toInt() else 0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvSub = TextView(this).apply {
                text = "$arrowStr • ${c.optString("duration_fmt")} • ${c.optString("time_ist")}"
                setTextColor(if (isMissed) 0xFFDC2626.toInt() else 0xFF64748B.toInt())
                textSize = 12f
            }
            infoCol.addView(tvName)
            infoCol.addView(tvSub)

            val btnCallIcon = TextView(this).apply {
                text = "📞"
                textSize = 20f
                gravity = Gravity.CENTER
                setPadding(20, 14, 10, 14)
                setOnClickListener {
                    val it = Intent(this@CallHistoryActivity, SoftphoneActivity::class.java)
                    it.putExtra("lead_id", c.optInt("lead_id", 0))
                    it.putExtra("client_name", cName)
                    it.putExtra("masked_phone", mPhone)
                    startActivity(it)
                }
            }

            topRow.addView(avatarTv)
            topRow.addView(infoCol)
            topRow.addView(btnCallIcon)
            card.addView(topRow)

            if (isExp) {
                val actRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    setPadding(0, 24, 0, 6)
                }
                val btnMsg = TextView(this).apply {
                    text = "💬\nMessage"
                    gravity = Gravity.CENTER
                    setTextColor(0xFF111834.toInt())
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        val it = Intent(this@CallHistoryActivity, WhatsAppChatActivity::class.java)
                        it.putExtra("lead_id", c.optInt("lead_id", 0))
                        it.putExtra("client_name", cName)
                        startActivity(it)
                    }
                }
                val btnDetails = TextView(this).apply {
                    text = "🕒\nLead Details"
                    gravity = Gravity.CENTER
                    setTextColor(0xFF111834.toInt())
                    textSize = 12f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        val it = Intent(this@CallHistoryActivity, LeadDetailActivity::class.java)
                        it.putExtra("lead_id", c.optInt("lead_id", 0))
                        it.putExtra("client_name", cName)
                        it.putExtra("masked_phone", mPhone)
                        startActivity(it)
                    }
                }
                actRow.addView(btnMsg)
                actRow.addView(btnDetails)
                card.addView(actRow)
            }

            rowsBox.addView(card)
        }
    }
}