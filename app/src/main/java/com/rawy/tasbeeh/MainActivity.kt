package com.rawy.tasbeeh

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val adhkar = listOf("سبحان الله", "الحمد لله", "الله أكبر")
    private val counts = IntArray(3)
    private var current = 0
    private val buttons = ArrayList<Button>()
    private lateinit var title: TextView
    private lateinit var counter: TextView
    private lateinit var total: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, radiusDp: Int, oval: Boolean = false): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        if (oval) d.setShape(GradientDrawable.OVAL) else d.setCornerRadius(dp(radiusDp).toFloat())
        return d
    }

    private fun save() {
        val e = getSharedPreferences("tasbeeh", Context.MODE_PRIVATE).edit()
        counts.forEachIndexed { i, c -> e.putInt("c$i", c) }
        e.putInt("cur", current)
        e.apply()
    }

    private fun render() {
        title.text = adhkar[current]
        counter.text = counts[current].toString()
        total.text = "المجموع: " + counts.sum()
        buttons.forEachIndexed { i, b ->
            b.background = bg(Color.parseColor(if (i == current) "#2563EB" else "#1E293B"), 14)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("tasbeeh", Context.MODE_PRIVATE)
        for (i in counts.indices) counts[i] = prefs.getInt("c$i", 0)
        current = prefs.getInt("cur", 0).coerceIn(0, adhkar.size - 1)
        window.statusBarColor = Color.parseColor("#0F172A")

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setBackgroundColor(Color.parseColor("#0F172A"))
        root.setPadding(dp(20), dp(48), dp(20), dp(24))

        title = TextView(this)
        title.textSize = 30f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        root.addView(title, LinearLayout.LayoutParams(match, wrap))

        counter = TextView(this)
        counter.textSize = 84f
        counter.setTextColor(Color.WHITE)
        counter.typeface = Typeface.DEFAULT_BOLD
        counter.gravity = Gravity.CENTER
        counter.background = bg(Color.parseColor("#2563EB"), 0, true)
        counter.setOnClickListener {
            counts[current]++
            save()
            render()
        }
        val circle = LinearLayout.LayoutParams(dp(260), dp(260))
        circle.topMargin = dp(32)
        circle.bottomMargin = dp(32)
        root.addView(counter, circle)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        adhkar.forEachIndexed { i, name ->
            val b = Button(this)
            b.text = name
            b.isAllCaps = false
            b.setTextColor(Color.WHITE)
            b.setOnClickListener {
                current = i
                save()
                render()
            }
            buttons.add(b)
            val lp = LinearLayout.LayoutParams(0, wrap, 1f)
            lp.setMargins(dp(4), 0, dp(4), 0)
            row.addView(b, lp)
        }
        root.addView(row, LinearLayout.LayoutParams(match, wrap))

        total = TextView(this)
        total.textSize = 18f
        total.setTextColor(Color.parseColor("#94A3B8"))
        total.gravity = Gravity.CENTER
        val totalLp = LinearLayout.LayoutParams(match, wrap)
        totalLp.topMargin = dp(24)
        root.addView(total, totalLp)

        val reset = Button(this)
        reset.text = "تصفير هذا الذكر"
        reset.isAllCaps = false
        reset.setTextColor(Color.parseColor("#FCA5A5"))
        reset.background = bg(Color.parseColor("#1E293B"), 14)
        reset.setOnClickListener {
            counts[current] = 0
            save()
            render()
        }
        val resetLp = LinearLayout.LayoutParams(match, wrap)
        resetLp.topMargin = dp(12)
        root.addView(reset, resetLp)

        setContentView(root)
        render()
    }
}
