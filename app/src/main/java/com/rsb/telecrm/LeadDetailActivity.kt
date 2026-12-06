package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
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

    private var leadId = 0
    private var clientName = ""
    private lateinit var llRemarksBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raw = intent.getStringExtra("lead_json") ?: "{}"
        val l = JSONObject(raw)
        leadId = l.optInt("id", 0)
        clientName = l.optString("client_name", "Buyer")

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#F4F5F7")) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 36, 36, 36)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val btnBack = TextView(this).apply {
            text = "←"
            textSize = 22f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 0, 28, 0)
            setOnClickListener { finish() }
        }
        val tvTitle = TextView(this).apply {
            text = "Lead #$leadId"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
        }
        topBar.addView(btnBack)
        topBar.addView(tvTitle)
        root.addView(topBar)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_navy_hero)
            setPadding(40, 36, 40, 36)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 24, 0, 24)
            }
        }
        val tvName = TextView(this).apply {
            text = clientName
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val tvSub = TextView(this).apply {
            text = "${l.optString("project_name")} • ${l.optString("bhk")} • ${l.optString("budget")}\n${l.optString("masked_phone")} • Number protected"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 12.5f
            setPadding(0, 8, 0, 22)
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnCall = TextView(this).apply {
            text = "📞 Call"
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.parseColor("#0F172A"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, 0, 14, 0) }
            setOnClickListener { triggerCall() }
        }
        val btnWa = TextView(this).apply {
            text = "💬 WhatsApp"
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#1E293B"))
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(24, 22, 24, 22)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                startActivity(Intent(this@LeadDetailActivity, WhatsAppChatActivity::class.java).apply {
                    putExtra("lead_id", leadId)
                    putExtra("client_name", clientName)
                })
            }
        }
        btnRow.addView(btnCall)
        btnRow.addView(btnWa)
        hero.addView(tvName)
        hero.addView(tvSub)
        hero.addView(btnRow)
        root.addView(hero)

        val statuses = arrayOf("Call Connected - Follow-up", "Interested - Hot Lead", "Site Visit Scheduled", "Site Visit Done", "Ringing / Not Picked", "Booked / Closed Won", "Not Interested")
        val spStatus = Spinner(this).apply {
            adapter = ArrayAdapter(this@LeadDetailActivity, android.R.layout.simple_spinner_dropdown_item, statuses)
            setBackgroundResource(R.drawable.bg_white_card)
            setPadding(24, 20, 24, 20)
        }
        root.addView(spStatus)

        val etFDate = EditText(this).apply {
            hint = "Next follow-up date (YYYY-MM-DD)"
            setText(l.optString("followup_date", ""))
            setBackgroundResource(R.drawable.bg_white_card)
            setPadding(30, 26, 30, 26)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 18, 0, 0) }
        }
        val etBudget = EditText(this).apply {
            hint = "Client budget (e.g. 75 Lacs)"
            setText(l.optString("budget", ""))
            setBackgroundResource(R.drawable.bg_white_card)
            setPadding(30, 26, 30, 26)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 18, 0, 0) }
        }
        val etRemark = EditText(this).apply {
            hint = "Call remark..."
            setBackgroundResource(R.drawable.bg_white_card)
            setPadding(30, 28, 30, 28)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 18, 0, 0) }
        }
        root.addView(etFDate)
        root.addView(etBudget)
        root.addView(etRemark)

        val btnSave = Button(this).apply {
            text = "✓  Save status & remark"
            setBackgroundColor(Color.parseColor("#F59E0B"))
            setTextColor(Color.parseColor("#0F172A"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 130).apply { setMargins(0, 24, 0, 24) }
            setOnClickListener {
                val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
                Thread {
                    val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                        put("sub", "update_lead")
                        put("lead_id", leadId)
                        put("emp_id", prefs.getInt("emp_id", 0))
                        put("emp_name", prefs.getString("emp_name", "Executive"))
                        put("lead_status", spStatus.selectedItem.toString())
                        put("followup_date", etFDate.text.toString().trim())
                        put("client_budget", etBudget.text.toString().trim())
                        put("remark", etRemark.text.toString().trim())
                    })
                    runOnUiThread {
                        Toast.makeText(this@LeadDetailActivity, res.optString("message", "Saved!"), Toast.LENGTH_SHORT).show()
                        etRemark.setText("")
                        loadRemarks()
                    }
                }.start()
            }
        }
        root.addView(btnSave)

        llRemarksBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(llRemarksBox)

        scroll.addView(root)
        setContentView(scroll)
        loadRemarks()
    }

    private fun triggerCall() {
        Toast.makeText(this, "Connecting Official Virtual Line...", Toast.LENGTH_SHORT).show()
        Thread {
            val res = ApiClient.postJson(ApiClient.CALL_URL, JSONObject().apply {
                put("action", "initiate_virtual_call")
                put("lead_id", leadId)
                put("client_name", clientName)
            })
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Call initiated"), Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun loadRemarks() {
        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                put("sub", "lead_remarks")
                put("lead_id", leadId)
            })
            runOnUiThread {
                llRemarksBox.removeAllViews()
                val arr = res.optJSONArray("remarks") ?: return@runOnUiThread
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val tv = TextView(this).apply {
                        text = "${r.optString("lead_status")} (${r.optString("time_ist")})\n${r.optString("remark_text")}"
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(28, 22, 28, 22)
                        textSize = 12.5f
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 12) }
                    }
                    llRemarksBox.addView(tv)
                }
            }
        }.start()
    }
}