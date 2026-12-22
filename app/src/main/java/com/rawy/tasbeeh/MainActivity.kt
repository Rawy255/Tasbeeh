package com.rawy.tasbeeh

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    private var inAdhkar = false
    private var adhkarEvening = false
    private var adhkarIdx = 0
    private var showCompletion = false
    private var adhkarDateLoaded = ""

    private var audioRenderFn: (() -> Unit)? = null
    private var adhkarRefreshIfNewDayFn: (() -> Unit)? = null
    private var audioReceiverRegistered = false
    private var backCallback: Any? = null

    private val audioStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioService.ACTION_STATE_CHANGED) {
                audioRenderFn?.invoke()
            }
        }
    }

    companion object {
        private const val KEY_IN_ADHKAR = "in_adhkar"
        private const val KEY_ADHKAR_EVENING = "adhkar_evening"
        private const val KEY_ADHKAR_IDX = "adhkar_idx"
        private const val KEY_SHOW_COMPLETION = "show_completion"
        private const val REQ_NOTIF = 1
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bg(color: Int, radiusDp: Int, oval: Boolean = false, ripple: Boolean = false): Drawable {
        val d = GradientDrawable()
        d.setColor(color)
        if (oval) d.setShape(GradientDrawable.OVAL) else d.setCornerRadius(dp(radiusDp).toFloat())
        return if (ripple) {
            RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), d, d)
        } else {
            d
        }
    }

    private fun styled(text: String, fill: String, textColor: String): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setTextColor(Color.parseColor(textColor))
        b.background = bg(Color.parseColor(fill), 14, ripple = true)
        return b
    }

    private fun applyInsets(view: View, horizDp: Int, topDp: Int, bottomDp: Int) {
        val baseH = dp(horizDp)
        val baseTop = dp(topDp)
        val baseBottom = dp(bottomDp)
        view.setPadding(baseH, baseTop, baseH, baseBottom)
        view.setOnApplyWindowInsetsListener { v, insets ->
            val topInset: Int
            val bottomInset: Int
            val leftInset: Int
            val rightInset: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                topInset = sys.top
                bottomInset = sys.bottom
                leftInset = sys.left
                rightInset = sys.right
            } else {
                @Suppress("DEPRECATION")
                topInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottomInset = insets.systemWindowInsetBottom
                @Suppress("DEPRECATION")
                leftInset = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                rightInset = insets.systemWindowInsetRight
            }
            v.setPadding(baseH + leftInset, baseTop + topInset, baseH + rightInset, baseBottom + bottomInset)
            insets
        }
        view.requestApplyInsets()
    }

    private fun updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        if (inAdhkar && backCallback == null) {
            val cb = OnBackInvokedCallback { showCounter() }
            backCallback = cb
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        } else if (!inAdhkar && backCallback != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
            backCallback = null
        }
    }

    private fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
        }
    }

    private fun todayString(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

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
        counter.contentDescription = "${adhkar[current]}، العدد الحالي $c، اضغط للزيادة"
        goalBtn.text = "الهدف: " + (if (goal == 0) "حر" else goal.toString())
        if (goal > 0) {
            progress.visibility = View.VISIBLE
            progress.max = goal
            progress.progress = c % goal
            hint.text = "الجولة: " + (c % goal) + " / " + goal + "  •  جولات مكتملة: " + (c / goal)
        } else {
            progress.visibility = View.INVISIBLE
            hint.text = "بلا هدف محدد"
        }
        total.text = "المجموع: " + counts.sum()
        buttons.forEachIndexed { i, b ->
            b.background = bg(Color.parseColor(if (i == current) "#2563EB" else "#1E293B"), 14, ripple = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null && savedInstanceState.getBoolean(KEY_IN_ADHKAR, false)) {
            adhkarEvening = savedInstanceState.getBoolean(KEY_ADHKAR_EVENING, false)
            adhkarIdx = savedInstanceState.getInt(KEY_ADHKAR_IDX, 0)
            showCompletion = savedInstanceState.getBoolean(KEY_SHOW_COMPLETION, false)
            showAdhkar(adhkarEvening, restoreIdx = adhkarIdx, restoreCompletion = showCompletion)
        } else {
            showCounter()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IN_ADHKAR, inAdhkar)
        outState.putBoolean(KEY_ADHKAR_EVENING, adhkarEvening)
        outState.putInt(KEY_ADHKAR_IDX, adhkarIdx)
        outState.putBoolean(KEY_SHOW_COMPLETION, showCompletion)
    }

    override fun onStart() {
        super.onStart()
        if (!audioReceiverRegistered) {
            val filter = IntentFilter(AudioService.ACTION_STATE_CHANGED)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(audioStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(audioStateReceiver, filter)
            }
            audioReceiverRegistered = true
        }
        audioRenderFn?.invoke()
    }

    override fun onResume() {
        super.onResume()
        if (inAdhkar) {
            adhkarRefreshIfNewDayFn?.invoke()
        }
        audioRenderFn?.invoke()
    }

    override fun onStop() {
        if (audioReceiverRegistered) {
            try {
                unregisterReceiver(audioStateReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
            audioReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback as OnBackInvokedCallback)
            backCallback = null
        }
        audioRenderFn = null
        adhkarRefreshIfNewDayFn = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inAdhkar) showCounter() else super.onBackPressed()
    }

    private fun showCounter() {
        inAdhkar = false
        audioRenderFn = null
        adhkarRefreshIfNewDayFn = null
        updateBackCallback()
        buttons.clear()
        val prefs = getSharedPreferences("tasbeeh", Context.MODE_PRIVATE)
        for (i in counts.indices) counts[i] = prefs.getInt("c$i", 0)
        current = prefs.getInt("cur", 0).coerceIn(0, adhkar.size - 1)
        goalIdx = prefs.getInt("goal", 0).coerceIn(0, goals.size - 1)
        val bgColor = Color.parseColor("#0F172A")
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER_HORIZONTAL
        applyInsets(root, horizDp = 20, topDp = 24, bottomDp = 24)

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
        counter.isClickable = true
        counter.isFocusable = true
        counter.background = bg(Color.parseColor("#2563EB"), 0, oval = true, ripple = true)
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
            if (counts[current] == 0) {
                Toast.makeText(this, "العداد صفر أصلاً", Toast.LENGTH_SHORT).show()
            } else {
                AlertDialog.Builder(this)
                    .setTitle("تصفير العداد؟")
                    .setMessage("سيتم تصفير عداد «" + adhkar[current] + "» وهو الآن " + counts[current] + ".")
                    .setPositiveButton("تصفير") { _, _ ->
                        counts[current] = 0
                        save()
                        render()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
        for (b in listOf(goalBtn, undo, reset)) {
            val lp = LinearLayout.LayoutParams(0, wrap, 1f)
            lp.setMargins(dp(4), 0, dp(4), 0)
            actions.addView(b, lp)
        }
        val actionsLp = LinearLayout.LayoutParams(match, wrap)
        actionsLp.topMargin = dp(12)
        root.addView(actions, actionsLp)

        val adhkarRow = LinearLayout(this)
        adhkarRow.orientation = LinearLayout.HORIZONTAL
        val morningBtn = styled("أذكار الصباح", "#14532D", "#BBF7D0")
        morningBtn.setOnClickListener { showAdhkar(false) }
        val eveningBtn = styled("أذكار المساء", "#312E81", "#C7D2FE")
        eveningBtn.setOnClickListener { showAdhkar(true) }
        for (b in listOf(morningBtn, eveningBtn)) {
            val lp = LinearLayout.LayoutParams(0, wrap, 1f)
            lp.setMargins(dp(4), 0, dp(4), 0)
            adhkarRow.addView(b, lp)
        }
        val adhkarLp = LinearLayout.LayoutParams(match, wrap)
        adhkarLp.topMargin = dp(20)
        root.addView(adhkarRow, adhkarLp)

        total = TextView(this)
        total.textSize = 18f
        total.setTextColor(Color.parseColor("#94A3B8"))
        total.gravity = Gravity.CENTER
        val totalLp = LinearLayout.LayoutParams(match, wrap)
        totalLp.topMargin = dp(20)
        root.addView(total, totalLp)

        val version = TextView(this)
        val ver = try {
            if (Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).versionName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionName
            } ?: "?"
        } catch (_: Exception) {
            "?"
        }
        version.text = "الإصدار $ver"
        version.textSize = 12f
        version.setTextColor(Color.parseColor("#64748B"))
        version.gravity = Gravity.CENTER
        val verLp = LinearLayout.LayoutParams(match, wrap)
        verLp.topMargin = dp(8)
        root.addView(version, verLp)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bgColor)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
        render()
    }

    private fun adhkarList(evening: Boolean): List<Pair<String, Int>> {
        val list = ArrayList<Pair<String, Int>>()
        list.add("آية الكرسي: الله لا إله إلا هو الحي القيوم، لا تأخذه سنة ولا نوم، له ما في السماوات وما في الأرض، من ذا الذي يشفع عنده إلا بإذنه، يعلم ما بين أيديهم وما خلفهم، ولا يحيطون بشيء من علمه إلا بما شاء، وسع كرسيه السماوات والأرض، ولا يئوده حفظهما، وهو العلي العظيم" to 1)
        list.add("سورة الإخلاص: قل هو الله أحد، الله الصمد، لم يلد ولم يولد، ولم يكن له كفواً أحد" to 3)
        list.add("سورة الفلق: قل أعوذ برب الفلق، من شر ما خلق، ومن شر غاسق إذا وقب، ومن شر النفاثات في العقد، ومن شر حاسد إذا حسد" to 3)
        list.add("سورة الناس: قل أعوذ برب الناس، ملك الناس، إله الناس، من شر الوسواس الخناس، الذي يوسوس في صدور الناس، من الجنة والناس" to 3)
        if (evening) {
            list.add("أمسينا وأمسى الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير، رب أسألك خير ما في هذه الليلة وخير ما بعدها، وأعوذ بك من شر ما في هذه الليلة وشر ما بعدها، رب أعوذ بك من الكسل وسوء الكبر، رب أعوذ بك من عذاب في النار وعذاب في القبر" to 1)
            list.add("اللهم بك أمسينا، وبك أصبحنا، وبك نحيا، وبك نموت، وإليك المصير" to 1)
        } else {
            list.add("أصبحنا وأصبح الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير، رب أسألك خير ما في هذا اليوم وخير ما بعده، وأعوذ بك من شر ما في هذا اليوم وشر ما بعده، رب أعوذ بك من الكسل وسوء الكبر، رب أعوذ بك من عذاب في النار وعذاب في القبر" to 1)
            list.add("اللهم بك أصبحنا، وبك أمسينا، وبك نحيا، وبك نموت، وإليك النشور" to 1)
        }
        list.add("سيد الاستغفار: اللهم أنت ربي لا إله إلا أنت، خلقتني وأنا عبدك، وأنا على عهدك ووعدك ما استطعت، أعوذ بك من شر ما صنعت، أبوء لك بنعمتك علي، وأبوء بذنبي فاغفر لي، فإنه لا يغفر الذنوب إلا أنت" to 1)
        val ashhad = if (evening) "أمسيت" else "أصبحت"
        list.add("اللهم إني $ashhad أشهدك، وأشهد حملة عرشك، وملائكتك، وجميع خلقك، أنك أنت الله لا إله إلا أنت وحدك لا شريك لك، وأن محمداً عبدك ورسولك" to 4)
        val ni3ma = if (evening) "أمسى" else "أصبح"
        list.add("اللهم ما $ni3ma بي من نعمة أو بأحد من خلقك فمنك وحدك لا شريك لك، فلك الحمد ولك الشكر" to 1)
        if (!evening) list.add("اللهم إني أسألك علماً نافعاً، ورزقاً طيباً، وعملاً متقبلاً" to 1)
        if (evening) list.add("أعوذ بكلمات الله التامات من شر ما خلق" to 3)
        list.add("بسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء وهو السميع العليم" to 3)
        list.add("رضيت بالله رباً، وبالإسلام ديناً، وبمحمد صلى الله عليه وسلم نبياً" to 3)
        list.add("اللهم عافني في بدني، اللهم عافني في سمعي، اللهم عافني في بصري، لا إله إلا أنت. اللهم إني أعوذ بك من الكفر والفقر، وأعوذ بك من عذاب القبر، لا إله إلا أنت" to 3)
        list.add("حسبي الله لا إله إلا هو، عليه توكلت وهو رب العرش العظيم" to 7)
        list.add("يا حي يا قيوم برحمتك أستغيث، أصلح لي شأني كله، ولا تكلني إلى نفسي طرفة عين" to 1)
        val fitra = if (evening) "أمسينا" else "أصبحنا"
        list.add("$fitra على فطرة الإسلام، وعلى كلمة الإخلاص، وعلى دين نبينا محمد صلى الله عليه وسلم، وعلى ملة أبينا إبراهيم حنيفاً مسلماً وما كان من المشركين" to 1)
        if (!evening) list.add("سبحان الله وبحمده عدد خلقه، ورضا نفسه، وزنة عرشه، ومداد كلماته" to 3)
        list.add("اللهم إني أسألك العفو والعافية في الدنيا والآخرة، اللهم إني أسألك العفو والعافية في ديني ودنياي وأهلي ومالي، اللهم استر عوراتي وآمن روعاتي، اللهم احفظني من بين يدي ومن خلفي وعن يميني وعن شمالي ومن فوقي، وأعوذ بعظمتك أن أغتال من تحتي" to 1)
        list.add("لا إله إلا الله وحده لا شريك له، له الملك وله الحمد، وهو على كل شيء قدير" to 10)
        list.add("سبحان الله وبحمده" to 100)
        list.add("اللهم صل وسلم على نبينا محمد" to 10)
        return list
    }

    private fun showAdhkar(
        evening: Boolean,
        restoreIdx: Int? = null,
        restoreCompletion: Boolean? = null
    ) {
        inAdhkar = true
        adhkarEvening = evening
        updateBackCallback()
        val items = adhkarList(evening)
        val prefix = if (evening) "e_" else "m_"
        val key = if (evening) "evening" else "morning"
        val prefs = getSharedPreferences("tasbeeh", Context.MODE_PRIVATE)
        adhkarDateLoaded = todayString()
        val counts = IntArray(items.size)
        if (prefs.getString(prefix + "date", "") == adhkarDateLoaded) {
            for (i in items.indices) counts[i] = prefs.getInt(prefix + i, 0).coerceIn(0, items[i].second)
        }
        fun saveAdhkar() {
            val e = prefs.edit()
            e.putString(prefix + "date", adhkarDateLoaded)
            counts.forEachIndexed { i, c -> e.putInt(prefix + i, c) }
            e.apply()
        }
        val firstIncomplete = items.indices.firstOrNull { counts[it] < items[it].second }
        adhkarIdx = restoreIdx?.coerceIn(0, items.size - 1) ?: (firstIncomplete ?: 0)
        showCompletion = restoreCompletion ?: (firstIncomplete == null)

        val bgColor = Color.parseColor(if (evening) "#111827" else "#0C1A12")
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor

        val palette = if (evening) {
            listOf("#312E81", "#4C1D95", "#701A75", "#1E3A8A", "#134E4A", "#581C87")
        } else {
            listOf("#14532D", "#7C2D12", "#713F12", "#134E4A", "#1E3A8A", "#831843")
        }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        applyInsets(root, horizDp = 20, topDp = 24, bottomDp = 24)

        val head = TextView(this)
        head.text = if (evening) "أذكار المساء" else "أذكار الصباح"
        head.textSize = 28f
        head.setTextColor(Color.WHITE)
        head.typeface = Typeface.DEFAULT_BOLD
        head.gravity = Gravity.CENTER
        root.addView(head, LinearLayout.LayoutParams(match, wrap))

        val prog = TextView(this)
        prog.textSize = 15f
        prog.setTextColor(Color.parseColor("#94A3B8"))
        prog.gravity = Gravity.CENTER
        val progLp = LinearLayout.LayoutParams(match, wrap)
        progLp.topMargin = dp(8)
        root.addView(prog, progLp)

        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        bar.progressTintList = ColorStateList.valueOf(Color.parseColor("#4ADE80"))
        bar.max = items.size
        val barLp = LinearLayout.LayoutParams(match, dp(10))
        barLp.topMargin = dp(8)
        root.addView(bar, barLp)

        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        val back = styled("رجوع للمسبحة", "#1E293B", "#93C5FD")
        back.setOnClickListener { showCounter() }
        val resetAll = styled("تصفير الأذكار", "#1E293B", "#FCA5A5")
        nav.addView(back, LinearLayout.LayoutParams(0, wrap, 1f))
        val resetLp = LinearLayout.LayoutParams(0, wrap, 1f)
        resetLp.setMargins(dp(8), 0, 0, 0)
        nav.addView(resetAll, resetLp)
        val navLp = LinearLayout.LayoutParams(match, wrap)
        navLp.topMargin = dp(12)
        root.addView(nav, navLp)

        val audioRow = LinearLayout(this)
        audioRow.orientation = LinearLayout.HORIZONTAL
        val audioBtn = styled("", "#14532D", "#BBF7D0")
        val stopBtn = styled("إيقاف الصوت", "#1E293B", "#FCA5A5")
        stopBtn.contentDescription = "إيقاف تشغيل الأذكار الصوتية"
        fun renderAudio() {
            val isThisTrack = AudioService.currentKey == key
            audioBtn.text = when {
                isThisTrack && AudioService.state == AudioService.STATE_LOADING -> "جاري التحضير..."
                isThisTrack && AudioService.state == AudioService.STATE_PLAYING -> "إيقاف مؤقت ⏸"
                isThisTrack && AudioService.state == AudioService.STATE_PAUSED -> "استئناف الصوت ▶"
                else -> "تشغيل الصوت ▶"
            }
            audioBtn.isEnabled = !(isThisTrack && AudioService.state == AudioService.STATE_LOADING)
            stopBtn.isEnabled = AudioService.state != AudioService.STATE_STOPPED
            stopBtn.alpha = if (stopBtn.isEnabled) 1f else 0.5f
        }
        audioBtn.setOnClickListener {
            val isThisTrack = AudioService.currentKey == key
            when {
                isThisTrack && AudioService.state == AudioService.STATE_PLAYING ->
                    AudioService.send(this, AudioService.ACTION_PAUSE)
                isThisTrack && AudioService.state == AudioService.STATE_PAUSED ->
                    AudioService.send(this, AudioService.ACTION_RESUME)
                else -> {
                    ensureNotificationPermissionIfNeeded()
                    AudioService.send(this, AudioService.ACTION_PLAY, evening)
                }
            }
            renderAudio()
        }
        stopBtn.setOnClickListener {
            AudioService.send(this, AudioService.ACTION_STOP)
            renderAudio()
        }
        audioRenderFn = { renderAudio() }
        renderAudio()
        audioRow.addView(audioBtn, LinearLayout.LayoutParams(0, wrap, 2f))
        val stopLp = LinearLayout.LayoutParams(0, wrap, 1f)
        stopLp.setMargins(dp(8), 0, 0, 0)
        audioRow.addView(stopBtn, stopLp)
        val audioLp = LinearLayout.LayoutParams(match, wrap)
        audioLp.topMargin = dp(12)
        root.addView(audioRow, audioLp)

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER
        card.minimumHeight = dp(320)
        card.setPadding(dp(24), dp(28), dp(24), dp(28))
        card.isClickable = true
        card.isFocusable = true
        val cardText = TextView(this)
        cardText.setTextColor(Color.WHITE)
        cardText.gravity = Gravity.CENTER
        cardText.setLineSpacing(dp(8).toFloat(), 1f)
        card.addView(cardText, LinearLayout.LayoutParams(match, wrap))
        val cardLp = LinearLayout.LayoutParams(match, wrap)
        cardLp.topMargin = dp(16)
        root.addView(card, cardLp)

        val countBtn = styled("", "#2563EB", "#FFFFFF")
        countBtn.textSize = 22f
        val countLp = LinearLayout.LayoutParams(match, dp(72))
        countLp.topMargin = dp(16)
        root.addView(countBtn, countLp)

        val moveRow = LinearLayout(this)
        moveRow.orientation = LinearLayout.HORIZONTAL
        val prevBtn = styled("السابق", "#1E293B", "#93C5FD")
        val nextBtn = styled("التالي", "#1E293B", "#93C5FD")
        moveRow.addView(prevBtn, LinearLayout.LayoutParams(0, wrap, 1f))
        val nextLp = LinearLayout.LayoutParams(0, wrap, 1f)
        nextLp.setMargins(dp(8), 0, 0, 0)
        moveRow.addView(nextBtn, nextLp)
        val moveLp = LinearLayout.LayoutParams(match, wrap)
        moveLp.topMargin = dp(12)
        root.addView(moveRow, moveLp)

        fun renderCard() {
            val done = items.indices.count { counts[it] >= items[it].second }
            bar.progress = done
            if (showCompletion && done >= items.size) {
                prog.text = "أنجزت " + items.size + " من " + items.size
                val grad = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#14532D"), Color.parseColor("#052E16"))
                ).apply { cornerRadius = dp(24).toFloat() }
                card.background = grad
                cardText.text = "أتممت " + (if (evening) "أذكار المساء" else "أذكار الصباح") + "\nتقبل الله منك ✓"
                cardText.textSize = 26f
                card.contentDescription = cardText.text
                countBtn.text = "مراجعة الأذكار"
                countBtn.background = bg(Color.parseColor("#14532D"), 16, ripple = true)
                moveRow.visibility = View.INVISIBLE
                return
            }
            moveRow.visibility = View.VISIBLE
            val item = items[adhkarIdx]
            prog.text = "الذكر " + (adhkarIdx + 1) + " من " + items.size + "  •  أنجزت $done"
            val grad = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor(palette[adhkarIdx % palette.size]), Color.parseColor("#0F172A"))
            ).apply { cornerRadius = dp(24).toFloat() }
            card.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#22FFFFFF")), grad, grad)
            cardText.text = item.first
            cardText.textSize = when {
                item.first.length > 320 -> 19f
                item.first.length > 160 -> 21f
                else -> 25f
            }
            card.contentDescription = "${item.first}، التكرار ${counts[adhkarIdx]} من ${item.second}"
            if (counts[adhkarIdx] >= item.second) {
                countBtn.text = "تم ✓  " + counts[adhkarIdx] + " / " + item.second
                countBtn.background = bg(Color.parseColor("#14532D"), 16, ripple = true)
            } else {
                countBtn.text = "عدّ: " + counts[adhkarIdx] + " / " + item.second
                countBtn.background = bg(Color.parseColor("#2563EB"), 16, ripple = true)
            }
            prevBtn.isEnabled = adhkarIdx > 0
            prevBtn.alpha = if (prevBtn.isEnabled) 1f else 0.45f
            nextBtn.isEnabled = adhkarIdx < items.size - 1
            nextBtn.alpha = if (nextBtn.isEnabled) 1f else 0.45f
        }

        adhkarRefreshIfNewDayFn = {
            val now = todayString()
            if (now != adhkarDateLoaded) {
                adhkarDateLoaded = now
                counts.fill(0)
                adhkarIdx = 0
                showCompletion = false
                renderCard()
            }
        }

        countBtn.setOnClickListener {
            val allDone = items.indices.all { counts[it] >= items[it].second }
            if (showCompletion && allDone) {
                showCompletion = false
                adhkarIdx = 0
                renderCard()
                return@setOnClickListener
            }
            if (counts[adhkarIdx] < items[adhkarIdx].second) {
                counts[adhkarIdx]++
                countBtn.performHapticFeedback(
                    if (counts[adhkarIdx] >= items[adhkarIdx].second) HapticFeedbackConstants.LONG_PRESS
                    else HapticFeedbackConstants.VIRTUAL_KEY
                )
                saveAdhkar()
                if (counts[adhkarIdx] >= items[adhkarIdx].second) {
                    val next = items.indices.firstOrNull { it > adhkarIdx && counts[it] < items[it].second }
                        ?: items.indices.firstOrNull { counts[it] < items[it].second }
                    if (next != null) {
                        adhkarIdx = next
                    } else {
                        showCompletion = true
                        Toast.makeText(this, "أتممت الأذكار، تقبل الله منك ✓", Toast.LENGTH_LONG).show()
                    }
                }
                renderCard()
            }
        }
        val decrementCurrent: () -> Boolean = {
            if (!showCompletion && counts[adhkarIdx] > 0) {
                counts[adhkarIdx]--
                saveAdhkar()
                renderCard()
                true
            } else {
                false
            }
        }
        countBtn.setOnLongClickListener { decrementCurrent() }
        card.setOnClickListener {
            if (!showCompletion) countBtn.performClick()
        }
        card.setOnLongClickListener { decrementCurrent() }
        prevBtn.setOnClickListener {
            if (adhkarIdx > 0) {
                adhkarIdx--
                renderCard()
            }
        }
        nextBtn.setOnClickListener {
            if (adhkarIdx < items.size - 1) {
                adhkarIdx++
                renderCard()
            }
        }
        resetAll.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("تصفير الأذكار؟")
                .setMessage("سيتم تصفير تقدم " + (if (evening) "أذكار المساء" else "أذكار الصباح") + " كله.")
                .setPositiveButton("تصفير") { _, _ ->
                    counts.fill(0)
                    showCompletion = false
                    adhkarIdx = 0
                    saveAdhkar()
                    renderCard()
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }
        renderCard()
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(bgColor)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }
}
