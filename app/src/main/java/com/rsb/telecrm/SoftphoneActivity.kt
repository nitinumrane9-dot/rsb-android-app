package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import kotlin.concurrent.thread

class SoftphoneActivity : AppCompatActivity() {
    private var callLogId = 0
    private var requestUuid = ""
    private var connectedSec = 0
    private var isConnected = false
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_softphone)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val vLine = prefs.getString("virtual_line", "+91 8065882821") ?: "+91 8065882821"
        val leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"
        val mPhone = intent.getStringExtra("masked_phone") ?: "+91 ••••••••"

        val tvStatus = findViewById<TextView>(R.id.tvCallStatusPill)
        findViewById<TextView>(R.id.tvSoftphoneVirtualLine).text = vLine
        findViewById<TextView>(R.id.tvCallInitialCircle).text = cName.take(2).uppercase()
        findViewById<TextView>(R.id.tvCallClientName).text = cName
        findViewById<TextView>(R.id.tvCallMaskedNumber).text = mPhone

        thread {
            val body = JSONObject().apply {
                put("action", "native_mobile_api")
                put("sub", "trigger_call")
                put("lead_id", leadId)
                put("emp_id", empId)
            }
            val res = ApiClient.postJson(ApiClient.CRM_API, body)
            callLogId = res.optInt("call_log_id", 0)
            requestUuid = res.optString("request_uuid", "")
            runOnUiThread {
                tvStatus.text = "● Ringing..."
            }
        }

        val timerRunnable = object : Runnable {
            override fun run() {
                if (isConnected) {
                    connectedSec++
                    val mm = connectedSec / 60
                    val ss = connectedSec % 60
                    tvStatus.text = String.format("● Connected • %02d:%02d", mm, ss)
                } else {
                    thread {
                        val stRes = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_status&call_log_id=$callLogId&request_uuid=$requestUuid&_t=${System.currentTimeMillis()}")
                        if (stRes.optString("call_status") == "CONNECTED") {
                            isConnected = true
                        }
                    }
                }
                handler.postDelayed(this, 1000)
            }
        }
        handler.postDelayed(timerRunnable, 1500)

        findViewById<Button>(R.id.btnCallDoneAddRemark).setOnClickListener {
            val it = Intent(this, LeadDetailActivity::class.java)
            it.putExtra("lead_id", leadId)
            it.putExtra("client_name", cName)
            it.putExtra("masked_phone", mPhone)
            startActivity(it)
            finish()
        }

        findViewById<TextView>(R.id.btnHangupCall).setOnClickListener {
            thread {
                val hBody = JSONObject().apply {
                    put("action", "native_mobile_api")
                    put("sub", "hangup_call")
                    put("call_log_id", callLogId)
                    put("request_uuid", requestUuid)
                }
                ApiClient.postJson(ApiClient.CRM_API, hBody)
            }
            finish()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}