package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import kotlin.concurrent.thread

class StaffDirectoryActivity : AppCompatActivity() {
    private var empId = 0
    private var staffArr = JSONArray()
    private lateinit var layoutRows: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_staff_directory)

        empId = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE).getInt("emp_id", 0)
        layoutRows = findViewById(R.id.layoutStaffRows)
        etSearch = findViewById(R.id.etSearchStaff)

        findViewById<View>(R.id.btnBackStaffDir).setOnClickListener { finish() }
        findViewById<View>(R.id.btnOpenTeamChatFromDir).setOnClickListener {
            startActivity(Intent(this, TeamHubActivity::class.java))
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderStaff() }
            override fun afterTextChanged(s: Editable?) {}
        })

        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=team_hub&emp_id=$empId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                staffArr = res.optJSONArray("colleagues") ?: JSONArray()
                renderStaff()
            }
        }
    }

    private fun renderStaff() {
        val q = etSearch.text.toString().trim().lowercase()
        layoutRows.removeAllViews()
        for (i in 0 until staffArr.length()) {
            val s = staffArr.getJSONObject(i)
            val id = s.optInt("id", 0)
            if (id == empId) continue
            val name = s.optString("emp_name", "Staff")
            val role = s.optString("emp_role", "Advisor")
            val phone = s.optString("emp_phone", "")
            if (q.isNotEmpty() && !name.lowercase().contains(q) && !role.lowercase().contains(q)) continue

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(34, 28, 34, 28)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 18)
                layoutParams = lp
            }

            val av = TextView(this).apply {
                text = name.take(2).uppercase()
                setTextColor(0xFF1E3A8A.toInt())
                setBackgroundResource(R.drawable.bg_bento_sky)
                gravity = Gravity.CENTER
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(112, 112)
            }
            card.addView(av)

            val mid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(28, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvNm = TextView(this).apply {
                text = name
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvRl = TextView(this).apply {
                text = role
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
            }
            mid.addView(tvNm)
            mid.addView(tvRl)
            card.addView(mid)

            val btnCall = Button(this).apply {
                text = "📞 Call"
                isAllCaps = false
                setTextColor(0xFF111834.toInt())
                setBackgroundResource(R.drawable.bg_pill_gold)
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setOnClickListener {
                    if (phone.length >= 10) {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                    }
                }
            }
            card.addView(btnCall)
            layoutRows.addView(card)
        }
    }
}