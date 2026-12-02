package copyed.key.app

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

class KeyActivity : AppCompatActivity() {

    private var p: KeyProfile? = null
    private lateinit var scroll: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scroll = ScrollView(this)
        scroll.setBackgroundColor(0xFF101418.toInt())
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        val prof = Store.load(this, intent.getStringExtra("id") ?: "")
        if (prof == null) { finish(); return }
        p = prof
        render(prof)
    }

    private fun render(prof: KeyProfile) {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(20), dp(16), dp(20))

        col.addView(label(prof.name, 24f))
        col.addView(
            label(
                String.format(
                    Locale.US, "Длина %.2f мм · макс. ширина %.2f мм · режущая грань: %s",
                    prof.lengthMm, prof.maxThickness(), if (prof.edge == 0) "верхняя" else "нижняя"
                ),
                13f, 0xFFB0BEC5.toInt()
            )
        )

        val img = ImageView(this)
        img.setImageBitmap(Blueprint.png(prof, 150f))
        img.adjustViewBounds = true
        img.setBackgroundColor(Color.WHITE)
        val ilp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        ilp.topMargin = dp(12)
        ilp.bottomMargin = dp(12)
        col.addView(img, ilp)

        col.addView(btn("Править узор") {
            startActivity(Intent(this, EditorActivity::class.java).putExtra("id", prof.id))
        })
        col.addView(btn("Поделиться PDF (печать 1:1, A4)") {
            share(prof, "pdf", "application/pdf") { Blueprint.pdf(prof, it) }
        })
        col.addView(btn("Поделиться SVG (вектор, мм)") {
            share(prof, "svg", "image/svg+xml") { it.writeText(Blueprint.svg(prof)) }
        })
        col.addView(btn("Поделиться DXF (САПР / лазер)") {
            share(prof, "dxf", "application/dxf") { it.writeText(Blueprint.dxf(prof)) }
        })
        col.addView(btn("Переименовать") { rename(prof) })
        col.addView(btn("Удалить слепок") { confirmDelete(prof) })

        val tl = label("Таблица замеров (шаг 1 мм)", 14f, 0xFF4DD0B1.toInt())
        tl.setPadding(0, dp(16), 0, dp(4))
        col.addView(tl)
        val tbl = label(Blueprint.table(prof), 12f)
        tbl.typeface = Typeface.MONOSPACE
        col.addView(tbl)

        scroll.removeAllViews()
        scroll.addView(col)
    }

    private fun share(prof: KeyProfile, ext: String, mime: String, writer: (File) -> Unit) {
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        val safe = prof.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').ifEmpty { "key" }
        val f = File(dir, "$safe.$ext")
        writer(f)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        val i = Intent(Intent.ACTION_SEND)
        i.type = mime
        i.putExtra(Intent.EXTRA_STREAM, uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Поделиться"))
    }

    private fun rename(prof: KeyProfile) {
        val et = EditText(this)
        et.setSingleLine()
        et.setText(prof.name)
        AlertDialog.Builder(this)
            .setTitle("Название")
            .setView(et)
            .setPositiveButton("OK") { _, _ ->
                prof.name = et.text.toString().ifBlank { prof.name }
                Store.save(this, prof)
                render(prof)
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun confirmDelete(prof: KeyProfile) {
        AlertDialog.Builder(this)
            .setTitle("Удалить слепок «${prof.name}»?")
            .setMessage("Это действие нельзя отменить. Экспортируйте чертёж, если он нужен.")
            .setPositiveButton("Удалить") { _, _ -> Store.delete(this, prof.id); finish() }
            .setNegativeButton("Отмена", null)
            .show()
    }
}
