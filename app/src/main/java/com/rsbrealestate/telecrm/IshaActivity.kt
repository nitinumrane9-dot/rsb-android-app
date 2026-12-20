package com.rsbrealestate.telecrm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/** [v10.17] Isha speaks in the person's language with an Indian voice (English / Hindi / Marathi). Screen text stays English. */
object Isha {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, String>? = null

    private fun prefs(c: Context) = c.getSharedPreferences("rsb_isha", Context.MODE_PRIVATE)
    fun lang(c: Context): String = prefs(c).getString("lang", "en") ?: "en"
    fun setLang(c: Context, l: String) { prefs(c).edit().putString("lang", l).apply() }
    fun voiceOn(c: Context): Boolean = prefs(c).getBoolean("voice", true)
    fun setVoice(c: Context, on: Boolean) { prefs(c).edit().putBoolean("voice", on).apply(); if (!on) stop() }
    fun locale(l: String): Locale = when (l) { "hi" -> Locale("hi", "IN"); "mr" -> Locale("mr", "IN"); else -> Locale("en", "IN") }

    fun init(c: Context) {
        if (tts != null) return
        tts = TextToSpeech(c.applicationContext) { st ->
            ready = st == TextToSpeech.SUCCESS
            if (ready) { tts?.setSpeechRate(0.95f); tts?.setPitch(1.08f) }
            pending?.let { (t, l) -> pending = null; speakNow(t, l) }
        }
    }

    fun say(c: Context, text: String, l: String = lang(c)) {
        if (text.isBlank() || !voiceOn(c)) return
        init(c)
        if (!ready) { pending = text to l; return }
        speakNow(text, l)
    }

    private fun speakNow(text: String, l: String) {
        val t = tts ?: return
        var r = t.setLanguage(locale(l))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Marathi voice not on this phone: Hindi voice reads Devanagari well
            r = t.setLanguage(if (l == "en") Locale.ENGLISH else Locale("hi", "IN"))
        }
        try { // a local (offline) voice of this language, if the phone has one
            val want = t.voice?.locale
            t.voices?.filter { it.locale == want && !it.isNetworkConnectionRequired }?.minByOrNull { it.name }?.let { t.voice = it }
        } catch (e: Exception) { }
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "isha" + System.currentTimeMillis())
    }

    fun stop() { try { tts?.stop() } catch (e: Exception) { } }

    /** Once each time the app is opened: "Hey Aamin, I am Isha ..." */
    private var greetedAt = 0L
    fun greetOnOpen(act: RsbActivity) {
        val now = System.currentTimeMillis()
        if (now - greetedAt < 30 * 60 * 1000L) return
        greetedAt = now
        val s = SessionManager(act)
        act.lifecycleScope.launch {
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "isha_hello").put("name", s.getEmpName()))
            if (r.optString("status") == "success") {
                val l = r.optString("lang", lang(act)); setLang(act, l)
                say(act, r.optString("speak"), l)
            }
        }
    }
    fun skipNextGreeting() { greetedAt = System.currentTimeMillis() }
}

class IshaActivity : RsbActivity() {
    private lateinit var chat: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var session: SessionManager
    private val chips = mutableMapOf<String, View>()

    private val listen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val said = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (res.resultCode == Activity.RESULT_OK && said.isNotBlank()) ask(said)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        Isha.init(this)
        val root = vbox().apply { setBackgroundColor(C.BG) }
        root.addView(RsbNav.topBar(this, "Isha", "Your assistant", onBack = { finish() }))

        // language + voice
        val langRow = hbox().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        listOf("en" to "English", "hi" to "हिंदी", "mr" to "मराठी").forEach { (k, label) ->
            val chip = txt(label, 13f, C.TEXT, BOLD).apply { setPadding(dp(14), dp(8), dp(14), dp(8)); isClickable = true; setOnClickListener { setLang(k) } }
            chips[k] = chip
            langRow.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        }
        langRow.addView(View(this), lpWeight(this))
        val voice = txt(if (Isha.voiceOn(this)) "🔊 Voice on" else "🔇 Voice off", 12f, C.MUTED, BOLD).apply { setPadding(dp(8), dp(8), 0, dp(8)) }
        voice.setOnClickListener { val on = !Isha.voiceOn(this); Isha.setVoice(this, on); voice.text = if (on) "🔊 Voice on" else "🔇 Voice off" }
        langRow.addView(voice)
        root.addView(langRow)
        paintChips()

