package com.rsb.realestate.crm

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject
import kotlin.concurrent.thread

data class LeadItem(
    val id: Int,
    val clientName: String,
    val maskedPhone: String,
    val projectName: String,
    val bhk: String,
    val budget: String,
    val status: String,
    val source: String,
    val lastRemark: String,
    val ownerName: String,
    val timeLabel: String
)

class DashboardActivity : AppCompatActivity() {

    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var screenHome: View
    private lateinit var screenLeads: View
    private lateinit var screenFeed: View

    private lateinit var ivEmpPhoto: ImageView
    private lateinit var tvEmpInitials: TextView
    private lateinit var tvEmpName: TextView
    private lateinit var tvEmpRole: TextView
    private lateinit var tvEmpEmail: TextView
    private lateinit var tvEmpPhone: TextView

    private lateinit var tvActLeads: TextView
    private lateinit var tvActVisits: TextView
    private lateinit var tvActBooked: TextView
    private lateinit var tvTileLeadsCount: TextView
    private lateinit var tvTileFollowCount: TextView
    private lateinit var tvTileVisitsCount: TextView
    private lateinit var tvTileMsgCount: TextView

    private lateinit var rvLeads: RecyclerView
    private lateinit var rvFeed: RecyclerView
    private lateinit var etSearch: EditText

    private val allLeads = mutableListOf<LeadItem>()
    private val filteredLeads = mutableListOf<LeadItem>()
    private lateinit var leadsAdapter: LeadsAdapter
    private lateinit var feedAdapter: FeedAdapter

    private var empId = 0
    private var isAdmin = false
    private var activeFilter = "ALL"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        empId = prefs.getInt("emp_id", 0)
        isAdmin = prefs.getBoolean("is_admin", false)
        val empName = prefs.getString("emp_name", "Advisor") ?: "Advisor"
        val empRole = prefs.getString("emp_role", "Property Advisor • RSB Realty") ?: "Property Advisor"
        val empEmail = prefs.getString("emp_email", "advisor@rsbrealty.in") ?: "advisor@rsbrealty.in"
        val vLine = prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811"
        val photoUrl = prefs.getString("photo_url", "") ?: ""

        swipeRefresh = findViewById(R.id.swipeDashboard)
        screenHome = findViewById(R.id.screenHomeProfile)
        screenLeads = findViewById(R.id.screenMyLeads)
        screenFeed = findViewById(R.id.screenLiveFeed)

        ivEmpPhoto = findViewById(R.id.ivEmpPhoto)
        tvEmpInitials = findViewById(R.id.tvEmpInitials)
        tvEmpName = findViewById(R.id.tvEmpName)
        tvEmpRole = findViewById(R.id.tvEmpRole)
        tvEmpEmail = findViewById(R.id.tvEmpEmail)
        tvEmpPhone = findViewById(R.id.tvEmpPhone)

        tvActLeads = findViewById(R.id.tvActLeads)
        tvActVisits = findViewById(R.id.tvActVisits)
        tvActBooked = findViewById(R.id.tvActBooked)
        tvTileLeadsCount = findViewById(R.id.tvTileLeadsCount)
        tvTileFollowCount = findViewById(R.id.tvTileFollowCount)
        tvTileVisitsCount = findViewById(R.id.tvTileVisitsCount)
        tvTileMsgCount = findViewById(R.id.tvTileMsgCount)

        rvLeads = findViewById(R.id.rvLeads)
        rvFeed = findViewById(R.id.rvFeed)
        etSearch = findViewById(R.id.etSearchLeads)

        tvEmpName.text = empName
        tvEmpRole.text = empRole
        tvEmpEmail.text = empEmail
        tvEmpPhone.text = vLine
        tvEmpInitials.text = empName.take(2).uppercase()
        loadProfileImage(photoUrl)

        // Pastel Tiles Click Actions
        findViewById<View>(R.id.tileLeads).setOnClickListener { switchBottomTab(1) }
        findViewById<View>(R.id.tileSummary).setOnClickListener { switchBottomTab(1) }
        findViewById<View>(R.id.tileVisits).setOnClickListener {
            activeFilter = "VISIT"
            applyFilter()
            switchBottomTab(1)
        }
        findViewById<View>(R.id.tileMessages).setOnClickListener { switchBottomTab(2) }

        // Top Search & Logout
        findViewById<View>(R.id.btnTopSearch).setOnClickListener { switchBottomTab(1) }
        findViewById<View>(R.id.btnNavLogout).setOnClickListener {
            prefs.edit().clear().apply()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }

        // Bottom Floating Pill Tabs
        findViewById<View>(R.id.btnNavHome).setOnClickListener { switchBottomTab(0) }
        findViewById<View>(R.id.btnNavLeads).setOnClickListener { switchBottomTab(1) }
        findViewById<View>(R.id.btnNavFeed).setOnClickListener { switchBottomTab(2) }

