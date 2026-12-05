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

class WhatsAppListActivity : AppCompatActivity() {
    private var empId = 0
    private var isAdmin = false
    private var contactsArr = JSONArray()
    private lateinit var rowsBox: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsapp_list)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)

        rowsBox = findViewById(R.id.layoutWaChatRows)
        etSearch = findViewById(R.id.etSearchWaChats)

        findViewById<View>(R.id.btnBackWaList).setOnClickListener { finish() }
        findViewById<View>(R.id.btnWaTeamShortcut).setOnClickListener {
            startActivity(Intent(this, TeamHubActivity::class.java))
        }
        findViewById<View>(R.id.tabWaCalls).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<View>(R.id.tabWaContacts).setOnClickListener {
            startActivity(Intent(this, StaffDirectoryActivity::class.java))
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderRows() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadContacts()
    }

    private fun loadContacts() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=0&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                contactsArr = res.optJSONArray("contacts") ?: JSONArray()
                renderRows()
            }
        }
    }

    private fun renderRows() {
        val q = etSearch.text.toString().trim().lowercase()
        rowsBox.removeAllViews()
        val circleColors = intArrayOf(
            0xFF0F766E.toInt(),
            0xFF1D4ED8.toInt(),
            0xFFB45309.toInt(),
            0xFF6D28D9.toInt(),
            0xFF047857.toInt()
        )

        for (i in 0 until contactsArr.length()) {
            val c = contactsArr.getJSONObject(i)
            val cName = c.optString("client_name", "Client")
            val mPhone = c.optString("masked_phone", "+91 ••••••••")
            if (q.isNotEmpty() && !cName.lowercase().contains(q) && !mPhone.contains(q)) continue

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(28, 22, 28, 22)
                setOnClickListener {
                    val it = Intent(this@WhatsAppListActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", c.optInt("id", 0))
                    it.putExtra("client_name", cName)
                    startActivity(it)
                }
            }

            val ini = cName.trim().take(2).uppercase().ifEmpty { "WA" }
            val avTv = TextView(this).apply {
                text = ini
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                val gd = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(circleColors[i % circleColors.size])
                }
                background = gd
                val alp = LinearLayout.LayoutParams(116, 116)
                alp.setMargins(0, 0, 28, 0)
                layoutParams = alp
            }

            val midCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = cName
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvPhoneOnly = TextView(this).apply {
                text = "$mPhone • ${c.optString("project_name")}"
                setTextColor(0xFF64748B.toInt())
                textSize = 13f
            }
            midCol.addView(tvName)
            midCol.addView(tvPhoneOnly)

            val rightCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val tvTime = TextView(this).apply {
                text = c.optString("last_time", "Today")
                setTextColor(0xFF059669.toInt())
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            rightCol.addView(tvTime)
            val unread = c.optInt("unread_cnt", 0)
            if (unread > 0) {
                val badge = TextView(this).apply {
                    text = unread.toString()
                    setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundResource(R.drawable.bg_circle_green)
                    gravity = Gravity.CENTER
                    textSize = 11f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    val blp = LinearLayout.LayoutParams(44, 44)
                    blp.setMargins(0, 8, 0, 0)
                    layoutParams = blp
                }
                rightCol.addView(badge)
            }

            row.addView(avTv)
            row.addView(midCol)
            row.addView(rightCol)
            rowsBox.addView(row)

            val div = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(0xFFE2E8F0.toInt())
            }
            rowsBox.addView(div)
        }
    }
}