        chat = vbox().apply { setPadding(dp(16), dp(8), dp(16), dp(16)) }
        scroll = ScrollView(this).apply { addView(chat) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // quick questions
        val quick = hbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
        val qs = if (session.isAdmin()) listOf("Who did good work yesterday?", "Employee of the week?", "Projects in Kharadi for 80 lakh")
                 else listOf("How to apply for leave?", "How to call a lead?", "Who did good work yesterday?", "Employee of the week?", "My report", "Projects in Kharadi for 80 lakh")
        qs.forEach { q -> quick.addView(pill(q, C.NAVY, C.BUTTER).apply { setPadding(dp(12), dp(8), dp(12), dp(8)); isClickable = true; setOnClickListener { ask(q) } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) }) }
        root.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(quick) })

        val bar = hbox().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(12)) }
        input = EditText(this).apply {
            hint = "Ask Isha, or tell a problem / suggestion"; textSize = 14f; setSingleLine(true); imeOptions = EditorInfo.IME_ACTION_SEND
            background = roundBg(Color.WHITE, 24, C.LINE, 1); setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { send(); true } else false }
        }
        bar.addView(input, lpWeight(this, 1f, 8))
        bar.addView(circleBtn(R.drawable.ic_send, C.NAVY, Color.WHITE, 46, 20, "Send").apply { setOnClickListener { send() } }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { marginEnd = dp(8) })
        bar.addView(circleBtn(R.drawable.ic_mic, C.GOLD, C.NAVY, 56, 28, "Speak").apply { setOnClickListener { mic() } }, LinearLayout.LayoutParams(dp(56), dp(56)))
        root.addView(bar)
        setContentView(root)

        Isha.skipNextGreeting()
        lifecycleScope.launch {
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "isha_hello").put("name", session.getEmpName()))
            if (r.optString("status") == "success") { bubble(r.optString("text"), false); Isha.say(this@IshaActivity, r.optString("speak"), r.optString("lang", Isha.lang(this@IshaActivity))) }
            else bubble("Hi, I am Isha. Ask me anything about the app.", false)
        }
        if (intent.getBooleanExtra("listen", false)) mic()
    }

    private fun paintChips() {
        val cur = Isha.lang(this)
        chips.forEach { (k, v) -> v.background = roundBg(if (k == cur) C.NAVY else Color.WHITE, 18, C.LINE, 1); (v as android.widget.TextView).setTextColor(if (k == cur) Color.WHITE else C.TEXT) }
    }

    private fun setLang(l: String) {
        Isha.setLang(this, l); paintChips()
        lifecycleScope.launch { ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "isha_lang").put("lang", l)) }
        Isha.say(this, when (l) { "hi" -> "ठीक है, अब मैं हिंदी में बात करूँगी।"; "mr" -> "ठीक आहे, आता मी मराठीत बोलेन."; else -> "Okay, I will speak in English now." }, l)
    }

    private fun mic() {
        Isha.stop()
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Isha.locale(Isha.lang(this@IshaActivity)).toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say: Hey Isha, ...")
        }
        try { listen.launch(i) } catch (e: Exception) { bubble("This phone has no voice typing. Please type your question.", false) }
    }

    private fun send() {
        val q = input.text.toString().trim()
        if (q.isEmpty()) return
        input.setText("")
        ask(q)
    }

    private fun ask(q: String) {
        bubble(q, true)
        lifecycleScope.launch {
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "isha_ask").put("q", q).put("name", session.getEmpName()))
            if (r.optString("status") != "success") { bubble(r.optString("message", "No internet. Please try again."), false); return@launch }
            bubble(r.optString("text"), false, r.optString("action"))
            Isha.say(this@IshaActivity, r.optString("speak"), r.optString("lang", Isha.lang(this@IshaActivity)))
        }
    }

    private fun bubble(text: String, mine: Boolean, action: String = "") {
        val b = vbox().apply {
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundBg(if (mine) C.NAVY else Color.WHITE, 20, if (mine) C.NAVY else C.LINE, 1)
        }
        if (!mine) b.addView(txt("Isha", 11f, Color.parseColor("#B45309"), BOLD))
        b.addView(txt(text, 14f, if (mine) Color.WHITE else C.TEXT, MEDIUM))
        val open: (() -> Unit)? = when (action) {
            "leave" -> if (session.isAdmin()) null else ({ startActivity(Intent(this, MyHrActivity::class.java)) })
            "visits" -> ({ startActivity(Intent(this, if (session.isAdmin()) AdminWebActivity::class.java else HrWebActivity::class.java).putExtra("path", "rsb_visit_complete.php").putExtra("title", "Site visits")) })
            "calls" -> if (session.isAdmin()) null else ({ startActivity(Intent(this, HrWebActivity::class.java).putExtra("path", "rsb_my_calls.php").putExtra("title", "My calls")) })
            "report" -> ({ startActivity(Intent(this, DailyReportActivity::class.java)) })
            "leads" -> ({ finish() })
            else -> null
        }
        if (open != null) b.addView(txt("Open →", 13f, C.BLUE, BOLD).apply { setPadding(0, dp(8), 0, 0); isClickable = true; setOnClickListener { open() } })
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); gravity = if (mine) Gravity.END else Gravity.START
            if (mine) marginStart = dp(48) else marginEnd = dp(48)
        }
        chat.addView(b, lp)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onPause() { super.onPause(); if (isFinishing) Isha.stop() }
}