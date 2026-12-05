package com.rsb.realestate.crm
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject
import kotlin.concurrent.thread
data class WaMsg(val id: Int, val direction: String, val senderName: String, val text: String, val timeIst: String, val status: String)
class WhatsAppChatActivity : AppCompatActivity() {
    private var leadId = 0; private lateinit var rvMessages: RecyclerView; private lateinit var etInput: EditText; private lateinit var tvHeaderName: TextView; private lateinit var tvHeaderSub: TextView
    private val messages = mutableListOf<WaMsg>(); private lateinit var chatAdapter: ChatAdapter; private val handler = Handler(Looper.getMainLooper())
    private val poller = object : Runnable { override fun run() { loadChat(false); handler.postDelayed(this, 4500) } }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); setContentView(R.layout.activity_whatsapp_chat)
        leadId = intent.getIntExtra("lead_id", 0); val cName = intent.getStringExtra("client_name") ?: "Client Chat"; val mPhone = intent.getStringExtra("masked_phone") ?: "+91 ••••••••"
        tvHeaderName = findViewById(R.id.tvWaChatName); tvHeaderSub = findViewById(R.id.tvWaChatSub); rvMessages = findViewById(R.id.rvWaMessages); etInput = findViewById(R.id.etWaMessageBox)
        tvHeaderName.text = cName; tvHeaderSub.text = "$mPhone • Official WhatsApp"
        findViewById<Button>(R.id.btnWaBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSendWelcomeTpl).setOnClickListener { sendMsg("template", "") }
        findViewById<Button>(R.id.btnSendBrochureLink).setOnClickListener { sendMsg("text", "Hello $cName, thank you for connecting with RSB Real Estate Buyers! Please share your preferred time for a site visit.") }
        findViewById<Button>(R.id.btnWaSendMsg).setOnClickListener { val txt = etInput.text.toString().trim(); if (txt.isNotEmpty()) { etInput.setText(""); sendMsg("text", txt) } }
        chatAdapter = ChatAdapter(messages); rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }; rvMessages.adapter = chatAdapter; loadChat(true)
    }
    override fun onResume() { super.onResume(); handler.postDelayed(poller, 4500) }
    override fun onPause() { super.onPause(); handler.removeCallbacks(poller) }
    private fun loadChat(scroll: Boolean) {
        thread {
            val res = ApiClient.getJson("${ApiClient.WA_API}?wa_action=get_lead_wa_chat&lead_id=$leadId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                if (res.optString("status") == "success") {
                    res.optJSONObject("lead")?.let { if (leadId == 0) leadId = it.optInt("id", 0); tvHeaderName.text = it.optString("client_name", tvHeaderName.text.toString()); tvHeaderSub.text = "${it.optString("masked_phone")} • ${it.optString("project_name")}" }
                    val arr = res.optJSONArray("messages"); messages.clear()
                    if (arr != null) for (i in 0 until arr.length()) { val m = arr.getJSONObject(i); messages.add(WaMsg(m.optInt("id"), m.optString("direction"), m.optString("emp_name"), m.optString("message_text"), m.optString("time_ist"), m.optString("delivery_status"))) }
                    chatAdapter.notifyDataSetChanged(); if (scroll && messages.isNotEmpty()) rvMessages.scrollToPosition(messages.size - 1)
                }
            }
        }
    }
    private fun sendMsg(mode: String, text: String) {
        thread { val res = ApiClient.postJson(ApiClient.WA_API, JSONObject().put("wa_action", "send_masked_wa_message").put("lead_id", leadId).put("send_mode", mode).put("message_text", text)); runOnUiThread { Toast.makeText(this, res.optString("message", "Sent"), Toast.LENGTH_SHORT).show(); loadChat(true) } }
    }
}
class ChatAdapter(private val list: List<WaMsg>) : RecyclerView.Adapter<ChatAdapter.CVH>() {
    class CVH(v: View) : RecyclerView.ViewHolder(v) { val root: LinearLayout = v.findViewById(R.id.msgBubbleRoot); val card: LinearLayout = v.findViewById(R.id.msgBubbleCard); val s: TextView = v.findViewById(R.id.tvMsgSender); val b: TextView = v.findViewById(R.id.tvMsgBody); val t: TextView = v.findViewById(R.id.tvMsgTime) }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = CVH(LayoutInflater.from(p.context).inflate(R.layout.item_wa_message, p, false))
    override fun getItemCount() = list.size
    override fun onBindViewHolder(h: CVH, p: Int) { val m = list[p]; val out = m.direction == "OUTBOUND"; h.root.gravity = if (out) Gravity.END else Gravity.START; h.card.setBackgroundColor(if (out) 0xFFD9FDD3.toInt() else 0xFFFFFFFF.toInt()); h.s.text = if (out) m.senderName else "Client"; h.b.text = m.text; h.t.text = m.timeIst }
}
