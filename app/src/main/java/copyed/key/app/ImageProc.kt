package copyed.key.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

object ImageProc {

    fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int = 1400): Bitmap? {
        val cr = ctx.contentResolver
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
        if (b.outWidth <= 0) return null
        var sample = 1
        while (max(b.outWidth, b.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val o = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return null
        var deg = 0
        try {
            cr.openInputStream(uri)?.use {
                deg = when (ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }
        } catch (_: Exception) {}
        val k = minOf(1f, maxSide.toFloat() / max(raw.width, raw.height))
        if (deg == 0 && k >= 1f) return raw
        val m = Matrix()
        m.postRotate(deg.toFloat())
        m.postScale(k, k)
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    }

    fun gray(bmp: Bitmap): IntArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        return IntArray(w * h) {
            val c = px[it]
            (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000
        }
    }

    fun otsu(g: IntArray): Int {
        val hist = IntArray(256)
        for (v in g) hist[v]++
        val total = g.size
        var sum = 0L
        for (i in 0..255) sum += i.toLong() * hist[i]
        var sb = 0L
        var wb = 0
        var best = 0.0
        var th = 128
        for (t in 0..255) {
            wb += hist[t]
            if (wb == 0) continue
            val wf = total - wb
            if (wf == 0) break
            sb += t.toLong() * hist[t]
            val mb = sb.toDouble() / wb
            val mf = (sum - sb).toDouble() / wf
            val between = wb.toDouble() * wf * (mb - mf) * (mb - mf)
            if (between > best) { best = between; th = t }
        }
        return th
    }

    class Seg(val labels: IntArray, val sizes: IntArray)

    fun label(g: IntArray, w: Int, h: Int, t: Int, invert: Boolean): Seg {
        val n = w * h
        val labels = IntArray(n)
        val queue = IntArray(n)
        val sizes = ArrayList<Int>()
        sizes.add(0)
        var next = 1
        for (s in 0 until n) {
            if (labels[s] != 0 || !((g[s] < t) != invert)) continue
            var head = 0
            var tail = 0
            queue[tail++] = s
            labels[s] = next
            while (head < tail) {
                val p = queue[head++]
                val x = p % w
                val y = p / w
                if (x > 0) { val q = p - 1; if (labels[q] == 0 && ((g[q] < t) != invert)) { labels[q] = next; queue[tail++] = q } }
                if (x < w - 1) { val q = p + 1; if (labels[q] == 0 && ((g[q] < t) != invert)) { labels[q] = next; queue[tail++] = q } }
                if (y > 0) { val q = p - w; if (labels[q] == 0 && ((g[q] < t) != invert)) { labels[q] = next; queue[tail++] = q } }
                if (y < h - 1) { val q = p + w; if (labels[q] == 0 && ((g[q] < t) != invert)) { labels[q] = next; queue[tail++] = q } }
            }
            sizes.add(tail)
            next++
        }
        return Seg(labels, sizes.toIntArray())
    }

    /** Выбирает компоненту: ближайшую к точке касания, иначе самую большую. */
    fun pickLabel(seg: Seg, w: Int, h: Int, sx: Int, sy: Int): Int {
        if (seg.sizes.size <= 1) return 0
        if (sx >= 0 && sy >= 0) {
            for (r in 0..40) {
                for (dy in -r..r) for (dx in -r..r) {
                    if (max(abs(dx), abs(dy)) != r) continue
                    val x = sx + dx
                    val y = sy + dy
                    if (x in 0 until w && y in 0 until h) {
                        val l = seg.labels[y * w + x]
                        if (l > 0) return l
                    }
                }
            }
        }
        var best = 1
        for (l in 2 until seg.sizes.size) if (seg.sizes[l] > seg.sizes[best]) best = l
        return best
    }

    fun overlay(seg: Seg, label: Int, w: Int, h: Int): Bitmap {
        val px = IntArray(w * h)
        val col = Color.argb(120, 0, 230, 140)
        if (label > 0) for (i in px.indices) if (seg.labels[i] == label) px[i] = col
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    class Extracted(val top: FloatArray, val bot: FloatArray, val stepMm: Float, val angleDeg: Float)

    fun extract(
        seg: Seg, label: Int, w: Int, h: Int,
        ppm: Float, smoothMm: Float, stepMm: Float, rot: Boolean
    ): Extracted? {
        if (label <= 0 || ppm <= 0f) return null
        val cnt = seg.sizes[label]
        if (cnt < 300) return null
        val xs = FloatArray(cnt)
        val ys = FloatArray(cnt)
        var k = 0
        var sx = 0.0
        var sy = 0.0
        val lab = seg.labels
        for (i in 0 until w * h) {
            if (lab[i] == label) {
                val x = (i % w).toFloat()
                val y = (i / w).toFloat()
                xs[k] = x; ys[k] = y; sx += x; sy += y; k++
            }
        }
        val cx = (sx / cnt).toFloat()
        val cy = (sy / cnt).toFloat()
        var sxx = 0.0; var syy = 0.0; var sxy = 0.0
        for (j in 0 until cnt) {
            val dx = (xs[j] - cx).toDouble()
            val dy = (ys[j] - cy).toDouble()
            sxx += dx * dx; syy += dy * dy; sxy += dx * dy
        }
        val th = 0.5 * atan2(2 * sxy, sxx - syy)
        val c = cos(th).toFloat()
        val s = sin(th).toFloat()
        val u = FloatArray(cnt)
        val v = FloatArray(cnt)
        var uMin = Float.MAX_VALUE
        var uMax = -Float.MAX_VALUE
        for (j in 0 until cnt) {
            val dx = xs[j] - cx
            val dy = ys[j] - cy
            u[j] = dx * c + dy * s
            v[j] = -dx * s + dy * c
            if (u[j] < uMin) uMin = u[j]
            if (u[j] > uMax) uMax = u[j]
        }
        val mid = (uMin + uMax) / 2f
        var left = 0
        for (j in 0 until cnt) if (u[j] < mid) left++
        // голова ключа (больше площадь) должна оказаться слева
        val flip = ((cnt - left) > left) != rot
        var lo = uMin
        var hi = uMax
        if (flip) {
            for (j in 0 until cnt) { u[j] = -u[j]; v[j] = -v[j] }
            lo = -uMax; hi = -uMin
        }
        val n = (hi - lo).toInt() + 2
        val mn = FloatArray(n) { Float.MAX_VALUE }
        val mx = FloatArray(n) { -Float.MAX_VALUE }
        for (j in 0 until cnt) {
            val i = (u[j] - lo).toInt().coerceIn(0, n - 1)
            if (v[j] - 0.5f < mn[i]) mn[i] = v[j] - 0.5f
            if (v[j] + 0.5f > mx[i]) mx[i] = v[j] + 0.5f
        }
        var a = 0
        while (a < n && mn[a] == Float.MAX_VALUE) a++
        var b = n - 1
        while (b >= 0 && mn[b] == Float.MAX_VALUE) b--
        if (b - a < 10) return null
        fillGaps(mn, mx, a, b)
        val win = (smoothMm * ppm).roundToInt().coerceAtLeast(1) or 1
        val sTop = smooth(mn, a, b, win)
        val sBot = smooth(mx, a, b, win)

        val stepPx = stepMm * ppm
        val m = ((b - a) / stepPx).toInt() + 1
        val top = FloatArray(m)
        val bot = FloatArray(m)
        for (q in 0 until m) {
            val pos = a + q * stepPx
            top[q] = interp(sTop, pos, b) / ppm
            bot[q] = interp(sBot, pos, b) / ppm
        }
        var minV = Float.MAX_VALUE
        for (q in 0 until m) if (top[q] < minV) minV = top[q]
        for (q in 0 until m) { top[q] -= minV; bot[q] -= minV }
        val angle = Math.toDegrees(th).toFloat() + (if (flip) 180f else 0f)
        return Extracted(top, bot, stepMm, angle)
    }

    private fun interp(a: FloatArray, pos: Float, hi: Int): Float {
        val i0 = pos.toInt().coerceIn(0, hi)
        val i1 = minOf(i0 + 1, hi)
        val f = pos - i0
        return a[i0] + (a[i1] - a[i0]) * f
    }

    private fun fillGaps(mn: FloatArray, mx: FloatArray, a: Int, b: Int) {
        var i = a
        while (i <= b) {
            if (mn[i] == Float.MAX_VALUE) {
                var j = i
                while (mn[j] == Float.MAX_VALUE) j++
                for (q in i until j) {
                    val t = (q - (i - 1)).toFloat() / (j - (i - 1))
                    mn[q] = mn[i - 1] + (mn[j] - mn[i - 1]) * t
                    mx[q] = mx[i - 1] + (mx[j] - mx[i - 1]) * t
                }
                i = j
            } else i++
        }
    }

    private fun smooth(a: FloatArray, lo: Int, hi: Int, win: Int): FloatArray {
        val out = a.copyOf()
        val hw = win / 2
        for (i in lo..hi) {
            var s = 0f
            var cnt = 0
            for (q in i - hw..i + hw) { s += a[q.coerceIn(lo, hi)]; cnt++ }
            out[i] = s / cnt
        }
        return out
    }
}
