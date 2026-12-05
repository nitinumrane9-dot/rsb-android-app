package com.rsb.realestate.crm

import android.app.AlertDialog
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import kotlin.concurrent.thread

data class WaMsg(
    val id: Int,
    val direction: String,
    val senderName: String,
    val text: String,
    val timeIst: String,
    val status: String
)

data class KitItem(val id: Int, val name: String)

class WhatsAppChatActivity : AppCompatActivity() {

    private var leadId = 0
    private var empId = 0
    private var empName = "Advisor"
    private lateinit var rvMessages: RecyclerView
    private lateinit var etInput: EditText
    private lateinit var tvHeaderName: TextView
    private lateinit var tvHeaderSub: TextView
    private val messages = mutableListOf<WaMsg>()
    private val kits = mutableListOf<KitItem>()
    private val contactList = mutableListOf<Triple<Int, String, String>>()
    private lateinit var chatAdapter: ChatAdapter
    private val handler = Handler(Looper.getMainLooper())
    private val poller = object : Runnable {
        override fun run() {
            loadChatMessages(scrollToBottom = false)
            handler.postDelayed(this, 4000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsapp_chat)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        leadId = intent.getIntExtra("lead_id", 0)
        val cName = intent.getStringExtra("client_name") ?: "WhatsApp Chat"
        val mPhone = intent.getStringExtra("masked_phone") ?: "+91 ••••••••"

        tvHeaderName = findViewById(R.id.tvWaChatName)
        tvHeaderSub  = findViewById(R.id.tvWaChatSub)
        rvMessages   = findViewById(R.id.rvWaMessages)
        etInput      = findViewById(R.id.etWaMessageBox)

        tvHeaderName.text = cName
        tvHeaderSub.text  = mPhone

        findViewById<Button>(R.id.btnWaBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnAllChatsSwitch).setOnClickListener {
            if (contactList.isNotEmpty()) {
                val labels = contactList.map { "${it.second} (${it.third})" }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("💬 My WhatsApp Chats")
                    .setItems(labels) { _, idx ->
                        leadId = contactList[idx].first
                        tvHeaderName.text = contactList[idx].second
                        tvHeaderSub.text = contactList[idx].third
                        loadChatMessages(scrollToBottom = true)
                    }.show()
            }
        }

        findViewById<Button>(R.id.btnSendWelcomeTpl).setOnClickListener { sendMessage("template", "", 0) }
        findViewById<Button>(R.id.btnSendBrochureLink).setOnClickListener {
            if (kits.isEmpty()) {
                sendMessage("text", "Hello $cName, thank you for connecting with RSB Real Estate! Please let us know a convenient time for your site visit in Pune.", 0)
            } else {
                val names = kits.map { it.name }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("Select Project Brochure PDF")
                    .setItems(names) { _, which -> sendMessage("project_kit", "", kits[which].id) }
                    .show()
            }
        }

        findViewById<Button>(R.id.btnWaSendMsg).setOnClickListener {
            val txt = etInput.text.toString().trim()
            if (txt.isNotEmpty()) {
                etInput.setText("")
                sendMessage("text", txt, 0)
            }
        }

        chatAdapter = ChatAdapter(messages)
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = chatAdapter

        loadChatMessages(scrollToBottom = true)
    }

    override fun onResume() {
        super.onResume()
        handler.postDelayed(poller, 4000)
    }

    override fun onPause() {
        handler.removeCallbacks(poller)
        super.onPause()
    }

    private fun loadChatMessages(scrollToBottom: Boolean) {
        thread {
            val url = "${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=$leadId&_t=${System.currentTimeMillis()}"
            val res = ApiClient.getJson(url)
            runOnUiThread {
                if (res.optString("status") == "success") {
                    val cArr = res.optJSONArray("contacts")
                    contactList.clear()
                    if (cArr != null) {
                        for (i in 0 until cArr.length()) {
                            val co = cArr.getJSONObject(i)
                            contactList.add(Triple(co.optInt("id"), co.optString("client_name"), co.optString("masked_phone")))
                        }
                    }
                    val leadObj = res.optJSONObject("lead")
                    if (leadObj != null) {
                        if (leadId == 0) leadId = leadObj.optInt("id", 0)
                        tvHeaderName.text = leadObj.optString("client_name", tvHeaderName.text.toString())
                        tvHeaderSub.text = "${leadObj.optString("masked_phone")} • ${leadObj.optString("project_name")}"
                    }
                    val kArr = res.optJSONArray("kits")
                    kits.clear()
                    if (kArr != null) {
                        for (i in 0 until kArr.length()) {
                            val ko = kArr.getJSONObject(i)
                            kits.add(KitItem(ko.optInt("id"), ko.optString("project_name")))
                        }
                    }
                    val arr = res.optJSONArray("messages")
                    messages.clear()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val m = arr.getJSONObject(i)
                            messages.add(WaMsg(
                                id = m.optInt("id"),
                                direction = m.optString("direction", "OUTBOUND"),
                                senderName = m.optString("emp_name", "Advisor"),
                                text = m.optString("message_text", ""),
                                timeIst = m.optString("time_ist", ""),
                                status = m.optString("delivery_status", "SENT")
                            ))
                        }
                    }
                    chatAdapter.notifyDataSetChanged()
                    if (scrollToBottom && messages.isNotEmpty()) {
                        rvMessages.scrollToPosition(messages.size - 1)
                    }
                }
            }
        }
    }

    private fun sendMessage(mode: String, text: String, kitId: Int) {
        Toast.makeText(this, "Sending...", Toast.LENGTH_SHORT).show()
        thread {
            val payload = JSONObject()
                .put("wa_action", "send_masked_wa_message")
                .put("lead_id", leadId)
                .put("emp_id", empId)
                .put("emp_name", empName)
                .put("send_mode", mode)
                .put("message_text", text)
                .put("kit_id", kitId)
            val res = ApiClient.postJson(ApiClient.WA_API, payload)
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Sent"), Toast.LENGTH_SHORT).show()
                loadChatMessages(scrollToBottom = true)
            }
        }
    }
}

