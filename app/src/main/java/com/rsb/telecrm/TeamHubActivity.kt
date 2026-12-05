package com.rsb.telecrm

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

class TeamHubActivity : AppCompatActivity() {
    private var empId = 0
    private var empName = "Advisor"
    private var activeGroupId = 1
    private var activePeerId = 0
    private var activePeerPhone = ""
    private var groupsArr = JSONArray()
    private var peersArr = JSONArray()

    private lateinit var tvTitle: TextView
    private lateinit var tvSub: TextView
    private lateinit var btnCallColleague: Button
    private lateinit var layoutMessages: LinearLayout
    private lateinit var scrollMessages: ScrollView
    private lateinit var etMsg: EditText
    private val pollHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_team_hub)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"

        tvTitle = findViewById(R.id.tvTeamChatTitle)
        tvSub = findViewById(R.id.tvTeamChatSub)
        btnCallColleague = findViewById(R.id.btnCallColleagueNow)
        layoutMessages = findViewById(R.id.layoutTeamMessages)
        scrollMessages = findViewById(R.id.scrollTeamMessages)
        etMsg = findViewById(R.id.etTeamMessage)

        findViewById<View>(R.id.btnBackTeamHub).setOnClickListener { finish() }
        findViewById<View>(R.id.btnSelectGroupOrPeer).setOnClickListener { showGroupOrPeerPicker() }
        findViewById<View>(R.id.btnNewTeamGroup).setOnClickListener { showCreateGroupDialog() }
        btnCallColleague.setOnClickListener { callSelectedColleague() }

        findViewById<View>(R.id.btnSendTeamMsg).setOnClickListener {
            val txt = etMsg.text.toString().trim()
            if (txt.isEmpty()) return@setOnClickListener
            etMsg.setText("")
            thread {
                val body = JSONObject().apply {
                    put("action", "native_mobile_api")
                    put("sub", "send_team_message")
                    put("group_id", activeGroupId)
                    put("emp_id", empId)
                    put("emp_name", empName)
                    put("peer_id", activePeerId)
                    put("message_text", txt)
                }
                ApiClient.postJson(ApiClient.CRM_API, body)
                runOnUiThread { loadTeamMessages(true) }
            }
        }

        loadGroupsAndPeers()
        loadTeamMessages(true)
        pollHandler.postDelayed(object : Runnable {
            override fun run() {
                loadTeamMessages(false)
                pollHandler.postDelayed(this, 4000)
            }
        }, 4000)
    }

    private fun loadGroupsAndPeers() {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=team_hub&emp_id=$empId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                groupsArr = res.optJSONArray("groups") ?: JSONArray()
                peersArr = res.optJSONArray("colleagues") ?: JSONArray()
            }
        }
    }

    private fun showGroupOrPeerPicker() {
        val items = mutableListOf<String>()
        val types = mutableListOf<String>()
        val ids = mutableListOf<Int>()
        val phones = mutableListOf<String>()

        for (i in 0 until groupsArr.length()) {
            val g = groupsArr.getJSONObject(i)
            items.add("Group: ${g.optString("group_name")}")
            types.add("GROUP")
            ids.add(g.optInt("id", 1))
            phones.add("")
        }
        for (i in 0 until peersArr.length()) {
            val p = peersArr.getJSONObject(i)
            val pid = p.optInt("id", 0)
            if (pid == empId) continue
            items.add("Staff: ${p.optString("emp_name")} (${p.optString("emp_role")})")
            types.add("PEER")
            ids.add(pid)
            phones.add(p.optString("emp_phone", ""))
        }

        if (items.isEmpty()) {
            Toast.makeText(this, "Loading team members...", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Select Group or Colleague")
            .setItems(items.toTypedArray()) { _, which ->
                if (types[which] == "GROUP") {
                    activeGroupId = ids[which]
                    activePeerId = 0
                    activePeerPhone = ""
                    tvTitle.text = items[which].removePrefix("Group: ")
                    tvSub.text = "All Employees Group Chat"
                    btnCallColleague.visibility = View.GONE
                } else {
                    activeGroupId = 0
                    activePeerId = ids[which]
                    activePeerPhone = phones[which]
                    tvTitle.text = items[which].removePrefix("Staff: ")
                    tvSub.text = "Direct 1-on-1 Chat & Call"
                    btnCallColleague.visibility = View.VISIBLE
                }
                loadTeamMessages(true)
            }
            .show()
    }

    private fun showCreateGroupDialog() {
        val etName = EditText(this).apply { hint = "Enter New Group Name (e.g. Kharadi Sales Team)" }
        AlertDialog.Builder(this)
            .setTitle("Create New Team WhatsApp Group")
            .setView(etName)
            .setPositiveButton("Create") { _, _ ->
                val gName = etName.text.toString().trim()
                if (gName.isEmpty()) return@setPositiveButton
                thread {
                    val body = JSONObject().apply {
                        put("action", "native_mobile_api")
                        put("sub", "create_team_group")
                        put("group_name", gName)
                        put("created_by", empName)
                    }
                    val res = ApiClient.postJson(ApiClient.CRM_API, body)
                    runOnUiThread {
                        activeGroupId = res.optInt("group_id", 1)
                        activePeerId = 0
                        tvTitle.text = gName
                        tvSub.text = "All Employees Group Chat"
                        btnCallColleague.visibility = View.GONE
                        loadGroupsAndPeers()
                        loadTeamMessages(true)
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun callSelectedColleague() {
        if (activePeerId <= 0) return
        Toast.makeText(this, "Connecting call to colleague...", Toast.LENGTH_SHORT).show()
        thread {
            val body = JSONObject().apply {
                put("action", "native_mobile_api")
                put("sub", "call_colleague")
                put("emp_id", empId)
                put("target_emp_id", activePeerId)
            }
            val res = ApiClient.postJson(ApiClient.CRM_API, body)
            val ph = res.optString("colleague_phone", activePeerPhone)
            runOnUiThread {
                if (ph.length >= 10) {
                    try {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$ph")))
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun loadTeamMessages(scrollDown: Boolean) {
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=team_chat_messages&group_id=$activeGroupId&emp_id=$empId&peer_id=$activePeerId&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                val arr = res.optJSONArray("messages") ?: JSONArray()
                layoutMessages.removeAllViews()
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val isMine = m.optInt("sender_id", 0) == empId
                    val bubble = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(32, 20, 32, 20)
                        setBackgroundResource(if (isMine) R.drawable.bg_bento_mint else R.drawable.bg_card_white)
                        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        lp.setMargins(if (isMine) 72 else 0, 8, if (isMine) 0 else 72, 8)
                        layoutParams = lp
                    }
                    val tv = TextView(this).apply {
                        text = "${m.optString("sender_name")}\n${m.optString("message_text")}\n${m.optString("time_ist")}"
                        setTextColor(0xFF111834.toInt())
                        textSize = 13f
                    }
                    bubble.addView(tv)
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