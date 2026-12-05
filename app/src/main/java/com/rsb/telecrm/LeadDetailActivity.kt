package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class LeadDetailActivity : AppCompatActivity() {
    private var leadId = 0
    private var empId = 0
    private var empName = "Advisor"
    private val empIds = mutableListOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_lead_detail)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"
        val mPhone = intent.getStringExtra("masked_phone") ?: "+91 ••••••••"
        val proj = intent.getStringExtra("project_name") ?: "Project"

        findViewById<TextView>(R.id.tvDetailLeadIdTitle).text = "Lead #$leadId"
        findViewById<TextView>(R.id.tvDetailClientName).text = cName
        findViewById<TextView>(R.id.tvDetailSubInfo).text = "🏢 $proj • $mPhone"

        findViewById<TextView>(R.id.btnBackDetail).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailCallNow).setOnClickListener {
            val it = Intent(this, SoftphoneActivity::class.java)
            it.putExtra("lead_id", leadId)
            it.putExtra("client_name", cName)
            it.putExtra("masked_phone", mPhone)
            startActivity(it)
        }
        findViewById<Button>(R.id.btnDetailWhatsApp).setOnClickListener {
            val it = Intent(this, WhatsAppChatActivity::class.java)
            it.putExtra("lead_id", leadId)
            it.putExtra("client_name", cName)
            startActivity(it)
        }

        val spStatus = findViewById<Spinner>(R.id.spLeadStatus)
        val statuses = arrayOf("New Lead", "Call Connected - Follow-up", "Ringing / Not Picked", "Interested - Hot Lead", "Qualified - Assigned to Sales", "Site Visit Scheduled", "Site Visit Done", "Negotiation / Cost Sheet Shared", "Booked / Closed Won", "Not Interested")
        spStatus.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, statuses)

        val spPriority = findViewById<Spinner>(R.id.spLeadPriority)
        val prios = arrayOf("Hot", "Warm", "Cold")
        spPriority.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, prios)

        val spHandover = findViewById<Spinner>(R.id.spHandoverExec)
        val execNames = mutableListOf("-- Keep With Me --")
        empIds.add(0)
        try {
            val eArr = JSONArray(intent.getStringExtra("employees_json") ?: "[]")
            for (i in 0 until eArr.length()) {
                val eo = eArr.getJSONObject(i)
                execNames.add("Handover to: ${eo.optString("emp_name")} (${eo.optString("emp_role")})")
                empIds.add(eo.optInt("id", 0))
            }
        } catch (_: Exception) {}
        spHandover.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, execNames)

        val etFDate = findViewById<EditText>(R.id.etFollowupDate)
        val etFTime = findViewById<EditText>(R.id.etFollowupTime)
        val etVisitDate = findViewById<EditText>(R.id.etSiteVisitDate)
        val etBudget = findViewById<EditText>(R.id.etClientBudget)
        val etBhk = findViewById<EditText>(R.id.etPreferredBhk)

        etFDate.setText(intent.getStringExtra("followup_date") ?: "")
        etFTime.setText(intent.getStringExtra("followup_time") ?: "")
        etVisitDate.setText(intent.getStringExtra("site_visit_date") ?: "")
        etBudget.setText(intent.getStringExtra("client_budget") ?: "")
        etBhk.setText(intent.getStringExtra("preferred_bhk") ?: "")

        val etRemark = findViewById<EditText>(R.id.etDetailRemark)

        findViewById<Button>(R.id.btnSaveLeadUpdate).setOnClickListener {
            val selAssign = empIds.getOrElse(spHandover.selectedItemPosition) { 0 }
            val fullRem = buildString {
                append(etRemark.text.toString().trim())
                if (etBudget.text.toString().isNotBlank()) append(" | Budget: ${etBudget.text}")
                if (etBhk.text.toString().isNotBlank()) append(" | BHK: ${etBhk.text}")
                if (etVisitDate.text.toString().isNotBlank()) append(" | Visit: ${etVisitDate.text}")
            }.trim()

            thread {
                val body = JSONObject().apply {
                    put("action", "native_mobile_api")
                    put("sub", "update_lead")
                    put("lead_id", leadId)
                    put("emp_id", empId)
                    put("emp_name", empName)
                    put("lead_status", spStatus.selectedItem.toString())
                    put("lead_priority", spPriority.selectedItem.toString())
                    put("assigned_to", selAssign)
                    put("followup_date", etFDate.text.toString().trim())
                    put("followup_time", etFTime.text.toString().trim())
                    put("remark", fullRem)
                }
                val res = ApiClient.postJson(ApiClient.CRM_API, body)
                runOnUiThread {
                    Toast.makeText(this, res.optString("message", "Saved!"), Toast.LENGTH_SHORT).show()
                    loadRemarksHistory()
                }
            }
        }

        loadRemarksHistory()
    }

    private fun loadRemarksHistory() {
        val box = findViewById<LinearLayout>(R.id.layoutRemarksHistory)
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=lead_remarks&lead_id=$leadId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                box.removeAllViews()
                val arr = res.optJSONArray("remarks") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(30, 22, 30, 22)
                        setBackgroundResource(R.drawable.bg_card_white)
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.setMargins(0, 0, 0, 14)
                        layoutParams = lp
                    }
                    val tv = TextView(this).apply {
                        text = "[${r.optString("lead_status")}] ${r.optString("remark_text")}\n${r.optString("time_ist")} • By ${r.optString("emp_name")}"
                        setTextColor(0xFF111834.toInt())
                        textSize = 12f
                    }
                    card.addView(tv)
                    box.addView(card)
                }
            }
        }
    }
}