        // Filter Pills on My Leads Screen
        findViewById<TextView>(R.id.chipAll).setOnClickListener { setFilterChip("ALL") }
        findViewById<TextView>(R.id.chipNew).setOnClickListener { setFilterChip("NEW") }
        findViewById<TextView>(R.id.chipFollow).setOnClickListener { setFilterChip("FOLLOW") }
        findViewById<TextView>(R.id.chipVisit).setOnClickListener { setFilterChip("VISIT") }

        leadsAdapter = LeadsAdapter(filteredLeads,
            onCall = { lead -> triggerCall(lead) },
            onMessage = { lead -> openChat(lead) }
        )
        rvLeads.layoutManager = LinearLayoutManager(this)
        rvLeads.adapter = leadsAdapter

        feedAdapter = FeedAdapter(allLeads,
            onCall = { lead -> triggerCall(lead) },
            onMessage = { lead -> openChat(lead) }
        )
        rvFeed.layoutManager = LinearLayoutManager(this)
        rvFeed.adapter = feedAdapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { applyFilter() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })

        swipeRefresh.setOnRefreshListener { loadDashboardData() }
        switchBottomTab(0)
        loadDashboardData()
    }

    private fun loadProfileImage(url: String) {
        if (url.isBlank()) return
        thread {
            val bmp = ApiClient.downloadBitmap(url)
            if (bmp != null) {
                runOnUiThread {
                    ivEmpPhoto.setImageBitmap(bmp)
                    ivEmpPhoto.visibility = View.VISIBLE
                    tvEmpInitials.visibility = View.GONE
                }
            }
        }
    }

    private fun switchBottomTab(idx: Int) {
        screenHome.visibility = if (idx == 0) View.VISIBLE else View.GONE
        screenLeads.visibility = if (idx == 1) View.VISIBLE else View.GONE
        screenFeed.visibility = if (idx == 2) View.VISIBLE else View.GONE

        val nav0 = findViewById<TextView>(R.id.btnNavHome)
        val nav1 = findViewById<TextView>(R.id.btnNavLeads)
        val nav2 = findViewById<TextView>(R.id.btnNavFeed)

        listOf(nav0, nav1, nav2).forEachIndexed { i, tv ->
            if (i == idx) {
                tv.setBackgroundResource(R.drawable.bg_nav_active_circle)
                tv.setTextColor(Color.parseColor("#111827"))
            } else {
                tv.setBackgroundColor(Color.TRANSPARENT)
                tv.setTextColor(Color.parseColor("#E5E7EB"))
            }
        }
    }

    private fun setFilterChip(f: String) {
        activeFilter = f
        val chips = mapOf(
            "ALL" to findViewById<TextView>(R.id.chipAll),
            "NEW" to findViewById<TextView>(R.id.chipNew),
            "FOLLOW" to findViewById<TextView>(R.id.chipFollow),
            "VISIT" to findViewById<TextView>(R.id.chipVisit)
        )
        chips.forEach { (key, tv) ->
            if (key == f) {
                tv.setBackgroundColor(Color.parseColor("#1E2225"))
                tv.setTextColor(Color.WHITE)
            } else {
                tv.setBackgroundColor(Color.WHITE)
                tv.setTextColor(Color.parseColor("#334155"))
            }
        }
        applyFilter()
    }

    private fun applyFilter() {
        val q = etSearch.text.toString().trim().lowercase()
        filteredLeads.clear()
        filteredLeads.addAll(allLeads.filter { item ->
            val st = item.status.lowercase()
            val matchTab = when (activeFilter) {
                "NEW" -> st.contains("new")
                "FOLLOW" -> st.contains("follow") || st.contains("hot")
                "VISIT" -> st.contains("visit")
                else -> true
            }
            val matchQ = q.isEmpty() || item.clientName.lowercase().contains(q) || item.projectName.lowercase().contains(q)
            matchTab && matchQ
        })
        leadsAdapter.notifyDataSetChanged()
    }

    private fun loadDashboardData() {
        swipeRefresh.isRefreshing = true
        thread {
            val url = "${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}"
            val res = ApiClient.getJson(url)
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (res.optString("status") == "success") {
                    val vLine = res.optString("virtual_line", "")
                    if (vLine.isNotEmpty()) tvEmpPhone.text = vLine
                    val pUrl = res.optString("photo_url", "")
                    if (pUrl.isNotEmpty()) loadProfileImage(pUrl)

                    res.optJSONObject("stats")?.let { st ->
                        val vLeads = st.optInt("valid_leads", 0)
                        val fUps   = st.optInt("follow_ups", 0)
                        val visits = st.optInt("site_visits", 0)
                        val booked = st.optInt("booked", 0)

                        tvActLeads.text = vLeads.toString()
                        tvActVisits.text = visits.toString()
                        tvActBooked.text = booked.toString()

                        tvTileLeadsCount.text = vLeads.toString()
                        tvTileFollowCount.text = fUps.toString()
                        tvTileVisitsCount.text = visits.toString()
                        tvTileMsgCount.text = vLeads.toString()
                    }

                    val arr = res.optJSONArray("leads")
                    allLeads.clear()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            allLeads.add(LeadItem(
                                id = o.optInt("id"),
                                clientName = o.optString("client_name", "Valued Client"),
                                maskedPhone = o.optString("masked_phone", "+91 ••••••••"),
                                projectName = o.optString("project_name", "Upper Kharadi"),
                                bhk = o.optString("bhk", "2 & 3 BHK"),
                                budget = o.optString("budget", ""),
                                status = o.optString("status", "New Lead"),
                                source = o.optString("source", "Lead Form"),
                                lastRemark = o.optString("last_remark", ""),
                                ownerName = o.optString("owner_name", ""),
                                timeLabel = o.optString("time_label", "Today")
                            ))
                        }
                    }
                    applyFilter()
                    feedAdapter.notifyDataSetChanged()
                }
            }
        }
    }

    private fun triggerCall(lead: LeadItem) {
        Toast.makeText(this, "Connecting call to ${lead.clientName}...", Toast.LENGTH_SHORT).show()
        thread {
            val payload = JSONObject()
                .put("action", "native_mobile_api")
                .put("sub", "trigger_call")
                .put("lead_id", lead.id)
                .put("emp_id", empId)
            val res = ApiClient.postJson(ApiClient.CRM_API, payload)
            runOnUiThread {
                Toast.makeText(this, res.optString("message", "Call ringing on your phone"), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openChat(lead: LeadItem) {
        val intent = Intent(this, WhatsAppChatActivity::class.java)
        intent.putExtra("lead_id", lead.id)
        intent.putExtra("client_name", lead.clientName)
        intent.putExtra("masked_phone", lead.maskedPhone)
        startActivity(intent)
    }
}

class LeadsAdapter(
    private val items: List<LeadItem>,
    private val onCall: (LeadItem) -> Unit,
    private val onMessage: (LeadItem) -> Unit
) : RecyclerView.Adapter<LeadsAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val tvBadge: TextView = v.findViewById(R.id.tvPropertyTag)
        val tvBudget: TextView = v.findViewById(R.id.tvPropertyPrice)
        val tvProject: TextView = v.findViewById(R.id.tvPropertyTitle)
        val tvClient: TextView = v.findViewById(R.id.tvPropertyClient)
        val tvStatus: TextView = v.findViewById(R.id.tvPropertyStatus)
        val btnCall: Button = v.findViewById(R.id.btnPropCall)
        val btnChat: Button = v.findViewById(R.id.btnPropChat)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
        return VH(LayoutInflater.from(parentContext(p)).inflate(R.layout.item_lead_card, p, false))
    }

    private fun parentContext(p: ViewGroup) = p.context
    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, pos: Int) {
        val item = items[pos]
        h.tvBadge.text = item.bhk
        h.tvBudget.text = if (item.budget.isNotEmpty()) item.budget else item.projectName
        h.tvProject.text = item.clientName
        h.tvClient.text = "${item.projectName} • ${item.maskedPhone}"
        h.tvStatus.text = item.status
        h.btnCall.setOnClickListener { onCall(item) }
        h.btnChat.setOnClickListener { onMessage(item) }
    }
}

