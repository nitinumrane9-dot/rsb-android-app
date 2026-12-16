package com.rsbrealestate.telecrm

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** RSB design: navy + gold + soft pastel tiles on a light grey background (same look as the approved mobile UI design). */
object C {
    val NAVY = Color.parseColor("#121A3A")
    val NAVY_2 = Color.parseColor("#1D2650")
    val NAVY_3 = Color.parseColor("#2A3466")
    val GOLD = Color.parseColor("#F2B544")
    val BG = Color.parseColor("#EDEFF3")
    val CARD = Color.WHITE
    val TEXT = Color.parseColor("#121A3A")
    val MUTED = Color.parseColor("#5B6275")
    val HINT = Color.parseColor("#8A90A2")
    val LINE = Color.parseColor("#E3E6EC")
    val GREEN = Color.parseColor("#17895B")
    val GREEN_BG = Color.parseColor("#DDF4E9")
    val RED = Color.parseColor("#C8372F")
    val RED_BG = Color.parseColor("#FCE4E2")
    val BLUE = Color.parseColor("#2557C7")
    val BLUE_BG = Color.parseColor("#DFE9FB")
    val MINT = Color.parseColor("#D6F1E3")
    val PEACH = Color.parseColor("#FBE2D3")
    val SKY = Color.parseColor("#D9E9F8")
    val LILAC = Color.parseColor("#E7E2FA")
    val BUTTER = Color.parseColor("#FCEFC8")
    val ROSE = Color.parseColor("#FBE0E3")
    val WA = Color.parseColor("#1FA855")
    val WA_BG = Color.parseColor("#DDF6E6")
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density

fun Context.roundBg(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dpf(radiusDp.toFloat())
        if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
    }

fun Context.ovalBg(color: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
}

val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
val REGULAR: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

fun Context.txt(s: String, sizeSp: Float, color: Int = C.TEXT, face: Typeface = REGULAR, maxLines: Int = 0): TextView =
    TextView(this).apply {
        text = s
        textSize = sizeSp
        setTextColor(color)
        typeface = face
        includeFontPadding = false
        if (maxLines > 0) {
            this.maxLines = maxLines
            ellipsize = TextUtils.TruncateAt.END
        }
    }

fun Context.icon(res: Int, color: Int, sizeDp: Int = 22): ImageView = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Round icon button (header buttons, footer items). */
fun Context.circleBtn(res: Int, bg: Int, fg: Int, sizeDp: Int = 44, iconDp: Int = 22, desc: String = ""): FrameLayout =
    FrameLayout(this).apply {
        background = ovalBg(bg)
        contentDescription = desc
        isClickable = true
        isFocusable = true
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        addView(ImageView(context).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(fg)
        }, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
    }

fun Context.vbox(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun Context.hbox(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun lpMW(top: Int = 0, bottom: Int = 0, ctx: Context): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = ctx.dp(top); bottomMargin = ctx.dp(bottom)
    }

fun lpWeight(ctx: Context, weight: Float = 1f, endMarginDp: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight).apply { marginEnd = ctx.dp(endMarginDp) }

fun Context.spacer(wDp: Int, hDp: Int): View = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(wDp), dp(hDp)) }
fun Context.flex(): View = View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

/** White rounded card. */
fun Context.card(padDp: Int = 16, color: Int = C.CARD, radiusDp: Int = 26): LinearLayout = vbox().apply {
    background = roundBg(color, radiusDp)
    setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
}

/** Small rounded label ("New lead", "Hot", "In office"). */
fun Context.pill(s: String, fg: Int, bg: Int): TextView = txt(s, 11f, fg, BOLD).apply {
    background = roundBg(bg, 99)
    setPadding(dp(9), dp(4), dp(9), dp(4))
}

/** Big pill button with optional icon. */
fun Context.pillBtn(label: String, bg: Int, fg: Int, iconRes: Int = 0, heightDp: Int = 48): LinearLayout = hbox().apply {
    gravity = Gravity.CENTER
    background = roundBg(bg, 99)
    isClickable = true
    isFocusable = true
    setPadding(dp(16), 0, dp(16), 0)
    minimumHeight = dp(heightDp)
    if (iconRes != 0) {
        addView(icon(iconRes, fg, 18))
        addView(spacer(8, 1))
    }
    addView(txt(label, 14f, fg, BOLD, 1))
}

/** Filter chip (dark when selected). */
fun Context.chip(label: String, on: Boolean): TextView = txt(label, 12f, if (on) Color.WHITE else C.TEXT, BOLD, 1).apply {
    background = roundBg(if (on) C.NAVY else Color.WHITE, 99)
    setPadding(dp(14), dp(9), dp(14), dp(9))
    isClickable = true
}

