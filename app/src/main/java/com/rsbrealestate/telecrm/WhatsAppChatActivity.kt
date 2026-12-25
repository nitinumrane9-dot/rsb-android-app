package com.rsbrealestate.telecrm

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import java.io.File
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

    // [v10.22] attachments like normal WhatsApp: photo, camera, video, document, audio, voice note, location (no WhatsApp calling)
    private var pickKind = "image"
    private var shotUri: Uri? = null
    private var recorder: android.media.MediaRecorder? = null
    private var recFile: File? = null
    private var recStart = 0L
    private var player: android.media.MediaPlayer? = null
    private var playingUrl = ""
    private var sendingBar: TextView? = null
    // [v10.25] reply, input box, photo queue
    private var replyTo = 0
    private var replyBar: LinearLayout? = null
    private var inputEt: EditText? = null
    private val photoQueue = ArrayList<Uri>()
    private val pickPhotos = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { list ->
        if (!list.isNullOrEmpty()) { photoQueue.clear(); photoQueue.addAll(list.take(10)); nextPhoto() }
    }

    private val pickFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) sendUri(pickKind, uri)
    }
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = shotUri
        if (ok && u != null) { photoQueue.clear(); photoQueue.add(u); nextPhoto() }
    }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openCamera() else waToast("Allow camera to take a photo")
    }
    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) recordVoice() else waToast("Allow microphone to record a voice message")
    }
    private val locPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) sendLocation() else waToast("Allow location to share it")
    }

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

    override fun onDestroy() {
        stopAudio()
        recorder?.let { r -> try { r.stop() } catch (e: Exception) { }; try { r.release() } catch (e: Exception) { } }
        recorder = null
        recFile?.delete()
        super.onDestroy()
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

        // [v10.22] "Sending photo..." line above the input bar
        val sb = txt("", 12f, C.GREEN, BOLD, 1).apply {
            setPadding(dp(16), dp(8), dp(16), dp(8)); setBackgroundColor(C.GREEN_BG); visibility = View.GONE
        }
        sendingBar = sb
        content.addView(sb, lpMW(ctx = this))

        // [v10.25] "Replying to…" bar
        val rb = hbox().apply { setPadding(dp(16), dp(8), dp(10), dp(8)); setBackgroundColor(Color.WHITE); visibility = View.GONE }
        replyBar = rb
        content.addView(rb, lpMW(ctx = this))
        replyTo = 0

        // Input bar
        val bar = hbox().apply { setPadding(dp(12), dp(8), dp(12), dp(14)) }
        bar.addView(circleBtn(R.drawable.ic_add, Color.WHITE, C.NAVY, 46, 22, "Attach photo, document, audio, location").apply {
            setOnClickListener { attachMenu() }
        })
        val et = EditText(this).apply {
            hint = "Type a message"
            setHintTextColor(C.HINT); setTextColor(C.TEXT); textSize = 15f
            background = roundBg(Color.WHITE, 24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        inputEt = et
        bar.addView(et, lpWeight(this, 1f, 0).apply { marginStart = dp(8); marginEnd = dp(8) })
        val send = circleBtn(R.drawable.ic_send, C.WA, Color.WHITE, 48, 22, "Send")
        send.setOnClickListener {
            val msg = et.text.toString().trim()
            if (msg.isNotEmpty()) {
                et.setText("")
                val j = JSONObject().put("send_mode", "text").put("message_text", msg)
                if (replyTo > 0) j.put("reply_to", replyTo)
                sendMessage(j) { ok -> if (ok) { cancelReply() } else { if (et.text.isEmpty()) et.setText(msg) } } // number blocked -> text comes back to fix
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
            for (i in 0 until msgs.length()) { val q = msgs.getJSONObject(i); sig.append(q.optInt("id")).append(q.optString("tick")).append(q.optBoolean("is_deleted")).append(q.optString("react_client")).append(q.optString("react_emp")).append(',') }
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
            // [v10.25] quoted message this one replies to
            val rq = m.optString("reply_text")
            if (m.optInt("reply_to") > 0 && rq.isNotEmpty() && rq != "null") {
                val q = vbox().apply {
                    background = roundBg(if (out) Color.parseColor("#2C3866") else Color.parseColor("#F1F3F8"), 10)
                    setPadding(dp(10), dp(6), dp(10), dp(6))
                }
                q.addView(txt(if (m.optBoolean("reply_out")) "You" else "Client", 11f, if (m.optBoolean("reply_out")) C.WA else Color.parseColor("#7C8CFF"), BOLD, 1))
                q.addView(txt(rq, 12f, if (out) Color.parseColor("#C9CEDD") else C.MUTED, REGULAR, 2))
                b.addView(q, lpMW(ctx = this).apply { bottomMargin = dp(6) })
            }
            val mu = m.optString("media_url")
            if (mu.startsWith("https://")) b.addView(mediaView(m, mu, out))
            b.addView(txt(m.optString("message_text"), 14f, if (out) Color.WHITE else C.TEXT, REGULAR).apply {
                setLineSpacing(0f, 1.12f)
                // long press -> Reply / React / Copy / Delete
                setOnLongClickListener { msgOptions(m); true }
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
        if (!deleted) b.setOnLongClickListener { msgOptions(m); true }
        // [v10.25] reactions under the bubble, like WhatsApp
        val rc = m.optString("react_client").let { if (it == "null") "" else it }
        val re = m.optString("react_emp").let { if (it == "null") "" else it }
        if (!deleted && (rc.isNotEmpty() || re.isNotEmpty())) {
            val col = vbox().apply { gravity = if (out) Gravity.END else Gravity.START }
            col.addView(b)
            col.addView(txt(rc + re, 14f, C.TEXT, REGULAR, 1).apply {
                background = roundBg(Color.WHITE, 99); setPadding(dp(8), dp(2), dp(8), dp(2)); elevation = dp(2).toFloat()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = -dp(6)
                if (out) { marginEnd = dp(10) } else { marginStart = dp(10) }
            })
            wrap.addView(col)
            return wrap
        }
        wrap.addView(b)
        return wrap
    }

    private fun msgOptions(m: JSONObject) {
        if (m.optBoolean("is_deleted")) return
        val opts = ArrayList<String>(); val acts = ArrayList<() -> Unit>()
        opts.add("↩  Reply"); acts.add { startReply(m) }
        if (m.optInt("can_react") == 1 || m.optBoolean("can_react")) { opts.add("☺  React"); acts.add { reactPicker(m) } }
        if (m.optString("message_text").isNotEmpty()) {
            opts.add("⧉  Copy text"); acts.add {
                (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("message", m.optString("message_text")))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            }
        }
        if (m.optBoolean("can_delete")) { opts.add("🗑  Delete for everyone"); acts.add { confirmDelete(m.optInt("id")) } }
        AlertDialog.Builder(this).setItems(opts.toTypedArray()) { _, w -> acts[w]() }.show()
    }

    // ---------------- [v10.25] Reply & reactions ----------------

    private fun startReply(m: JSONObject) {
        val rb = replyBar ?: return
        replyTo = m.optInt("id")
        rb.removeAllViews()
        val col = vbox().apply { background = roundBg(Color.parseColor("#F1F3F8"), 10); setPadding(dp(10), dp(6), dp(10), dp(6)) }
        val out = m.optString("direction") == "OUTBOUND"
        col.addView(txt(if (out) "Replying to your message" else "Replying to client", 11f, C.WA, BOLD, 1))
        col.addView(txt(m.optString("message_text").ifEmpty { m.optString("media_filename").ifEmpty { "Attachment" } }, 12f, C.MUTED, REGULAR, 1))
        rb.addView(col, lpWeight(this, 1f, 0))
        rb.addView(txt("✕", 18f, C.MUTED, BOLD, 1).apply { setPadding(dp(14), dp(6), dp(8), dp(6)); setOnClickListener { cancelReply() } })
        rb.visibility = View.VISIBLE
        inputEt?.requestFocus()
    }

    private fun cancelReply() {
        replyTo = 0
        replyBar?.apply { removeAllViews(); visibility = View.GONE }
    }

    private fun reactPicker(m: JSONObject) {
        val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "👏", "🎉", "🏠", "✅")
        val grid = GridLayout(this).apply { columnCount = 5; setPadding(dp(12), dp(14), dp(12), dp(6)) }
        var dlg: AlertDialog? = null
        val send: (String) -> Unit = { e ->
            dlg?.dismiss()
            lifecycleScope.launch {
                val res = ApiClient.postJson(ApiClient.WA_API_URL, JSONObject().put("wa_action", "react_wa_message").put("message_id", m.optInt("id")).put("emoji", e))
                if (res.optString("status") != "success") waToast(res.optString("message", "Reaction not sent"))
                lastMsgCount = -1
                loadChat()
            }
        }
        for (e in emojis) {
            grid.addView(txt(e, 28f, C.TEXT, REGULAR, 1).apply {
                gravity = Gravity.CENTER; setPadding(dp(10), dp(8), dp(10), dp(8)); setOnClickListener { send(e) }
            })
        }
        val b = AlertDialog.Builder(this).setTitle("React").setView(grid).setNegativeButton("Cancel", null)
        val mine = m.optString("react_emp")
        if (mine.isNotEmpty() && mine != "null") b.setNeutralButton("Remove my reaction") { _, _ -> send("") }
        dlg = b.show()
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

    // ---------------- [v10.22] Attachments ----------------

    private fun waToast(s: String) { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun attachMenu() {
        if (leadId <= 0) return
        val items = arrayOf("🖼️  Photos from gallery (up to 10)", "📷  Camera", "🎬  Video", "📄  Document (PDF, Word, Excel)",
            "🎵  Audio file", "🎤  Record voice message", "📍  My current location", "👤  Company contact card",
            "📊  Question with answer buttons", "⚡  Quick replies (saved messages)", "🏢  Project details (brochure link)")
        AlertDialog.Builder(this).setTitle("Send")
            .setItems(items) { _, w ->
                when (w) {
                    0 -> pickPhotos.launch("image/*")
                    1 -> if (granted(Manifest.permission.CAMERA)) openCamera() else camPerm.launch(Manifest.permission.CAMERA)
                    2 -> { pickKind = "video"; pickFile.launch("video/*") }
                    3 -> { pickKind = "document"; pickFile.launch("*/*") }
                    4 -> { pickKind = "audio"; pickFile.launch("audio/*") }
                    5 -> if (granted(Manifest.permission.RECORD_AUDIO)) recordVoice() else micPerm.launch(Manifest.permission.RECORD_AUDIO)
                    6 -> if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) sendLocation() else locPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    7 -> sendContactCard()
                    8 -> askQuestion()
                    9 -> quickReplies()
                    else -> pickKit()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun showSending(t: String) { sendingBar?.apply { text = t; visibility = View.VISIBLE } }
    private fun hideSending() { sendingBar?.visibility = View.GONE }

    private fun openCamera() {
        try {
            val dir = File(cacheDir, "checkin").apply { mkdirs() }
            val f = File(dir, "wa_" + System.currentTimeMillis() + ".jpg")
            val u = FileProvider.getUriForFile(this, "$packageName.files", f)
            shotUri = u
            takePhoto.launch(u)
        } catch (e: Exception) { waToast("Camera could not open") }
    }

    private fun fileName(uri: Uri): String {
        var n = ""
        try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) n = c.getString(0) ?: ""
            }
        } catch (e: Exception) { }
        if (n.isEmpty()) n = (uri.lastPathSegment ?: "").substringAfterLast('/')
        if (!n.contains('.')) {
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(contentResolver.getType(uri) ?: "") ?: ""
            if (ext.isNotEmpty()) n = (if (n.isEmpty()) "file" else n) + "." + ext
        }
        return n
    }

    private fun fileSize(uri: Uri): Long {
        var sz = -1L
        try {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) sz = c.getLong(0)
            }
        } catch (e: Exception) { }
        return sz
    }

    // [v10.25] upright photo, max 1600 px (for the editor)
    private fun uprightBitmap(uri: Uri): android.graphics.Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var smp = 1
        while (o.outWidth / (smp * 2) >= 1600 || o.outHeight / (smp * 2) >= 1600) smp *= 2
        var bmp = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = smp })
        } ?: return null
        val rot = try {
            contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) { 0f }
        if (rot != 0f) {
            val mx = android.graphics.Matrix().apply { postRotate(rot) }
            bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, mx, true)
        }
        return bmp
    }

    private fun nextPhoto() {
        if (photoQueue.isEmpty()) return
        val u = photoQueue.removeAt(0)
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { try { uprightBitmap(u) } catch (e: Throwable) { null } }
            if (bmp == null) { waToast("This photo could not be read"); nextPhoto(); return@launch }
            editPhoto(bmp, fileName(u), photoQueue.size)
        }
    }

    private fun editPhoto(src: android.graphics.Bitmap, name: String, left: Int) {
        val dlg = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val ev = RsbPhotoEditView(this, src)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        fun tool(t: String) = txt(t, 13f, Color.WHITE, BOLD, 1).apply {
            gravity = Gravity.CENTER; background = roundBg(Color.parseColor("#2A2A2A"), 12); setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(10), dp(8), dp(6)) }
        val close = tool("✕"); val undo = tool("↶"); val rot = tool("⟳ Rotate"); val crop = tool("✂ Crop"); val draw = tool("✏ Draw"); val text = tool("T Text")
        val modeBtns = mapOf("crop" to crop, "draw" to draw, "text" to text)
        fun setMode(m: String) {
            ev.mode = if (ev.mode == m) "" else m
            if (ev.mode != "crop") ev.cancelCrop()
            modeBtns.forEach { (k, v) -> v.background = roundBg(if (k == ev.mode) C.WA else Color.parseColor("#2A2A2A"), 12) }
        }
        for (v in listOf(close, undo, rot, crop, draw, text)) tools.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) })
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tools) }
        col.addView(hs)
        // colours for draw / text
        val colors = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), 0, dp(10), dp(6)) }
        for (c in listOf("#FF1744", "#FFFFFF", "#000000", "#FFD600", "#00E676", "#2979FF", "#FF9100")) {
            colors.addView(View(this).apply {
                background = roundBg(Color.parseColor(c), 99); setOnClickListener { ev.color = Color.parseColor(c) }
            }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(10) })
        }
        col.addView(colors)
        col.addView(ev, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val cropBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE; setPadding(0, dp(6), 0, dp(6)) }
        val cropOk = tool("✓ Apply crop").apply { background = roundBg(C.WA, 12) }; val cropNo = tool("Cancel")
        cropBar.addView(cropOk); cropBar.addView(spacer(12, 1)); cropBar.addView(cropNo)
        col.addView(cropBar)
        ev.onCropChange = { on -> cropBar.visibility = if (on) View.VISIBLE else View.GONE }
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(6), dp(10), dp(14)) }
        val cap = EditText(this).apply {
            hint = "Add a caption…"; setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); textSize = 15f
            background = roundBg(Color.parseColor("#2A2A2A"), 24); setPadding(dp(16), dp(12), dp(16), dp(12)); maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        bottom.addView(cap, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        val send = circleBtn(R.drawable.ic_send, C.WA, Color.WHITE, 50, 22, "Send photo")
        bottom.addView(send)
        col.addView(bottom)
        if (left > 0) col.addView(txt("$left more photo(s) after this", 11f, Color.LTGRAY, MEDIUM, 1).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(8)) }, lpMW(ctx = this))

        close.setOnClickListener { dlg.dismiss(); nextPhoto() }
        undo.setOnClickListener { ev.undoLast() }
        rot.setOnClickListener { ev.rotate() }
        crop.setOnClickListener { setMode("crop") }
        draw.setOnClickListener { setMode("draw") }
        text.setOnClickListener { setMode("text") }
        cropOk.setOnClickListener { ev.applyCrop() }
        cropNo.setOnClickListener { ev.cancelCrop() }
        ev.onTextTap = { x, y ->
            val et = EditText(this).apply { hint = "Text on the photo"; setPadding(dp(20), dp(14), dp(20), dp(14)) }
            AlertDialog.Builder(this).setTitle("Add text").setView(et)
                .setPositiveButton("Add") { _, _ -> val t = et.text.toString().trim(); if (t.isNotEmpty()) ev.addText(t, x, y) }
                .setNegativeButton("Cancel", null).show()
        }
        send.setOnClickListener {
            val caption = cap.text.toString().trim()
            val out = java.io.ByteArrayOutputStream()
            ev.bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
            val bytes = out.toByteArray()
            dlg.dismiss()
            val nm = name.substringBeforeLast('.').ifEmpty { "photo" } + ".jpg"
            sendStream("image", nm, bytes.size.toLong(), { java.io.ByteArrayInputStream(bytes) }, caption) { nextPhoto() }
        }
        dlg.setOnCancelListener { photoQueue.clear() }
        dlg.setContentView(col)
        dlg.show()
    }

    // ---------------- [v10.25] Contact card, question buttons, quick replies ----------------

    private fun postWa(body: JSONObject, busy: String) {
        val id = leadId
        if (id <= 0) return
        body.put("lead_id", id)
        if (replyTo > 0) body.put("reply_to", replyTo)
        showSending(busy)
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.WA_API_URL, body)
            hideSending()
            if (res.optString("status") == "success") cancelReply() else waToast(res.optString("message", "Not sent"))
            lastMsgCount = -1
            loadChat()
        }
    }

    private fun sendContactCard() {
        AlertDialog.Builder(this).setTitle("Send company contact?")
            .setMessage("The client gets the company WhatsApp contact card. Your personal number is never shared.")
            .setPositiveButton("Send") { _, _ -> postWa(JSONObject().put("wa_action", "send_wa_media").put("kind", "contact"), "Sending contact…") }
            .setNegativeButton("Cancel", null).show()
    }

    private fun askQuestion() {
        val box = vbox().apply { setPadding(dp(20), dp(10), dp(20), dp(4)) }
        fun field(h: String, max: Int) = EditText(this).apply {
            hint = h; filters = arrayOf(android.text.InputFilter.LengthFilter(max))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val q = field("Question, e.g. When can you visit the site?", 900)
        val a1 = field("Answer 1, e.g. Saturday", 20); val a2 = field("Answer 2, e.g. Sunday", 20); val a3 = field("Answer 3 (optional)", 20)
        for (v in listOf(q, a1, a2, a3)) box.addView(v)
        box.addView(txt("The client taps one answer. Up to 3 short answers (20 letters each).", 11f, C.MUTED, MEDIUM).apply { setPadding(0, dp(6), 0, 0) })
        AlertDialog.Builder(this).setTitle("Ask a question").setView(box)
            .setPositiveButton("Send") { _, _ ->
                val opts = JSONArray()
                listOf(a1, a2, a3).map { it.text.toString().trim() }.filter { it.isNotEmpty() }.forEach { opts.put(it) }
                if (q.text.toString().trim().isEmpty() || opts.length() < 2) { waToast("Write the question and at least 2 answers"); return@setPositiveButton }
                postWa(JSONObject().put("wa_action", "send_wa_media").put("kind", "buttons").put("question", q.text.toString().trim()).put("options", opts), "Sending question…")
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun quickReplies(action: JSONObject? = null) {
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.WA_API_URL, action ?: JSONObject().put("wa_action", "quick_replies"))
            if (res.optString("status") != "success") { waToast(res.optString("message", "Could not load quick replies")); return@launch }
            val list = res.optJSONArray("quick_replies") ?: JSONArray()
            val names = Array(list.length()) { i -> val q = list.getJSONObject(i); q.optString("title") + (if (q.optBoolean("company")) "  (company)" else "") + "\n" + q.optString("body").take(80) }
            val b = AlertDialog.Builder(this@WhatsAppChatActivity).setTitle("⚡ Quick replies")
            if (list.length() == 0) b.setMessage("No saved replies yet. Tap New to save one.")
            else b.setItems(names) { _, w -> inputEt?.apply { setText(list.getJSONObject(w).optString("body")); setSelection(text.length); requestFocus() } }
            b.setPositiveButton("➕ New") { _, _ -> newQuickReply() }
            val mine = (0 until list.length()).map { list.getJSONObject(it) }.filter { it.optBoolean("mine") }
            if (mine.isNotEmpty()) b.setNeutralButton("Delete…") { _, _ ->
                AlertDialog.Builder(this@WhatsAppChatActivity).setTitle("Delete which one?")
                    .setItems(mine.map { it.optString("title") }.toTypedArray()) { _, w ->
                        quickReplies(JSONObject().put("wa_action", "quick_reply_delete").put("id", mine[w].optInt("id")))
                    }.setNegativeButton("Cancel", null).show()
            }
            b.setNegativeButton("Close", null).show()
        }
    }

    private fun newQuickReply() {
        val box = vbox().apply { setPadding(dp(20), dp(10), dp(20), dp(4)) }
        val t = EditText(this).apply { hint = "Short name, e.g. Site visit timing"; filters = arrayOf(android.text.InputFilter.LengthFilter(60)) }
        val m = EditText(this).apply { hint = "Message"; minLines = 2; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        box.addView(t); box.addView(m)
        AlertDialog.Builder(this).setTitle("New quick reply").setView(box)
            .setPositiveButton("Save") { _, _ ->
                quickReplies(JSONObject().put("wa_action", "quick_reply_save").put("title", t.text.toString()).put("body", m.text.toString()))
            }
            .setNegativeButton("Cancel", null).show()
    }

    // photos go smaller (max 1600 px, upright) so they upload fast and stay under WhatsApp's 5 MB
    private fun jpegBytes(uri: Uri): ByteArray? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var smp = 1
        while (o.outWidth / (smp * 2) >= 1600 || o.outHeight / (smp * 2) >= 1600) smp *= 2
        var bmp = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = smp })
        } ?: return null
        val rot = try {
            contentResolver.openInputStream(uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) { 0f }
        if (rot != 0f) {
            val mx = android.graphics.Matrix().apply { postRotate(rot) }
            bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, mx, true)
        }
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
        return out.toByteArray()
    }

    private fun askCaption(done: (String) -> Unit) {
        val et = EditText(this).apply {
            hint = "Caption (optional)"; setPadding(dp(20), dp(14), dp(20), dp(14))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        AlertDialog.Builder(this).setTitle("Add a caption").setView(et)
            .setPositiveButton("Send") { _, _ -> done(et.text.toString().trim()) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun sendUri(kind: String, uri: Uri) {
        if (leadId <= 0) return
        val name = fileName(uri)
        if (kind == "image") {
            askCaption { cap ->
                lifecycleScope.launch {
                    showSending("Preparing photo…")
                    val bytes = withContext(Dispatchers.IO) { try { jpegBytes(uri) } catch (e: Throwable) { null } }
                    if (bytes == null) { hideSending(); waToast("This photo could not be read"); return@launch }
                    val nm = name.substringBeforeLast('.').ifEmpty { "photo" } + ".jpg"
                    sendStream("image", nm, bytes.size.toLong(), { java.io.ByteArrayInputStream(bytes) }, cap)
                }
            }
            return
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        val okExt = when (kind) {
            "document" -> listOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv")
            "audio" -> listOf("mp3", "m4a", "aac", "amr", "ogg", "opus")
            else -> listOf("mp4", "3gp")
        }
        if (ext !in okExt) { waToast("This file type cannot be sent on WhatsApp. Allowed: " + okExt.joinToString(", ")); return }
        val size = fileSize(uri)
        val go: (String) -> Unit = { cap -> sendStream(kind, name, size, { contentResolver.openInputStream(uri) }, cap) }
        if (kind == "audio") go("") else askCaption(go)
    }

    private fun sendStream(kind: String, name: String, size: Long, open: () -> java.io.InputStream?, caption: String,
                           voice: Boolean = false, after: (() -> Unit)? = null) {
        val id = leadId
        if (id <= 0) { after?.invoke(); return }
        val maxMb = 100 // [v10.24] no small limit: bigger than WhatsApp allows -> the client gets a download link
        if (size > maxMb * 1048576L) { waToast("File is too big. Up to $maxMb MB can be sent."); after?.invoke(); return }
        showSending(when (kind) { "image" -> "Sending photo…"; "video" -> "Sending video…"; "audio" -> if (voice) "Sending voice message…" else "Sending audio…"; else -> "Sending document…" })
        lifecycleScope.launch {
            val f = JSONObject().put("wa_action", "send_wa_media").put("lead_id", id).put("kind", kind)
                .put("caption", caption).put("file_name", name)
            if (voice) f.put("voice", 1)
            if (replyTo > 0) f.put("reply_to", replyTo)
            // [v10.23] the server (IIS) needs the full size up front: unknown size -> copy to a temp file first
            var tmp: File? = null
            var len = size
            var src = open
            if (len <= 0) {
                tmp = withContext(Dispatchers.IO) {
                    try {
                        val t = File(cacheDir, "wa_up_" + System.currentTimeMillis())
                        open()?.use { i -> t.outputStream().use { o -> i.copyTo(o) } }
                        t
                    } catch (e: Exception) { null }
                }
                len = tmp?.length() ?: 0L
                val tf = tmp
                src = { tf?.inputStream() }
            }
            if (len <= 0L || len > maxMb * 1048576L) {
                tmp?.delete(); hideSending(); after?.invoke()
                waToast(if (len <= 0L) "The file could not be read" else "File is too big. Up to $maxMb MB can be sent.")
                return@launch
            }
            val res = postMedia(f, len, src)
            tmp?.delete()
            hideSending()
            after?.invoke()
            if (res.optString("status") != "success") waToast(res.optString("message", "Not sent")) else cancelReply()
            lastMsgCount = -1
            loadChat()
        }
    }

    // The file is streamed as base64 inside the JSON (no copy of a big file in memory). Signed sign-in token as usual.
    private suspend fun postMedia(fields: JSONObject, size: Long, open: () -> java.io.InputStream?): JSONObject = withContext(Dispatchers.IO) {
        try {
            val tk = session.getToken()
            if (tk.isNotEmpty()) fields.put("app_token", tk)
            val head = fields.toString()
            val pre = (head.substring(0, head.length - 1) + ",\"file_b64\":\"").toByteArray(Charsets.UTF_8)
            val post = "\"}".toByteArray(Charsets.UTF_8)
            val total = pre.size.toLong() + ((size + 2) / 3) * 4 + post.size
            val conn = (java.net.URL(ApiClient.WA_API_URL).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 20000
                readTimeout = 150000
                setFixedLengthStreamingMode(total)
            }
            val ins = open() ?: return@withContext JSONObject().put("status", "error").put("message", "The file could not be read")
            conn.outputStream.use { os ->
                os.write(pre)
                ins.use { i ->
                    val b64 = android.util.Base64OutputStream(KeepOpen(os), android.util.Base64.NO_WRAP)
                    i.copyTo(b64, 32 * 1024)
                    b64.close()
                }
                os.write(post)
            }
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            conn.disconnect()
            try { JSONObject(text.trim().ifEmpty { "{}" }) } catch (e: Exception) {
                JSONObject().put("status", "error").put("message", "The file is too big for the server. Try a smaller file.")
            }
        } catch (e: Exception) {
            JSONObject().put("status", "error").put("message", "Upload failed. Please check the internet and try again.")
        }
    }

    private class KeepOpen(val o: java.io.OutputStream) : java.io.OutputStream() {
        override fun write(b: Int) = o.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = o.write(b, off, len)
        override fun flush() = o.flush()
        override fun close() { o.flush() }
    }

    private fun recordVoice() {
        if (recorder != null) return
        val f = File(cacheDir, "wa_voice_" + System.currentTimeMillis() + ".m4a")
        val r = if (android.os.Build.VERSION.SDK_INT >= 31) android.media.MediaRecorder(this)
                else @Suppress("DEPRECATION") android.media.MediaRecorder()
        try {
            r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            try { r.release() } catch (x: Exception) { }
            waToast("Microphone is busy. Please try again.")
            return
        }
        stopAudio()
        recorder = r
        recFile = f
        recStart = System.currentTimeMillis()
        val tv = txt("🔴  Recording 0:00", 17f, C.TEXT, BOLD).apply { setPadding(dp(24), dp(22), dp(24), dp(6)) }
        var tick: Job? = null
        val dlg = AlertDialog.Builder(this).setTitle("Voice message").setView(tv).setCancelable(false)
            .setPositiveButton("Send") { _, _ -> tick?.cancel(); stopVoice(true) }
            .setNegativeButton("Cancel") { _, _ -> tick?.cancel(); stopVoice(false) }
            .show()
        tick = lifecycleScope.launch {
            while (isActive) {
                val sec = ((System.currentTimeMillis() - recStart) / 1000).toInt()
                tv.text = String.format("🔴  Recording %d:%02d", sec / 60, sec % 60)
                if (sec >= 300) { dlg.dismiss(); stopVoice(true); break }
                delay(500)
            }
        }
    }

    private fun stopVoice(send: Boolean) {
        val r = recorder ?: return
        recorder = null
        val ms = System.currentTimeMillis() - recStart
        val ok = try { r.stop(); true } catch (e: Exception) { false }
        try { r.release() } catch (e: Exception) { }
        val f = recFile ?: return
        recFile = null
        if (!send || !ok || ms < 1000) {
            f.delete()
            if (send) waToast("Voice message is too short")
            return
        }
        sendStream("audio", "voice_" + System.currentTimeMillis() + ".m4a", f.length(), { f.inputStream() }, "", voice = true) { f.delete() }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun sendLocation() {
        val id = leadId
        if (id <= 0) return
        showSending("Finding your location…")
        lifecycleScope.launch {
            val fused = LocationServices.getFusedLocationProviderClient(this@WhatsAppChatActivity)
            val cts = CancellationTokenSource()
            var l = try {
                withTimeoutOrNull(20000) { fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await() }
            } catch (e: Exception) { null }
            if (l == null) {
                cts.cancel()
                l = try { fused.lastLocation.await() } catch (e: Exception) { null }
            }
            hideSending()
            val loc = l
            if (loc == null) { waToast("Location not found. Turn on GPS and try again."); return@launch }
            val et = EditText(this@WhatsAppChatActivity).apply {
                hint = "Place name (optional), e.g. Site office"; setPadding(dp(20), dp(14), dp(20), dp(14))
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            }
            AlertDialog.Builder(this@WhatsAppChatActivity).setTitle("Send your current location?")
                .setMessage("Accuracy about " + loc.accuracy.toInt() + " m")
                .setView(et)
                .setPositiveButton("Send") { _, _ ->
                    lifecycleScope.launch {
                        showSending("Sending location…")
                        val res = ApiClient.postJson(ApiClient.WA_API_URL, JSONObject().put("wa_action", "send_wa_media").put("lead_id", id)
                            .put("kind", "location").put("lat", loc.latitude).put("lng", loc.longitude).put("loc_name", et.text.toString().trim()))
                        hideSending()
                        if (res.optString("status") != "success") waToast(res.optString("message", "Not sent"))
                        lastMsgCount = -1
                        loadChat()
                    }
                }
                .setNegativeButton("Cancel", null).show()
        }
    }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { waToast("No app found to open this") }
    }

    private fun mediaView(m: JSONObject, url: String, out: Boolean): View {
        val type = m.optString("msg_type")
        val fg = if (out) Color.WHITE else C.TEXT
        val chipBg = if (out) Color.parseColor("#2C3866") else Color.parseColor("#F1F3F8")
        val isImg = type == "image" || type == "sticker" ||
            (type != "document" && Regex("\\.(jpe?g|png|webp|gif)(&|$)", RegexOption.IGNORE_CASE).containsMatchIn(url))
        if (isImg) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = roundBg(chipBg, 14)
                clipToOutline = true
                setOnClickListener { openUrl(url) }
            }
            iv.layoutParams = LinearLayout.LayoutParams(dp(220), dp(200)).apply { bottomMargin = dp(6) }
            Photos.load(lifecycleScope, url, iv)
            return iv
        }
        val isLoc = type == "location" || url.contains("maps.google.com/?q=")
        val isAudio = type == "audio" || Regex("\\.(ogg|opus|mp3|m4a|aac|amr)(&|$)", RegexOption.IGNORE_CASE).containsMatchIn(url)
        val isVideo = type == "video" || Regex("\\.(mp4|3gp)(&|$)", RegexOption.IGNORE_CASE).containsMatchIn(url)
        val label = when {
            isLoc -> "📍  Open location in Google Maps"
            isAudio -> if (playingUrl == url) "■  Stop" else "▶  Play audio"
            isVideo -> "🎬  Play video"
            else -> "📄  " + m.optString("media_filename").ifEmpty { "Document" } + "  •  Open"
        }
        val chip = txt(label, 13f, fg, BOLD, 2).apply {
            background = roundBg(chipBg, 14)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        chip.setOnClickListener { if (isAudio) playAudio(url, chip) else openUrl(url) }
        chip.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }
        return chip
    }

    private fun playAudio(url: String, btn: TextView) {
        if (playingUrl == url) { stopAudio(); btn.text = "▶  Play audio"; return }
        stopAudio()
        btn.text = "⏳  Loading…"
        val p = android.media.MediaPlayer()
        player = p
        playingUrl = url
        try {
            p.setAudioAttributes(android.media.AudioAttributes.Builder()
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA).build())
            p.setDataSource(url)
            p.setOnPreparedListener { it.start(); btn.text = "■  Stop" }
            p.setOnCompletionListener { stopAudio(); btn.text = "▶  Play audio" }
            p.setOnErrorListener { _, _, _ -> stopAudio(); btn.text = "▶  Play audio"; waToast("This audio cannot be played"); true }
            p.prepareAsync()
        } catch (e: Exception) { stopAudio(); btn.text = "▶  Play audio" }
    }

    private fun stopAudio() {
        try { player?.release() } catch (e: Exception) { }
        player = null
        playingUrl = ""
    }

    private fun sendMessage(extra: JSONObject, done: ((Boolean) -> Unit)? = null) {
        val id = leadId
        lifecycleScope.launch {
            val body = JSONObject().put("wa_action", "send_masked_wa_message").put("lead_id", id)
            extra.keys().forEach { k -> body.put(k, extra.get(k)) }
            val res = ApiClient.postJson(ApiClient.WA_API_URL, body)
            val st = res.optString("status")
            if (st != "success") {
                Toast.makeText(this@WhatsAppChatActivity, res.optString("message", "Message not sent"), Toast.LENGTH_LONG).show()
            }
            // "warning" = saved but WhatsApp refused (e.g. 24-hour window); only a block keeps the text in the box
            done?.invoke(res.optString("code") != "phone_blocked" && st != "error")
            lastMsgCount = -1
            loadChat()
        }
    }
}

