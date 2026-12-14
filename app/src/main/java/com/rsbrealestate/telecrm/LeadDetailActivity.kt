package com.rsbrealestate.telecrm

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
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
        val last3 = lead.optString("last_3_digits", "000")

        val frame = RelativeLayout(this).apply { setBackgroundColor(Color.parseColor("#F5F6FA")) }

        // Persistent Top Header with Notification Bell
        val topHeader = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(36, 26, 36, 20)
            setBackgroundColor(Color.parseColor("#F5F6FA"))
        }
        topHeader.addView(TextView(this).apply {
            text = "←  Lead #$lid"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { finish() }
        })
        val bellBtn = TextView(this).apply {
            text = "🔔"
            textSize = 16f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 48f }
            layoutParams = LinearLayout.LayoutParams(96, 96)
            setOnClickListener {
                startActivity(Intent(this@LeadDetailActivity, DashboardActivity::class.java).putExtra("open_notifs", true))
                finish()
            }
        }
        topHeader.addView(bellBtn)
        frame.addView(topHeader, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        })

        // Persistent Bottom Footer Bar
        val bottomDock = LinearLayout(this).apply {
            id = View.generateViewId()
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply { setColor(Color.parseColor("#0F172A")); cornerRadius = 72f }
        }
        val tabs = listOf(Pair("⊞", "Home"), Pair("👥", "Leads"), Pair("📞", "Calls"), Pair("💬", "Chats"))
        tabs.forEach { t ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    setColor(if (t.second == "Calls") Color.parseColor("#F4B942") else Color.TRANSPARENT)
                    cornerRadius = 48f
                }
                layoutParams = LinearLayout.LayoutParams(132, 112).apply { setMargins(8, 0, 8, 0) }
                setOnClickListener {
                    if (t.second == "Chats") {
                        startActivity(Intent(this@LeadDetailActivity, WhatsAppChatActivity::class.java).putExtra("lead_id", lid).putExtra("client_name", cName))
                    } else {
                        finish()
                    }
                }
            }
            item.addView(TextView(this).apply {
                text = t.first; textSize = 15f; gravity = Gravity.CENTER
                setTextColor(if (t.second == "Calls") Color.parseColor("#0F172A") else Color.WHITE)
            })
            item.addView(TextView(this).apply {
                text = t.second; textSize = 9f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
                setTextColor(if (t.second == "Calls") Color.parseColor("#0F172A") else Color.parseColor("#CBD5E1"))
            })
            bottomDock.addView(item)
        }
        frame.addView(bottomDock, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.WRAP_CONTENT, RelativeLayout.LayoutParams.WRAP_CONTENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            setMargins(0, 0, 0, 22)
        })

        val root = ScrollView(this).apply {
            clipToPadding = false
            setPadding(36, 8, 36, 260)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 42f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 24)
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
            setPadding(0, 6, 0, 22)
        })

        // Direct Call & WhatsApp Action Buttons inside Lead Detail Page
        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val callBtn = Button(this).apply {
            text = "📞 Call ••$last3"
            isAllCaps = false
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4B942")); cornerRadius = 28f }
            layoutParams = LinearLayout.LayoutParams(0, 104, 1f).apply { setMargins(0, 0, 14, 0) }
            setOnClickListener {
                Toast.makeText(this@LeadDetailActivity, "Connecting Official Line to $cName...", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    val res = ApiClient.postJson(
                        ApiClient.CALL_API_URL,
                        JSONObject().put("action", "initiate_virtual_call").put("lead_id", lid).put("emp_id", session.getEmpId()).put("client_name", cName)
                    )
                    Toast.makeText(this@LeadDetailActivity, res.optString("message", "Ringing..."), Toast.LENGTH_LONG).show()
                }
            }
        }
        val waBtn = Button(this).apply {
            text = "💬 WhatsApp"
            isAllCaps = false
            setTextColor(Color.parseColor("#065F46"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply { setColor(Color.parseColor("#D1FAE5")); cornerRadius = 28f }
            layoutParams = LinearLayout.LayoutParams(0, 104, 1f)
            setOnClickListener {
                startActivity(Intent(this@LeadDetailActivity, WhatsAppChatActivity::class.java).putExtra("lead_id", lid).putExtra("client_name", cName))
            }
        }
        actionRow.addView(callBtn)
        actionRow.addView(waBtn)
        hero.addView(actionRow)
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
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 28f }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 180).apply { setMargins(0, 20, 0, 24) }
        }
        col.addView(remarkInput)

        val saveBtn = Button(this).apply {
            text = "✓  Save Status & Remark"
            isAllCaps = false
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4B942")); cornerRadius = 36f }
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
        frame.addView(root, RelativeLayout.LayoutParams(RelativeLayout.LayoutParams.MATCH_PARENT, RelativeLayout.LayoutParams.MATCH_PARENT).apply {
            addRule(RelativeLayout.BELOW, topHeader.id)
        })
        setContentView(frame)

        fun loadRemarks() {
            lifecycleScope.launch {
                val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "lead_remarks").put("lead_id", lid))
                val arr = res.optJSONArray("remarks") ?: JSONArray()
                histBox.removeAllViews()
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val item = LinearLayout(this@LeadDetailActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(28, 22, 28, 22)
                        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 24f }
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 14) }
                    }
                    item.addView(TextView(this@LeadDetailActivity).apply {
                        text = "${r.optString("lead_status")} • ${r.optString("time_ist")}"
                        setTextColor(Color.parseColor("#059669"))
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                    })
                    item.addView(TextView(this@LeadDetailActivity).apply {
                        text = r.optString("remark_text")
                        setTextColor(Color.parseColor("#0F172A"))
                        textSize = 13f
                    })
                    histBox.addView(item)
                }
            }
        }

        saveBtn.setOnClickListener {
            saveBtn.isEnabled = false
            lifecycleScope.launch {
                ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject()
                        .put("sub", "update_lead")
                        .put("lead_id", lid)
                        .put("emp_id", session.getEmpId())
                        .put("emp_name", session.getEmpName())
                        .put("lead_status", statusSpinner.selectedItem.toString())
                        .put("remark", remarkInput.text.toString().trim())
                )
                saveBtn.isEnabled = true
                remarkInput.setText("")
                Toast.makeText(this@LeadDetailActivity, "Saved!", Toast.LENGTH_SHORT).show()
                loadRemarks()
            }
        }

        loadRemarks()
    }
}