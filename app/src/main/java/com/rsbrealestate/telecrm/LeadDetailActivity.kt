package com.rsbrealestate.telecrm

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class LeadDetailActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)
        val lead = JSONObject(intent.getStringExtra("lead_json") ?: "{}")
        val lid = lead.optInt("id", 0)
        val cName = lead.optString("client_name", "Buyer")

        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#F5F6FA")) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 36, 40, 48)
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 24)
        }
        val backBtn = TextView(this).apply {
            text = "←  Lead #$lid"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setOnClickListener { finish() }
        }
        topBar.addView(backBtn)
        col.addView(topBar)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 42f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 28)
            }
        }
        hero.addView(TextView(this).apply {
            text = cName
            setTextColor(Color.WHITE)
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
        })
        hero.addView(TextView(this).apply {
            text = "${lead.optString("project_name")} • ${lead.optString("bhk")} • ${lead.optString("budget")}"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            setPadding(0, 6, 0, 0)
        })
        col.addView(hero)

        val statusSpinner = Spinner(this)
        val statuses = arrayOf("Call Connected - Follow-up", "Ringing / Not Picked", "Site Visit Scheduled", "Site Visit Done", "Hot Prospect", "Not Interested", "Booked / Closed Won")
        statusSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, statuses)
        col.addView(TextView(this).apply { text = "Call / Lead Status"; textSize = 12f; setTextColor(Color.parseColor("#64748B")) })
        col.addView(statusSpinner)

        val remarkInput = EditText(this).apply {
            hint = "Enter call remark & site visit notes..."
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(28, 24, 28, 24)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 180).apply {
                setMargins(0, 20, 0, 24)
            }
        }
        col.addView(remarkInput)

        val saveBtn = Button(this).apply {
            text = "✓  Save Status & Remark"
            isAllCaps = false
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F4B942"))
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 128)
        }
        col.addView(saveBtn)

        val histHeader = TextView(this).apply {
            text = "REMARKS HISTORY"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 32, 0, 14)
        }
        col.addView(histHeader)
        val histBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(histBox)

        root.addView(col)
        setContentView(root)

        fun loadRemarks() {
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject().put("action", "native_mobile_api").put("sub", "lead_remarks").put("lead_id", lid)
                )
                histBox.removeAllViews()
                val arr = res.optJSONArray("remarks") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    histBox.addView(TextView(this@LeadDetailActivity).apply {
                        text = "${r.optString("lead_status")} (${r.optString("time_ist")})\n${r.optString("remark_text")}"
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 12f
                        setPadding(24, 18, 24, 18)
                        background = GradientDrawable().apply {
                            setColor(Color.WHITE)
                            cornerRadius = 24f
                        }
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                            setMargins(0, 0, 0, 12)
                        }
                    })
                }
            }
        }
        loadRemarks()

        saveBtn.setOnClickListener {
            saveBtn.isEnabled = false
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject()
                        .put("action", "native_mobile_api")
                        .put("sub", "update_lead")
                        .put("lead_id", lid)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("lead_status", statusSpinner.selectedItem.toString())
                        .put("remark", remarkInput.text.toString().trim())
                )
                saveBtn.isEnabled = true
                Toast.makeText(this@LeadDetailActivity, res.optString("message", "Saved!"), Toast.LENGTH_SHORT).show()
                remarkInput.setText("")
                loadRemarks()
            }
        }
    }
}