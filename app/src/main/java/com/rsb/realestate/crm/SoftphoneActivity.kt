package com.rsb.realestate.crm

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import kotlin.concurrent.thread

class SoftphoneActivity : AppCompatActivity() {

    private var seconds = 0
    private var isConnected = false
    private var isEnded = false
    private var callLogId = 0
    private var requestUuid = ""
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvTimer: TextView

    private val timerRun = object : Runnable {
        override fun run() {
            if (isConnected && !isEnded) {
                seconds++
                val mins = seconds / 60
                val secs = seconds % 60
                tvTimer.text = String.format("● Connected • %02d:%02d", mins, secs)
                tvTimer.setTextColor(0xFF34D399.toInt())
                handler.postDelayed(this, 1000)
            }
        }
    }

    private val statusPoller = object : Runnable {
        override fun run() {
            if (isEnded) return
            thread {
                val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=call_status&call_log_id=$callLogId&request_uuid=$requestUuid")
                val st = res.optString("call_status", "")
                runOnUiThread {
                    if (isEnded) return@runOnUiThread
                    if (st == "CONNECTED" && !isConnected) {
                        isConnected = true
                        tvTimer.text = "● Connected • 00:00"
                        tvTimer.setTextColor(0xFF34D399.toInt())
                        handler.post(timerRun)
                    } else if (st == "ENDED" || st == "COMPLETED" || st == "FAILED") {
                        isEnded = true
                        tvTimer.text = "● Call Ended"
                        tvTimer.setTextColor(0xFFF87171.toInt())
                        handler.postDelayed({ finish() }, 900)
                        return@runOnUiThread
                    }
                    handler.postDelayed(this, 2000)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_softphone)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        val empId = prefs.getInt("emp_id", 0)
        val leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"
        val proj = intent.getStringExtra("project_name") ?: "Godrej Kharadi"
        val bhk = intent.getStringExtra("bhk") ?: "2 BHK"
        val vLine = intent.getStringExtra("virtual_line") ?: "+91 8065882811"

        findViewById<TextView>(R.id.tvSoftVirtualNum).text = vLine
        findViewById<TextView>(R.id.tvSoftAvatar).text = cName.split(" ").take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "PR" }
        findViewById<TextView>(R.id.tvSoftName).text = cName
        findViewById<TextView>(R.id.tvSoftSub).text = "$proj • $bhk"
        tvTimer = findViewById(R.id.tvSoftTimer)
        tvTimer.text = "● Connecting..."
        tvTimer.setTextColor(0xFFFBBF24.toInt())

        findViewById<android.view.View>(R.id.btnSoftMinimize).setOnClickListener { hangupAndClose() }
        findViewById<Button>(R.id.btnSoftDoneRemark).setOnClickListener { hangupAndClose() }
        findViewById<android.view.View>(R.id.btnSoftHangup).setOnClickListener { hangupAndClose() }

        // 1. Connecting -> 2. Ringing -> 3. Poll real connection
        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "trigger_call")
                .put("lead_id", leadId)
                .put("emp_id", empId)
            val res = ApiClient.postJson(ApiClient.CRM_API, payload)
            callLogId = res.optInt("call_log_id", 0)
            requestUuid = res.optString("request_uuid", "")
            runOnUiThread {
                if (!isEnded) {
                    tvTimer.text = "● Ringing..."
                    tvTimer.setTextColor(0xFFF5B841.toInt())
                    handler.postDelayed(statusPoller, 2000)
                }
            }
        }
    }

    private fun hangupAndClose() {
        if (isEnded) { finish(); return }
        isEnded = true
        tvTimer.text = "● Disconnecting..."
        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "hangup_call")
                .put("call_log_id", callLogId)
                .put("request_uuid", requestUuid)
            ApiClient.postJson(ApiClient.CRM_API, payload)
            runOnUiThread {
                Toast.makeText(this, "Call disconnected", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(timerRun)
        handler.removeCallbacks(statusPoller)
        super.onDestroy()
    }
}