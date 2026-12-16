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

/** Office team chat: groups + one-to-one messages with colleagues. */
class TeamChatActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private var groupId = 0
    private var peerId = 0
    private var poll: Job? = null
    private var lastCount = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        content = vbox()
        root.addView(content)
        setContentView(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (groupId > 0 || peerId > 0) showHub() else finish() }
        })
        showHub()
    }

    override fun onPause() { super.onPause(); poll?.cancel() }
    override fun onResume() { super.onResume(); if (::content.isInitialized && (groupId > 0 || peerId > 0)) startPolling() }

    private fun showHub() {
        poll?.cancel()
        groupId = 0; peerId = 0
        root.removeAllViews(); content.removeAllViews(); root.addView(content)
        val right = if (session.isAdmin()) circleBtn(R.drawable.ic_add, C.NAVY, Color.WHITE, desc = "New group").apply { setOnClickListener { newGroup() } } else null
        content.addView(RsbNav.topBar(this, "Team chat", "Groups and colleagues", right))
        val sc = ScrollView(this).apply { isFillViewport = true }
        val list = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(110)) }
        sc.addView(list)
        content.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        RsbNav.attachFooter(this, root, "")

        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "team_hub"))
            if (res.optString("status") != "success") {
                list.addView(txt(res.optString("message", "Could not load. Check the internet."), 13f, C.MUTED, MEDIUM).apply { setPadding(dp(8), dp(30), dp(8), 0) })
                return@launch
            }
            val groups = res.optJSONArray("groups") ?: JSONArray()
            val cols = res.optJSONArray("colleagues") ?: JSONArray()
            list.addView(txt("Groups", 13f, C.MUTED, BOLD).apply { setPadding(dp(6), dp(6), 0, dp(8)) })
            val g = card(4, Color.WHITE, 24)
            for (i in 0 until groups.length()) {
                val o = groups.getJSONObject(i)
                if (i > 0) g.addView(divider())
                g.addView(row(o.optString("group_name"), "Group chat", true) { openChat(o.optInt("id"), 0, o.optString("group_name")) })
            }
            if (groups.length() == 0) g.addView(txt("No groups yet", 13f, C.MUTED, MEDIUM).apply { setPadding(dp(14), dp(14), dp(14), dp(14)) })
            list.addView(g, lpMW(0, 14, this@TeamChatActivity))

            list.addView(txt("Colleagues", 13f, C.MUTED, BOLD).apply { setPadding(dp(6), dp(6), 0, dp(8)) })
            val c = card(4, Color.WHITE, 24)
            var n = 0
            for (i in 0 until cols.length()) {
                val o = cols.getJSONObject(i)
                if (o.optInt("id") == session.getEmpId()) continue
                if (n++ > 0) c.addView(divider())
                c.addView(row(o.optString("emp_name"), o.optString("emp_role"), false) { openChat(0, o.optInt("id"), o.optString("emp_name")) })
            }
            list.addView(c)
        }
    }

    private fun divider() = View(this).apply { setBackgroundColor(C.LINE) }.also {
        it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { marginStart = dp(70); marginEnd = dp(14) }
    }

    private fun row(title: String, sub: String, isGroup: Boolean, onClick: () -> Unit): LinearLayout {
        val r = hbox().apply { setPadding(dp(12), dp(12), dp(12), dp(12)); isClickable = true; setOnClickListener { onClick() } }
        if (isGroup) r.addView(circleBtn(R.drawable.ic_group, C.NAVY, C.GOLD, 46, 22)) else r.addView(avatar(title, 46, 23))
        r.addView(vbox().apply {
            setPadding(dp(12), 0, 0, 0)
            addView(txt(title, 15f, C.TEXT, BOLD, 1))
            addView(txt(sub, 12f, C.MUTED, REGULAR, 1).apply { setPadding(0, dp(3), 0, 0) })
        }, lpWeight(this))
        r.addView(icon(R.drawable.ic_chevron, C.HINT, 18))
        return r
    }

    private fun newGroup() {
        val et = EditText(this).apply {
            hint = "Group name"; isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et) }
        AlertDialog.Builder(this).setTitle("New group").setView(box)
            .setPositiveButton("Create") { _, _ ->
                val n = et.text.toString().trim()
                if (n.isNotEmpty()) lifecycleScope.launch {
                    ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "create_team_group").put("group_name", n))
                    showHub()
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private lateinit var msgList: LinearLayout
    private lateinit var msgScroll: ScrollView

    private fun openChat(gid: Int, pid: Int, title: String) {
        groupId = gid; peerId = pid; lastCount = -1
        root.removeAllViews(); content.removeAllViews(); root.addView(content)
        content.addView(RsbNav.topBar(this, title, if (gid > 0) "Group" else "Direct message") { showHub() })
        msgScroll = ScrollView(this).apply { isFillViewport = true }
        msgList = vbox().apply { setPadding(dp(14), dp(6), dp(14), dp(12)) }
        msgScroll.addView(msgList)
        content.addView(msgScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val bar = hbox().apply { setPadding(dp(12), dp(8), dp(12), dp(14)) }
        val et = EditText(this).apply {
            hint = "Type a message"
            setHintTextColor(C.HINT); setTextColor(C.TEXT); textSize = 15f
            background = roundBg(Color.WHITE, 24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        bar.addView(et, lpWeight(this, 1f, 8))
        bar.addView(circleBtn(R.drawable.ic_send, C.NAVY, Color.WHITE, 48, 22, "Send").apply {
            setOnClickListener {
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) {
                    et.setText("")
                    lifecycleScope.launch {
                        ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "send_team_message")
                            .put("group_id", groupId).put("peer_id", peerId).put("message_text", t))
                        lastCount = -1
                        load()
                    }
                }
            }
        })
        content.addView(bar)
        load()
        startPolling()
    }

    private fun startPolling() {
        poll?.cancel()
        poll = lifecycleScope.launch { while (isActive) { delay(6000); load() } }
    }

    private fun load() {
        val g = groupId; val p = peerId
        if (g == 0 && p == 0) return
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "team_chat_messages").put("group_id", g).put("peer_id", p))
            if (g != groupId || p != peerId || res.optString("status") != "success") return@launch
            val arr = res.optJSONArray("messages") ?: JSONArray()
            if (arr.length() == lastCount) return@launch
            lastCount = arr.length()
            msgList.removeAllViews()
            if (arr.length() == 0) msgList.addView(txt("No messages yet.", 12f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(40), 0, 0) }, lpMW(ctx = this@TeamChatActivity))
            val me = session.getEmpId()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val mine = if (session.isAdmin()) m.optInt("sender_id") == 0 && m.optString("sender_name") == "Admin" else m.optInt("sender_id") == me
                val wrap = LinearLayout(this@TeamChatActivity).apply {
                    gravity = if (mine) Gravity.END else Gravity.START
                    setPadding(if (mine) dp(48) else 0, dp(3), if (mine) 0 else dp(48), dp(3))
                }
                val b = vbox().apply {
                    background = roundBg(if (mine) C.NAVY else Color.WHITE, 20)
                    setPadding(dp(14), dp(10), dp(14), dp(8))
                }
                if (!mine) b.addView(txt(m.optString("sender_name"), 11f, C.BLUE, BOLD, 1).apply { setPadding(0, 0, 0, dp(4)) })
                b.addView(txt(m.optString("message_text"), 14f, if (mine) Color.WHITE else C.TEXT, REGULAR).apply { setTextIsSelectable(true) })
                b.addView(txt(m.optString("time_ist"), 10f, if (mine) Color.parseColor("#AEB5CC") else C.HINT, MEDIUM).apply {
                    gravity = Gravity.END; setPadding(0, dp(5), 0, 0)
                }, lpMW(ctx = this@TeamChatActivity))
                wrap.addView(b)
                msgList.addView(wrap)
            }
            msgScroll.post { msgScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }
}
