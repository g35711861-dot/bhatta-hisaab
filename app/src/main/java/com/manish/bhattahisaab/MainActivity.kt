package com.manish.bhattahisaab

import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import android.Manifest
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.FileProvider

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
                NotificationChannel("rem", "याद दिलाना", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = android.app.Notification.Builder(ctx, "rem")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("भट्ठा हिसाब")
                .setContentText("आज की पथाई और खर्च लिखना बाकी है क्या?")
                .setContentIntent(open).setAutoCancel(true).build()
            nm.notify(7, n)
        } catch (e: Exception) { }
    }
}

class BarChart(ctx: Context, private val labels: List<String>, private val values: List<Double>,
               private val barColor: Int, private val textColor: Int) : View(ctx) {
    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (150 * resources.displayMetrics.density).toInt())
    }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (values.isEmpty()) return
        val max = (values.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
        val bw = width.toFloat() / values.size
        val p = Paint(Paint.ANTI_ALIAS_FLAG); val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = textColor; tp.textSize = 11f * resources.displayMetrics.density; tp.textAlign = Paint.Align.CENTER
        for (i in values.indices) {
            val bh = ((height - 50) * (values[i] / max)).toFloat()
            p.color = barColor
            val r = android.graphics.RectF(i * bw + bw * 0.18f, height - 30 - bh, (i + 1) * bw - bw * 0.18f, height - 30f)
            c.drawRoundRect(r, 8f, 8f, p)
            c.drawText(labels.getOrElse(i) { "" }, i * bw + bw / 2, height - 8f, tp)
            if (values[i] > 0) c.drawText(Fmt.num(values[i]), i * bw + bw / 2, height - 38 - bh, tp)
        }
    }
}

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private var tab = "home"
    private var expMode = "kiln"      // kiln | personal
    private var reportRange = "month" // day | week | month
    private var searchQ = ""
    private var unlocked = false
    private var expFilter = "all" // all | today | month
    private var rangeFrom = ""
    private var rangeTo = ""
    private var pendingPhotoUri: Uri? = null
    companion object { const val REQ_CAMERA = 41; const val REQ_GALLERY = 42; const val REQ_RESTORE = 43; const val REQ_MIC = 44 }

    // theme
    private val dark get() = store.getBool("dark", true)
    private val bg get() = if (dark) Color.parseColor("#14100D") else Color.parseColor("#FFF7ED")
    private val cardC get() = if (dark) Color.parseColor("#221A14") else Color.WHITE
    private val card2 get() = if (dark) Color.parseColor("#2C2118") else Color.parseColor("#FFEDD5")
    private val txt get() = if (dark) Color.parseColor("#FFF7ED") else Color.parseColor("#1C1005")
    private val mut get() = if (dark) Color.parseColor("#C9B8A6") else Color.parseColor("#7C5A3A")
    private val orange = Color.parseColor("#E8641B")
    private val amber = Color.parseColor("#F59E0B")
    private val green = Color.parseColor("#22C55E")
    private val red = Color.parseColor("#EF4444")
    private val blue = Color.parseColor("#38BDF8")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, r: Int = 18): GradientDrawable =
        GradientDrawable().apply { setColor(c); cornerRadius = dp(r).toFloat() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            try { store.putStr("lastError", e.toString() + "\n" + e.stackTrace.take(6).joinToString("\n")) } catch (_: Exception) {}
        }
        try { buildUi() } catch (e: Exception) {
            store.putStr("lastError", e.toString())
            Toast.makeText(this, "दिक्कत: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }
        // header
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(12), dp(8))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(tv("🧱 " + store.getStr("kilnName", "भट्ठा हिसाब"), 21, txt, true))
        titles.addView(tv(Fmt.pretty(Fmt.today()) + "  •  रोज़ का हिसाब", 12, mut))
        head.addView(iconBtn("☰") { menuDialog() })
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(iconBtn("📷") { photoEntryDialog() })
        head.addView(iconBtn("🔍") { searchDialog() })
        head.addView(iconBtn(if (dark) "☀️" else "🌙") { store.putBool("dark", !dark); buildUi() })
        root.addView(head)
        scroll = ScrollView(this)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(4), dp(14), dp(90)) }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        // bottom nav
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setBackgroundColor(cardC); setPadding(dp(4), dp(6), dp(4), dp(10))
        }
        val tabs = listOf("home" to "🏠\nहोम", "prod" to "🧱\nपथाई", "workers" to "👷\nमजदूर",
            "exp" to "🧾\nखर्च", "report" to "📊\nरिपोर्ट")
        for ((k, label) in tabs) {
            val b = TextView(this).apply {
                text = label; gravity = Gravity.CENTER; textSize = 11f
                setTextColor(if (tab == k) orange else mut)
                typeface = if (tab == k) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setPadding(0, dp(4), 0, dp(4))
                if (tab == k) background = round(card2, 12)
                setOnClickListener { tab = k; searchQ = ""; render(); refreshNav(nav, tabs) }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(nav)
        setContentView(root)
        val pin = store.getStr("pin")
        if (pin.isNotEmpty() && !unlocked) pinLock(pin) else render()
    }
    private fun refreshNav(nav: LinearLayout, tabs: List<Pair<String, String>>) {
        for (i in tabs.indices) {
            val b = nav.getChildAt(i) as TextView
            b.setTextColor(if (tab == tabs[i].first) orange else mut)
            b.background = if (tab == tabs[i].first) round(card2, 12) else null
        }
    }
    private fun pinLock(pin: String) {
        val input = EditText(this).apply { hint = "PIN डालो"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD; gravity = Gravity.CENTER }
        AlertDialog.Builder(this).setTitle("🔒 PIN डालो").setView(input).setCancelable(false)
            .setPositiveButton("खोलो") { _, _ ->
                if (input.text.toString() == pin) { unlocked = true; render() }
                else { Toast.makeText(this, "PIN गलत है", Toast.LENGTH_SHORT).show(); pinLock(pin) }
            }.show()
    }

    // ---------- UI helpers ----------
    private fun tv(t: String, size: Int = 14, color: Int = txt, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = t; textSize = size.toFloat(); setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    private fun iconBtn(t: String, click: () -> Unit): TextView = TextView(this).apply {
        text = t; textSize = 19f; gravity = Gravity.CENTER; setPadding(dp(8), dp(6), dp(8), dp(6))
        background = round(cardC, 12)
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) }
        setOnClickListener { click() }
    }
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = round(cardC); setPadding(dp(14), dp(12), dp(14), dp(12))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
    }
    private fun row(vararg views: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEach { addView(it) }
    }
    private fun spacer(h: Int = 8) = View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(h)) }
    private fun btn(t: String, color: Int = orange, click: () -> Unit): Button = Button(this).apply {
        text = t; setTextColor(Color.WHITE); textSize = 14f; isAllCaps = false
        background = round(color, 14); setPadding(dp(14), dp(10), dp(14), dp(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        setOnClickListener { click() }
    }
    private fun smallBtn(t: String, color: Int, click: () -> Unit): TextView = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        background = round(color, 10); setPadding(dp(10), dp(6), dp(10), dp(6))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6); topMargin = dp(4) }
        setOnClickListener { click() }
    }
    private fun chipRow(options: List<Pair<String, String>>, selected: String, pick: (String) -> Unit): LinearLayout {
        val l = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((k, label) in options) {
            val c = TextView(this).apply {
                text = label; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(if (k == selected) Color.WHITE else txt)
                background = round(if (k == selected) orange else card2, 20)
                setPadding(dp(14), dp(7), dp(14), dp(7))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8); topMargin = dp(8) }
                setOnClickListener { pick(k) }
            }
            l.addView(c)
        }
        return l
    }
    private fun statCard(label: String, value: String, sub: String, color: Int): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = round(cardC); setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6); topMargin = dp(8) }
        }
        c.addView(tv(label, 12, mut))
        c.addView(tv(value, 20, color, true))
        if (sub.isNotEmpty()) c.addView(tv(sub, 11, mut))
        return c
    }
    private fun empty(t: String) {
        val c = card(); c.addView(tv(t, 14, mut)); content.addView(c)
    }
    private fun confirm(t: String, yes: () -> Unit) {
        AlertDialog.Builder(this).setMessage(t)
            .setPositiveButton("हाँ") { _, _ -> yes() }.setNegativeButton("नहीं", null).show()
    }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    private fun shareText(t: String, title: String = "भट्ठा हिसाब") {
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, t); putExtra(Intent.EXTRA_SUBJECT, title)
            }, title))
        } catch (e: Exception) { toast("Share नहीं हुआ") }
    }

    // ---------- generic form ----------
    data class Field(val key: String, val label: String, val type: String = "text",
                     val options: List<String> = emptyList(), val def: String = "")
    private fun showForm(title: String, fields: List<Field>, initial: JSONObject?, onSave: (JSONObject) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        val inputs = mutableMapOf<String, EditText>()
        val spinners = mutableMapOf<String, Spinner>()
        for (f in fields) {
            box.addView(tv(f.label, 13, mut, true).apply { setPadding(0, dp(10), 0, dp(2)) })
            if (f.type == "select") {
                val sp = Spinner(this)
                sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, f.options)
                val cur = initial?.s(f.key)?.ifEmpty { f.def } ?: f.def
                val idx = f.options.indexOf(cur); if (idx >= 0) sp.setSelection(idx)
                box.addView(sp); spinners[f.key] = sp
            } else {
                val et = EditText(this).apply {
                    hint = f.label; textSize = 16f
                    inputType = when (f.type) {
                        "number" -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                        "phone" -> InputType.TYPE_CLASS_PHONE
                        else -> InputType.TYPE_CLASS_TEXT
                    }
                    val cur = initial?.let { if (it.has(f.key)) it.s(f.key).ifEmpty { if (it.d(f.key) != 0.0) Fmt.num(it.d(f.key)).replace(",", "") else "" } else "" } ?: f.def
                    setText(if (f.type == "date" && cur.isEmpty()) Fmt.today() else cur)
                    if (f.type == "date") {
                        isFocusable = false
                        setOnClickListener {
                            val c = Calendar.getInstance()
                            val parts = text.toString().split("-")
                            if (parts.size == 3) c.set(parts[0].toIntOrNull() ?: c.get(Calendar.YEAR),
                                (parts[1].toIntOrNull() ?: 1) - 1, parts[2].toIntOrNull() ?: 1)
                            DatePickerDialog(this@MainActivity, { _, y, m, d ->
                                setText(String.format("%04d-%02d-%02d", y, m + 1, d))
                            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                        }
                    }
                }
                box.addView(et); inputs[f.key] = et
            }
        }
        val sv = ScrollView(this); sv.addView(box)
        AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setPositiveButton("💾 Save") { _, _ ->
                val o = initial?.let { JSONObject(it.toString()) } ?: JSONObject()
                for (f in fields) {
                    if (f.type == "select") o.put(f.key, spinners[f.key]?.selectedItem?.toString() ?: "")
                    else {
                        val v = inputs[f.key]?.text?.toString()?.trim() ?: ""
                        if (f.type == "number") o.put(f.key, v.replace(",", "").toDoubleOrNull() ?: 0.0) else o.put(f.key, v)
                    }
                }
                onSave(o); render()
            }
            .setNegativeButton("रद्द", null).show()
    }
    private fun entryCard(title: String, sub: String, right: String, rightColor: Int,
                          onEdit: (() -> Unit)?, onDelete: (() -> Unit)?, extra: List<Pair<String, () -> Unit>> = emptyList()): LinearLayout {
        val c = card()
        val r = row(tv(title, 15, txt, true).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
            tv(right, 15, rightColor, true))
        c.addView(r)
        if (sub.isNotEmpty()) c.addView(tv(sub, 12, mut))
        val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        extra.forEach { (t, fn) -> btns.addView(smallBtn(t, blue, fn)) }
        onEdit?.let { btns.addView(smallBtn("✏️ बदलो", amber, it)) }
        onDelete?.let { btns.addView(smallBtn("🗑 हटाओ", red) { confirm("ये entry हटाएँ?") { it(); render() } }) }
        if (btns.childCount > 0) c.addView(btns)
        return c
    }

    // ---------- calculations ----------
    private fun workers() = store.list("workers")
    private fun workerName(id: String) = workers().firstOrNull { it.s("id") == id }?.s("name") ?: "मजदूर"
    private fun workerWageEarned(w: JSONObject): Double {
        val rate = if (w.d("rate") > 0) w.d("rate") else store.getNum("wageRate", 600.0)
        val bricks = store.list("pathai").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("count") }
        return bricks / 1000.0 * rate
    }
    private fun workerPaid(w: JSONObject) =
        store.list("workerPay").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("amount") }
    private fun stock(): Triple<Double, Double, Double> {
        val p = store.list("production")
        val kachchi = p.sumOf { it.d("kachchi") } - p.sumOf { it.d("bharai") }
        val inKiln = p.sumOf { it.d("bharai") } - p.sumOf { it.d("nikasi") } - p.sumOf { it.d("toot") }
        val pakki = p.sumOf { it.d("nikasi") } - p.sumOf { it.d("toot") }
        return Triple(kachchi, inKiln, pakki)
    }
    private fun inRange(date: String, range: String): Boolean = when (range) {
        "day" -> date == Fmt.today()
        "week" -> date >= Fmt.daysAgo(6)
        "custom" -> rangeFrom.isEmpty() || (date >= rangeFrom && date <= rangeTo)
        else -> Fmt.monthOf(date) == Fmt.thisMonth()
    }
    private fun filterOk(date: String): Boolean = when (expFilter) {
        "today" -> date == Fmt.today()
        "month" -> Fmt.monthOf(date) == Fmt.thisMonth()
        else -> true
    }
    /** AI summary: Triple(Plus आया, Minus खर्च, बचा). month=null मतलब कुल. */
    private fun aiSummary(month: String?): Triple<Double, Double, Double> {
        fun ok(d: String) = month == null || Fmt.monthOf(d) == month
        val plus = store.list("money").filter { it.s("dir") == "आया" && ok(it.s("date")) }.sumOf { it.d("amount") } +
            store.list("personal").filter { it.s("kind") == "आमदनी" && ok(it.s("date")) }.sumOf { it.d("amount") }
        val minus = store.list("kilnExp").filter { ok(it.s("date")) }.sumOf { it.d("amount") } +
            store.list("personal").filter { it.s("kind") == "खर्च" && ok(it.s("date")) }.sumOf { it.d("amount") } +
            store.list("money").filter { it.s("dir") == "गया" && ok(it.s("date")) }.sumOf { it.d("amount") } +
            store.list("workerPay").filter { ok(it.s("date")) }.sumOf { it.d("amount") }
        return Triple(plus, minus, plus - minus)
    }
    private fun monthExpense(): Double {
        val m = Fmt.thisMonth()
        val kExp = store.list("kilnExp").filter { Fmt.monthOf(it.s("date")) == m }.sumOf { it.d("amount") }
        val wages = store.list("pathai").filter { Fmt.monthOf(it.s("date")) == m }.sumOf { e ->
            val w = workers().firstOrNull { it.s("id") == e.s("workerId") }
            val rate = if ((w?.d("rate") ?: 0.0) > 0) w!!.d("rate") else store.getNum("wageRate", 600.0)
            e.d("count") / 1000.0 * rate
        }
        return kExp + wages
    }
    private fun matches(o: JSONObject): Boolean {
        if (searchQ.isEmpty()) return true
        return o.toString().lowercase().contains(searchQ.lowercase())
    }

    private fun render() {
        autoBackup()
        try {
            content.removeAllViews()
            when (tab) {
                "home" -> screenHome(); "prod" -> screenProd(); "workers" -> screenWorkers()
                "exp" -> screenExp(); "report" -> screenReport()
            }
            scroll.post { scroll.scrollTo(0, 0) }
        } catch (e: Exception) {
            store.putStr("lastError", e.toString())
            content.addView(tv("दिक्कत आई: ${e.message}", 14, red))
        }
    }

    // ---------- HOME ----------
    private fun screenHome() {
        val today = Fmt.today()
        val pathaiToday = store.list("pathai").filter { it.s("date") == today }.sumOf { it.d("count") } +
            store.list("production").filter { it.s("date") == today }.sumOf { it.d("kachchi") }
        val prodToday = store.list("production").filter { it.s("date") == today }
        val expToday = store.list("kilnExp").filter { it.s("date") == today }.sumOf { it.d("amount") } +
            store.list("personal").filter { it.s("date") == today && it.s("kind") == "खर्च" }.sumOf { it.d("amount") }
        val workerDue = workers().sumOf { (workerWageEarned(it) - workerPaid(it)).coerceAtLeast(0.0) }
        val (kachchi, inKiln, pakki) = stock()
        val monthExp = monthExpense()

        // नया app + खाली data: पुराना हिसाब एक tap में वापस लाओ
        if (store.isEmptyData()) {
            val found = findBackupInDownloads()
            val rc = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#2563EB"), Color.parseColor("#1D4ED8"))).apply { cornerRadius = dp(20).toFloat() }
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
            }
            rc.addView(tv(if (found != null) "✅ पुराना हिसाब मिल गया!" else "पुराना हिसाब वापस लाना है?", 19, Color.WHITE, true))
            rc.addView(tv(if (found != null) "Downloads में तुम्हारा पुराना backup मिला है। नीचे वाला button दबाओ, सारा हिसाब वापस आ जाएगा।"
                else "पुराने app में backup save किया था तो नीचे वाला button दबाओ — app खुद खोजकर हिसाब वापस ला देगा।",
                14, Color.parseColor("#DBEAFE")))
            rc.addView(btn("⬇️ पुराना हिसाब वापस लाओ", green) { restoreOldHisaab() }.apply {
                textSize = 19f; setPadding(dp(14), dp(16), dp(14), dp(16))
            })
            content.addView(rc)
        }

        // AI हिसाब summary — Plus / Minus / बचा
        val sum = aiSummary(null)
        val sumM = aiSummary(Fmt.thisMonth())
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#F97316"), Color.parseColor("#C2410C"))).apply { cornerRadius = dp(20).toFloat() }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        }
        hero.addView(tv("🤖 AI हिसाब — कुल बचा (Plus − Minus)", 13, Color.WHITE))
        hero.addView(tv(Fmt.money(sum.third), 32, Color.WHITE, true))
        hero.addView(tv("➕ Plus आया ${Fmt.money(sum.first)}   ➖ Minus खर्च ${Fmt.money(sum.second)}", 13, Color.parseColor("#FFE4C7"), true))
        hero.addView(tv("इस महीने: Plus ${Fmt.money(sumM.first)} • Minus ${Fmt.money(sumM.second)} • बचा ${Fmt.money(sumM.third)}", 12, Color.WHITE))
        hero.addView(tv("Plus = पैसा आया + आमदनी | Minus = भट्ठा खर्च + रोज़ खर्च + पैसा गया + मजदूरी दिया", 10, Color.parseColor("#FFE4C7")))
        content.addView(hero)

        content.addView(row(
            statCard("🧱 आज पथाई", Fmt.num(pathaiToday), "ईंट", orange),
            statCard("🧾 आज खर्च", Fmt.money(expToday), "भट्ठा + अपना", red)))
        content.addView(row(
            statCard("👷 मजदूरी देना बाकी", Fmt.money(workerDue), "${workers().size} मजदूर", amber),
            statCard("🧱 पकी stock", Fmt.num(pakki), "कच्ची ${Fmt.num(kachchi)} • भट्ठे में ${Fmt.num(inKiln)}", green)))

        content.addView(tv("⚡ जल्दी entry", 16, txt, true).apply { setPadding(0, dp(14), 0, 0) })
        content.addView(row(smallBtn("📷 Photo से हिसाब", blue) { photoEntryDialog() },
            smallBtn("🎤 बोलकर entry", green) { voiceEntry() },
            smallBtn("🧮 Calculator", amber) { calculatorDialog() }))
        content.addView(row(smallBtn("🧱 पथाई", orange) { pathaiForm(null) },
            smallBtn("🧾 सामग्री/खर्च", red) { kilnExpForm(null) },
            smallBtn("💸 पैसा भेजा/आया", green) { moneyForm(null) }))
        content.addView(row(smallBtn("🛒 रोज़ खर्च", blue) { personalForm(null, "खर्च") },
            smallBtn("📦 उत्पादन", orange) { prodForm(null) },
            smallBtn("📄 PDF रिपोर्ट", amber) { reportPdfDialog() }))

        val err = store.getStr("lastError")
        if (err.isNotEmpty()) {
            val dc = card(); dc.addView(tv("⚠️ पिछली दिक्कत (diagnostics)", 13, amber, true))
            dc.addView(tv(err.take(300), 11, mut))
            dc.addView(smallBtn("हटाओ", red) { store.putStr("lastError", ""); render() })
            content.addView(dc)
        }
    }

    // ---------- PRODUCTION ----------
    private fun prodForm(existing: JSONObject?) {
        showForm(if (existing == null) "📦 उत्पादन entry" else "📦 उत्पादन बदलो", listOf(
            Field("date", "तारीख", "date"),
            Field("kachchi", "कच्ची ईंट बनी (पथाई)", "number"),
            Field("bharai", "भट्ठे में भराई", "number"),
            Field("jalai", "जलाई शुरू (ईंट)", "number"),
            Field("nikasi", "निकासी — पकी ईंट", "number"),
            Field("toot", "टूट-फूट / खराब", "number"),
            Field("note", "नोट")
        ), existing) { o -> if (existing == null) store.add("production", o) else store.update("production", o) }
    }
    private fun pathaiForm(existing: JSONObject?) {
        val ws = workers()
        if (ws.isEmpty()) { toast("पहले मजदूर जोड़ो"); tab = "workers"; render(); return }
        showForm(if (existing == null) "🧱 पथाई entry" else "🧱 पथाई बदलो", listOf(
            Field("date", "तारीख", "date"),
            Field("workerName", "मजदूर", "select", ws.map { it.s("name") },
                existing?.let { workerName(it.s("workerId")) } ?: ""),
            Field("count", "कितनी ईंट पाथी", "number"),
            Field("note", "नोट")
        ), existing) { o ->
            val w = ws.firstOrNull { it.s("name") == o.s("workerName") }
            o.put("workerId", w?.s("id") ?: ""); o.remove("workerName")
            if (existing == null) store.add("pathai", o) else store.update("pathai", o)
        }
    }
    private fun screenProd() {
        val (kachchi, inKiln, pakki) = stock()
        content.addView(row(statCard("🟫 कच्ची", Fmt.num(kachchi), "stock", amber),
            statCard("🔥 भट्ठे में", Fmt.num(inKiln), "जल रही/भरी", orange),
            statCard("🧱 पकी", Fmt.num(pakki), "पकी ईंट", green)))
        content.addView(btn("➕ उत्पादन entry (कच्ची/भराई/निकासी)") { prodForm(null) })
        content.addView(btn("➕ मजदूर की पथाई entry", amber) { pathaiForm(null) })
        val today = Fmt.today()
        val todayPathai = store.list("pathai").filter { it.s("date") == today }
        if (todayPathai.isNotEmpty()) {
            content.addView(tv("आज की पथाई — कुल ${Fmt.num(todayPathai.sumOf { it.d("count") })} ईंट", 16, txt, true)
                .apply { setPadding(0, dp(14), 0, 0) })
            for (e in todayPathai) content.addView(entryCard(workerName(e.s("workerId")),
                e.s("note"), Fmt.num(e.d("count")) + " ईंट", orange,
                { pathaiForm(e) }, { store.delete("pathai", e.s("id")) }))
        }
        content.addView(tv("उत्पादन record", 16, txt, true).apply { setPadding(0, dp(14), 0, 0) })
        val list = store.list("production").filter { matches(it) }.sortedByDescending { it.s("date") }
        if (list.isEmpty()) empty("अभी कोई उत्पादन entry नहीं है। ऊपर से जोड़ो।")
        for (e in list.take(60)) {
            val sub = listOf(
                if (e.d("kachchi") > 0) "कच्ची ${Fmt.num(e.d("kachchi"))}" else "",
                if (e.d("bharai") > 0) "भराई ${Fmt.num(e.d("bharai"))}" else "",
                if (e.d("jalai") > 0) "जलाई ${Fmt.num(e.d("jalai"))}" else "",
                if (e.d("nikasi") > 0) "पकी ${Fmt.num(e.d("nikasi"))}" else "",
                if (e.d("toot") > 0) "खराब ${Fmt.num(e.d("toot"))}" else "",
                e.s("note")).filter { it.isNotEmpty() }.joinToString(" • ")
            content.addView(entryCard(Fmt.pretty(e.s("date")), sub, "", txt,
                { prodForm(e) }, { store.delete("production", e.s("id")) }))
        }
    }

    // ---------- WORKERS ----------
    private fun workerForm(existing: JSONObject?) {
        showForm(if (existing == null) "👷 मजदूर जोड़ो" else "👷 मजदूर बदलो", listOf(
            Field("name", "नाम"), Field("phone", "मोबाइल नंबर", "phone"),
            Field("rate", "मजदूरी rate (₹ प्रति 1000 ईंट)", "number", def = Fmt.num(store.getNum("wageRate", 600.0)).replace(",", "")),
            Field("joinDate", "जुड़ने की तारीख", "date"), Field("note", "नोट")
        ), existing) { o ->
            if (o.s("name").isEmpty()) { toast("नाम लिखो"); return@showForm }
            if (existing == null) store.add("workers", o) else store.update("workers", o)
        }
    }
    private fun workerPayForm(w: JSONObject, type: String) {
        showForm(if (type == "advance") "💸 पेशगी/advance — ${w.s("name")}" else "💵 मजदूरी payment — ${w.s("name")}", listOf(
            Field("date", "तारीख", "date"), Field("amount", "रकम ₹", "number"), Field("note", "नोट")
        ), null) { o ->
            o.put("workerId", w.s("id")); o.put("type", type); store.add("workerPay", o)
        }
    }
    private fun toggleAttendance(w: JSONObject) {
        val today = Fmt.today()
        val list = store.list("attendance")
        val ex = list.firstOrNull { it.s("workerId") == w.s("id") && it.s("date") == today }
        if (ex != null) store.delete("attendance", ex.s("id"))
        else store.add("attendance", JSONObject().put("workerId", w.s("id")).put("date", today).put("present", true))
        render()
    }
    private fun screenWorkers() {
        content.addView(btn("➕ मजदूर जोड़ो") { workerForm(null) })
        val ws = workers().filter { matches(it) }
        if (ws.isEmpty()) { empty("अभी कोई मजदूर नहीं है। ऊपर से जोड़ो।"); return }
        val today = Fmt.today()
        val presentIds = store.list("attendance").filter { it.s("date") == today }.map { it.s("workerId") }.toSet()
        content.addView(tv("आज हाजिर: ${presentIds.size}/${workers().size} मजदूर", 15, amber, true)
            .apply { setPadding(0, dp(12), 0, 0) })
        for (w in ws) {
            val bricks = store.list("pathai").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("count") }
            val earned = workerWageEarned(w); val paid = workerPaid(w); val due = earned - paid
            val days = store.list("attendance").count { it.s("workerId") == w.s("id") }
            val c = card()
            c.addView(row(tv((if (presentIds.contains(w.s("id"))) "✅ " else "⬜ ") + w.s("name"), 17, txt, true)
                .apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) },
                tv(if (due > 0) "देना ${Fmt.money(due)}" else if (due < 0) "advance ${Fmt.money(-due)}" else "हिसाब बराबर",
                    14, if (due > 0) red else green, true)))
            c.addView(tv("पथाई कुल ${Fmt.num(bricks)} ईंट • मजदूरी बनी ${Fmt.money(earned)} • दिया ${Fmt.money(paid)} • हाजिरी $days दिन" +
                (if (w.s("phone").isNotEmpty()) " • 📞 ${w.s("phone")}" else ""), 12, mut))
            val b1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            b1.addView(smallBtn(if (presentIds.contains(w.s("id"))) "हाजिरी हटाओ" else "✅ हाजिरी", green) { toggleAttendance(w) })
            b1.addView(smallBtn("🧱 पथाई", orange) { pathaiForm(null) })
            b1.addView(smallBtn("💸 पेशगी", amber) { workerPayForm(w, "advance") })
            b1.addView(smallBtn("💵 payment", blue) { workerPayForm(w, "payment") })
            c.addView(b1)
            val b2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (w.s("phone").isNotEmpty()) b2.addView(smallBtn("📞 Call", green) {
                try { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + w.s("phone")))) } catch (e: Exception) { toast("Call नहीं हुआ") }
            })
            b2.addView(smallBtn("📋 हिसाब share", blue) {
                shareText("👷 ${w.s("name")} — मजदूरी हिसाब\nपथाई: ${Fmt.num(bricks)} ईंट\nमजदूरी बनी: ${Fmt.money(earned)}\nदिया गया: ${Fmt.money(paid)}\n" +
                    (if (due > 0) "बाकी देना: ${Fmt.money(due)}" else "हिसाब बराबर/advance: ${Fmt.money(-due)}") +
                    "\n— ${store.getStr("kilnName", "भट्ठा हिसाब")}")
            })
            b2.addView(smallBtn("📄 PDF", blue) { workerPdfDialog(w) })
            b2.addView(smallBtn("✏️ बदलो", amber) { workerForm(w) })
            b2.addView(smallBtn("🗑", red) { confirm("${w.s("name")} को हटाएँ? उसका हिसाब भी हटेगा।") {
                store.delete("workers", w.s("id"))
                listOf("pathai", "attendance", "workerPay").forEach { k ->
                    store.saveList(k, store.list(k).filter { it.s("workerId") != w.s("id") })
                }
                render()
            } })
            c.addView(b2)
            content.addView(c)
        }
        // recent payments
        val pays = store.list("workerPay").sortedByDescending { it.s("date") }.take(15)
        if (pays.isNotEmpty()) {
            content.addView(tv("हाल के payment / पेशगी", 16, txt, true).apply { setPadding(0, dp(14), 0, 0) })
            for (p in pays) content.addView(entryCard(workerName(p.s("workerId")),
                Fmt.pretty(p.s("date")) + " • " + (if (p.s("type") == "advance") "पेशगी" else "payment") +
                    (if (p.s("note").isNotEmpty()) " • " + p.s("note") else ""),
                Fmt.money(p.d("amount")), amber, null, { store.delete("workerPay", p.s("id")) }))
        }
    }

    // ---------- EXPENSES ----------
    private val baseKilnCats = listOf("बालू", "मिट्टी", "कोयला", "राख/छाई", "लकड़ी", "फार्म/साँचा", "पानी",
        "डीज़ल", "पेट्रोल", "Tractor/ढुलाई", "बिजली", "मरम्मत", "मजदूरी", "चिमनी/पाइप", "तिरपाल", "अन्य")
    private fun kilnCats(): List<String> {
        val custom = store.getStr("customCats").split("|").map { it.trim() }.filter { it.isNotEmpty() }
        return (baseKilnCats + custom).distinct()
    }
    private val personalCats = listOf("खाना", "यात्रा", "Recharge", "घर", "दवाई", "कपड़े", "पढ़ाई", "अन्य")
    private fun kilnExpForm(existing: JSONObject?, prefill: JSONObject? = null) {
        val init = existing ?: prefill
        showForm(if (existing == null) "🧾 सामग्री / भट्ठा खर्च" else "🧾 खर्च बदलो", listOf(
            Field("date", "तारीख", "date"),
            Field("cat", "सामग्री / किसमें खर्च", "select", kilnCats(), init?.s("cat")?.ifEmpty { "कोयला" } ?: "कोयला"),
            Field("qty", "मात्रा (जैसे 5)", "number"),
            Field("unit", "इकाई", "select", listOf("ट्रॉली", "क्विंटल", "टन", "लीटर", "पीस", "दिन", "अन्य"), init?.s("unit")?.ifEmpty { "ट्रॉली" } ?: "ट्रॉली"),
            Field("rate", "Rate ₹ प्रति इकाई", "number"),
            Field("amount", "कुल रकम ₹ (खाली छोड़ो तो मात्रा×rate)", "number"),
            Field("note", "नोट / किससे लिया")
        ), init) { o ->
            if (o.d("amount") == 0.0 && o.d("qty") > 0 && o.d("rate") > 0) o.put("amount", o.d("qty") * o.d("rate"))
            if (existing == null) store.add("kilnExp", o) else store.update("kilnExp", o)
        }
    }
    private fun addCategoryDialog() {
        val input = EditText(this).apply { hint = "नई सामग्री का नाम, जैसे भूसा" }
        AlertDialog.Builder(this).setTitle("➕ नई सामग्री category").setView(input)
            .setPositiveButton("जोड़ो") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty()) { toast("नाम लिखो"); return@setPositiveButton }
                val cur = store.getStr("customCats").split("|").filter { it.isNotBlank() }
                if (name !in cur && name !in baseKilnCats) store.putStr("customCats", (cur + name).joinToString("|"))
                toast("✅ $name जुड़ गई"); render()
            }.setNegativeButton("रद्द", null).show()
    }
    private fun personalForm(existing: JSONObject?, kind: String) {
        showForm(if (kind == "आमदनी") "💵 आमदनी entry" else "🛒 रोज़ का खर्च", listOf(
            Field("date", "तारीख", "date"),
            Field("cat", "Category", "select", personalCats, existing?.s("cat") ?: "खाना"),
            Field("amount", "रकम ₹", "number"), Field("note", "नोट")
        ), existing) { o ->
            o.put("kind", existing?.s("kind")?.ifEmpty { kind } ?: kind)
            if (existing == null) store.add("personal", o) else store.update("personal", o)
        }
    }
    private fun catChart(title: String, items: List<JSONObject>, color: Int) {
        if (items.isEmpty()) return
        val byCat = items.groupBy { it.s("cat") }.mapValues { e -> e.value.sumOf { it.d("amount") } }
            .entries.sortedByDescending { it.value }.take(7)
        val c = card(); c.addView(tv(title, 15, txt, true))
        c.addView(BarChart(this, byCat.map { it.key.take(6) }, byCat.map { it.value }, color, mut))
        byCat.forEach { c.addView(tv("${it.key}: ${Fmt.money(it.value)}", 12, mut)) }
        content.addView(c)
    }
    private fun screenExp() {
        content.addView(chipRow(listOf("kiln" to "🧱 भट्ठा खर्च", "personal" to "🛒 रोज़ खर्च", "money" to "💸 पैसा भेजा/आया"), expMode) { expMode = it; render() })
        val today = Fmt.today(); val m = Fmt.thisMonth()
        if (expMode == "money") { screenMoney(); return }
        if (expMode == "kiln") {
            val all = store.list("kilnExp")
            content.addView(row(
                statCard("आज खर्च", Fmt.money(all.filter { it.s("date") == today }.sumOf { it.d("amount") }), "", red),
                statCard("इस महीने", Fmt.money(all.filter { Fmt.monthOf(it.s("date")) == m }.sumOf { it.d("amount") }), "", amber)))
            content.addView(btn("➕ सामग्री / भट्ठा खर्च जोड़ो") { kilnExpForm(null) })
            content.addView(row(smallBtn("➕ नई सामग्री category", blue) { addCategoryDialog() },
                smallBtn("📄 PDF share/save", amber) { kilnPdfDialog() }))
            content.addView(chipRow(listOf("all" to "सब", "today" to "आज", "month" to "इस महीने"), expFilter) { expFilter = it; render() })
            catChart("इस महीने खर्च किसमें गया", all.filter { Fmt.monthOf(it.s("date")) == m }, orange)
            val list = all.filter { matches(it) && filterOk(it.s("date")) }.sortedByDescending { it.s("date") }
            if (list.isEmpty()) empty("अभी कोई भट्ठा खर्च नहीं लिखा है।")
            for (e in list.take(60)) content.addView(entryCard(e.s("cat"),
                Fmt.pretty(e.s("date")) +
                    (if (e.d("qty") > 0) " • ${Fmt.num(e.d("qty"))} ${e.s("unit")} × ${Fmt.money(e.d("rate"))}" else "") +
                    (if (e.s("note").isNotEmpty()) " • " + e.s("note") else ""),
                Fmt.money(e.d("amount")), red, { kilnExpForm(e) }, { store.delete("kilnExp", e.s("id")) }))
        } else {
            val all = store.list("personal")
            fun sum(kind: String, pred: (JSONObject) -> Boolean) =
                all.filter { it.s("kind") == kind && pred(it) }.sumOf { it.d("amount") }
            val todayExp = sum("खर्च") { it.s("date") == today }
            val weekExp = sum("खर्च") { it.s("date") >= Fmt.daysAgo(6) }
            val monthExp = sum("खर्च") { Fmt.monthOf(it.s("date")) == m }
            val monthInc = sum("आमदनी") { Fmt.monthOf(it.s("date")) == m }
            content.addView(row(statCard("आज खर्च", Fmt.money(todayExp), "", red),
                statCard("7 दिन", Fmt.money(weekExp), "", amber),
                statCard("इस महीने", Fmt.money(monthExp), "", orange)))
            content.addView(row(statCard("इस महीने आमदनी", Fmt.money(monthInc), "", green),
                statCard("Balance", Fmt.money(monthInc - monthExp), "आमदनी − खर्च", if (monthInc >= monthExp) green else red)))
            val b = row(smallBtn("➕ खर्च", red) { personalForm(null, "खर्च") },
                smallBtn("➕ आमदनी", green) { personalForm(null, "आमदनी") })
            content.addView(b)
            catChart("इस महीने खर्च category", all.filter { it.s("kind") == "खर्च" && Fmt.monthOf(it.s("date")) == m }, blue)
            content.addView(chipRow(listOf("all" to "सब", "today" to "आज", "month" to "इस महीने"), expFilter) { expFilter = it; render() })
            val list = all.filter { matches(it) && filterOk(it.s("date")) }.sortedByDescending { it.s("date") }
            if (list.isEmpty()) empty("अभी रोज़ का खर्च नहीं लिखा है।")
            for (e in list.take(60)) {
                val inc = e.s("kind") == "आमदनी"
                content.addView(entryCard((if (inc) "💵 " else "🛒 ") + e.s("cat"),
                    Fmt.pretty(e.s("date")) + (if (e.s("note").isNotEmpty()) " • " + e.s("note") else ""),
                    (if (inc) "+" else "-") + Fmt.money(e.d("amount")), if (inc) green else red,
                    { personalForm(e, e.s("kind")) }, { store.delete("personal", e.s("id")) }))
            }
        }
    }


    // ---------- MONEY SENT / RECEIVED ----------
    private fun moneyForm(existing: JSONObject?) {
        showForm(if (existing == null) "💸 पैसा भेजा / आया" else "💸 entry बदलो", listOf(
            Field("date", "तारीख", "date"),
            Field("dir", "प्रकार", "select", listOf("आया", "गया", "उधार लिया", "उधार दिया"), existing?.s("dir") ?: "गया"),
            Field("name", "किसने भेजा / किसको भेजा (नाम)"),
            Field("amount", "रकम ₹", "number"),
            Field("method", "तरीका", "select", listOf("Cash", "UPI", "Bank", "अन्य"), existing?.s("method") ?: "Cash"),
            Field("note", "नोट")
        ), existing) { o ->
            if (o.s("name").isEmpty()) { toast("नाम लिखो"); return@showForm }
            if (existing == null) store.add("money", o) else store.update("money", o)
        }
    }
    private fun screenMoney() {
        val all = store.list("money")
        val m = Fmt.thisMonth()
        val inTotal = all.filter { it.s("dir") == "आया" }.sumOf { it.d("amount") }
        val outTotal = all.filter { it.s("dir") == "गया" }.sumOf { it.d("amount") }
        val inMonth = all.filter { it.s("dir") == "आया" && Fmt.monthOf(it.s("date")) == m }.sumOf { it.d("amount") }
        val outMonth = all.filter { it.s("dir") == "गया" && Fmt.monthOf(it.s("date")) == m }.sumOf { it.d("amount") }
        content.addView(row(statCard("💵 कुल पैसा आया", Fmt.money(inTotal), "इस महीने ${Fmt.money(inMonth)}", green),
            statCard("💸 कुल पैसा गया", Fmt.money(outTotal), "इस महीने ${Fmt.money(outMonth)}", red)))
        content.addView(row(statCard("Balance (आया − गया)", Fmt.money(inTotal - outTotal), "",
            if (inTotal >= outTotal) green else red)))
        val udhaarLiya = all.filter { it.s("dir") == "उधार लिया" }.sumOf { it.d("amount") }
        val udhaarDiya = all.filter { it.s("dir") == "उधार दिया" }.sumOf { it.d("amount") }
        content.addView(row(statCard("🤝 उधार लिया (देना बाकी)", Fmt.money(udhaarLiya), "", amber),
            statCard("🤝 उधार दिया (लेना बाकी)", Fmt.money(udhaarDiya), "", blue)))
        content.addView(chipRow(listOf("all" to "सब", "today" to "आज", "month" to "इस महीने"), expFilter) { expFilter = it; render() })
        content.addView(btn("➕ पैसा भेजा / आया entry") { moneyForm(null) })
        content.addView(tv("नाम खोजने के लिए ऊपर 🔍 दबाओ", 12, mut).apply { setPadding(0, dp(8), 0, 0) })
        val list = all.filter { matches(it) && filterOk(it.s("date")) }.sortedByDescending { it.s("date") }
        if (list.isEmpty()) empty("अभी पैसा भेजा/आया की कोई entry नहीं है।")
        for (e in list.take(80)) {
            val aya = e.s("dir") == "आया" || e.s("dir") == "उधार लिया"
            content.addView(entryCard((when (e.s("dir")) { "आया" -> "💵 आया — "; "उधार लिया" -> "🤝 उधार लिया — "; "उधार दिया" -> "🤝 उधार दिया — "; else -> "💸 गया — " }) + e.s("name"),
                Fmt.pretty(e.s("date")) + " • " + e.s("method") +
                    (if (e.s("note").isNotEmpty()) " • " + e.s("note") else ""),
                (if (aya) "+" else "-") + Fmt.money(e.d("amount")), if (aya) green else red,
                { moneyForm(e) }, { store.delete("money", e.s("id")) },
                listOf("📤 share" to { shareText(
                    (if (aya) "💵 पैसा आया" else "💸 पैसा भेजा") + "\nनाम: ${e.s("name")}\nरकम: ${Fmt.money(e.d("amount"))}\nतरीका: ${e.s("method")}\nतारीख: ${Fmt.pretty(e.s("date"))}" +
                    (if (e.s("note").isNotEmpty()) "\nनोट: ${e.s("note")}" else "") +
                    "\n— ${store.getStr("kilnName", "भट्ठा हिसाब")}") })))
        }
    }

    // ---------- REPORTS ----------
    private fun reportText(range: String): String {
        val label = when (range) { "day" -> "आज"; "week" -> "पिछले 7 दिन"; "custom" -> "${Fmt.pretty(rangeFrom)} से ${Fmt.pretty(rangeTo)}"; else -> "इस महीने" }
        val kExp = store.list("kilnExp").filter { inRange(it.s("date"), range) }
        val pathai = store.list("pathai").filter { inRange(it.s("date"), range) }
        val prod = store.list("production").filter { inRange(it.s("date"), range) }
        val personal = store.list("personal").filter { inRange(it.s("date"), range) }
        val (kachchi, inKiln, pakki) = stock()
        return "🧱 ${store.getStr("kilnName", "भट्ठा हिसाब")} — रिपोर्ट ($label)\n" +
            "पथाई: ${Fmt.num(pathai.sumOf { it.d("count") } + prod.sumOf { it.d("kachchi") })} ईंट\n" +
            "पकी निकासी: ${Fmt.num(prod.sumOf { it.d("nikasi") })} ईंट\n" +
            "भट्ठा खर्च: ${Fmt.money(kExp.sumOf { it.d("amount") })}\n" +
            "पैसा आया: ${Fmt.money(store.list("money").filter { inRange(it.s("date"), range) && it.s("dir") == "आया" }.sumOf { it.d("amount") })}, पैसा गया: ${Fmt.money(store.list("money").filter { inRange(it.s("date"), range) && it.s("dir") == "गया" }.sumOf { it.d("amount") })}\n" +
            "रोज़ खर्च: ${Fmt.money(personal.filter { it.s("kind") == "खर्च" }.sumOf { it.d("amount") })}, आमदनी: ${Fmt.money(personal.filter { it.s("kind") == "आमदनी" }.sumOf { it.d("amount") })}\n" +
            "मजदूरी देना बाकी: ${Fmt.money(workers().sumOf { (workerWageEarned(it) - workerPaid(it)).coerceAtLeast(0.0) })}\n" +
            "Stock — कच्ची ${Fmt.num(kachchi)}, भट्ठे में ${Fmt.num(inKiln)}, पकी ${Fmt.num(pakki)}\n" +
            aiSummary(if (range == "month") Fmt.thisMonth() else null).let {
                "🤖 AI हिसाब — Plus आया ${Fmt.money(it.first)}, Minus खर्च ${Fmt.money(it.second)}, बचा ${Fmt.money(it.third)}"
            }
    }
    private fun csvText(): String {
        val sb = StringBuilder()
        sb.append("भट्ठा खर्च\nतारीख,Category,रकम,नोट\n")
        store.list("kilnExp").sortedBy { it.s("date") }.forEach {
            sb.append("${it.s("date")},${it.s("cat")},${it.d("amount")},${it.s("note")}\n")
        }
        sb.append("\nरोज़ खर्च/आमदनी\nतारीख,प्रकार,Category,रकम,नोट\n")
        store.list("personal").sortedBy { it.s("date") }.forEach {
            sb.append("${it.s("date")},${it.s("kind")},${it.s("cat")},${it.d("amount")},${it.s("note")}\n")
        }
        sb.append("\nपैसा भेजा/आया\nतारीख,आया/गया,नाम,रकम,तरीका,नोट\n")
        store.list("money").sortedBy { it.s("date") }.forEach {
            sb.append("${it.s("date")},${it.s("dir")},${it.s("name")},${it.d("amount")},${it.s("method")},${it.s("note")}\n")
        }
        sb.append("\nमजदूर पथाई\nतारीख,मजदूर,ईंट\n")
        store.list("pathai").sortedBy { it.s("date") }.forEach {
            sb.append("${it.s("date")},${workerName(it.s("workerId"))},${it.d("count")}\n")
        }
        return sb.toString()
    }
    private fun screenReport() {
        content.addView(chipRow(listOf("day" to "आज", "week" to "7 दिन", "month" to "इस महीने", "custom" to "तारीख चुनो"), reportRange) {
            reportRange = it; if (it == "custom") pickRange() else render()
        })
        if (reportRange == "custom" && rangeFrom.isNotEmpty())
            content.addView(tv("📅 ${Fmt.pretty(rangeFrom)} — ${Fmt.pretty(rangeTo)}", 14, amber, true).apply { setPadding(0, dp(8), 0, 0) })
        val prodR = store.list("production").filter { inRange(it.s("date"), reportRange) }
        val kExp = store.list("kilnExp").filter { inRange(it.s("date"), reportRange) }
        val pathai = store.list("pathai").filter { inRange(it.s("date"), reportRange) }
        content.addView(row(
            statCard("पकी निकासी", Fmt.num(prodR.sumOf { it.d("nikasi") }), "ईंट", green),
            statCard("भट्ठा खर्च", Fmt.money(kExp.sumOf { it.d("amount") }), "", red)))
        content.addView(row(
            statCard("पथाई", Fmt.num(pathai.sumOf { it.d("count") }), "ईंट", orange),
            statCard("इस महीने खर्च", Fmt.money(monthExpense()), "भट्ठा + मजदूरी", red)))
        val rc = card(); rc.addView(tv(reportText(reportRange), 14, txt)); content.addView(rc)
        content.addView(btn("📄 PDF रिपोर्ट share / save करो", orange) { reportPdfDialog() })
        content.addView(btn("📤 रिपोर्ट text WhatsApp/share करो", green) { shareText(reportText(reportRange), "रिपोर्ट") })
        content.addView(btn("📊 Excel/CSV file share / save करो", blue) { csvFileDialog() })
        catChart("भट्ठा खर्च category", kExp, orange)
        // महीने-wise खर्च chart (पिछले 6 महीने)
        val months = (5 downTo 0).map { back ->
            val c = Calendar.getInstance(); c.add(Calendar.MONTH, -back)
            String.format("%04d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1)
        }
        val monthVals = months.map { m -> store.list("kilnExp").filter { Fmt.monthOf(it.s("date")) == m }.sumOf { it.d("amount") } }
        val mc = card(); mc.addView(tv("📈 महीने-wise भट्ठा खर्च ₹", 15, txt, true))
        mc.addView(BarChart(this, months.map { it.substring(5) }, monthVals, red, mut)); content.addView(mc)
        // पिछले 7 दिन पथाई
        val labels7 = (6 downTo 0).map { Fmt.daysAgo(it).substring(8) }
        val vals7 = (6 downTo 0).map { d -> store.list("pathai").filter { it.s("date") == Fmt.daysAgo(d) }.sumOf { it.d("count") } }
        val pc = card(); pc.addView(tv("📈 पिछले 7 दिन पथाई (ईंट)", 15, txt, true))
        pc.addView(BarChart(this, labels7, vals7, orange, mut)); content.addView(pc)

        // worker report
        content.addView(tv("👷 मजदूर रिपोर्ट", 16, txt, true).apply { setPadding(0, dp(14), 0, 0) })
        if (workers().isEmpty()) empty("कोई मजदूर नहीं है।")
        for (w in workers()) {
            val bricks = store.list("pathai").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("count") }
            content.addView(entryCard(w.s("name"),
                "पथाई ${Fmt.num(bricks)} ईंट • बनी ${Fmt.money(workerWageEarned(w))} • दिया ${Fmt.money(workerPaid(w))}",
                Fmt.money(workerWageEarned(w) - workerPaid(w)), amber, null, null))
        }
        // backup
        content.addView(tv("💾 Backup", 16, txt, true).apply { setPadding(0, dp(14), 0, 0) })
        val bc = card()
        bc.addView(tv("पूरा हिसाब backup file में save करो। Phone बदले या app हटे तो इसी से वापस आएगा।", 13, mut))
        bc.addView(tv(if (store.getBool("autoBackup", true)) "✅ Auto backup चालू — Downloads/BhattaHisaab में अपने आप save होता है" else "Auto backup बंद है (Settings में चालू करो)", 12, green))
        bc.addView(btn("⬆️ Backup file share करो", blue) { backupShare() })
        bc.addView(btn("💾 Backup phone में save करो", green) { backupSave() })
        bc.addView(btn("⬇️ पुराना हिसाब वापस लाओ", green) { restoreOldHisaab() })
        bc.addView(btn("⬇️ Backup file चुनकर वापस लाओ", amber) { pickRestoreFile() })
        bc.addView(btn("⬇️ Backup paste करके वापस लाओ", amber) { importDialog() })
        content.addView(bc)
    }
    private fun importDialog() {
        val input = EditText(this).apply { hint = "Backup text यहाँ paste करो"; minLines = 4 }
        AlertDialog.Builder(this).setTitle("Backup import").setView(input)
            .setMessage("ध्यान दो: अभी का हिसाब backup वाले से बदल जाएगा।")
            .setPositiveButton("वापस लाओ") { _, _ ->
                if (store.importJson(input.text.toString())) { toast("✅ हिसाब वापस आ गया"); buildUi() }
                else toast("Backup सही नहीं है")
            }.setNegativeButton("रद्द", null).show()
    }
    private fun searchDialog() {
        val input = EditText(this).apply { hint = "नाम / category / नोट खोजो"; setText(searchQ) }
        AlertDialog.Builder(this).setTitle("🔍 खोजो").setView(input)
            .setPositiveButton("खोजो") { _, _ -> searchQ = input.text.toString().trim(); render()
                if (searchQ.isNotEmpty()) toast("खोज: $searchQ — साफ़ करने के लिए फिर 🔍") }
            .setNeutralButton("साफ़ करो") { _, _ -> searchQ = ""; render() }
            .setNegativeButton("रद्द", null).show()
    }

    // ---------- ☰ MENU / PHOTO / VOICE / CALCULATOR / PDF / BACKUP ----------
    private fun menuDialog() {
        val items = arrayOf(
            "📷 Photo से हिसाब पढ़ो", "🎤 बोलकर entry", "🧮 Calculator",
            "📄 PDF रिपोर्ट share/save", "📊 Excel/CSV file", "➕ नई सामग्री category",
            "💾 Backup save करो", "⬇️ पुराना हिसाब वापस लाओ",
            if (dark) "☀️ Light mode" else "🌙 Dark mode", "⚙️ Settings")
        AlertDialog.Builder(this).setTitle("☰ मेनू").setItems(items) { _, i ->
            when (i) {
                0 -> photoEntryDialog(); 1 -> voiceEntry(); 2 -> calculatorDialog()
                3 -> reportPdfDialog(); 4 -> csvFileDialog(); 5 -> addCategoryDialog()
                6 -> backupSave(); 7 -> restoreOldHisaab()
                8 -> { store.putBool("dark", !dark); buildUi() }
                9 -> settingsDialog()
            }
        }.show()
    }

    private fun photoEntryDialog() {
        AlertDialog.Builder(this).setTitle("📷 Photo से हिसाब")
            .setMessage("रसीद / पर्ची / हाथ के हिसाब की photo लो या gallery से चुनो। AI रकम-नाम-तारीख पढ़ेगा, तुम confirm करके save करोगे।")
            .setPositiveButton("📸 Camera") { _, _ -> openCamera() }
            .setNeutralButton("🖼 Gallery") { _, _ -> openGallery() }
            .setNegativeButton("रद्द", null).show()
    }
    private fun openCamera() {
        try {
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, "photo-${System.currentTimeMillis()}.jpg")
            pendingPhotoUri = FileProvider.getUriForFile(this, "com.manish.bhattahisaab.fileprovider", f)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, pendingPhotoUri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, REQ_CAMERA)
        } catch (e: Exception) { toast("Camera नहीं खुला") }
    }
    private fun openGallery() {
        try {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, REQ_GALLERY)
        } catch (e: Exception) { toast("Gallery नहीं खुली") }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_CAMERA -> pendingPhotoUri?.let { readPhoto(it) }
            REQ_GALLERY -> data?.data?.let { readPhoto(it) }
            REQ_RESTORE -> data?.data?.let { uri ->
                try {
                    val text = contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                    if (store.importJson(text)) { toast("✅ हिसाब वापस आ गया"); buildUi() }
                    else toast("ये backup file सही नहीं है")
                } catch (e: Exception) { toast("File नहीं पढ़ी गई") }
            }
        }
    }
    private fun readPhoto(uri: Uri) {
        toast("🤖 Photo पढ़ रहा हूँ…")
        Ocr.recognize(this, uri) { parsed, err ->
            runOnUiThread {
                if (parsed == null) toast(err ?: "Photo नहीं पढ़ी गई")
                else confirmParsedDialog(parsed, "📷 Photo से पढ़ा हिसाब")
            }
        }
    }

    /** OCR/voice से पढ़ी entry — confirm किए बिना save नहीं। */
    private fun confirmParsedDialog(p: ParsedEntry, title: String) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        if (p.rawText.isNotEmpty()) {
            box.addView(tv("पढ़ा गया:", 12, mut, true))
            box.addView(tv(p.rawText.take(400), 12, mut))
        }
        fun field(label: String, value: String, numeric: Boolean = false): EditText {
            box.addView(tv(label, 13, mut, true).apply { setPadding(0, dp(10), 0, dp(2)) })
            val et = EditText(this).apply {
                setText(value); textSize = 16f
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
            box.addView(et); return et
        }
        box.addView(tv("कहाँ जोड़ें?", 13, mut, true).apply { setPadding(0, dp(10), 0, dp(2)) })
        val types = listOf("भट्ठा खर्च", "रोज़ खर्च", "पैसा आया", "पैसा गया", "उधार लिया", "उधार दिया")
        val typeSp = Spinner(this)
        typeSp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, types)
        typeSp.setSelection(types.indexOf(p.guessType).coerceAtLeast(0))
        box.addView(typeSp)
        val amtEt = field("रकम ₹", if (p.amount > 0) Fmt.num(p.amount).replace(",", "") else "", true)
        val nameEt = field("नाम / नोट", p.name)
        val dateEt = field("तारीख (yyyy-mm-dd)", p.date.ifEmpty { Fmt.today() })
        val sv = ScrollView(this); sv.addView(box)
        AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setPositiveButton("✅ Confirm — Save करो") { _, _ ->
                val amount = amtEt.text.toString().replace(",", "").toDoubleOrNull() ?: 0.0
                if (amount <= 0) { toast("रकम सही लिखो"); return@setPositiveButton }
                val date = dateEt.text.toString().trim().ifEmpty { Fmt.today() }
                val name = nameEt.text.toString().trim()
                when (typeSp.selectedItem.toString()) {
                    "भट्ठा खर्च" -> {
                        val cat = kilnCats().firstOrNull { name.contains(it.substringBefore("/")) } ?: "अन्य"
                        store.add("kilnExp", JSONObject().put("date", date).put("cat", cat)
                            .put("amount", amount).put("note", name))
                        tab = "exp"; expMode = "kiln"
                    }
                    "रोज़ खर्च" -> {
                        store.add("personal", JSONObject().put("date", date).put("cat", "अन्य")
                            .put("kind", "खर्च").put("amount", amount).put("note", name))
                        tab = "exp"; expMode = "personal"
                    }
                    else -> {
                        val dir = typeSp.selectedItem.toString().removePrefix("पैसा ").trim()
                        store.add("money", JSONObject().put("date", date).put("dir", dir)
                            .put("name", name.ifEmpty { "—" }).put("amount", amount)
                            .put("method", "Cash").put("note", ""))
                        tab = "exp"; expMode = "money"
                    }
                }
                toast("✅ Save हो गया"); render()
            }
            .setNegativeButton("रद्द", null).show()
    }

    private fun voiceEntry() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("इस phone में voice typing नहीं है"); return }
        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        toast("🎤 बोलो — जैसे: कोयला पाँच हज़ार रुपये")
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                sr.destroy()
                if (text.isBlank()) toast("सुना नहीं, फिर बोलो")
                else confirmParsedDialog(Ocr.parseSpoken(text), "🎤 सुना: $text")
            }
            override fun onError(error: Int) { sr.destroy(); toast("Voice नहीं सुना, फिर कोशिश करो") }
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(r: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(p: Bundle?) {}
            override fun onEvent(t: Int, p: Bundle?) {}
        })
        sr.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        })
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) voiceEntry()
        else if (requestCode == REQ_MIC) toast("Mic permission नहीं मिली")
    }

    private fun calculatorDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        val display = EditText(this).apply {
            hint = "जैसे 1250×8+500"; textSize = 22f; gravity = Gravity.END
            inputType = InputType.TYPE_CLASS_TEXT
        }
        box.addView(display)
        val result = tv("", 20, green, true).apply { gravity = Gravity.END }
        box.addView(result)
        val keys = listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"),
            listOf("1", "2", "3", "−"), listOf("0", ".", "%", "+"), listOf("(", ")", "⌫", "="))
        for (rowKeys in keys) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in rowKeys) {
                val b = TextView(this).apply {
                    text = k; textSize = 20f; gravity = Gravity.CENTER; setTextColor(txt)
                    background = round(if (k == "=") orange else card2, 12)
                    if (k == "=") setTextColor(Color.WHITE)
                    setPadding(0, dp(12), 0, dp(12))
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
                    setOnClickListener {
                        when (k) {
                            "⌫" -> display.setText(display.text.toString().dropLast(1))
                            "=" -> {
                                val v = evalExpr(display.text.toString())
                                result.text = if (v == null) "गलत हिसाब" else "= " + Fmt.num(v)
                            }
                            else -> display.append(k)
                        }
                        display.setSelection(display.text.length)
                    }
                }
                r.addView(b)
            }
            box.addView(r)
        }
        AlertDialog.Builder(this).setTitle("🧮 Calculator").setView(box)
            .setPositiveButton("बंद करो", null).show()
    }
    private fun evalExpr(expr: String): Double? {
        val s = expr.replace("×", "*").replace("÷", "/").replace("−", "-").replace(",", "").trim()
        if (s.isEmpty()) return null
        var pos = 0
        fun peek(): Char? = if (pos < s.length) s[pos] else null
        lateinit var parseExpr: () -> Double
        lateinit var parseTerm: () -> Double
        lateinit var parseFactor: () -> Double
        parseFactor = {
            while (peek() == ' ') pos++
            when {
                peek() == '(' -> { pos++; val v = parseExpr(); if (peek() == ')') pos++; v }
                peek() == '-' -> { pos++; -parseFactor() }
                else -> {
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    s.substring(start, pos).toDoubleOrNull() ?: Double.NaN
                }
            }
        }
        parseTerm = {
            var v = parseFactor()
            while (peek() == '*' || peek() == '/' || peek() == '%') {
                val op = s[pos++]; val r = parseFactor()
                v = when (op) { '*' -> v * r; '/' -> if (r == 0.0) Double.NaN else v / r; else -> v * r / 100.0 }
            }
            v
        }
        parseExpr = {
            var v = parseTerm()
            while (peek() == '+' || peek() == '-') {
                val op = s[pos++]; val r = parseTerm()
                v = if (op == '+') v + r else v - r
            }
            v
        }
        return try { val v = parseExpr(); if (v.isNaN() || v.isInfinite()) null else v } catch (e: Exception) { null }
    }

    // ---------- PDF ----------
    private fun pdfChoiceDialog(title: String, make: () -> File, fileName: String) {
        AlertDialog.Builder(this).setTitle(title)
            .setMessage("PDF को WhatsApp पर share करो या phone के Downloads में save करो।")
            .setPositiveButton("📤 Share करो") { _, _ ->
                try { PdfMaker.share(this, make()) } catch (e: Exception) { toast("PDF नहीं बना") }
            }
            .setNeutralButton("💾 Phone में save") { _, _ ->
                try {
                    val path = PdfMaker.saveToDownloads(this, make(), fileName, "application/pdf")
                    toast(if (path != null) "✅ Save हुआ: $path" else "Save नहीं हुआ")
                } catch (e: Exception) { toast("PDF नहीं बना") }
            }
            .setNegativeButton("रद्द", null).show()
    }
    private fun rangeLabel(range: String) = when (range) {
        "day" -> "आज ${Fmt.pretty(Fmt.today())}"; "week" -> "पिछले 7 दिन"
        "custom" -> "${Fmt.pretty(rangeFrom)} से ${Fmt.pretty(rangeTo)}"; else -> "इस महीने"
    }
    private fun reportPdfDialog() {
        val range = reportRange
        pdfChoiceDialog("📄 PDF रिपोर्ट (${rangeLabel(range)})", { buildReportPdf(range) },
            "bhatta-report-${Fmt.today()}.pdf")
    }
    private fun buildReportPdf(range: String): File {
        val kilnName = store.getStr("kilnName", "भट्ठा हिसाब")
        val kExp = store.list("kilnExp").filter { inRange(it.s("date"), range) }.sortedBy { it.s("date") }
        val personal = store.list("personal").filter { inRange(it.s("date"), range) }.sortedBy { it.s("date") }
        val money = store.list("money").filter { inRange(it.s("date"), range) }.sortedBy { it.s("date") }
        val pathai = store.list("pathai").filter { inRange(it.s("date"), range) }
        val prod = store.list("production").filter { inRange(it.s("date"), range) }
        val (kachchi, inKiln, pakki) = stock()
        val sum = aiSummary(if (range == "month") Fmt.thisMonth() else null)
        val sections = listOf(
            PdfMaker.Section("🤖 AI हिसाब summary", listOf(
                "**➕ Plus (पैसा आया + आमदनी): ${Fmt.money(sum.first)}",
                "**➖ Minus (खर्च + पैसा गया + मजदूरी): ${Fmt.money(sum.second)}",
                "**बचा (Plus − Minus): ${Fmt.money(sum.third)}",
                "मजदूरी देना बाकी: ${Fmt.money(workers().sumOf { (workerWageEarned(it) - workerPaid(it)).coerceAtLeast(0.0) })}",
                "उधार लिया (देना बाकी): ${Fmt.money(store.list("money").filter { it.s("dir") == "उधार लिया" }.sumOf { it.d("amount") })}",
                "उधार दिया (लेना बाकी): ${Fmt.money(store.list("money").filter { it.s("dir") == "उधार दिया" }.sumOf { it.d("amount") })}")),
            PdfMaker.Section("🧱 उत्पादन", listOf(
                "पथाई: ${Fmt.num(pathai.sumOf { it.d("count") } + prod.sumOf { it.d("kachchi") })} ईंट",
                "पकी निकासी: ${Fmt.num(prod.sumOf { it.d("nikasi") })} ईंट",
                "Stock — कच्ची ${Fmt.num(kachchi)}, भट्ठे में ${Fmt.num(inKiln)}, पकी ${Fmt.num(pakki)}")),
            PdfMaker.Section("🧾 सामग्री / भट्ठा खर्च — कुल ${Fmt.money(kExp.sumOf { it.d("amount") })}",
                kExp.map { "${Fmt.pretty(it.s("date"))} • ${it.s("cat")}" +
                    (if (it.d("qty") > 0) " ${Fmt.num(it.d("qty"))} ${it.s("unit")} × ${Fmt.money(it.d("rate"))}" else "") +
                    " — ${Fmt.money(it.d("amount"))}" + (if (it.s("note").isNotEmpty()) " (${it.s("note")})" else "") }),
            PdfMaker.Section("👷 मजदूर हिसाब", workers().map { w ->
                val bricks = store.list("pathai").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("count") }
                val due = workerWageEarned(w) - workerPaid(w)
                "${w.s("name")}: पथाई ${Fmt.num(bricks)} ईंट, बनी ${Fmt.money(workerWageEarned(w))}, दिया ${Fmt.money(workerPaid(w))}, " +
                    if (due > 0) "देना बाकी ${Fmt.money(due)}" else "advance/बराबर ${Fmt.money(-due)}"
            }),
            PdfMaker.Section("💸 पैसा भेजा / आया / उधार",
                money.map { "${Fmt.pretty(it.s("date"))} • ${it.s("dir")} — ${it.s("name")}: ${Fmt.money(it.d("amount"))} (${it.s("method")})" }),
            PdfMaker.Section("🛒 रोज़ खर्च / आमदनी",
                personal.map { "${Fmt.pretty(it.s("date"))} • ${it.s("kind")} ${it.s("cat")}: ${Fmt.money(it.d("amount"))}" +
                    (if (it.s("note").isNotEmpty()) " (${it.s("note")})" else "") })
        )
        return PdfMaker.build(this, kilnName, "रिपोर्ट • ${rangeLabel(range)} • ${Fmt.pretty(Fmt.today())}", sections)
    }
    private fun workerPdfDialog(w: JSONObject) {
        pdfChoiceDialog("📄 ${w.s("name")} का हिसाब PDF", {
            val bricks = store.list("pathai").filter { it.s("workerId") == w.s("id") }.sumOf { it.d("count") }
            val due = workerWageEarned(w) - workerPaid(w)
            val sections = listOf(
                PdfMaker.Section("👷 ${w.s("name")}", listOf(
                    "पथाई कुल: ${Fmt.num(bricks)} ईंट",
                    "मजदूरी बनी: ${Fmt.money(workerWageEarned(w))}",
                    "दिया गया: ${Fmt.money(workerPaid(w))}",
                    if (due > 0) "**देना बाकी: ${Fmt.money(due)}" else "**advance/बराबर: ${Fmt.money(-due)}")),
                PdfMaker.Section("🧱 पथाई record",
                    store.list("pathai").filter { it.s("workerId") == w.s("id") }.sortedBy { it.s("date") }
                        .map { "${Fmt.pretty(it.s("date"))} — ${Fmt.num(it.d("count"))} ईंट" }),
                PdfMaker.Section("💵 payment / पेशगी record",
                    store.list("workerPay").filter { it.s("workerId") == w.s("id") }.sortedBy { it.s("date") }
                        .map { "${Fmt.pretty(it.s("date"))} — ${if (it.s("type") == "advance") "पेशगी" else "payment"} ${Fmt.money(it.d("amount"))}" }))
            PdfMaker.build(this, store.getStr("kilnName", "भट्ठा हिसाब"),
                "मजदूर हिसाब • ${w.s("name")} • ${Fmt.pretty(Fmt.today())}", sections)
        }, "majdoor-${w.s("name")}-${Fmt.today()}.pdf")
    }
    private fun kilnPdfDialog() {
        pdfChoiceDialog("📄 सामग्री खर्च PDF", {
            val all = store.list("kilnExp").sortedBy { it.s("date") }
            val byCat = all.groupBy { it.s("cat") }.mapValues { e -> e.value.sumOf { it.d("amount") } }
                .entries.sortedByDescending { it.value }
            PdfMaker.build(this, store.getStr("kilnName", "भट्ठा हिसाब"),
                "सामग्री खर्च • ${Fmt.pretty(Fmt.today())}", listOf(
                    PdfMaker.Section("कुल खर्च: ${Fmt.money(all.sumOf { it.d("amount") })}",
                        byCat.map { "${it.key}: ${Fmt.money(it.value)}" }),
                    PdfMaker.Section("सारी entry", all.map {
                        "${Fmt.pretty(it.s("date"))} • ${it.s("cat")}" +
                            (if (it.d("qty") > 0) " ${Fmt.num(it.d("qty"))} ${it.s("unit")} × ${Fmt.money(it.d("rate"))}" else "") +
                            " — ${Fmt.money(it.d("amount"))}"
                    })))
        }, "samagri-kharch-${Fmt.today()}.pdf")
    }
    private fun csvFileDialog() {
        AlertDialog.Builder(this).setTitle("📊 Excel/CSV file")
            .setMessage("पूरा हिसाब CSV file में — Excel में खुलता है।")
            .setPositiveButton("📤 Share करो") { _, _ ->
                try {
                    val f = File(File(cacheDir, "shared").apply { mkdirs() }, "bhatta-hisaab-${Fmt.today()}.csv")
                    f.writeText("﻿" + csvText(), Charsets.UTF_8)
                    PdfMaker.share(this, f, "text/csv")
                } catch (e: Exception) { toast("File नहीं बनी") }
            }
            .setNeutralButton("💾 Phone में save") { _, _ ->
                val path = PdfMaker.saveTextToDownloads(this, "﻿" + csvText(),
                    "bhatta-hisaab-${Fmt.today()}.csv", "text/csv")
                toast(if (path != null) "✅ Save हुआ: $path" else "Save नहीं हुआ")
            }
            .setNegativeButton("रद्द", null).show()
    }

    // ---------- BACKUP ----------
    private var lastAutoBackupDay = ""
    private fun autoBackup() {
        try {
            if (!store.getBool("autoBackup", true)) return
            if (store.isEmptyData()) return // खाली app पुराने backup को मिटाए नहीं
            val today = Fmt.today()
            if (lastAutoBackupDay == today || store.getStr("lastAutoBackup") == today) return
            lastAutoBackupDay = today; store.putStr("lastAutoBackup", today)
            File(filesDir, "auto-backup.json").writeText(store.exportJson(), Charsets.UTF_8)
            PdfMaker.saveTextToDownloads(this, store.exportJson(), "bhatta-hisaab-backup.json", "application/json")
        } catch (e: Exception) { }
    }
    private fun backupShare() {
        try {
            val f = File(File(cacheDir, "shared").apply { mkdirs() }, "bhatta-hisaab-backup-${Fmt.today()}.json")
            f.writeText(store.exportJson(), Charsets.UTF_8)
            PdfMaker.share(this, f, "application/json")
        } catch (e: Exception) { toast("Backup नहीं बना") }
    }
    private fun backupSave() {
        val path = PdfMaker.saveTextToDownloads(this, store.exportJson(),
            "bhatta-hisaab-backup-${Fmt.today()}.json", "application/json")
        toast(if (path != null) "✅ Backup save हुआ: $path" else "Backup save नहीं हुआ")
    }
    private var cachedBackup: Pair<String, String>? = null
    private var backupSearched = false
    /** Downloads/BhattaHisaab में सबसे नया backup अपने आप खोजो। Pair(file नाम, text) */
    private fun findBackupInDownloads(force: Boolean = false): Pair<String, String>? {
        if (backupSearched && !force) return cachedBackup
        backupSearched = true; cachedBackup = null
        fun valid(text: String): Boolean = try {
            val o = JSONObject(text)
            Store.KEYS.any { (o.optJSONArray(it)?.length() ?: 0) > 0 }
        } catch (e: Exception) { false }
        // 1) MediaStore Downloads (अपने package की बनाई file बिना permission पढ़ी जाती है)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val proj = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
                contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj,
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                    arrayOf("%bhatta-hisaab-backup%"),
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC")?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0); val name = c.getString(1) ?: "backup"
                        val uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                        val text = try {
                            contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                        } catch (e: Exception) { "" }
                        if (valid(text)) { cachedBackup = name to text; return cachedBackup }
                    }
                }
            }
        } catch (e: Exception) { }
        // 2) सीधा folder (पुराने Android / permission हो तो)
        try {
            @Suppress("DEPRECATION")
            val base = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS)
            val files = listOf(File(base, "BhattaHisaab"), base)
                .flatMap { d -> d.listFiles()?.toList() ?: emptyList() }
                .filter { it.isFile && it.name.contains("bhatta-hisaab-backup") && it.name.endsWith(".json") }
                .sortedByDescending { it.lastModified() }
            for (f in files) {
                val text = try { f.readText(Charsets.UTF_8) } catch (e: Exception) { "" }
                if (valid(text)) { cachedBackup = f.name to text; return cachedBackup }
            }
        } catch (e: Exception) { }
        return null
    }

    /** एक tap restore: backup खुद खोजो, confirm करो, हिसाब वापस। */
    private fun restoreOldHisaab() {
        val found = findBackupInDownloads(force = true)
        if (found == null) {
            AlertDialog.Builder(this).setTitle("⬇️ पुराना हिसाब वापस लाओ")
                .setMessage("Downloads में backup नहीं मिला।\n\nपहले पुराने app में जाकर \"💾 Backup phone में save करो\" दबाओ, फिर यहाँ आकर ये button फिर दबाओ — हिसाब अपने आप वापस आ जाएगा।\n\nBackup file कहीं और save है तो नीचे से चुन भी सकते हो।")
                .setPositiveButton("📁 File चुनकर लाओ") { _, _ -> pickRestoreFile() }
                .setNegativeButton("ठीक है", null).show()
            return
        }
        val warn = if (store.isEmptyData()) "" else "\n\n⚠️ ध्यान दो: अभी का हिसाब पुराने backup वाले से बदल जाएगा।"
        AlertDialog.Builder(this).setTitle("⬇️ पुराना हिसाब वापस लाओ")
            .setMessage("पुराना backup मिल गया:\n${found.first}$warn\n\nवापस लाएँ?")
            .setPositiveButton("हाँ, वापस लाओ") { _, _ ->
                if (store.importJson(found.second)) {
                    toast("✅ पुराना हिसाब वापस आ गया!")
                    tab = "home"; buildUi()
                } else toast("Backup सही नहीं है")
            }
            .setNegativeButton("रद्द", null).show()
    }

    private fun pickRestoreFile() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            }, REQ_RESTORE)
        } catch (e: Exception) { toast("File picker नहीं खुला") }
    }
    private fun pickRange() {
        val c = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            rangeFrom = String.format("%04d-%02d-%02d", y, m + 1, d)
            DatePickerDialog(this, { _, y2, m2, d2 ->
                rangeTo = String.format("%04d-%02d-%02d", y2, m2 + 1, d2)
                if (rangeTo < rangeFrom) { val t = rangeFrom; rangeFrom = rangeTo; rangeTo = t }
                render()
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
                .apply { setTitle("कब तक?") }.show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
            .apply { setTitle("कब से?") }.show()
    }

    // ---------- SETTINGS ----------
    private fun settingsDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        fun field(label: String, value: String, numeric: Boolean = false): EditText {
            box.addView(tv(label, 13, mut, true).apply { setPadding(0, dp(10), 0, dp(2)) })
            val et = EditText(this).apply {
                setText(value); textSize = 16f
                if (numeric) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
            box.addView(et); return et
        }
        val kiln = field("भट्ठे का नाम", store.getStr("kilnName", "भट्ठा हिसाब"))
        val owner = field("आपका नाम", store.getStr("ownerName"))
        val wage = field("मजदूरी rate default (₹ प्रति 1000 पथाई)", Fmt.num(store.getNum("wageRate", 600.0)).replace(",", ""), true)
        val pin = field("PIN lock (खाली = बंद, 4 अंक)", store.getStr("pin"), true)
        val rem = CheckBox(this).apply {
            text = "रोज़ शाम 8 बजे याद दिलाओ (entry लिखने के लिए)"
            isChecked = store.getBool("reminder", false); setTextColor(txt)
        }
        box.addView(rem)
        val autoBk = CheckBox(this).apply {
            text = "Auto backup (Downloads में अपने आप save)"
            isChecked = store.getBool("autoBackup", true); setTextColor(txt)
        }
        box.addView(autoBk)
        box.addView(tv("भट्ठा हिसाब v2.0 • Photo OCR, PDF, AI हिसाब • data phone में ही रहता है।", 11, mut)
            .apply { setPadding(0, dp(12), 0, 0) })
        val sv = ScrollView(this); sv.addView(box)
        AlertDialog.Builder(this).setTitle("⚙️ Settings").setView(sv)
            .setPositiveButton("💾 Save") { _, _ ->
                store.putStr("kilnName", kiln.text.toString().trim().ifEmpty { "भट्ठा हिसाब" })
                store.putStr("ownerName", owner.text.toString().trim())
                store.putNum("wageRate", wage.text.toString().toDoubleOrNull() ?: 600.0)
                store.putStr("pin", pin.text.toString().trim())
                store.putBool("reminder", rem.isChecked)
                store.putBool("autoBackup", autoBk.isChecked)
                if (rem.isChecked) setReminder() else cancelReminder()
                unlocked = true; buildUi(); toast("✅ Save हो गया")
            }
            .setNegativeButton("रद्द", null).show()
    }
    private fun setReminder() {
        try {
            if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 5)
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(this, 7, Intent(this, ReminderReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val c = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 20); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
                if (timeInMillis < System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, c.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
        } catch (e: Exception) { toast("Reminder नहीं लगा") }
    }
    private fun cancelReminder() {
        try {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(this, 7, Intent(this, ReminderReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            am.cancel(pi)
        } catch (e: Exception) { }
    }
}
