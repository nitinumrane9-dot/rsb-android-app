package com.rsb.telecrm

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

class WhatsAppChatActivity : AppCompatActivity() {
    private var leadId = 0
    private var empId = 0
    private var empName = "Executive"
    private var isAdmin = false
    private lateinit var tvHeaderName: TextView
    private lateinit var tvHeaderSub: TextView
    private lateinit var layoutMessages: LinearLayout
    private lateinit var scrollMessages: ScrollView
    private lateinit var etMessage: EditText
    private var kitsArr = JSONArray()
    private var contactsArr = JSONArray()
    private val pollHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsapp_chat)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        empName = prefs.getString("emp_name", "Executive") ?: "Executive"
        isAdmin = prefs.getBoolean("is_admin", false)

        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "Client"

        tvHeaderName = findViewById(R.id.tvWaHeaderName)
        tvHeaderSub = findViewById(R.id.tvWaHeaderSub)
        layoutMessages = findViewById(R.id.layoutWaMessages)
        scrollMessages = findViewById(R.id.scrollWaMessages)
        etMessage = findViewById(R.id.etWaMessage)

        tvHeaderName.text = cName

        findViewById<View>(R.id.btnBackWa).setOnClickListener { finish() }
        findViewById<View>(R.id.btnAllWaChats).setOnClickListener { showAllChatsSelector() }
        findViewById<View>(R.id.btnSendWaTemplate).setOnClickListener { sendWaPayload("template", "", 0) }
        findViewById<View>(R.id.btnSendWaKit).setOnClickListener { showKitSelector() }
        findViewById<View>(R.id.btnSendWaText).setOnClickListener {
            val txt = etMessage.text.toString().trim()
            if (txt.isEmpty()) return@setOnClickListener
            etMessage.setText("")
            sendWaPayload("text", txt, 0)
        }

        loadMessages(true)
        if (intent.getBooleanExtra("open_all_chats", false)) {
            pollHandler.postDelayed({ showAllChatsSelector() }, 600)
        }
        pollHandler.postDelayed(object : Runnable {
            override fun run() {
                loadMessages(false)
                pollHandler.postDelayed(this, 4000)
            }
        }, 4000)
    }

    private fun showAllChatsSelector() {
        if (contactsArr.length() == 0) {
            Toast.makeText(this, "No conversations yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = Array(contactsArr.length()) { idx ->
            val c = contactsArr.getJSONObject(idx)
            "${c.optString("client_name")} (${c.optString("masked_phone")})\n${c.optString("last_msg")}"
        }
        AlertDialog.Builder(this)
            .setTitle("My WhatsApp Chats")
            .setItems(labels) { _, which ->
                val chosen = contactsArr.getJSONObject(which)
                leadId = chosen.optInt("id", leadId)
                tvHeaderName.text = chosen.optString("client_name", "Client")
                tvHeaderSub.text = "${chosen.optString("masked_phone")} • ${chosen.optString("project_name")}"
                loadMessages(true)
            }
            .show()
    }

    private fun showKitSelector() {
        if (kitsArr.length() == 0) {
            Toast.makeText(this, "No project details uploaded yet", Toast.LENGTH_SHORT).show()
            return
        }
        val names = Array(kitsArr.length()) { idx ->
            val k = kitsArr.getJSONObject(idx)
            "${k.optString("project_name")} (${k.optString("locality")})"
        }
        AlertDialog.Builder(this)
            .setTitle("Select Property Showcase to Share")
            .setItems(names) { _, which ->
                val kitId = kitsArr.getJSONObject(which).optInt("id", 0)
                sendWaPayload("project_kit", "", kitId)
            }
            .show()
    }

    private fun sendWaPayload(mode: String, text: String, kitId: Int) {
        thread {
            val body = JSONObject().apply {
                put("wa_action", "send_masked_wa_message")
                put("lead_id", leadId)
                put("emp_id", empId)
                put("emp_name", empName)
                put("send_mode", mode)
                put("message_text", text)
                put("kit_id", kitId)
            }
            val res = ApiClient.postJson(ApiClient.WA_API, body)
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Sent!"), Toast.LENGTH_SHORT).show()
                loadMessages(true)
            }
        }
    }

    private fun loadMessages(scrollDown: Boolean) {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=$leadId&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                if (res.optString("status") != "success") return@runOnUiThread
                contactsArr = res.optJSONArray("contacts") ?: JSONArray()
                val ld = res.optJSONObject("lead")
                if (ld != null) {
                    if (leadId == 0) leadId = ld.optInt("id", 0)
                    tvHeaderName.text = ld.optString("client_name", tvHeaderName.text.toString())
                    tvHeaderSub.text = "${ld.optString("masked_phone")} • ${ld.optString("project_name")}"
                }
                kitsArr = res.optJSONArray("kits") ?: JSONArray()

                val msgs = res.optJSONArray("messages") ?: JSONArray()
                layoutMessages.removeAllViews()
                for (i in 0 until msgs.length()) {
                    val m = msgs.getJSONObject(i)
                    val isOut = m.optString("direction") == "OUTBOUND"
                    val mediaUrl = m.optString("media_url", "")
                    val bubble = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(32, 22, 32, 22)
                        setBackgroundResource(if (isOut) R.drawable.bg_bento_mint else R.drawable.bg_card_white)
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.setMargins(if (isOut) 72 else 0, 8, if (isOut) 0 else 72, 8)
                        layoutParams = lp
                    }

                    val header = TextView(this).apply {
                        text = if (isOut) m.optString("emp_name", "Executive") else "Client"
                        setTextColor(if (isOut) 0xFF008069.toInt() else 0xFF1E3A8A.toInt())
                        textSize = 11f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    bubble.addView(header)

                    if (mediaUrl.startsWith("http")) {
                        val iv = ImageView(this).apply {
                            val ilp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 440)
                            ilp.setMargins(0, 10, 0, 10)
                            layoutParams = ilp
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            setOnClickListener {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(mediaUrl)))
                            }
                        }
                        bubble.addView(iv)
                        thread {
                            try {
                                val bmp = BitmapFactory.decodeStream(URL(mediaUrl).openStream())
                                if (bmp != null) {
                                    runOnUiThread { iv.setImageBitmap(bmp) }
                                }
                            } catch (_: Exception) {}
                        }
                    }

                    val bodyTv = TextView(this).apply {
                        text = "${m.optString("message_text")}\n${m.optString("time_ist")}${if (isOut) " ✓✓" else ""}"
                        setTextColor(0xFF111834.toInt())
                        textSize = 13f
                    }
                    bubble.addView(bodyTv)
                    layoutMessages.addView(bubble)
                }
                if (scrollDown) {
                    scrollMessages.post { scrollMessages.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }
    }

    override fun onDestroy() {
        pollHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}