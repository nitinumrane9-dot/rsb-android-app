package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.net.URL
import kotlin.concurrent.thread

class StaffDirectoryActivity : AppCompatActivity() {
    private var empId = 0
    private var staffArr = JSONArray()
    private lateinit var rowsBox: LinearLayout
    private lateinit var etSearch: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_staff_directory)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)

        rowsBox = findViewById(R.id.layoutStaffRows)
        etSearch = findViewById(R.id.etSearchStaff)

        findViewById<View>(R.id.btnBackStaffDir).setOnClickListener { finish() }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderStaff() }
            override fun afterTextChanged(s: Editable?) {}
        })

        loadStaff()
    }

    private fun loadStaff() {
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
        rowsBox.removeAllViews()
        for (i in 0 until staffArr.length()) {
            val s = staffArr.getJSONObject(i)
            val sid = s.optInt("id", 0)
            if (sid == empId) continue
            val sName = s.optString("emp_name", "Staff")
            val sRole = s.optString("emp_role", "Advisor")
            val sPhone = s.optString("emp_phone", "")
            if (q.isNotEmpty() && !sName.lowercase().contains(q) && !sRole.lowercase().contains(q)) continue

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(28, 22, 28, 22)
                setBackgroundResource(R.drawable.bg_card_white)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.setMargins(0, 0, 0, 14)
                layoutParams = lp
            }

            val avTv = TextView(this).apply {
                text = sName.take(2).uppercase()
                setTextColor(0xFF111834.toInt())
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_bento_sky)
                val alp = LinearLayout.LayoutParams(104, 104)
                alp.setMargins(0, 0, 24, 0)
                layoutParams = alp
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val tvNm = TextView(this).apply {
                text = sName
                setTextColor(0xFF111834.toInt())
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val tvRl = TextView(this).apply {
                text = "$sRole • RSB Real Estate"
                setTextColor(0xFF64748B.toInt())
                textSize = 12f
            }
            col.addView(tvNm)
            col.addView(tvRl)

            val btnCall = TextView(this).apply {
                text = "📞 Call"
                setTextColor(0xFF111834.toInt())
                setBackgroundResource(R.drawable.bg_pill_gold)
                setPadding(28, 16, 28, 16)
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setOnClickListener {
                    if (sPhone.length >= 10) {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sPhone")))
                    } else {
                        Toast.makeText(this@StaffDirectoryActivity, "Phone number not saved", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            card.addView(avTv)
            card.addView(col)
            card.addView(btnCall)
            rowsBox.addView(card)
        }
    }
}