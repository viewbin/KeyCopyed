package copyed.key.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class CanvasView(ctx: Context) : View(ctx) {

    enum class Mode { NONE, SCALE, SIL, PATTERN }

    var mode = Mode.NONE
        set(v) { field = v; invalidate() }
    var bitmap: Bitmap? = null
    var overlay: Bitmap? = null
    val points = ArrayList<PointF>()
    var pattern: PatternState? = null
    var onSilTap: ((Int, Int) -> Unit)? = null
    var onPatternChanged: (() -> Unit)? = null
    var onPointsChanged: (() -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private var sc = 1f
    private var ox = 0f
    private var oy = 0f
    private var dragIdx = -1

    private var mapXa = 0f
    private var mapXb = 1f
    private var mapYa = 0f
    private var mapYb = 1f
    private var mapIa = 0
    private var mapIb = 1
    private var mapLeft = 0f
    private var mapTop = 0f
    private var mapRight = 1f
    private var mapBottom = 1f
    private var mapKx = 1f
    private var mapKy = 1f

    private fun fit(): Boolean {
        val b = bitmap ?: return false
        if (width == 0 || height == 0) return false
        sc = min(width / b.width.toFloat(), height / b.height.toFloat())
        ox = (width - b.width * sc) / 2f
        oy = (height - b.height * sc) / 2f
        return true
    }

    private fun toBmp(x: Float, y: Float) = PointF((x - ox) / sc, (y - oy) / sc)

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF0B0E11.toInt())
        if (mode == Mode.PATTERN) {
            pattern?.let { drawPattern(c, it) }
            return
        }
        val b = bitmap
        if (b == null || !fit()) {
            tp.color = 0xFF8A9AA6.toInt()
            tp.textSize = 16 * d
            tp.textAlign = Paint.Align.CENTER
            c.drawText("Нет фото", width / 2f, height / 2f, tp)
            return
        }
        c.save()
        c.translate(ox, oy)
        c.scale(sc, sc)
        c.drawBitmap(b, 0f, 0f, null)
        if (mode == Mode.SIL) overlay?.let { c.drawBitmap(it, 0f, 0f, null) }
        c.restore()
        if (mode == Mode.SCALE) drawScale(c)
    }

    private fun drawScale(c: Canvas) {
        paint.pathEffect = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2 * d
        paint.color = 0xFFFFC107.toInt()
        if (points.size == 2) {
            c.drawLine(
                points[0].x * sc + ox, points[0].y * sc + oy,
                points[1].x * sc + ox, points[1].y * sc + oy, paint
            )
        }
        for (p in points) {
            val x = p.x * sc + ox
            val y = p.y * sc + oy
            c.drawCircle(x, y, 10 * d, paint)
            paint.strokeWidth = 1 * d
            c.drawLine(x - 16 * d, y, x + 16 * d, y, paint)
            c.drawLine(x, y - 16 * d, x, y + 16 * d, paint)
            paint.strokeWidth = 2 * d
        }
        if (points.size == 2) {
            val px = hypot(points[0].x - points[1].x, points[0].y - points[1].y)
            tp.color = 0xFFFFC107.toInt()
            tp.textSize = 13 * d
            tp.textAlign = Paint.Align.CENTER
            c.drawText(
                String.format(java.util.Locale.US, "%.0f пикс", px),
                (points[0].x + points[1].x) / 2f * sc + ox,
                (points[0].y + points[1].y) / 2f * sc + oy - 12 * d, tp
            )
        }
    }

    // ---------- Узор ----------

    private fun computeMap(p: PatternState) {
        val len = p.last * p.step
        val xa = max(0f, p.zoneA * p.step - 1.5f)
        val xb = min(len, p.zoneB * p.step + 1.5f)
        val ia = floor(xa / p.step).toInt().coerceIn(0, p.last)
        val ib = ceil(xb / p.step).toInt().coerceIn(0, p.last)
        var ya = Float.MAX_VALUE
        var yb = -Float.MAX_VALUE
        for (i in ia..ib) {
            ya = min(ya, min(p.top[i], p.oTop[i]))
            yb = max(yb, max(p.bot[i], p.oBot[i]))
        }
        ya -= 0.6f
        yb += 0.6f
        mapXa = xa; mapXb = xb; mapYa = ya; mapYb = yb; mapIa = ia; mapIb = ib
        mapLeft = 46 * d
        mapRight = width - 12 * d
        mapTop = 14 * d
        mapBottom = height - 26 * d
        mapKx = (mapRight - mapLeft) / max(0.1f, xb - xa)
        mapKy = (mapBottom - mapTop) / max(0.1f, yb - ya)
    }

    private fun px(mm: Float) = mapLeft + (mm - mapXa) * mapKx
    private fun py(mm: Float) = mapTop + (mm - mapYa) * mapKy

    private fun poly(arr: FloatArray, p: PatternState): Path {
        val path = Path()
        for (i in mapIa..mapIb) {
            val x = px(i * p.step)
            val y = py(arr[i])
            if (i == mapIa) path.moveTo(x, y) else path.lineTo(x, y)
        }
        return path
    }

    private fun drawPattern(c: Canvas, p: PatternState) {
        computeMap(p)
        tp.textSize = 11 * d
        tp.color = 0xFF8A9AA6.toInt()
        paint.style = Paint.Style.STROKE
        paint.pathEffect = null
        paint.strokeWidth = 1f

        var gx = ceil(mapXa).toInt()
        while (gx <= mapXb) {
            val x = px(gx.toFloat())
            val major = gx % 5 == 0
            paint.color = if (major) 0xFF3A4652.toInt() else 0xFF1F2830.toInt()
            c.drawLine(x, mapTop, x, mapBottom, paint)
            if (major) {
                tp.textAlign = Paint.Align.CENTER
                c.drawText("$gx", x, height - 8 * d, tp)
            }
            gx++
        }
        val ls = if (mapKy > 18 * d) 1 else if (mapKy > 9 * d) 2 else 5
        var gy = ceil(mapYa).toInt()
        while (gy <= mapYb) {
            val y = py(gy.toFloat())
            paint.color = if (gy % 5 == 0) 0xFF3A4652.toInt() else 0xFF1F2830.toInt()
            c.drawLine(mapLeft, y, mapRight, y, paint)
            if (gy % ls == 0) {
                tp.textAlign = Paint.Align.LEFT
                c.drawText("$gy", 6 * d, y + 4 * d, tp)
            }
            gy++
        }

        // заливка тела ключа
        val fill = Path()
        for (i in mapIa..mapIb) {
            val x = px(i * p.step)
            val y = py(p.top[i])
            if (i == mapIa) fill.moveTo(x, y) else fill.lineTo(x, y)
        }
        for (i in mapIb downTo mapIa) fill.lineTo(px(i * p.step), py(p.bot[i]))
        fill.close()
        paint.style = Paint.Style.FILL
        paint.color = 0x22FFFFFF
        c.drawPath(fill, paint)

        paint.style = Paint.Style.STROKE
        // вторая грань
        paint.color = Color.WHITE
        paint.strokeWidth = 2 * d
        c.drawPath(poly(if (p.edge == 0) p.bot else p.top, p), paint)
        // исходный замер выбранной грани
        paint.color = 0xFF8A9AA6.toInt()
        paint.strokeWidth = 1.5f * d
        paint.pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
        c.drawPath(poly(if (p.edge == 0) p.oTop else p.oBot, p), paint)
        paint.pathEffect = null
        // текущая грань
        paint.color = 0xFF4DD0B1.toInt()
        paint.strokeWidth = 3 * d
        c.drawPath(poly(p.arr(), p), paint)

        for (j in p.idx.indices) {
            val x = px(p.idx[j] * p.step)
            val y = py(p.ctrl[j])
            val r = (if (j == p.sel) 11 else 8) * d
            paint.style = Paint.Style.FILL
            paint.color = if (j == p.sel) Color.WHITE else 0xFF4DD0B1.toInt()
            c.drawCircle(x, y, r, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            paint.color = 0xFF0B0E11.toInt()
            c.drawCircle(x, y, r, paint)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (mode) {
            Mode.SCALE -> touchScale(e)
            Mode.SIL -> {
                if (e.action == MotionEvent.ACTION_UP && fit()) {
                    val b = toBmp(e.x, e.y)
                    val bm = bitmap
                    if (bm != null && b.x >= 0 && b.y >= 0 && b.x < bm.width && b.y < bm.height) {
                        onSilTap?.invoke(b.x.toInt(), b.y.toInt())
                    }
                }
            }
            Mode.PATTERN -> touchPattern(e)
            else -> {}
        }
        return true
    }

    private fun touchScale(e: MotionEvent) {
        if (!fit()) return
        val bm = bitmap ?: return
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                dragIdx = -1
                var bd = 40 * d
                for (i in points.indices) {
                    val dist = hypot(points[i].x * sc + ox - e.x, points[i].y * sc + oy - e.y)
                    if (dist < bd) { bd = dist; dragIdx = i }
                }
                if (dragIdx < 0) {
                    val b = toBmp(e.x, e.y)
                    if (b.x >= 0 && b.y >= 0 && b.x < bm.width && b.y < bm.height) {
                        if (points.size >= 2) points.clear()
                        points.add(b)
                        dragIdx = points.size - 1
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragIdx >= 0 && dragIdx < points.size) {
                    val b = toBmp(e.x, e.y)
                    points[dragIdx] = PointF(
                        b.x.coerceIn(0f, bm.width - 1f), b.y.coerceIn(0f, bm.height - 1f)
                    )
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragIdx >= 0) onPointsChanged?.invoke()
                dragIdx = -1
            }
        }
    }

    private fun touchPattern(e: MotionEvent) {
        val p = pattern ?: return
        computeMap(p)
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                var best = -1
                var bd = 44 * d
                for (j in p.idx.indices) {
                    val dist = hypot(px(p.idx[j] * p.step) - e.x, py(p.ctrl[j]) - e.y)
                    if (dist < bd) { bd = dist; best = j }
                }
                dragIdx = best
                if (best >= 0) {
                    p.sel = best
                    onPatternChanged?.invoke()
                    invalidate()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragIdx >= 0 && dragIdx < p.idx.size) {
                    val i = p.idx[dragIdx]
                    var mm = (e.y - mapTop) / mapKy + mapYa
                    mm = if (p.edge == 0) mm.coerceAtMost(p.bot[i] - 0.3f) else mm.coerceAtLeast(p.top[i] + 0.3f)
                    p.ctrl[dragIdx] = mm
                    p.applyAround(dragIdx)
                    onPatternChanged?.invoke()
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragIdx = -1
        }
    }
}
