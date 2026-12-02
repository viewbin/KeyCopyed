package copyed.key.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object Blueprint {
    private const val M = 10f

    private fun f(x: Float) = String.format(Locale.US, "%.3f", x)

    private fun totalW(p: KeyProfile) = p.lengthMm + 2 * M
    private fun totalH(p: KeyProfile) = p.maxV() + M + 16f

    /** Чертёж в миллиметрах (холст уже масштабирован). */
    fun draw(c: Canvas, p: KeyProfile) {
        val L = p.lengthMm
        val H = p.maxV()
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.style = Paint.Style.STROKE
        for (i in 0..L.toInt()) {
            val major = i % 5 == 0
            line.color = if (major) 0xFFB8B8B8.toInt() else 0xFFE4E4E4.toInt()
            line.strokeWidth = if (major) 0.12f else 0.06f
            c.drawLine(M + i, M, M + i, M + H, line)
        }
        for (j in 0..H.toInt()) {
            val major = j % 5 == 0
            line.color = if (major) 0xFFB8B8B8.toInt() else 0xFFE4E4E4.toInt()
            line.strokeWidth = if (major) 0.12f else 0.06f
            c.drawLine(M, M + j, M + L, M + j, line)
        }
        val n = p.top.size
        val path = Path()
        path.moveTo(M, M + p.top[0])
        for (i in 1 until n) path.lineTo(M + i * p.stepMm, M + p.top[i])
        for (i in n - 1 downTo 0) path.lineTo(M + i * p.stepMm, M + p.bot[i])
        path.close()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.style = Paint.Style.FILL
        fill.color = 0x66BBD0F0
        c.drawPath(path, fill)
        val st = Paint(Paint.ANTI_ALIAS_FLAG)
        st.style = Paint.Style.STROKE
        st.strokeWidth = 0.2f
        st.color = Color.BLACK
        st.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, st)

        // линейка 10 мм
        val by = M + H + 3.5f
        c.drawLine(M, by, M + 10f, by, st)
        c.drawLine(M, by - 1f, M, by + 1f, st)
        c.drawLine(M + 10f, by - 1f, M + 10f, by + 1f, st)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = Color.BLACK
        tp.textSize = 2.4f
        c.drawText("10 мм — проверьте линейкой после печати", M + 12f, by + 0.8f, tp)
        tp.textSize = 3.4f
        c.drawText(p.name, M, M + H + 9f, tp)
        tp.textSize = 2.4f
        c.drawText(
            String.format(
                Locale.US, "Длина %.2f мм · макс. ширина %.2f мм · масштаб 1:1 · сетка 1 мм · режущая грань: %s",
                L, p.maxThickness(), if (p.edge == 0) "верх" else "низ"
            ),
            M, M + H + 13f, tp
        )
    }

    fun png(p: KeyProfile, dpi: Float): Bitmap {
        val s = dpi / 25.4f
        val bmp = Bitmap.createBitmap(
            (totalW(p) * s).toInt().coerceAtLeast(1), (totalH(p) * s).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.scale(s, s)
        draw(c, p)
        return bmp
    }

    /** PDF формата A4: 1 мм чертежа = 1 мм на бумаге (печатать в масштабе 100%). */
    fun pdf(p: KeyProfile, out: File) {
        val doc = PdfDocument()
        val k = 72f / 25.4f
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        page.canvas.scale(k, k)
        draw(page.canvas, p)
        doc.finishPage(page)
        FileOutputStream(out).use { doc.writeTo(it) }
        doc.close()
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun svg(p: KeyProfile): String {
        val L = p.lengthMm
        val H = p.maxV()
        val w = totalW(p)
        val h = totalH(p)
        val sb = StringBuilder()
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${f(w)}mm\" height=\"${f(h)}mm\" viewBox=\"0 0 ${f(w)} ${f(h)}\">\n")
        sb.append("<rect width=\"100%\" height=\"100%\" fill=\"white\"/>\n")
        for (i in 0..L.toInt()) {
            val major = i % 5 == 0
            sb.append("<line x1=\"${f(M + i)}\" y1=\"${f(M)}\" x2=\"${f(M + i)}\" y2=\"${f(M + H)}\" stroke=\"${if (major) "#b8b8b8" else "#e4e4e4"}\" stroke-width=\"${if (major) "0.12" else "0.06"}\"/>\n")
        }
        for (j in 0..H.toInt()) {
            val major = j % 5 == 0
            sb.append("<line x1=\"${f(M)}\" y1=\"${f(M + j)}\" x2=\"${f(M + L)}\" y2=\"${f(M + j)}\" stroke=\"${if (major) "#b8b8b8" else "#e4e4e4"}\" stroke-width=\"${if (major) "0.12" else "0.06"}\"/>\n")
        }
        val n = p.top.size
        sb.append("<path fill=\"#bbd0f0\" fill-opacity=\"0.4\" stroke=\"black\" stroke-width=\"0.2\" stroke-linejoin=\"round\" d=\"")
        sb.append("M ${f(M)} ${f(M + p.top[0])}")
        for (i in 1 until n) sb.append(" L ${f(M + i * p.stepMm)} ${f(M + p.top[i])}")
        for (i in n - 1 downTo 0) sb.append(" L ${f(M + i * p.stepMm)} ${f(M + p.bot[i])}")
        sb.append(" Z\"/>\n")
        val by = M + H + 3.5f
        sb.append("<path d=\"M ${f(M)} ${f(by)} H ${f(M + 10)} M ${f(M)} ${f(by - 1)} V ${f(by + 1)} M ${f(M + 10)} ${f(by - 1)} V ${f(by + 1)}\" stroke=\"black\" stroke-width=\"0.2\" fill=\"none\"/>\n")
        sb.append("<text x=\"${f(M + 12)}\" y=\"${f(by + 0.8f)}\" font-size=\"2.4\" font-family=\"sans-serif\">10 мм</text>\n")
        sb.append("<text x=\"${f(M)}\" y=\"${f(M + H + 9)}\" font-size=\"3.4\" font-family=\"sans-serif\">${esc(p.name)}</text>\n")
        sb.append(
            "<text x=\"${f(M)}\" y=\"${f(M + H + 13)}\" font-size=\"2.4\" font-family=\"sans-serif\">" +
                String.format(Locale.US, "Длина %.2f мм · макс. ширина %.2f мм · масштаб 1:1", L, p.maxThickness()) +
                "</text>\n"
        )
        sb.append("</svg>\n")
        return sb.toString()
    }

    /** DXF (замкнутая полилиния, миллиметры, Y вверх) — для САПР и лазерной резки. */
    fun dxf(p: KeyProfile): String {
        val sb = StringBuilder()
        sb.append("0\nSECTION\n2\nENTITIES\n0\nPOLYLINE\n8\nKEY\n66\n1\n70\n1\n")
        fun v(x: Float, y: Float) {
            sb.append("0\nVERTEX\n8\nKEY\n10\n${f(x)}\n20\n${f(-y)}\n")
        }
        val n = p.top.size
        for (i in 0 until n) v(i * p.stepMm, p.top[i])
        for (i in n - 1 downTo 0) v(i * p.stepMm, p.bot[i])
        sb.append("0\nSEQEND\n8\nKEY\n0\nENDSEC\n0\nEOF\n")
        return sb.toString()
    }

    /** Таблица: позиция вдоль ключа → положение режущей грани и высота профиля. */
    fun table(p: KeyProfile): String {
        val sb = StringBuilder()
        sb.append("  x, мм   грань y, мм   высота, мм\n")
        var x = 0
        while (x <= p.lengthMm.toInt()) {
            val i = Math.round(x / p.stepMm).coerceIn(0, p.top.size - 1)
            val e = if (p.edge == 0) p.top[i] else p.bot[i]
            sb.append(String.format(Locale.US, "%6d  %12.2f  %11.2f\n", x, e, p.bot[i] - p.top[i]))
            x++
        }
        return sb.toString()
    }
}
