package com.rawy.tasbeeh

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val adhkar = listOf("سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله", "أستغفر الله")
    private val goals = intArrayOf(33, 100, 0)
    private val counts = IntArray(5)
    private var current = 0
    private var goalIdx = 0
    private val buttons = ArrayList<Button>()
    private lateinit var title: TextView
    private lateinit var counter: TextView
    private lateinit var total: TextView
    private lateinit var hint: TextView
    private lateinit var progress: ProgressBar
    private lateinit var goalBtn: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, radiusDp: Int, oval: Boolean = false): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        if (oval) d.setShape(GradientDrawable.OVAL) else d.setCornerRadius(dp(radiusDp).toFloat())
        return d
    }

    private fun styled(text: String, fill: String, textColor: String): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setTextColor(Color.parseColor(textColor))
        b.background = bg(Color.parseColor(fill), 14)
        return b
    }

    private fun save() {
        val e = getSharedPreferences("tasbeeh", Context.MODE_PRIVATE).edit()
        counts.forEachIndexed { i, c -> e.putInt("c$i", c) }
        e.putInt("cur", current)
        e.putInt("goal", goalIdx)
        e.apply()
    }

    private fun render() {
        val goal = goals[goalIdx]
        val c = counts[current]
        title.text = adhkar[current]
        counter.text = c.toString()
        goalBtn.text = "الهدف: " + (if (goal == 0) "حر" else goal.toString())
        if (goal > 0) {
            progress.visibility = android.view.View.VISIBLE
            progress.max = goal
            progress.progress = c % goal
            hint.text = "الجولة: " + (c % goal) + " / " + goal + "  •  جولات مكتملة: " + (c / goal)
        } else {
            progress.visibility = android.view.View.INVISIBLE
            hint.text = "بلا هدف محدد"
        }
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
        goalIdx = prefs.getInt("goal", 0).coerceIn(0, goals.size - 1)
        window.statusBarColor = Color.parseColor("#0F172A")

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(dp(20), dp(40), dp(20), dp(24))

        title = TextView(this)
        title.textSize = 30f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD
        title.gravity = Gravity.CENTER
        root.addView(title, LinearLayout.LayoutParams(match, wrap))

        counter = TextView(this)
        counter.textSize = 80f
        counter.setTextColor(Color.WHITE)
        counter.typeface = Typeface.DEFAULT_BOLD
        counter.gravity = Gravity.CENTER
        counter.background = bg(Color.parseColor("#2563EB"), 0, true)
        counter.setOnClickListener {
            counts[current]++
            val goal = goals[goalIdx]
            if (goal > 0 && counts[current] % goal == 0) {
                counter.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                Toast.makeText(this, "أتممت $goal ✓", Toast.LENGTH_SHORT).show()
            } else {
                counter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            save()
            render()
        }
        val circle = LinearLayout.LayoutParams(dp(240), dp(240))
        circle.topMargin = dp(24)
        circle.bottomMargin = dp(16)
        root.addView(counter, circle)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.progressTintList = ColorStateList.valueOf(Color.parseColor("#4ADE80"))
        root.addView(progress, LinearLayout.LayoutParams(match, dp(10)))

        hint = TextView(this)
        hint.textSize = 15f
        hint.setTextColor(Color.parseColor("#94A3B8"))
        hint.gravity = Gravity.CENTER
        val hintLp = LinearLayout.LayoutParams(match, wrap)
        hintLp.topMargin = dp(8)
        root.addView(hint, hintLp)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        adhkar.forEachIndexed { i, name ->
            val b = styled(name, "#1E293B", "#FFFFFF")
            b.setOnClickListener {
                current = i
                save()
                render()
            }
            buttons.add(b)
            val lp = LinearLayout.LayoutParams(wrap, wrap)
            lp.setMargins(dp(4), 0, dp(4), 0)
            row.addView(b, lp)
        }
        val scroller = HorizontalScrollView(this)
        scroller.isHorizontalScrollBarEnabled = false
        scroller.addView(row)
        val scrollLp = LinearLayout.LayoutParams(match, wrap)
        scrollLp.topMargin = dp(20)
        root.addView(scroller, scrollLp)

        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        goalBtn = styled("", "#1E293B", "#93C5FD")
        goalBtn.setOnClickListener {
            goalIdx = (goalIdx + 1) % goals.size
            save()
            render()
        }
        val undo = styled("تراجع −1", "#1E293B", "#FDE68A")
        undo.setOnClickListener {
            if (counts[current] > 0) counts[current]--
            save()
            render()
        }
        val reset = styled("تصفير", "#1E293B", "#FCA5A5")
        reset.setOnClickListener {
            counts[current] = 0
            save()
            render()
        }
        for (b in listOf(goalBtn, undo, reset)) {
            val lp = LinearLayout.LayoutParams(0, wrap, 1f)
            lp.setMargins(dp(4), 0, dp(4), 0)
            actions.addView(b, lp)
        }
        val actionsLp = LinearLayout.LayoutParams(match, wrap)
        actionsLp.topMargin = dp(12)
        root.addView(actions, actionsLp)

        total = TextView(this)
        total.textSize = 18f
        total.setTextColor(Color.parseColor("#94A3B8"))
        total.gravity = Gravity.CENTER
        val totalLp = LinearLayout.LayoutParams(match, wrap)
        totalLp.topMargin = dp(20)
        root.addView(total, totalLp)

        val version = TextView(this)
        val ver = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        version.text = "الإصدار $ver"
        version.textSize = 12f
        version.setTextColor(Color.parseColor("#64748B"))
        version.gravity = Gravity.CENTER
        val verLp = LinearLayout.LayoutParams(match, wrap)
        verLp.topMargin = dp(8)
        root.addView(version, verLp)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#0F172A"))
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
        render()
    }
}
