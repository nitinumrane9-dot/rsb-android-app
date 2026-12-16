package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/**
 * WhatsApp through the office number (client number stays hidden).
 * The list shows ONLY clients that already have a chat, newest first, and only this employee's own leads.
 */
class WhatsAppChatActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private var leadId = 0
    private var clientName = ""
    private var kits = JSONArray()
    private var poll: Job? = null
    private var lastMsgCount = -1
    private var lastSig = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        leadId = if (intent.getBooleanExtra("open_list", false)) 0 else intent.getIntExtra("lead_id", 0)
        clientName = intent.getStringExtra("client_name") ?: ""
        root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        content = vbox()
        root.addView(content)
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (leadId > 0 && !intent.hasExtra("lead_id")) showInbox() else finish()
            }
        })
        if (leadId > 0) showChat(leadId, clientName) else showInbox()
    }

    override fun onPause() {
        super.onPause()
        poll?.cancel()
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized && leadId > 0) startPolling()
    }

    // ---------------- Inbox ----------------

    fun showInbox() {
        poll?.cancel()
        leadId = 0
        intent.removeExtra("lead_id")
        content.removeAllViews()
        root.removeAllViews()
        root.addView(content)
        content.addView(RsbNav.topBar(this, "WhatsApp", "Clients you chatted with"))
        val sc = ScrollView(this).apply { isFillViewport = true }
        val list = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(110)) }
        list.addView(txt("Loading…", 14f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(60), 0, 0) })
        sc.addView(list)
        content.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        RsbNav.attachFooter(this, root, RsbNav.CHATS)

        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "wa_chat"))
            list.removeAllViews()
            if (res.optString("status") != "success") {
                list.addView(emptyCard("Could not load", res.optString("message", "Please check the internet.")))
                return@launch
            }
            val contacts = res.optJSONArray("contacts") ?: JSONArray()
            if (contacts.length() == 0) {
                list.addView(emptyCard("No chats yet", "Open a lead and tap WhatsApp to start a chat."))
                return@launch
            }
            val box = card(4, Color.WHITE, 24)
            for (i in 0 until contacts.length()) {
                val c = contacts.getJSONObject(i)
                if (i > 0) box.addView(View(this@WhatsAppChatActivity).apply { setBackgroundColor(C.LINE) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dp(70); marginEnd = dp(14) })
                box.addView(contactRow(c))
            }
            list.addView(box)
        }
    }

    private fun contactRow(c: JSONObject): LinearLayout {
        val name = c.optString("client_name", "Buyer")
        val unread = c.optInt("unread_cnt", 0)
        val r = hbox().apply { setPadding(dp(12), dp(12), dp(12), dp(12)); isClickable = true }
        r.addView(avatar(name, 46, 23))
        val m = vbox().apply { setPadding(dp(12), 0, dp(8), 0) }
        m.addView(txt(name, 15f, C.TEXT, BOLD, 1))
        val last = c.optString("last_text").replace("\n", " ")
        m.addView(txt((if (c.optBoolean("last_out")) "You: " else "") + last.ifEmpty { c.optString("masked_phone") },
            12f, if (unread > 0) C.TEXT else C.MUTED, if (unread > 0) MEDIUM else REGULAR, 1).apply { setPadding(0, dp(4), 0, 0) })
        r.addView(m, lpWeight(this))
        r.addView(vbox().apply {
            gravity = Gravity.END
            addView(txt(c.optString("last_time"), 11f, if (unread > 0) C.WA else C.HINT, MEDIUM))
            if (unread > 0) addView(txt(unread.toString(), 11f, Color.WHITE, BOLD).apply {
                gravity = Gravity.CENTER
                background = roundBg(C.WA, 99)
                minWidth = dp(22)
                setPadding(dp(6), dp(3), dp(6), dp(3))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        })
        r.setOnClickListener { showChat(c.optInt("id"), name) }
        return r
    }

    private fun emptyCard(t: String, s: String): LinearLayout = card(22).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(circleBtn(R.drawable.ic_chat, C.WA_BG, C.WA, 52, 24))
        addView(txt(t, 15f, C.TEXT, BOLD).apply { setPadding(0, dp(12), 0, dp(4)) })
        addView(txt(s, 12f, C.MUTED, REGULAR).apply { gravity = Gravity.CENTER })
    }

    // ---------------- One chat ----------------

    private lateinit var msgList: LinearLayout
    private lateinit var msgScroll: ScrollView
    private lateinit var subTitle: TextView

    private fun showChat(id: Int, name: String) {
        leadId = id
        clientName = name
        lastMsgCount = -1
        root.removeAllViews()
        content.removeAllViews()
        root.addView(content)

        // Header
        val h = hbox().apply { setPadding(dp(16), dp(14), dp(16), dp(10)) }
        h.addView(circleBtn(R.drawable.ic_back, Color.WHITE, C.NAVY, desc = "Back").apply {
            setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        })
        h.addView(spacer(10, 1))
        h.addView(avatar(name.ifEmpty { "Client" }, 42, 21))
        val t = vbox().apply { setPadding(dp(10), 0, 0, 0) }
        t.addView(txt(name.ifEmpty { "Client" }, 16f, C.TEXT, BOLD, 1))
        subTitle = txt("via office WhatsApp", 11f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) }
        t.addView(subTitle)
        h.addView(t, lpWeight(this))
        h.addView(circleBtn(R.drawable.ic_person, Color.WHITE, C.NAVY, desc = "Open lead").apply {
            setOnClickListener {
                startActivity(android.content.Intent(this@WhatsAppChatActivity, LeadDetailActivity::class.java).putExtra("lead_id", leadId))
            }
        })
        content.addView(h)

        msgScroll = ScrollView(this).apply { isFillViewport = true }
        msgList = vbox().apply { setPadding(dp(14), dp(6), dp(14), dp(12)) }
        msgScroll.addView(msgList)
        content.addView(msgScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Input bar
        val bar = hbox().apply { setPadding(dp(12), dp(8), dp(12), dp(14)) }
        bar.addView(circleBtn(R.drawable.ic_add, Color.WHITE, C.NAVY, 46, 22, "Send project details").apply {
            setOnClickListener { pickKit() }
        })
        val et = EditText(this).apply {
            hint = "Type a message"
            setHintTextColor(C.HINT); setTextColor(C.TEXT); textSize = 15f
            background = roundBg(Color.WHITE, 24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        bar.addView(et, lpWeight(this, 1f, 0).apply { marginStart = dp(8); marginEnd = dp(8) })
        val send = circleBtn(R.drawable.ic_send, C.WA, Color.WHITE, 48, 22, "Send")
        send.setOnClickListener {
            val msg = et.text.toString().trim()
            if (msg.isNotEmpty()) {
                et.setText("")
                sendMessage(JSONObject().put("send_mode", "text").put("message_text", msg))
            }
        }
        bar.addView(send)
        content.addView(bar)

        loadChat()
        startPolling()
    }

    private fun startPolling() {
        poll?.cancel()
        poll = lifecycleScope.launch {
            while (isActive) {
                delay(8000)
                if (leadId > 0) loadChat()
            }
        }
    }

    private fun loadChat() {
        val id = leadId
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "wa_chat").put("lead_id", id))
            if (id != leadId || !::msgList.isInitialized) return@launch
            if (res.optString("status") != "success") return@launch
            kits = res.optJSONArray("kits") ?: JSONArray()
            val lead = res.optJSONObject("lead")
            if (lead == null) {
                msgList.removeAllViews()
                msgList.addView(emptyCard("Chat not available", "This client is not assigned to you."))
                return@launch
            }
            subTitle.text = lead.optString("masked_phone") + "  •  " + lead.optString("project_name")
            val msgs = res.optJSONArray("messages") ?: JSONArray()
            // redraw also when a tick changes (sent -> delivered -> read) or a message is deleted
            val sig = StringBuilder()
            for (i in 0 until msgs.length()) { val q = msgs.getJSONObject(i); sig.append(q.optInt("id")).append(q.optString("tick")).append(q.optBoolean("is_deleted")).append(',') }
            if (msgs.length() == lastMsgCount && sig.toString() == lastSig) return@launch
            lastMsgCount = msgs.length()
            lastSig = sig.toString()
            msgList.removeAllViews()
            if (msgs.length() == 0) {
                msgList.addView(txt("No messages yet. Say hello!", 12f, C.MUTED, MEDIUM).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0)
                }, lpMW(ctx = this@WhatsAppChatActivity))
            }
            var lastDay = ""
            for (i in 0 until msgs.length()) {
                val m = msgs.getJSONObject(i)
                val time = m.optString("time_ist")           // "15 Dec, 01:46 PM"
                val day = time.substringBefore(",")
                if (day != lastDay) {
                    msgList.addView(txt(day, 11f, C.MUTED, BOLD).apply {
                        background = roundBg(Color.parseColor("#E1E4EB"), 99)
                        setPadding(dp(12), dp(5), dp(12), dp(5))
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10); bottomMargin = dp(6)
                    })
                    lastDay = day
                }
                msgList.addView(bubble(m))
            }
            msgScroll.post { msgScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun bubble(m: JSONObject): View {
        val out = m.optString("direction") == "OUTBOUND"
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (out) Gravity.END else Gravity.START
            setPadding(if (out) dp(48) else 0, dp(3), if (out) 0 else dp(48), dp(3))
        }
        val b = vbox().apply {
            background = if (out) roundBg(C.NAVY, 20) else roundBg(Color.WHITE, 20)
            setPadding(dp(14), dp(10), dp(14), dp(8))
        }
        if (out && m.optString("emp_name").isNotEmpty() && (session.isAdmin() || m.optInt("emp_id") != session.getEmpId())) { // v10.13: who sent it (earlier employee)
            b.addView(txt(m.optString("emp_name"), 11f, C.GOLD, BOLD, 1).apply { setPadding(0, 0, 0, dp(4)) })
        }
        val deleted = m.optBoolean("is_deleted")
        if (deleted) {
            // Employees see only this line. Admin still sees the old text (crossed out) to catch number leaks.
            if (m.optString("message_text").isNotEmpty()) {
                b.addView(txt(m.optString("message_text"), 14f, if (out) Color.parseColor("#8E95AD") else C.HINT, REGULAR).apply {
                    paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                })
            }
            b.addView(txt("🚫 This message was deleted" + (if (m.optString("message_text").isNotEmpty()) "\n" + m.optString("deleted_note") else ""),
                13f, if (out) Color.parseColor("#C9CEDD") else C.MUTED, MEDIUM).apply { setTypeface(typeface, android.graphics.Typeface.ITALIC) })
        } else {
            b.addView(txt(m.optString("message_text"), 14f, if (out) Color.WHITE else C.TEXT, REGULAR).apply {
                setLineSpacing(0f, 1.12f)
                if (m.optBoolean("can_delete")) {
                    // long press -> Copy / Delete for everyone
                    setOnLongClickListener { msgOptions(m); true }
                } else setTextIsSelectable(true)
            })
        }
        // WhatsApp ticks: 🕓 sending, ✓ sent, ✓✓ delivered, blue ✓✓ read, ⚠ not sent
        val t = if (out && !deleted) m.optString("tick") else ""
        val time = m.optString("time_ist").substringAfter(", ")
        val tickTxt = when (t) {
            "READ" -> "  ✓✓"; "DELIVERED" -> "  ✓✓"; "SENT" -> "  ✓"; "PENDING" -> "  🕓"; "FAILED" -> "  ⚠ Not sent"; else -> ""
        }
        val meta = android.text.SpannableString(time + tickTxt)
        if (tickTxt.isNotEmpty()) {
            val col = when (t) { "READ" -> Color.parseColor("#53BDEB"); "FAILED" -> Color.parseColor("#FF8A80"); else -> Color.parseColor("#AEB5CC") }
            meta.setSpan(android.text.style.ForegroundColorSpan(col), time.length, meta.length, 0)
            meta.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), time.length, meta.length, 0)
        }
        val why = if (t == "FAILED") m.optString("fail_reason") else ""
        if (why.isNotEmpty() && why != "null") b.addView(txt(why, 11f, Color.parseColor("#FFB4AB"), MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
        b.addView(txt("", 10f, if (out) Color.parseColor("#AEB5CC") else C.HINT, MEDIUM).apply {
            text = meta
            gravity = Gravity.END
            setPadding(0, dp(5), 0, 0)
        }, lpMW(ctx = this))
        if (m.optBoolean("can_delete")) {
            b.setOnLongClickListener { msgOptions(m); true }
        }
        wrap.addView(b)
        return wrap
    }

    private fun msgOptions(m: JSONObject) {
        AlertDialog.Builder(this)
            .setItems(arrayOf("Copy text", "Delete for everyone")) { _, w ->
                if (w == 0) {
                    (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                        .setPrimaryClip(android.content.ClipData.newPlainText("message", m.optString("message_text")))
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                } else confirmDelete(m.optInt("id"))
            }.show()
    }

    /** Delete for everyone: removed from the CRM for all staff (WhatsApp does not let any business app remove it from the client's phone). */
    private fun confirmDelete(msgId: Int) {
        AlertDialog.Builder(this)
            .setTitle("Delete for everyone?")
            .setMessage("This message will be removed from the CRM for every employee.\n\nNote: WhatsApp does not allow any business app to remove a message from the client's phone.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "wa_delete").put("message_id", msgId))
                    Toast.makeText(this@WhatsAppChatActivity, res.optString("message", "Done"), Toast.LENGTH_SHORT).show()
                    lastMsgCount = -1
                    loadChat()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun pickKit() {
        if (kits.length() == 0) {
            Toast.makeText(this, "No project details saved yet", Toast.LENGTH_SHORT).show()
            return
        }
        val names = Array(kits.length()) { i ->
            val k = kits.getJSONObject(i)
            k.optString("project_name") + (if (k.optString("locality").isNotEmpty()) " – " + k.optString("locality") else "")
        }
        AlertDialog.Builder(this).setTitle("Send project details")
            .setItems(names) { _, which ->
                sendMessage(JSONObject().put("send_mode", "project_kit").put("kit_id", kits.getJSONObject(which).optInt("id")))
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun sendMessage(extra: JSONObject) {
        val id = leadId
        lifecycleScope.launch {
            val body = JSONObject().put("wa_action", "send_masked_wa_message").put("lead_id", id)
            extra.keys().forEach { k -> body.put(k, extra.get(k)) }
            val res = ApiClient.postJson(ApiClient.WA_API_URL, body)
            if (res.optString("status") != "success") {
                Toast.makeText(this@WhatsAppChatActivity, res.optString("message", "Message not sent"), Toast.LENGTH_LONG).show()
            }
            lastMsgCount = -1
            loadChat()
        }
    }
}
