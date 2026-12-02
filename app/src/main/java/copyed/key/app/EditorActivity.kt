package copyed.key.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.hypot
import kotlin.math.roundToInt

class EditorActivity : AppCompatActivity() {

    private lateinit var canvas: CanvasView
    private lateinit var panel: LinearLayout
    private lateinit var stepTitle: TextView
    private lateinit var backBtn: Button
    private lateinit var nextBtn: Button

    private var step = 0
    private var editId: String? = null
    private var editName: String? = null
    private var editCreated = 0L

    private var bitmap: android.graphics.Bitmap? = null
    private var gray: IntArray? = null
    private var photoFile: File? = null

    private var pxPerMm = 0f
    private var thr = 128
    private var invert = false
    private var rot180 = false
    private var smoothMm = 0.15f
    private var seedX = -1
    private var seedY = -1

    // worker-only (читаются и пишутся только в потоке exec)
    private var seg: ImageProc.Seg? = null
    private var label = 0

    private var extracted: ImageProc.Extracted? = null
    private var patt: PatternState? = null

    private val exec = Executors.newSingleThreadExecutor()
    private val gen = AtomicInteger()
    private val dirty = AtomicBoolean(true)
    private var infoText: TextView? = null
    private var readout: TextView? = null
    private var nudgeStep = 0.05f

    private val gray0 = 0xFFB0BEC5.toInt()
    private val accent = 0xFF4DD0B1.toInt()

