package com.rsb.realestate.crm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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
        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"

        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"
        val mPhone = intent.getStringExtra("masked_phone") ?: "+91 ••••••••"
        val proj = intent.getStringExtra("project_name") ?: "Godrej Kharadi"
        val bhk = intent.getStringExtra("bhk") ?: "2 BHK"
        val budget = intent.getStringExtra("budget") ?: "70 Lacs"
        val prio = intent.getStringExtra("priority") ?: "Hot"
        val fDate = intent.getStringExtra("followup_date") ?: ""
        val fTime = intent.getStringExtra("followup_time") ?: "11:30 AM"
        val status = intent.getStringExtra("status") ?: "Call connected"
        val source = intent.getStringExtra("source") ?: "Meta lead ads"
        val remark = intent.getStringExtra("last_remark") ?: ""

        findViewById<TextView>(R.id.tvDetailHeaderId).text = "Lead #$leadId"
        findViewById<TextView>(R.id.tvDetailAvatar).text = cName.split(" ").take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "PR" }
        findViewById<TextView>(R.id.tvDetailName).text = cName
        findViewById<TextView>(R.id.tvDetailSub).text = "$source • $mPhone"
        findViewById<TextView>(R.id.tvDetailHotPill).text = prio.substringBefore(" ")
        findViewById<TextView>(R.id.tvDetailProj).text = "🏢 $proj • $bhk • $budget"

        findViewById<android.view.View>(R.id.btnDetailBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnDetailCall).setOnClickListener {
            val it = Intent(this, SoftphoneActivity::class.java)
            it.putExtra("lead_id", leadId)
            it.putExtra("client_name", cName)
            it.putExtra("project_name", proj)
            it.putExtra("bhk", bhk)
            it.putExtra("virtual_line", vLine)
            startActivity(it)
        }

        findViewById<Button>(R.id.btnDetailWa).setOnClickListener {
            val it = Intent(this, WhatsAppChatActivity::class.java)
            it.putExtra("lead_id", leadId)
            it.putExtra("client_name", cName)
            it.putExtra("masked_phone", mPhone)
            startActivity(it)
        }

        val spStage = findViewById<Spinner>(R.id.spDetailStage)
        val stages = arrayOf(
            "New Lead", "Ringing / Not Picked", "Call Connected - Follow-up",
            "Interested - Hot Lead", "Qualified - Assigned to Sales",
            "Site Visit Scheduled", "Site Visit Done", "Negotiation / Cost Sheet Shared",
            "Booked / Closed Won", "Not Interested / Lost"
        )
        spStage.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, stages)
        val sIdx = stages.indexOfFirst { it.equals(status, ignoreCase = true) }
        if (sIdx >= 0) spStage.setSelection(sIdx)

        val spPrio = findViewById<Spinner>(R.id.spDetailPriority)
        val prios = arrayOf("Hot (High Priority)", "Warm (Medium)", "Cold (Low)")
        spPrio.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, prios)
        val pIdx = prios.indexOfFirst { it.startsWith(prio.substringBefore(" "), ignoreCase = true) }
        if (pIdx >= 0) spPrio.setSelection(pIdx)

        val spAssign = findViewById<Spinner>(R.id.spDetailAssign)
        val empLabels = mutableListOf("Keep with me")
        empIds.add(0)
        spAssign.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, empLabels)

        val etDate = findViewById<EditText>(R.id.etDetailDate).apply { setText(fDate) }
        val etTime = findViewById<EditText>(R.id.etDetailTime).apply { setText(fTime) }
        val etBudget = findViewById<EditText>(R.id.etDetailBudget).apply { setText(budget) }
        val etBhk = findViewById<EditText>(R.id.etDetailBhk).apply { setText(bhk) }
        val etRemark = findViewById<EditText>(R.id.etDetailRemark).apply { setText(remark) }
        val tvHistory = findViewById<TextView>(R.id.tvDetailHistoryList)

        findViewById<Button>(R.id.btnDetailVisit).setOnClickListener {
            spStage.setSelection(5)
            Toast.makeText(this, "Stage set to Site Visit Scheduled — tap Save below", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnDetailSave).setOnClickListener {
            val chosenStage = stages[spStage.selectedItemPosition]
            val chosenPrio = prios[spPrio.selectedItemPosition]
            val chosenEmp = empIds[spAssign.selectedItemPosition]
            Toast.makeText(this, "Saving status & remark...", Toast.LENGTH_SHORT).show()
            thread {
                val payload = JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "update_lead")
                    .put("lead_id", leadId)
                    .put("emp_id", empId)
                    .put("emp_name", empName)
                    .put("lead_status", chosenStage)
                    .put("lead_priority", chosenPrio)
                    .put("assigned_to", chosenEmp)
                    .put("followup_date", etDate.text.toString().trim())
                    .put("followup_time", etTime.text.toString().trim())
                    .put("client_budget", etBudget.text.toString().trim())
                    .put("preferred_bhk", etBhk.text.toString().trim())
                    .put("remark", etRemark.text.toString().trim())
                val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                runOnUiThread {
                    Toast.makeText(this, res.optString("message", "Saved!"), Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }

        // Load active employees & past remarks history
        thread {
            val dashRes = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId")
            val remRes = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=lead_remarks&lead_id=$leadId")
            runOnUiThread {
                val eArr = dashRes.optJSONArray("employees")
                if (eArr != null) {
                    empLabels.clear()
                    empIds.clear()
                    empLabels.add("Keep with me")
                    empIds.add(0)
                    for (i in 0 until eArr.length()) {
                        val eo = eArr.getJSONObject(i)
                        empLabels.add("Handover: ${eo.optString("emp_name")}")
                        empIds.add(eo.optInt("id"))
                    }
                    spAssign.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, empLabels)
                }

                val rArr = remRes.optJSONArray("remarks")
                if (rArr != null && rArr.length() > 0) {
                    val sb = StringBuilder()
                    for (i in 0 until rArr.length()) {
                        val ro = rArr.getJSONObject(i)
                        sb.append("• [${ro.optString("lead_status")}] ${ro.optString("remark_text")}\n   ${ro.optString("emp_name")} • ${ro.optString("time_ist")}\n\n")
                    }
                    tvHistory.text = sb.toString().trim()
                }
            }
        }
    }
}