/**
 * [v10.25] Photo editor before sending, like WhatsApp: crop, rotate, draw, text, undo.
 * Works on a copy of the photo in memory; nothing is saved on the phone.
 */
class RsbPhotoEditView(ctx: android.content.Context, start: android.graphics.Bitmap) : View(ctx) {
    var bmp: android.graphics.Bitmap = start.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
    var mode = ""            // "", "draw", "crop", "text"
    var color = Color.parseColor("#FF1744")
    var onTextTap: ((Float, Float) -> Unit)? = null
    var onCropChange: ((Boolean) -> Unit)? = null
    private val undo = ArrayList<android.graphics.Bitmap>()
    private val dst = android.graphics.RectF()
    private var crop: android.graphics.RectF? = null
    private var c0x = 0f; private var c0y = 0f
    private var lx = 0f; private var ly = 0f
    private val shade = android.graphics.Paint().apply { this.color = Color.argb(140, 0, 0, 0) }
    private val frame = android.graphics.Paint().apply { this.color = Color.WHITE; style = android.graphics.Paint.Style.STROKE; strokeWidth = 4f }

    private fun fit() {
        val s = minOf(width.toFloat() / bmp.width, height.toFloat() / bmp.height)
        val w = bmp.width * s; val h = bmp.height * s
        dst.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
    }
    private fun bx(x: Float) = ((x - dst.left) / dst.width() * bmp.width).coerceIn(0f, bmp.width.toFloat())
    private fun by(y: Float) = ((y - dst.top) / dst.height() * bmp.height).coerceIn(0f, bmp.height.toFloat())