class FeedAdapter(
    private val items: List<LeadItem>,
    private val onCall: (LeadItem) -> Unit,
    private val onMessage: (LeadItem) -> Unit
) : RecyclerView.Adapter<FeedAdapter.FVH>() {

    class FVH(v: View) : RecyclerView.ViewHolder(v) {
        val tvTime: TextView = v.findViewById(R.id.tvFeedTime)
        val tvAvatar: TextView = v.findViewById(R.id.tvFeedAvatar)
        val tvName: TextView = v.findViewById(R.id.tvFeedName)
        val tvNote: TextView = v.findViewById(R.id.tvFeedNote)
        val tvTag: TextView = v.findViewById(R.id.tvFeedTag)
        val btnCall: TextView = v.findViewById(R.id.btnFeedCall)
        val btnMsg: TextView = v.findViewById(R.id.btnFeedMsg)
    }

    override fun onCreateViewHolder(p: ViewGroup, t: Int): FVH {
        return FVH(LayoutInflater.from(p.context).inflate(R.layout.item_feed_row, p, false))
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: FVH, pos: Int) {
        val item = items[pos]
        h.tvTime.text = item.timeLabel
        h.tvAvatar.text = item.clientName.take(2).uppercase()
        h.tvName.text = item.clientName
        h.tvNote.text = item.lastRemark.ifEmpty { item.projectName }
        h.tvTag.text = item.status
        h.btnCall.setOnClickListener { onCall(item) }
        h.btnMsg.setOnClickListener { onMessage(item) }
    }
}