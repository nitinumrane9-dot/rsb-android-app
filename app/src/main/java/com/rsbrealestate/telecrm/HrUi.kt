package com.rsbrealestate.telecrm

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** Shared pieces of the HR screens (MyHrActivity for staff, HrActivity for HR / Admin). */
object HrUi {

    fun isHrRole(role: String): Boolean {
        val r = role.trim().lowercase()
        return r == "hr" || r.startsWith("hr ") || r.contains("human resource")
    }

    /** Label + "done / target" + coloured bar. */
    fun bar(ctx: Context, label: String, done: Int, target: Int, unit: String = ""): LinearLayout {
        val pct = if (target > 0) (done * 100 / target).coerceIn(0, 100) else 0
        val col = when { pct >= 100 -> C.GREEN; pct >= 60 -> C.BLUE; else -> C.GOLD }
        val w = ctx.vbox()
        val top = ctx.hbox()
        top.addView(ctx.txt(label, 13f, C.TEXT, BOLD, 1), lpWeight(ctx))
        top.addView(ctx.txt("$done / $target" + (if (unit.isNotEmpty()) " $unit" else ""), 13f, C.TEXT, BOLD, 1))
        w.addView(top)
        val track = FrameLayout(ctx).apply { background = ctx.roundBg(C.LINE, 99) }
        val fill = View(ctx).apply { background = ctx.roundBg(col, 99) }
        track.addView(fill, FrameLayout.LayoutParams(0, ctx.dp(9)))
        track.post { fill.layoutParams = FrameLayout.LayoutParams(track.width * pct / 100, ctx.dp(9)); fill.requestLayout() }
        w.addView(track, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(9)).apply { topMargin = ctx.dp(6); bottomMargin = ctx.dp(12) })
        return w
    }

    fun gradeColors(g: String): Pair<Int, Int> = when (g) {
        "A+" -> Pair(Color.WHITE, C.GREEN)
        "A" -> Pair(C.GREEN, C.GREEN_BG)
        "B" -> Pair(Color.parseColor("#8A5A00"), C.BUTTER)
        "C" -> Pair(Color.parseColor("#9A4A12"), C.PEACH)
        else -> Pair(Color.WHITE, C.RED)
    }

    fun salaryColor(code: String): Int = when (code) {
        "UP_BIG", "UP" -> C.GREEN
        "SAME" -> C.MUTED
        "PLAN", "HOLD" -> Color.parseColor("#9A5B00")
        else -> C.RED
    }

    fun statusColors(s: String): Pair<Int, Int> = when (s) {
        "APPROVED", "PRESENT" -> Pair(C.GREEN, C.GREEN_BG)
        "REJECTED", "ABSENT" -> Pair(C.RED, C.RED_BG)
        "PENDING", "LATE" -> Pair(Color.parseColor("#8A5A00"), C.BUTTER)
        "LEAVE", "FIELD" -> Pair(C.BLUE, C.BLUE_BG)
        else -> Pair(C.MUTED, C.LINE)
    }

    fun joinStr(arr: JSONArray?): String {
        if (arr == null) return ""
        val l = ArrayList<String>()
        for (i in 0 until arr.length()) l.add(arr.optString(i))
        return l.joinToString("  •  ")
    }

    /** Employee of the Week / Month / Year cards. */
    fun awards(ctx: Context, parent: LinearLayout, arr: JSONArray?) {
        val a = arr ?: return
        val bgs = mapOf("WEEK" to C.BLUE, "MONTH" to Color.parseColor("#C2710C"), "YEAR" to C.NAVY)
        for (i in 0 until a.length()) {
            val aw = a.optJSONObject(i) ?: continue
            val c = ctx.card(16, bgs[aw.optString("type")] ?: C.NAVY, 24)
            c.addView(ctx.txt("🏆  " + aw.optString("title"), 14f, C.GOLD, BOLD, 1))
            val win = aw.optJSONObject("winner")
            if (win != null) {
                c.addView(ctx.txt(win.optString("period"), 11f, Color.parseColor("#D7DBEA"), MEDIUM, 1).apply { setPadding(0, ctx.dp(8), 0, 0) })
                c.addView(ctx.txt(win.optString("emp_name"), 22f, Color.WHITE, BOLD, 1))
                c.addView(ctx.txt("Score " + win.optString("score") + "  •  " + win.optString("summary"), 11f, Color.parseColor("#E8EAF3"), REGULAR, 2))
            } else {
                c.addView(ctx.txt(aw.optString("last_period") + ": winner is chosen when the period ends.", 12f, Color.WHITE, MEDIUM, 2).apply { setPadding(0, ctx.dp(8), 0, 0) })
            }
            val leaders = aw.optJSONArray("leaders") ?: JSONArray()
            c.addView(View(ctx).apply { setBackgroundColor(Color.parseColor("#33FFFFFF")) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { topMargin = ctx.dp(10); bottomMargin = ctx.dp(8) })
            c.addView(ctx.txt("Leading now  •  " + aw.optString("now_period"), 11f, Color.parseColor("#D7DBEA"), BOLD, 1))
            if (leaders.length() == 0) c.addView(ctx.txt("No work yet.", 12f, Color.WHITE, REGULAR))
            val medals = listOf("🥇", "🥈", "🥉")
            for (j in 0 until leaders.length()) {
                val ld = leaders.getJSONObject(j)
                val r = ctx.hbox().apply { setPadding(0, ctx.dp(4), 0, 0) }
                r.addView(ctx.txt(medals.getOrElse(j) { "" } + "  " + ld.optString("emp_name"), 13f, Color.WHITE, MEDIUM, 1), lpWeight(ctx))
                r.addView(ctx.txt(ld.optString("score"), 13f, Color.WHITE, BOLD, 1))
                c.addView(r)
            }
            parent.addView(c, lpMW(0, 10, ctx))
        }
    }

    /** One performance card (score, grade, work / attendance / behaviour, reasons, salary hint). */
    fun perfCard(ctx: Context, p: JSONObject, showSalary: Boolean): LinearLayout {
        val c = ctx.card(16, Color.WHITE, 22)
        val top = ctx.hbox().apply { gravity = Gravity.CENTER_VERTICAL }
        if (p.optInt("rank") > 0) top.addView(ctx.txt("#" + p.optInt("rank"), 15f, C.HINT, BOLD).apply { setPadding(0, 0, ctx.dp(10), 0) })
        top.addView(ctx.vbox().apply {
            addView(ctx.txt(p.optString("emp_name"), 15f, C.TEXT, BOLD, 1))
            addView(ctx.txt(p.optString("emp_role"), 11f, C.MUTED, MEDIUM, 1))
        }, lpWeight(ctx))
        top.addView(ctx.txt(p.optString("score"), 24f, C.TEXT, BOLD).apply { setPadding(0, 0, ctx.dp(8), 0) })
        val (gf, gb) = gradeColors(p.optString("grade"))
        top.addView(ctx.pill(p.optString("grade") + " " + p.optString("grade_text"), gf, gb))
        c.addView(top)
        val parts = ctx.hbox().apply { setPadding(0, ctx.dp(10), 0, 0) }
        fun part(label: String, v: String, max: Int, bg: Int) {
            parts.addView(ctx.vbox().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                background = ctx.roundBg(bg, 14)
                setPadding(0, ctx.dp(8), 0, ctx.dp(8))
                addView(ctx.txt("$v/$max", 15f, C.TEXT, BOLD, 1).apply { gravity = Gravity.CENTER })
                addView(ctx.txt(label, 10f, C.MUTED, BOLD, 1).apply { gravity = Gravity.CENTER })
            }, lpWeight(ctx, 1f, if (label == "Behaviour") 0 else 8))
        }
        part("Work", p.optString("work"), 60, C.SKY)
        part("Attendance", p.optString("attendance"), 25, C.MINT)
        part("Behaviour", p.optString("behaviour"), 15, C.LILAC)
        c.addView(parts)
        val att = if (p.optBoolean("attendance_tracked")) "  •  " + p.optInt("present") + " present, " + p.optInt("late") + " late, " + p.optString("absent") + " absent" else ""
        c.addView(ctx.txt("📞 " + p.optInt("calls") + "/" + p.optInt("target_calls") + " calls  •  🎧 " + p.optString("talk_time") +
            "  •  🏠 " + p.optInt("visits") + "/" + p.optInt("target_visits") + " visits  •  🏆 " + p.optInt("bookings") + "/" + p.optInt("target_bookings") + " bookings" + att,
            11f, C.MUTED, REGULAR).apply { setPadding(0, ctx.dp(10), 0, 0) })
        val good = joinStr(p.optJSONArray("good"))
        val bad = joinStr(p.optJSONArray("bad"))
        if (good.isNotEmpty()) c.addView(ctx.txt("👍 $good", 12f, C.GREEN, BOLD).apply { setPadding(0, ctx.dp(8), 0, 0) })
        if (bad.isNotEmpty()) c.addView(ctx.txt("👎 $bad", 12f, C.RED, BOLD).apply { setPadding(0, ctx.dp(4), 0, 0) })
        if (showSalary) c.addView(ctx.txt("💰 " + p.optString("salary_hint"), 12f, salaryColor(p.optString("salary_code")), BOLD).apply { setPadding(0, ctx.dp(8), 0, 0) })
        return c
    }

    fun sectionTitle(ctx: Context, s: String): android.widget.TextView =
        ctx.txt(s, 15f, C.TEXT, BOLD).apply { setPadding(ctx.dp(4), ctx.dp(12), 0, ctx.dp(8)) }

    fun emptyCard(ctx: Context, s: String): LinearLayout = ctx.card(14).apply { addView(ctx.txt(s, 12f, C.MUTED, MEDIUM)) }

    /** Which HR tab a notification should open (by its title). */
    fun tabFor(title: String): String {
        val t = title.lowercase()
        return when {
            t.startsWith("no call for") -> "gap"
            t.startsWith("resignation") || t.startsWith("exit completed") -> "exit"
            t.contains("anonymous complaint") -> "cmp"
            t.contains("holiday") || t.contains("birthday") || t.contains("with rsb") -> "board"
            t.contains("employee of the") -> "home"
            else -> "leaves"
        }
    }
}
