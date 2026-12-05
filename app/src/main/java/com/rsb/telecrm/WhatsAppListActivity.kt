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
    private lateinit var layoutRows: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsapp_list)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)

        layoutRows = findViewById(R.id.layoutWaContactsRows)
        etSearch = findViewById(R.id.etSearchWaList)

        findViewById<View>(R.id.btnBackWaList).setOnClickListener { finish() }
        findViewById<View>(R.id.btnWaListGroup).setOnClickListener {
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
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderContacts() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadContacts()
    }

    private fun loadContacts() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=0&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                contactsArr = res.optJSONArray("contacts") ?: JSONArray()
                renderContacts()
            }
        }
    }

    private fun renderContacts() {
        val q = etSearch.text.toString().trim().lowercase()
        layoutRows.removeAllViews()
        for (i in 0 until contactsArr.length()) {
            val c = contactsArr.getJSONObject(i)
            val name = c.optString("client_name", "Client")
            val phone = c.optString("masked_phone", "+91 ••••••••")
            val time = c.optString("last_time", "")
            val unread = c.optInt("unread_cnt", 0)
            if (q.isNotEmpty() && !name.lowercase().contains(q) && !phone.lowercase().contains(q)) continue

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(36, 28, 36, 28)
                setOnClickListener {
                    val it = Intent(this@WhatsAppListActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", c.optInt("id", 0))
                    it.putExtra("client_name", name)
                    startActivity(it)
                }
            }

            val avatar = TextView(this).apply {
                text = name.take(2).uppercase()
                setTextColor(0xFF075E54.toInt())
                setBackgroundResource(R.drawable.bg_bento_mint)
                gravity = Gravity.CENTER
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(126, 126)
            }
            row.addView(avatar)

            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(32, 0, 16, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvName = TextView(this).apply {
                text = name
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvNum = TextView(this).apply {
                text = phone
                setTextColor(0xFF64748B.toInt())
                textSize = 13f
            }
            mid.addView(tvName)
            mid.addView(tvNum)
            row.addView(mid)

            val right = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val tvTime = TextView(this).apply {
                text = time
                setTextColor(if (unread > 0) 0xFF25D366.toInt() else 0xFF94A3B8.toInt())
                textSize = 11f
            }
            right.addView(tvTime)
            if (unread > 0) {
                val badge = TextView(this).apply {
                    text = unread.toString()
                    setTextColor(0xFFFFFFFF.toInt())
                    setBackgroundResource(R.drawable.bg_circle_green)
                    gravity = Gravity.CENTER
                    textSize = 10f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(54, 54)
                }
                right.addView(badge)
            }
            row.addView(right)

            layoutRows.addView(row)
            val div = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply { setMargins(170, 0, 0, 0) }
                setBackgroundColor(0xFFF1F5F9.toInt())
            }
            layoutRows.addView(div)
        }
    }
}