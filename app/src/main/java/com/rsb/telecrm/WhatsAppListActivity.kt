package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class WhatsAppListActivity : AppCompatActivity() {
    private val contacts = mutableListOf<JSONObject>()
    private lateinit var layoutList: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsapp_list)

        layoutList = findViewById(R.id.layoutWaContactsList)
        etSearch = findViewById(R.id.etSearchWaContacts)

        findViewById<TextView>(R.id.btnBackWaList).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnOpenTeamFromWa).setOnClickListener {
            startActivity(Intent(this, TeamHubActivity::class.java))
        }
        findViewById<TextView>(R.id.tabWaCalls).setOnClickListener {
            startActivity(Intent(this, CallHistoryActivity::class.java))
        }
        findViewById<TextView>(R.id.tabWaStaff).setOnClickListener {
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
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val isAdmin = prefs.getBoolean("is_admin", false)

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=0&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                contacts.clear()
                val arr = res.optJSONArray("contacts") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    contacts.add(arr.getJSONObject(i))
                }
                renderContacts()
            }
        }
    }

    private fun renderContacts() {
        layoutList.removeAllViews()
        val q = etSearch.text.toString().trim().lowercase()
        val filtered = contacts.filter { c ->
            q.isEmpty() || c.optString("client_name").lowercase().contains(q) || c.optString("masked_phone").lowercase().contains(q)
        }

        if (filtered.isEmpty()) {
            val empty = TextView(this).apply {
                text = "No client contacts found."
                setTextColor(0xFF64748B.toInt())
                setPadding(48, 48, 48, 48)
            }
            layoutList.addView(empty)
            return
        }

        val avatarBgs = arrayOf(R.drawable.bg_bento_mint, R.drawable.bg_bento_sky, R.drawable.bg_bento_peach, R.drawable.bg_bento_lavender)

        for ((idx, c) in filtered.withIndex()) {
            val lid = c.optInt("id", 0)
            val cName = c.optString("client_name", "Client")
            val mPhone = c.optString("masked_phone", "+91 ••••••••")
            val lastTime = c.optString("last_time", "")
            val unread = c.optInt("unread_cnt", 0)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(36, 26, 36, 26)
                setOnClickListener {
                    val it = Intent(this@WhatsAppListActivity, WhatsAppChatActivity::class.java)
                    it.putExtra("lead_id", lid)
                    it.putExtra("client_name", cName)
                    startActivity(it)
                }
            }

            val av = TextView(this).apply {
                text = cName.take(2).uppercase()
                gravity = Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(avatarBgs[idx % avatarBgs.size])
                layoutParams = LinearLayout.LayoutParams(116, 116)
            }
            row.addView(av)

            val midCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvNm = TextView(this).apply {
                text = cName
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvNum = TextView(this).apply {
                text = mPhone
                setTextColor(0xFF059669.toInt())
                textSize = 12f
            }
            midCol.addView(tvNm)
            midCol.addView(tvNum)
            row.addView(midCol)

            val rightCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }
            val tvTime = TextView(this).apply {
                text = lastTime
                setTextColor(if (unread > 0) 0xFF25D366.toInt() else 0xFF94A3B8.toInt())
                textSize = 11f
            }
            rightCol.addView(tvTime)
            if (unread > 0) {
                val badge = TextView(this).apply {
                    text = unread.toString()
                    gravity = Gravity.CENTER
                    setTextColor(0xFFFFFFFF.toInt())
                    textSize = 10f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setBackgroundResource(R.drawable.bg_circle_green)
                    layoutParams = LinearLayout.LayoutParams(48, 48)
                }
                rightCol.addView(badge)
            }
            row.addView(rightCol)

            layoutList.addView(row)

            val div = android.view.View(this).apply {
                setBackgroundColor(0xFFF1F5F9.toInt())
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2)
            }
            layoutList.addView(div)
        }
    }
}