    fun save() {
        undo.add(bmp.copy(android.graphics.Bitmap.Config.ARGB_8888, true))
        if (undo.size > 8) undo.removeAt(0).recycle()
    }
    fun undoLast() { if (undo.isNotEmpty()) { bmp = undo.removeAt(undo.size - 1); crop = null; onCropChange?.invoke(false); invalidate() } }
    fun rotate() {
        save()
        val mx = android.graphics.Matrix().apply { postRotate(90f) }
        bmp = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, mx, true).copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        crop = null; onCropChange?.invoke(false); invalidate()
    }
    fun applyCrop() {
        val r = crop ?: return
        val l = bx(r.left).toInt(); val t = by(r.top).toInt()
        val w = (bx(r.right) - bx(r.left)).toInt(); val h = (by(r.bottom) - by(r.top)).toInt()
        if (w > 20 && h > 20) {
            save()
            bmp = android.graphics.Bitmap.createBitmap(bmp, l, t, minOf(w, bmp.width - l), minOf(h, bmp.height - t)).copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        }
        cancelCrop()
    }
    fun cancelCrop() { crop = null; onCropChange?.invoke(false); invalidate() }
    fun addText(t: String, x: Float, y: Float) {
        save()
        val c = android.graphics.Canvas(bmp)
        val size = maxOf(28f, bmp.width / 16f)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = size; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = size / 7f; p.color = Color.argb(200, 0, 0, 0)
        val px = bx(x); val py = by(y)
        c.drawText(t, px, py, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = color
        c.drawText(t, px, py, p)
        invalidate()
    }

    override fun onDraw(c: android.graphics.Canvas) {
        fit()
        c.drawBitmap(bmp, null, dst, null)
        val r = crop
        if (r != null) {
            c.drawRect(0f, 0f, width.toFloat(), r.top, shade)
            c.drawRect(0f, r.bottom, width.toFloat(), height.toFloat(), shade)
            c.drawRect(0f, r.top, r.left, r.bottom, shade)
            c.drawRect(r.right, r.top, width.toFloat(), r.bottom, shade)
            c.drawRect(r, frame)
        }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val x = e.x.coerceIn(dst.left, dst.right); val y = e.y.coerceIn(dst.top, dst.bottom)
        when (mode) {
            "draw" -> when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { save(); lx = x; ly = y }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = this@RsbPhotoEditView.color; strokeWidth = maxOf(6f, bmp.width / 120f)
                        strokeCap = android.graphics.Paint.Cap.ROUND; style = android.graphics.Paint.Style.STROKE
                    }
                    android.graphics.Canvas(bmp).drawLine(bx(lx), by(ly), bx(x), by(y), p)
                    lx = x; ly = y; invalidate()
                }
            }
            "crop" -> when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { c0x = x; c0y = y; crop = null }
                android.view.MotionEvent.ACTION_MOVE, android.view.MotionEvent.ACTION_UP -> {
                    crop = android.graphics.RectF(minOf(c0x, x), minOf(c0y, y), maxOf(c0x, x), maxOf(c0y, y))
                    onCropChange?.invoke(true); invalidate()
                }
            }
            "text" -> if (e.actionMasked == android.view.MotionEvent.ACTION_UP) onTextTap?.invoke(x, y)
            else -> return false
        }
        return true
    }
}
