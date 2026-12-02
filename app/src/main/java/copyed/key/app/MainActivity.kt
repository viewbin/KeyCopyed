package copyed.key.app

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var items: List<KeyProfile> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xFF101418.toInt())
        root.setPadding(dp(16), dp(24), dp(16), dp(12))

        val title = label("Key Copyed", 30f)
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)
        root.addView(label("Слепок ключа → чертёж 1:1 для дубликата или восстановления", 13f, 0xFFB0BEC5.toInt()))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(0, dp(12), 0, dp(8))
        row.addView(
            btn("＋ Новый слепок") { startActivity(Intent(this, EditorActivity::class.java)) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        row.addView(
            btn("Световой стол") { startActivity(Intent(this, LightTableActivity::class.java)) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(row)

        empty = label("Пока нет слепков. Нажмите «Новый слепок».", 14f, 0xFF8A9AA6.toInt())
        empty.setPadding(0, dp(24), 0, 0)
        root.addView(empty)

        list = ListView(this)
        list.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, KeyActivity::class.java).putExtra("id", items[pos].id))
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(
            label(
                "Версия 1.0. Используйте только для своих ключей или ключей, которые вы вправе копировать.",
                11f, 0xFF6B7A86.toInt()
            )
        )
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        items = Store.list(this)
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        val lines = items.map {
            String.format(Locale.US, "%s\n%s · %.1f мм", it.name, fmt.format(Date(it.createdAt)), it.lengthMm)
        }
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, lines)
        empty.visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
    }
}