fun initialsOf(name: String): String =
    name.split(" ").filter { it.isNotBlank() && it[0].isLetterOrDigit() }.take(2).joinToString("") { it.take(1).uppercase() }.ifEmpty { "RS" }

private val AVATAR_BG = intArrayOf(
    Color.parseColor("#FBE2D3"), Color.parseColor("#D6F1E3"), Color.parseColor("#D9E9F8"),
    Color.parseColor("#E7E2FA"), Color.parseColor("#FCEFC8"), Color.parseColor("#FBE0E3")
)
private val AVATAR_FG = intArrayOf(
    Color.parseColor("#9A4A1E"), Color.parseColor("#176B47"), Color.parseColor("#1F4F8C"),
    Color.parseColor("#4E3B9C"), Color.parseColor("#8A6510"), Color.parseColor("#A2303F")
)

/** Pastel initials square, colour picked from the name so the same person always looks the same. */
fun Context.avatar(name: String, sizeDp: Int = 44, radiusDp: Int = 16): TextView {
    val i = (name.hashCode() and 0x7fffffff) % AVATAR_BG.size
    return txt(initialsOf(name), (sizeDp / 3.1f), AVATAR_FG[i], BOLD).apply {
        gravity = Gravity.CENTER
        background = roundBg(AVATAR_BG[i], radiusDp)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }
}

fun Context.hScroll(child: View): HorizontalScrollView = HorizontalScrollView(this).apply {
    isHorizontalScrollBarEnabled = false
    clipToPadding = false
    addView(child)
}

/** One place that decides where each footer / menu button goes, so every screen behaves the same. */
object RsbNav {
    const val HOME = "HOME"
    const val LEADS = "LEADS"
    const val CALLS = "CALLS"
    const val CHATS = "CHATS"
    const val MAP = "MAP"
    const val ALERTS = "ALERTS"

