package com.rsbrealestate.telecrm

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Daily coach card (v10.11): time since the last CRM call (live), calls left today, streak,
 * incentive this month, working days left, simple messages and achievements.
 */
object HrCoach {

    fun card(ctx: Context, c: JSONObject, compact: Boolean): LinearLayout {
        val box = ctx.card(16, C.NAVY, 26)

        val top = ctx.hbox().apply { gravity = Gravity.CENTER_VERTICAL }
        val left = ctx.vbox()
        left.addView(ctx.txt("LAST CRM CALL", 10f, C.GOLD, BOLD))
        val timer = ctx.txt("—", 20f, Color.WHITE, BOLD, 1)
        left.addView(timer)
        top.addView(left, lpWeight(ctx))
        val today = c.optJSONArray("today") ?: JSONArray()
        if (today.length() > 0) {
            val t = today.getJSONObject(0)
            top.addView(stat(ctx, t.optInt("done").toString() + "/" + t.optInt("target"), "calls today"))
        }
        if (c.optInt("streak") > 0) top.addView(stat(ctx, "🔥 " + c.optInt("streak"), "days on target"))
        box.addView(top)

        val row2 = ctx.hbox().apply { setPadding(0, ctx.dp(10), 0, 0) }
        row2.addView(stat(ctx, c.optJSONObject("incentive")?.optString("total_txt") ?: "₹0", "incentive this month"), lpWeight(ctx))
        row2.addView(stat(ctx, c.optInt("days_left").toString(), "working days left"), lpWeight(ctx))
        box.addView(row2)

        val msgs = c.optJSONArray("messages") ?: JSONArray()
        val n = if (compact) minOf(3, msgs.length()) else msgs.length()
        for (i in 0 until n) box.addView(ctx.txt(msgs.optString(i), 12f, Color.WHITE, MEDIUM).apply { setPadding(0, ctx.dp(6), 0, 0) })

        if (!compact) {
            section(ctx, box, "Today", c.optJSONArray("today"), false)
            section(ctx, box, c.optString("month_label"), c.optJSONArray("month"), true)
            val badges = c.optJSONArray("badges") ?: JSONArray()
            if (badges.length() > 0) {
                box.addView(ctx.txt("🏅 My achievements", 13f, C.GOLD, BOLD).apply { setPadding(0, ctx.dp(12), 0, ctx.dp(4)) })
                for (i in 0 until badges.length()) {
                    val b = badges.getJSONObject(i)
                    box.addView(ctx.txt(b.optString("icon") + "  " + b.optString("label") + "  •  " + b.optString("when"), 12f, Color.WHITE, REGULAR).apply { setPadding(0, ctx.dp(2), 0, 0) })
                }
            }
        }

        // live "x min ago"
        val last = c.optLong("last_call_ts")
        val skew = System.currentTimeMillis() / 1000 - c.optLong("server_ts", System.currentTimeMillis() / 1000)
        val idle = c.optInt("idle_min", 45)
        val tick = object : Runnable {
            override fun run() {
                if (last <= 0) { timer.text = "No call yet today"; timer.setTextColor(C.GOLD) }
                else {
                    val m = ((System.currentTimeMillis() / 1000 - skew - last) / 60).toInt()
                    timer.text = when {
                        m < 1 -> "Just now"
                        m < 60 -> "$m min ago"
                        else -> "${m / 60} h ${m % 60} min ago"
                    }
                    timer.setTextColor(if (m >= idle) Color.parseColor("#FCA5A5") else Color.WHITE)
                }
                timer.postDelayed(this, 30_000)
            }
        }
        timer.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { v.removeCallbacks(tick); v.post(tick) }
            override fun onViewDetachedFromWindow(v: View) { v.removeCallbacks(tick) }
        })
        return box
    }

    private fun stat(ctx: Context, value: String, label: String): LinearLayout = ctx.vbox().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(ctx.dp(8), 0, 0, 0)
        addView(ctx.txt(value, 17f, Color.WHITE, BOLD, 1).apply { gravity = Gravity.CENTER })
        addView(ctx.txt(label, 10f, C.GOLD, MEDIUM, 1).apply { gravity = Gravity.CENTER })
    }

    private fun section(ctx: Context, box: LinearLayout, title: String, arr: JSONArray?, month: Boolean) {
        val a = arr ?: return
        if (a.length() == 0) return
        box.addView(ctx.txt(title, 13f, C.GOLD, BOLD).apply { setPadding(0, ctx.dp(12), 0, ctx.dp(2)) })
        for (i in 0 until a.length()) {
            val it = a.getJSONObject(i)
            val met = it.optBoolean("met")
            val right = when {
                met -> if (month) "🏆 done" else "✅ done"
                month -> it.optInt("per_day").toString() + "/day needed"
                else -> it.optInt("left").toString() + (if (it.optString("unit").isNotEmpty()) " " + it.optString("unit") else "") + " left"
            }
            val row = ctx.hbox().apply { setPadding(0, ctx.dp(4), 0, ctx.dp(2)) }
            row.addView(ctx.txt(it.optString("label") + "  " + it.optInt("done") + "/" + it.optInt("target"), 12f, Color.WHITE, MEDIUM, 1), lpWeight(ctx))
            row.addView(ctx.txt(right, 12f, if (met) Color.parseColor("#86EFAC") else Color.WHITE, BOLD, 1))
            box.addView(row)
            val track = LinearLayout(ctx).apply { background = ctx.roundBg(Color.parseColor("#33FFFFFF"), 4) }
            val fill = View(ctx).apply { background = ctx.roundBg(if (met) Color.parseColor("#34D399") else C.GOLD, 4) }
            val pct = it.optInt("pct").coerceIn(0, 100)
            track.addView(fill, LinearLayout.LayoutParams(0, ctx.dp(6), pct.toFloat().coerceAtLeast(0.01f)))
            track.addView(View(ctx), LinearLayout.LayoutParams(0, ctx.dp(6), (100 - pct).toFloat().coerceAtLeast(0.01f)))
            box.addView(track, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(6)))
        }
    }
}
