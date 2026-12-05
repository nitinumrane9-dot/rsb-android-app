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
            } else {
                Toast.makeText(this, "Loading chats...", Toast.LENGTH_SHORT).show()
            }
        }

        chatAdapter = ChatAdapter(messages)
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = chatAdapter

        findViewById<Button>(R.id.btnSendWelcomeTpl).setOnClickListener {
            sendMessage("template", "", 0)
        }

        findViewById<Button>(R.id.btnSendBrochureLink).setOnClickListener {
            if (kits.isEmpty()) {
                Toast.makeText(this, "Loading projects...", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val names = kits.map { it.name }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Select Project Brochure PDF")
                .setItems(names) { _, idx ->
                    sendMessage("project_kit", "", kits[idx].id)
                }
                .show()
        }

        findViewById<Button>(R.id.btnWaSendMsg).setOnClickListener {
            val txt = etInput.text.toString().trim()
            if (txt.isNotEmpty()) {
                etInput.setText("")
                sendMessage("text", txt, 0)
            }
        }

        loadChatMessages(scrollToBottom = true)
        handler.postDelayed(poller, 4000)

        if (intent.getBooleanExtra("open_all_chats", false)) {
            handler.postDelayed({
                if (contactList.isNotEmpty()) {
                    val labels = contactList.map { "${it.second} (${it.third})" }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("💬 All WhatsApp Chats")
                        .setItems(labels) { _, idx ->
                            leadId = contactList[idx].first
                            tvHeaderName.text = contactList[idx].second
                            tvHeaderSub.text = contactList[idx].third
                            loadChatMessages(scrollToBottom = true)
                        }.show()
                }
            }, 900)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(poller)
        super.onDestroy()
    }

    private fun loadChatMessages(scrollToBottom: Boolean) {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=wa_chat&lead_id=$leadId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                if (res.optString("status") != "success") return@runOnUiThread

                val leadObj = res.optJSONObject("lead")
                if (leadObj != null) {
                    if (leadId == 0) leadId = leadObj.optInt("id", 0)
                    tvHeaderName.text = leadObj.optString("client_name", "Client")
                    tvHeaderSub.text = "${leadObj.optString("masked_phone")} • ${leadObj.optString("project_name")}"
                }

                val cArr = res.optJSONArray("contacts")
                if (cArr != null) {
                    contactList.clear()
                    for (i in 0 until cArr.length()) {
                        val co = cArr.getJSONObject(i)
                        contactList.add(Triple(co.optInt("id"), co.optString("client_name"), co.optString("masked_phone")))
                    }
                }

                val kArr = res.optJSONArray("kits")
                if (kArr != null && kits.isEmpty()) {
                    for (i in 0 until kArr.length()) {
                        val ko = kArr.getJSONObject(i)
                        kits.add(KitItem(ko.optInt("id"), ko.optString("project_name")))
                    }
                }

                val mArr = res.optJSONArray("messages")
                if (mArr != null) {
                    val oldSize = messages.size
                    messages.clear()
                    for (i in 0 until mArr.length()) {
                        val mo = mArr.getJSONObject(i)
                        messages.add(WaMsg(
                            id = mo.optInt("id"),
                            direction = mo.optString("direction", "OUTBOUND"),
                            senderName = mo.optString("emp_name", "Advisor"),
                            text = mo.optString("message_text", ""),
                            timeIst = mo.optString("time_ist", ""),
                            status = mo.optString("delivery_status", "SENT")
                        ))
                    }
                    chatAdapter.notifyDataSetChanged()
                    if (scrollToBottom || messages.size > oldSize) {
                        if (messages.isNotEmpty()) rvMessages.scrollToPosition(messages.size - 1)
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
        h.tvSender.setTextColor(if (isOut) 0xFF047857.toInt() else 0xFF1D4ED8.toInt())
        h.tvBody.text = m.text

        if (isOut) {
            val st = m.status.uppercase()
            val ticks = if (st == "READ" || st == "DELIVERED" || st == "SENT") " ✓✓" else " ✓"
            val full = "${m.timeIst}$ticks"
            val sp = SpannableString(full)
            val tickColor = if (st == "READ") 0xFF0284C7.toInt() else 0xFF64748B.toInt()
            sp.setSpan(ForegroundColorSpan(tickColor), m.timeIst.length, full.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            h.tvTime.text = sp
        } else {
            h.tvTime.text = m.timeIst
        }
    }
}