    private val takePic = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile
        if (ok && f != null) {
            loadPhoto(FileProvider.getUriForFile(this, "$packageName.fileprovider", f))
        }
    }
    private val pickPic = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("photo")?.let { photoFile = File(it) }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF101418.toInt())

        stepTitle = label("", 16f)
        stepTitle.setPadding(dp(12), dp(10), dp(12), dp(6))
        canvas = CanvasView(this)
        panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(12), dp(6), dp(12), dp(6))
        val scroll = ScrollView(this)
        scroll.addView(panel)

        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.setPadding(dp(8), dp(4), dp(8), dp(8))
        backBtn = btn("Назад") {
            if (step > 0 && editId == null) { step--; showStep() }
        }
        nextBtn = btn("Далее") { onNext() }
        nav.addView(backBtn, lp1())
        nav.addView(nextBtn, lp1())

        root.addView(stepTitle)
        root.addView(canvas, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.40f).toInt()
            )
        )
        root.addView(nav)
        setContentView(root)

        val id = intent.getStringExtra("id")
        if (id != null) {
            val p = Store.load(this, id)
            if (p != null) {
                editId = p.id
                editName = p.name
                editCreated = p.createdAt
                val st = PatternState(p.stepMm, p.top.copyOf(), p.bot.copyOf(), p.top.copyOf(), p.bot.copyOf(), p.edge)
                initZone(st)
                patt = st
                step = 3
            }
        }
        showStep()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("photo", photoFile?.absolutePath)
    }

    override fun onDestroy() {
        super.onDestroy()
        exec.shutdownNow()
    }

    private fun lp1() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun onNext() {
        when (step) {
            0 -> if (bitmap == null) toast("Сначала сделайте или выберите фото") else { step = 1; showStep() }
            1 -> if (pxPerMm <= 0f) toast("Отметьте две точки и введите расстояние") else { step = 2; showStep() }
            2 -> {
                val ex = extracted
                if (ex == null) toast("Ключ не выделен") else {
                    val st = PatternState(ex.stepMm, ex.top.copyOf(), ex.bot.copyOf(), ex.top.copyOf(), ex.bot.copyOf(), 0)
                    initZone(st)
                    patt = st
                    step = 3
                    showStep()
                }
            }
            3 -> saveDialog()
        }
    }

    private fun initZone(st: PatternState) {
        st.zoneA = (st.last * 0.4f).toInt()
        st.zoneB = (st.last * 0.99f).toInt()
        st.n = 12
        st.rebuild()
    }

    private fun showStep() {
        panel.removeAllViews()
        infoText = null
        readout = null
        backBtn.isEnabled = step > 0 && editId == null
        nextBtn.text = if (step == 3) "Сохранить" else "Далее"
        val names = arrayOf("Фото", "Масштаб", "Силуэт", "Узор")
        stepTitle.text = "Шаг ${step + 1}/4 · ${names[step]}"
        canvas.bitmap = bitmap
        when (step) {
            0 -> stepPhoto()
            1 -> stepScale()
            2 -> stepSil()
            3 -> stepPattern()
        }
        canvas.invalidate()
    }

    // ---------- Шаг 1: фото ----------

    private fun stepPhoto() {
        canvas.mode = CanvasView.Mode.NONE
        panel.addView(
            label(
                "Положите ключ на однотонный контрастный фон (белый лист или экран «Светового стола»). " +
                    "Снимайте строго сверху, с расстояния 25–30 см, без наклона. Рядом с ключом, в одной плоскости, " +
                    "положите предмет известного размера — банковскую карту (85,6 мм) — или используйте метки светового стола.",
                13f, gray0
            )
        )
        panel.addView(btn("Сделать фото") {
            val dir = File(cacheDir, "photos").apply { mkdirs() }
            val f = File(dir, "key_${System.currentTimeMillis()}.jpg")
            photoFile = f
            takePic.launch(FileProvider.getUriForFile(this, "$packageName.fileprovider", f))
        })
        panel.addView(btn("Выбрать из галереи") { pickPic.launch("image/*") })
        panel.addView(btn("Световой стол (подсветка экрана)") {
            startActivity(Intent(this, LightTableActivity::class.java))
        })
    }

    private fun loadPhoto(uri: Uri) {
        toast("Загрузка…")
        exec.execute {
            val bmp = try { ImageProc.loadBitmap(this, uri) } catch (e: Throwable) { null }
            val g = if (bmp != null) ImageProc.gray(bmp) else null
            val t = if (g != null) ImageProc.otsu(g) else 128
            runOnUiThread {
                if (bmp == null || g == null) {
                    toast("Не удалось открыть фото")
                    return@runOnUiThread
                }
                bitmap = bmp
                gray = g
                thr = t
                pxPerMm = 0f
                extracted = null
                seedX = -1
                seedY = -1
                dirty.set(true)
                canvas.points.clear()
                canvas.overlay = null
                step = 1
                showStep()
            }
        }
    }

    // ---------- Шаг 2: масштаб ----------

    private fun scaleText() = String.format(
        Locale.US, "Масштаб: %.2f пикс/мм (≈ %.2f мм на пиксель)", pxPerMm, 1f / pxPerMm
    )

    private fun stepScale() {
        canvas.mode = CanvasView.Mode.SCALE
        panel.addView(
            label(
                "Отметьте на фото две точки на предмете известного размера, лежащем в одной плоскости с ключом " +
                    "(карта — по длинной стороне, 85,6 мм). Точки можно перетаскивать. Затем введите расстояние.",
                13f, gray0
            )
        )
        val t = label(if (pxPerMm > 0f) scaleText() else "Масштаб не задан", 14f, accent)
        t.setPadding(0, dp(8), 0, dp(4))
        infoText = t
        panel.addView(t)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(btn("Карта 85,6") { askDistance("85.6") }, lp1())
        row.addView(btn("Метки 50") { askDistance("50") }, lp1())
        row.addView(btn("Другое") { askDistance("") }, lp1())
        panel.addView(row)
        canvas.onPointsChanged = {
            pxPerMm = 0f
            infoText?.text = "Масштаб не задан — введите расстояние"
        }
    }

    private fun askDistance(def: String) {
        if (canvas.points.size < 2) { toast("Сначала поставьте две точки"); return }
        val et = EditText(this)
        et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        et.setText(def)
        et.setSelection(et.text.length)
        AlertDialog.Builder(this)
            .setTitle("Расстояние между точками, мм")
            .setView(et)
            .setPositiveButton("OK") { _, _ ->
                val mm = et.text.toString().replace(',', '.').toFloatOrNull()
                if (mm == null || mm <= 0f) {
                    toast("Некорректное число")
                } else {
                    val a = canvas.points[0]
                    val b = canvas.points[1]
                    pxPerMm = hypot(a.x - b.x, a.y - b.y) / mm
                    infoText?.text = scaleText()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ---------- Шаг 3: силуэт ----------

    private fun stepSil() {
        canvas.mode = CanvasView.Mode.SIL
        canvas.onSilTap = { x, y -> seedX = x; seedY = y; recompute(true) }
        panel.addView(
            label(
                "Коснитесь ключа на фото, чтобы выбрать его. Подберите порог так, чтобы зелёная заливка точно повторяла контур ключа.",
                13f, gray0
            )
        )
        val thrLabel = label("Порог: $thr", 14f)
        panel.addView(thrLabel)
        panel.addView(seek(255, thr) { thr = it; thrLabel.text = "Порог: $it"; recompute(true) })

        val inv = CheckBox(this)
        inv.text = "Ключ светлее фона (инвертировать)"
        inv.setTextColor(0xFFFFFFFF.toInt())
        inv.isChecked = invert
        inv.setOnCheckedChangeListener { _, c -> invert = c; recompute(true) }
        panel.addView(inv)

        val smLabel = label(String.format(Locale.US, "Сглаживание: %.2f мм", smoothMm), 14f)
        panel.addView(smLabel)
        panel.addView(seek(100, (smoothMm * 100f).roundToInt()) {
            smoothMm = it / 100f
            smLabel.text = String.format(Locale.US, "Сглаживание: %.2f мм", smoothMm)
            recompute(false)
        })

        val rot = CheckBox(this)
        rot.text = "Развернуть на 180° (если голова ключа справа)"
        rot.setTextColor(0xFFFFFFFF.toInt())
        rot.isChecked = rot180
        rot.setOnCheckedChangeListener { _, c -> rot180 = c; recompute(false) }
        panel.addView(rot)

        val t = label("", 14f, accent)
        t.setPadding(0, dp(6), 0, 0)
        infoText = t
        panel.addView(t)
        dirty.set(true)
        recompute(true)
    }

    private fun recompute(relabel: Boolean) {
        val g = gray ?: return
        val bmp = bitmap ?: return
        if (relabel) dirty.set(true)
        val my = gen.incrementAndGet()
        val t = thr
        val inv = invert
        val r = rot180
        val sm = smoothMm
        val sx = seedX
        val sy = seedY
        val ppm = pxPerMm
        val w = bmp.width
        val h = bmp.height
        exec.execute {
            if (my != gen.get()) return@execute
            if (dirty.getAndSet(false) || seg == null) {
                val s = ImageProc.label(g, w, h, t, inv)
                seg = s
                label = ImageProc.pickLabel(s, w, h, sx, sy)
            }
            val sg = seg ?: return@execute
            val ex = ImageProc.extract(sg, label, w, h, ppm, sm, 0.25f, r)
            val ov = ImageProc.overlay(sg, label, w, h)
            runOnUiThread {
                if (my == gen.get()) {
                    canvas.overlay = ov
                    extracted = ex
                    infoText?.text = if (ex != null) {
                        String.format(
                            Locale.US, "Длина: %.1f мм · макс. ширина: %.1f мм",
                            (ex.top.size - 1) * ex.stepMm,
                            (0 until ex.top.size).maxOf { ex.bot[it] - ex.top[it] }
                        )
                    } else {
                        "Ключ не выделен: коснитесь ключа, поправьте порог или инверсию"
                    }
                    canvas.invalidate()
                }
            }
        }
    }

    // ---------- Шаг 4: узор ----------

    private fun edgeText(st: PatternState) =
        if (st.edge == 0) "Режущая грань: ВЕРХНЯЯ (нажмите, чтобы сменить)"
        else "Режущая грань: НИЖНЯЯ (нажмите, чтобы сменить)"

    private val uiHandler = Handler(Looper.getMainLooper())

    /** Кнопка с автоповтором при удержании. */
    @SuppressLint("ClickableViewAccessibility")
    private fun repeatBtn(text: String, action: () -> Unit): Button {
        val b = btn(text) {}
        var rep: Runnable? = null
        b.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    action()
                    val r = object : Runnable {
                        override fun run() { action(); uiHandler.postDelayed(this, 90) }
                    }
                    rep = r
                    uiHandler.postDelayed(r, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    rep?.let { uiHandler.removeCallbacks(it) }
                    rep = null
                }
            }
            true
        }
        return b
    }

    private fun moveSel(dir: Int) {
        val st = patt ?: return
        st.sel = (st.sel + dir).coerceIn(0, st.n - 1)
        updateReadout()
        canvas.invalidate()
    }

    private fun stepPattern() {
        val st = patt ?: return
        canvas.mode = CanvasView.Mode.PATTERN
        canvas.pattern = st
        canvas.onPatternChanged = { updateReadout() }
        panel.addView(
            label(
                "Кнопками ◀ ▶ переходите по ключу от точки к точке, кнопками ▲ ▼ поднимайте и опускайте режущую грань " +
                    "(удерживайте — повтор). Точки можно и тянуть пальцем. Серый пунктир — исходный замер.",
                13f, gray0
            )
        )

        // крестовина управления
        val up = repeatBtn("▲  выше") { nudge(-nudgeStep) }
        panel.addView(up)
        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.HORIZONTAL
        mid.addView(repeatBtn("◀  назад") { moveSel(-1) }, lp1())
        mid.addView(repeatBtn("вперёд  ▶") { moveSel(1) }, lp1())
        panel.addView(mid)
        val down = repeatBtn("▼  ниже") { nudge(nudgeStep) }
        panel.addView(down)

        val ro = label("", 13f, accent)
        readout = ro
        panel.addView(ro)

        // шаг изменения высоты
        val stepLab = label("", 14f)
        fun stepRefresh() {
            stepLab.text = String.format(Locale.US, "Шаг ▲▼: %.2f мм", nudgeStep)
        }
        stepRefresh()
        stepLab.setPadding(0, dp(8), 0, 0)
        panel.addView(stepLab)
        val stepRow = LinearLayout(this)
        stepRow.orientation = LinearLayout.HORIZONTAL
        for (v in floatArrayOf(0.01f, 0.05f, 0.10f, 0.25f)) {
            stepRow.addView(btn(String.format(Locale.US, "%.2f", v)) { nudgeStep = v; stepRefresh() }, lp1())
        }
        panel.addView(stepRow)

        val edgeBtn = btn(edgeText(st)) {}
        edgeBtn.setOnClickListener {
            st.edge = 1 - st.edge
            st.rebuild()
            edgeBtn.text = edgeText(st)
            updateReadout()
            canvas.invalidate()
        }
        panel.addView(edgeBtn)

        val aLab = label("", 14f)
        val bLab = label("", 14f)
        val nLab = label("", 14f)
        fun refresh() {
            aLab.text = String.format(Locale.US, "Начало зоны: %.1f мм", st.zoneA * st.step)
            bLab.text = String.format(Locale.US, "Конец зоны: %.1f мм", st.zoneB * st.step)
            nLab.text = "Количество точек: ${st.n}"
        }
        refresh()
        panel.addView(aLab)
        panel.addView(seek(100, (100f * st.zoneA / st.last).toInt()) { pr ->
            st.zoneA = (pr / 100f * st.last).toInt().coerceIn(0, maxOf(0, st.zoneB - 4))
            st.rebuild(); refresh(); updateReadout(); canvas.invalidate()
        })
        panel.addView(bLab)
        panel.addView(seek(100, (100f * st.zoneB / st.last).toInt()) { pr ->
            st.zoneB = (pr / 100f * st.last).toInt().coerceIn(minOf(st.last, st.zoneA + 4), st.last)
            st.rebuild(); refresh(); updateReadout(); canvas.invalidate()
        })
        panel.addView(nLab)
        panel.addView(seek(36, st.n - 4) { pr ->
            st.n = pr + 4
            st.rebuild(); refresh(); updateReadout(); canvas.invalidate()
        })

        panel.addView(btn("Сбросить правки") {
            st.top = st.oTop.copyOf()
            st.bot = st.oBot.copyOf()
            st.rebuild()
            updateReadout()
            canvas.invalidate()
        })
        updateReadout()
    }

    private fun nudge(dv: Float) {
        val st = patt ?: return
        val j = st.sel
        val i = st.idx[j]
        var v = st.ctrl[j] + dv
        v = if (st.edge == 0) v.coerceAtMost(st.bot[i] - 0.3f) else v.coerceAtLeast(st.top[i] + 0.3f)
        st.ctrl[j] = v
        st.applyAround(j)
        updateReadout()
        canvas.invalidate()
    }

    private fun updateReadout() {
        val st = patt ?: return
        val j = st.sel
        val i = st.idx[j]
        readout?.text = String.format(
            Locale.US, "Точка %d/%d · x = %.2f мм · y = %.2f мм · высота профиля = %.2f мм",
            j + 1, st.n, i * st.step, st.ctrl[j], st.bot[i] - st.top[i]
        )
    }

    private fun saveDialog() {
        val st = patt ?: return
        val et = EditText(this)
        et.setSingleLine()
        et.setText(editName ?: ("Ключ " + SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())))
        AlertDialog.Builder(this)
            .setTitle("Название слепка")
            .setView(et)
            .setPositiveButton("Сохранить") { _, _ ->
                val prof = KeyProfile(
                    editId ?: UUID.randomUUID().toString(),
                    et.text.toString().ifBlank { "Ключ" },
                    if (editId != null) editCreated else System.currentTimeMillis(),
                    st.step, st.top.copyOf(), st.bot.copyOf(), st.edge
                )
                prof.normalize()
                Store.save(this, prof)
                toast("Слепок сохранён")
                if (editId == null) {
                    startActivity(Intent(this, KeyActivity::class.java).putExtra("id", prof.id))
                }
                finish()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
