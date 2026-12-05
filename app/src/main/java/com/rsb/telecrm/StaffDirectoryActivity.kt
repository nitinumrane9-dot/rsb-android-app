package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class StaffDirectoryActivity : AppCompatActivity() {
    private val staffList = mutableListOf<JSONObject>()
    private lateinit var layoutStaff: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_staff_directory)

        layoutStaff = findViewById(R.id.layoutStaffListContainer)
        etSearch = findViewById(R.id.etSearchStaff)
        findViewById<TextView>(R.id.btnBackStaffDir).setOnClickListener { finish() }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderStaff() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadStaff()
    }

    private fun loadStaff() {
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=team_hub&emp_id=$empId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                staffList.clear()
                val arr = res.optJSONArray("colleagues") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    staffList.add(arr.getJSONObject(i))
                }
                renderStaff()
            }
        }
    }

    private fun renderStaff() {
        layoutStaff.removeAllViews()
        val q = etSearch.text.toString().trim().lowercase()
        val filtered = staffList.filter { s ->
            q.isEmpty() || s.optString("emp_name").lowercase().contains(q) || s.optString("emp_role").lowercase().contains(q)
        }

        for (s in filtered) {
            val name = s.optString("emp_name", "Staff")
            val role = s.optString("emp_role", "Presales")
            val phone = s.optString("emp_phone", "")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(34, 26, 34, 26)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 18)
                layoutParams = lp
            }

            val av = TextView(this).apply {
                text = name.take(2).uppercase()
                gravity = Gravity.CENTER
                setTextColor(0xFF111834.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_bento_lavender)
                layoutParams = LinearLayout.LayoutParams(104, 104)
            }
            card.addView(av)

            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24, 0, 12, 0)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tv1 = TextView(this).apply {
                text = name
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tv2 = TextView(this).apply {
                text = "$role • $phone"
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
            }
            info.addView(tv1)
            info.addView(tv2)
            card.addView(info)

            val btnCall = Button(this).apply {
                text = "📞 Call"
                isAllCaps = false
                setTextColor(0xFF111834.toInt())
                setTypeface(null, android.graphics.Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_pill_gold)
                setOnClickListener {
                    if (phone.length >= 10) {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
                    }
                }
            }
            card.addView(btnCall)
            layoutStaff.addView(card)
        }
    }
}