class ChatAdapter(private val list: List<WaMsg>) : RecyclerView.Adapter<ChatAdapter.CVH>() {
    class CVH(v: View) : RecyclerView.ViewHolder(v) {
        val root: LinearLayout = v.findViewById(R.id.msgBubbleRoot)
        val card: LinearLayout = v.findViewById(R.id.msgBubbleCard)
        val tvSender: TextView = v.findViewById(R.id.tvMsgSender)
        val tvBody: TextView = v.findViewById(R.id.tvMsgBody)
        val tvTime: TextView = v.findViewById(R.id.tvMsgTime)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CVH {
        return CVH(LayoutInflater.from(parent.context).inflate(R.layout.item_wa_message, parent, false))
    }

    override fun getItemCount(): Int = list.size

    override fun onBindViewHolder(h: CVH, pos: Int) {
        val m = list[pos]
        val isOut = m.direction == "OUTBOUND"
        h.root.gravity = if (isOut) Gravity.END else Gravity.START
        h.card.setBackgroundColor(if (isOut) 0xFFD9FDD3.toInt() else 0xFFFFFFFF.toInt())
        h.tvSender.text = if (isOut) m.senderName else "Client"
        h.tvBody.text = m.text

        if (isOut) {
            val st = m.status.uppercase()
            val tickStr = when {
                st == "FAILED_API" -> "  !"
                st == "READ" -> "  ✓✓"
                st == "DELIVERED" -> "  ✓✓"
                else -> "  ✓"
            }
            val full = m.timeIst + tickStr
            val span = SpannableString(full)
            val tickColor = when {
                st == "FAILED_API" -> 0xFFDC2626.toInt()
                st == "READ" -> 0xFF0284C7.toInt()
                else -> 0xFF64748B.toInt()
            }
            span.setSpan(ForegroundColorSpan(tickColor), m.timeIst.length, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            h.tvTime.text = span
        } else {
            h.tvTime.text = m.timeIst
        }
    }
}