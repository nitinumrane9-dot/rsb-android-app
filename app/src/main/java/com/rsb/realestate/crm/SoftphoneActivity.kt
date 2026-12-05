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
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var tvTimer: TextView
    private val timerRun = object : Runnable {
        override fun run() {
            seconds++
            val mins = seconds / 60
            val secs = seconds % 60
            tvTimer.text = String.format("● Connected • %02d:%02d", mins, secs)
            handler.postDelayed(this, 1000)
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

        findViewById<android.view.View>(R.id.btnSoftMinimize).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSoftDoneRemark).setOnClickListener { finish() }
        findViewById<android.view.View>(R.id.btnSoftHangup).setOnClickListener { finish() }

        // Trigger Official Masked Cloud Call
        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "trigger_call")
                .put("lead_id", leadId)
                .put("emp_id", empId)
            val res = ApiClient.postJson(ApiClient.CRM_API, payload)
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Ringing your mobile..."), Toast.LENGTH_LONG).show()
            }
        }

        handler.postDelayed(timerRun, 1000)
    }

    override fun onDestroy() {
        handler.removeCallbacks(timerRun)
        super.onDestroy()
    }
}