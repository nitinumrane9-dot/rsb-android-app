package com.rsb.realestate.crm
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import org.json.JSONObject
import kotlin.concurrent.thread
data class LeadItem(val id: Int, val clientName: String, val maskedPhone: String, val projectName: String, val bhk: String, val status: String, val source: String, val lastRemark: String, val ownerName: String)
class DashboardActivity : AppCompatActivity() {
    private lateinit var swipeRefresh: SwipeRefreshLayout; private lateinit var tvEmpHeader: TextView; private lateinit var tvVirtualLine: TextView; private lateinit var tvFormLeadCount: TextView; private lateinit var tvFollowUpCount: TextView; private lateinit var tvVisitCount: TextView; private lateinit var recyclerView: RecyclerView; private lateinit var etSearch: EditText
    private val allLeads = mutableListOf<LeadItem>(); private val filteredLeads = mutableListOf<LeadItem>(); private lateinit var adapter: LeadsAdapter; private var empId = 0; private var isAdmin = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); setContentView(R.layout.activity_dashboard)
        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE); empId = prefs.getInt("emp_id", 0); isAdmin = prefs.getBoolean("is_admin", false)
        swipeRefresh = findViewById(R.id.swipeDashboard); tvEmpHeader = findViewById(R.id.tvEmpHeader); tvVirtualLine = findViewById(R.id.tvVirtualLine); tvFormLeadCount = findViewById(R.id.tvFormLeadCount); tvFollowUpCount = findViewById(R.id.tvFollowUpCount); tvVisitCount = findViewById(R.id.tvVisitCount); recyclerView = findViewById(R.id.rvLeads); etSearch = findViewById(R.id.etSearchLeads)
        tvEmpHeader.text = "👋 " + (prefs.getString("emp_name", "Executive") ?: "Executive"); tvVirtualLine.text = "Official Line: " + (prefs.getString("virtual_line", "+91 8065882811") ?: "+91 8065882811")
        findViewById<Button>(R.id.btnLogout).setOnClickListener { prefs.edit().clear().apply(); startActivity(Intent(this, LoginActivity::class.java)); finish() }
        findViewById<Button>(R.id.btnOpenAllWaChats).setOnClickListener { val i = Intent(this, WhatsAppChatActivity::class.java); i.putExtra("lead_id", if (allLeads.isNotEmpty()) allLeads[0].id else 0); startActivity(i) }
        adapter = LeadsAdapter(filteredLeads, { lead -> triggerCall(lead) }, { lead -> startActivity(Intent(this, WhatsAppChatActivity::class.java).putExtra("lead_id", lead.id).putExtra("client_name", lead.clientName).putExtra("masked_phone", lead.maskedPhone)) })
        recyclerView.layoutManager = LinearLayoutManager(this); recyclerView.adapter = adapter
        etSearch.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) { filterList(s?.toString() ?: "") }; override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} })
        swipeRefresh.setOnRefreshListener { loadData() }; loadData()
    }
    private fun filterList(q: String) { val t = q.trim().lowercase(); filteredLeads.clear(); if (t.isEmpty()) filteredLeads.addAll(allLeads) else filteredLeads.addAll(allLeads.filter { it.clientName.lowercase().contains(t) || it.projectName.lowercase().contains(t) || it.status.lowercase().contains(t) }); adapter.notifyDataSetChanged() }
    private fun loadData() {
        swipeRefresh.isRefreshing = true
        thread {
            val res = ApiClient.getJson("${ApiClient.CRM_API}?action=native_mobile_api&sub=dashboard&emp_id=$empId&is_admin=${if (isAdmin) 1 else 0}&_t=${System.currentTimeMillis()}")
            runOnUiThread {
                swipeRefresh.isRefreshing = false
                if (res.optString("status") == "success") {
                    val vl = res.optString("virtual_line", ""); if (vl.isNotEmpty()) tvVirtualLine.text = "Official Line: $vl"
                    res.optJSONObject("stats")?.let { tvFormLeadCount.text = it.optInt("form_leads", 0).toString(); tvFollowUpCount.text = it.optInt("follow_ups", 0).toString(); tvVisitCount.text = it.optInt("site_visits", 0).toString() }
                    val arr = res.optJSONArray("leads"); allLeads.clear()
                    if (arr != null) for (i in 0 until arr.length()) { val o = arr.getJSONObject(i); allLeads.add(LeadItem(o.optInt("id"), o.optString("client_name"), o.optString("masked_phone"), o.optString("project_name"), o.optString("bhk"), o.optString("status"), o.optString("source"), o.optString("last_remark"), o.optString("owner_name"))) }
                    filterList(etSearch.text.toString())
                }
            }
        }
    }
    private fun triggerCall(lead: LeadItem) {
        Toast.makeText(this, "Calling ${lead.clientName}...", Toast.LENGTH_SHORT).show()
        thread { val res = ApiClient.postJson(ApiClient.CRM_API, JSONObject().put("action", "native_mobile_api").put("sub", "trigger_call").put("lead_id", lead.id).put("emp_id", empId)); runOnUiThread { Toast.makeText(this, res.optString("message", "Call Ringing!"), Toast.LENGTH_LONG).show() } }
    }
}
class LeadsAdapter(private val items: List<LeadItem>, private val onCall: (LeadItem) -> Unit, private val onWa: (LeadItem) -> Unit) : RecyclerView.Adapter<LeadsAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) { val n: TextView = v.findViewById(R.id.tvCardClientName); val st: TextView = v.findViewById(R.id.tvCardStatus); val pr: TextView = v.findViewById(R.id.tvCardProject); val ph: TextView = v.findViewById(R.id.tvCardMaskedPhone); val rm: TextView = v.findViewById(R.id.tvCardRemark); val bc: Button = v.findViewById(R.id.btnCardCall); val bw: Button = v.findViewById(R.id.btnCardWhatsApp) }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_lead_card, p, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(h: VH, p: Int) { val x = items[p]; h.n.text = x.clientName; h.st.text = x.status; h.pr.text = "🏢 ${x.projectName} • ${x.bhk}"; h.ph.text = "🔒 ${x.maskedPhone} • 👤 ${x.ownerName}"; h.rm.text = x.lastRemark; h.bc.setOnClickListener { onCall(x) }; h.bw.setOnClickListener { onWa(x) } }
}
