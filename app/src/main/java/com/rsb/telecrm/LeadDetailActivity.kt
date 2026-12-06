package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class LeadDetailActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lead = JSONObject(intent.getStringExtra("lead_json") ?: "{}")
        val leadId = lead.optInt("id", 0)
        val cName = lead.optString("client_name", "Buyer")
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val empName = prefs.getString("emp_name", "Executive") ?: "Executive"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F8FAFC"))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#050A30"))
            setPadding(32, 36, 32, 36)
        }
        val btnBack = TextView(this).apply {
            text = "←"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(0, 0, 28, 0)
            setOnClickListener { finish() }
        }
        val tvHead = TextView(this).apply {
            text = "$cName (#LEAD-$leadId)"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        header.addView(btnBack)
        header.addView(tvHead)
        root.addView(header)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 28, 32, 36)
        }

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnCall = Button(this).apply {
            text = "📞 Cloud Call (${lead.optString("masked_phone")})"
            setBackgroundColor(Color.parseColor("#4F46E5"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 12, 0) }
            setOnClickListener {
                Toast.makeText(this@LeadDetailActivity, "Connecting Official Line...", Toast.LENGTH_SHORT).show()
                Thread {
                    val r = ApiClient.postJson(ApiClient.CALL_URL, JSONObject().apply {
                        put("action", "initiate_virtual_call")
                        put("lead_id", leadId)
                        put("client_name", cName)
                    })
                    runOnUiThread {
                        Toast.makeText(this@LeadDetailActivity, r.optString("message", "Call triggered"), Toast.LENGTH_LONG).show()
                    }
                }.start()
            }
        }
        val btnWa = Button(this).apply {
            text = "💬 WhatsApp"
            setBackgroundColor(Color.parseColor("#059669"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                startActivity(Intent(this@LeadDetailActivity, WhatsAppChatActivity::class.java).apply {
                    putExtra("lead_id", leadId)
                    putExtra("client_name", cName)
                })
            }
        }
        btnRow.addView(btnCall)
        btnRow.addView(btnWa)
        body.addView(btnRow)

        val statuses = arrayOf("New Lead", "Ringing / Not Picked", "Call Connected - Follow-up", "Interested - Hot Lead", "Qualified - Assigned to Sales", "Site Visit Scheduled", "Site Visit Done", "Negotiation / Cost Sheet Shared", "Booked / Closed Won", "Not Interested / Lost", "Invalid / Wrong Number")
        val spStatus = Spinner(this).apply {
            adapter = ArrayAdapter(this@LeadDetailActivity, android.R.layout.simple_spinner_dropdown_item, statuses)
            val idx = statuses.indexOf(lead.optString("status", "New Lead"))
            if (idx >= 0) setSelection(idx)
        }
        body.addView(TextView(this).apply { text = "1. Call / Lead Status *"; setPadding(0, 24, 0, 6) })
        body.addView(spStatus)

        val prios = arrayOf("Hot", "Warm", "Cold")
        val spPrio = Spinner(this).apply {
            adapter = ArrayAdapter(this@LeadDetailActivity, android.R.layout.simple_spinner_dropdown_item, prios)
        }
        body.addView(TextView(this).apply { text = "2. Lead Priority"; setPadding(0, 18, 0, 6) })
        body.addView(spPrio)

        val etFDate = EditText(this).apply { hint = "YYYY-MM-DD"; setText(lead.optString("followup_date", "")) }
        val etFTime = EditText(this).apply { hint = "HH:MM (e.g. 18:30)"; setText(lead.optString("followup_time", "")) }
        val etVDate = EditText(this).apply { hint = "Site Visit Date (YYYY-MM-DD)"; setText(lead.optString("site_visit_date", "")) }
        val etBudget = EditText(this).apply { hint = "Client Budget (e.g. 85 Lacs)"; setText(lead.optString("budget", "")) }
        val etBhk = EditText(this).apply { hint = "Preferred BHK (e.g. 2 BHK)"; setText(lead.optString("bhk", "")) }
        val etRemark = EditText(this).apply { hint = "Enter conversation remark..." }

        body.addView(TextView(this).apply { text = "3. Next Follow-up Date"; setPadding(0, 14, 0, 4) })
        body.addView(etFDate)
        body.addView(TextView(this).apply { text = "4. Follow-up Time"; setPadding(0, 14, 0, 4) })
        body.addView(etFTime)
        body.addView(TextView(this).apply { text = "5. Site Visit Date"; setPadding(0, 14, 0, 4) })
        body.addView(etVDate)
        body.addView(TextView(this).apply { text = "6. Client Budget"; setPadding(0, 14, 0, 4) })
        body.addView(etBudget)
        body.addView(TextView(this).apply { text = "7. Preferred BHK"; setPadding(0, 14, 0, 4) })
        body.addView(etBhk)
        body.addView(TextView(this).apply { text = "8. Call Remark *"; setPadding(0, 14, 0, 4) })
        body.addView(etRemark)

        val btnSave = Button(this).apply {
            text = "💾 Save Call Status & Remark"
            setBackgroundColor(Color.parseColor("#065F46"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                Thread {
                    val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                        put("sub", "update_lead")
                        put("lead_id", leadId)
                        put("emp_id", empId)
                        put("emp_name", empName)
                        put("lead_status", spStatus.selectedItem.toString())
                        put("lead_priority", spPrio.selectedItem.toString())
                        put("followup_date", etFDate.text.toString().trim())
                        put("followup_time", etFTime.text.toString().trim())
                        put("site_visit_date", etVDate.text.toString().trim())
                        put("client_budget", etBudget.text.toString().trim())
                        put("preferred_bhk", etBhk.text.toString().trim())
                        put("remark", etRemark.text.toString().trim())
                    })
                    runOnUiThread {
                        Toast.makeText(this@LeadDetailActivity, res.optString("message", "Saved!"), Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }.start()
            }
        }
        body.addView(btnSave)

        val scroll = ScrollView(this).apply { addView(body) }
        root.addView(scroll)
        setContentView(root)
    }
}