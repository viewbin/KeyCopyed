package copyed.key.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Белый экран максимальной яркости: ключ на нём даёт чистый силуэт для фото. */
class LightTableActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val lp = window.attributes
        lp.screenBrightness = 1f
        window.attributes = lp
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val ctl = WindowInsetsControllerCompat(window, window.decorView)
        ctl.hide(WindowInsetsCompat.Type.systemBars())
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContentView(TableView(this))
    }
}

class TableView(ctx: Context) : View(ctx) {
    private var grid = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mmX = ctx.resources.displayMetrics.xdpi / 25.4f
    private val mmY = ctx.resources.displayMetrics.ydpi / 25.4f
    private val d = ctx.resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.WHITE)
        p.style = Paint.Style.STROKE
        if (grid) {
            var i = 0
            while (i * mmX < width) {
                p.color = if (i % 10 == 0) 0xFFCFCFCF.toInt() else 0xFFE9E9E9.toInt()
                p.strokeWidth = 1f
                c.drawLine(i * mmX, 0f, i * mmX, height.toFloat(), p)
                i++
            }
            i = 0
            while (i * mmY < height) {
                p.color = if (i % 10 == 0) 0xFFCFCFCF.toInt() else 0xFFE9E9E9.toInt()
                c.drawLine(0f, i * mmY, width.toFloat(), i * mmY, p)
                i++
            }
        }
        // две метки ровно 50 мм (по данным экрана)
        p.color = Color.BLACK
        p.strokeWidth = 2f
        val cx = width / 2f
        val cy = 22 * mmY
        for (s in floatArrayOf(-25f, 25f)) {
            val x = cx + s * mmX
            c.drawLine(x - 4 * mmX, cy, x + 4 * mmX, cy, p)
            c.drawLine(x, cy - 4 * mmY, x, cy + 4 * mmY, p)
        }
        p.style = Paint.Style.FILL
        p.color = 0xFF666666.toInt()
        p.textSize = 13 * d
        p.textAlign = Paint.Align.CENTER
        val y0 = height - 70 * d
        c.drawText("Метки — 50 мм (по данным экрана, сверьте линейкой).", cx, y0, p)
        c.drawText("Положите ключ в центр и сфотографируйте сверху другим устройством.", cx, y0 + 20 * d, p)
        c.drawText("Касание — показать / скрыть сетку 1 мм.", cx, y0 + 40 * d, p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            grid = !grid
            invalidate()
        }
        return true
    }
}