    fun go(act: Activity, key: String) {
        when (key) {
            HOME, LEADS, CALLS -> {
                if (act is DashboardActivity) {
                    act.showTab(key)
                } else {
                    act.startActivity(
                        Intent(act, DashboardActivity::class.java)
                            .putExtra("tab", key)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
            }
            CHATS -> {
                if (act is WhatsAppChatActivity) {
                    act.showInbox()
                } else {
                    act.startActivity(Intent(act, WhatsAppChatActivity::class.java).putExtra("open_list", true))
                }
            }
            MAP -> if (act !is LiveMapActivity) act.startActivity(Intent(act, LiveMapActivity::class.java))
            ALERTS -> if (act !is NotificationsActivity) act.startActivity(Intent(act, NotificationsActivity::class.java))
        }
    }

    /**
     * Floating navy footer (pill) with icon + label. Admin: Home, Leads, Calls, Map, Chats.
     * Employee: Home, Leads, Calls, Chats, Alerts. The middle Calls button is always gold.
     */
    fun footer(act: Activity, selected: String): LinearLayout {
        val isAdmin = SessionManager(act).isAdmin()
        val items = if (isAdmin) listOf(
            Triple(HOME, R.drawable.ic_home, "Home"),
            Triple(LEADS, R.drawable.ic_group, "Leads"),
            Triple(CALLS, R.drawable.ic_call, "Calls"),
            Triple(MAP, R.drawable.ic_place, "Map"),
            Triple(CHATS, R.drawable.ic_chat, "Chats")
        ) else listOf(
            Triple(HOME, R.drawable.ic_home, "Home"),
            Triple(LEADS, R.drawable.ic_group, "Leads"),
            Triple(CALLS, R.drawable.ic_call, "Calls"),
            Triple(CHATS, R.drawable.ic_chat, "Chats"),
            Triple(ALERTS, R.drawable.ic_bell, "Alerts")
        )
        val bar = act.hbox().apply {
            gravity = Gravity.CENTER
            background = act.roundBg(C.NAVY, 30)
            setPadding(act.dp(8), act.dp(6), act.dp(8), act.dp(6))
            elevation = act.dpf(10f)
        }
        items.forEach { (key, res, label) ->
            val sel = key == selected
            val center = key == CALLS
            // Small pill only behind the icon (selected = white, Calls = gold); label always fully visible below it
            val pillBg = when {
                sel -> Color.WHITE
                center -> C.GOLD
                else -> Color.TRANSPARENT
            }
            val iconColor = if (sel || center) C.NAVY else Color.WHITE
            val labelColor = when {
                sel -> Color.WHITE
                center -> C.GOLD
                else -> Color.parseColor("#AEB5CC")
            }
            val iconBox = FrameLayout(act).apply {
                background = act.roundBg(pillBg, 16)
                addView(act.icon(res, iconColor, 20), FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }
            val item = act.vbox().apply {
                gravity = Gravity.CENTER
                contentDescription = label
                isClickable = true
                isFocusable = true
                setPadding(0, act.dp(4), 0, act.dp(4))
                layoutParams = LinearLayout.LayoutParams(act.dp(62), ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(iconBox, LinearLayout.LayoutParams(act.dp(48), act.dp(30)))
                addView(act.txt(label, 10f, labelColor, if (sel) BOLD else MEDIUM, 1).apply {
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setPadding(0, act.dp(4), 0, 0)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                setOnClickListener { go(act, key) }
            }
            bar.addView(item)
        }
        return bar
    }

    /** Places the footer at the bottom centre of a FrameLayout root. */
    fun attachFooter(act: Activity, root: FrameLayout, selected: String): View {
        val f = footer(act, selected)
        root.addView(f, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply { bottomMargin = act.dp(16) })
        return f
    }

    /** Standard top bar: round back button + title (+ optional right view). */
    fun topBar(act: Activity, title: String, sub: String = "", right: View? = null, onBack: (() -> Unit)? = null): LinearLayout {
        val bar = act.hbox().apply { setPadding(act.dp(16), act.dp(14), act.dp(16), act.dp(10)) }
        bar.addView(act.circleBtn(R.drawable.ic_back, Color.WHITE, C.NAVY, desc = "Back").apply {
            setOnClickListener { if (onBack != null) onBack() else act.finish() }
        })
        val col = act.vbox().apply {
            gravity = Gravity.CENTER
            layoutParams = lpWeight(act)
        }
        col.addView(act.txt(title, 17f, C.TEXT, BOLD, 1).apply { gravity = Gravity.CENTER })
        if (sub.isNotEmpty()) col.addView(act.txt(sub, 11f, C.MUTED, MEDIUM, 1).apply {
            gravity = Gravity.CENTER
            setPadding(0, act.dp(3), 0, 0)
        })
        bar.addView(col)
        bar.addView(right ?: act.spacer(44, 44))
        return bar
    }
}

/** The RSB logo (same as the app icon) in a rounded square. */
fun Context.logoView(sizeDp: Int = 44, radiusDp: Int = 14): ImageView = ImageView(this).apply {
    setImageResource(R.drawable.rsb_logo)
    scaleType = ImageView.ScaleType.CENTER_CROP
    background = roundBg(Color.parseColor("#00004D"), radiusDp)
    clipToOutline = true
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Small in-memory photo loader (staff photos). */
object Photos {
    private val cache = android.util.LruCache<String, android.graphics.Bitmap>(24)
    fun load(scope: kotlinx.coroutines.CoroutineScope, url: String, into: ImageView, onOk: (() -> Unit)? = null) {
        if (url.isBlank() || !url.startsWith("http")) return
        cache.get(url)?.let { into.setImageBitmap(it); onOk?.invoke(); return }
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 10000; conn.readTimeout = 15000
                val bmp = conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                conn.disconnect()
                if (bmp != null) {
                    cache.put(url, bmp)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { into.setImageBitmap(bmp); onOk?.invoke() }
                }
            } catch (e: Exception) { }
        }
    }
}

/** Colours for a lead status / priority label. Returns (text colour, background). */
fun statusColors(status: String): Pair<Int, Int> {
    val s = status.lowercase()
    return when {
        s.contains("booked") || s.contains("won") -> Pair(C.GREEN, C.GREEN_BG)
        s.contains("not interested") || s.contains("lost") -> Pair(C.RED, C.RED_BG)
        s.contains("site visit") -> Pair(Color.parseColor("#4E3B9C"), C.LILAC)
        s.contains("hot") -> Pair(Color.parseColor("#B5481A"), C.PEACH)
        s.contains("new") -> Pair(C.BLUE, C.BLUE_BG)
        s.contains("ringing") || s.contains("not picked") -> Pair(Color.parseColor("#8A6510"), C.BUTTER)
        else -> Pair(C.NAVY, Color.parseColor("#E6E9F2"))
    }
}

fun prioColors(p: String): Pair<Int, Int> = when (p.lowercase()) {
    "hot" -> Pair(Color.parseColor("#B5481A"), C.PEACH)
    "warm" -> Pair(Color.parseColor("#8A6510"), C.BUTTER)
    "cold" -> Pair(C.BLUE, C.SKY)
    else -> Pair(C.MUTED, Color.parseColor("#E6E9F2"))
}

val LEAD_STATUSES = listOf(
    "Call Connected - Follow-up", "Ringing / Not Picked", "Site Visit Scheduled", "Site Visit Done",
    "Hot Prospect", "Not Interested", "Booked / Closed Won"
)

/** Strips the server's "• Duplicate / Already Enquired" note from a status. */
fun cleanStatus(s: String): String = s.substringBefore(" • Duplicate").trim()
