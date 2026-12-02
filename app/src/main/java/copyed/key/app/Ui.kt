package copyed.key.app

import android.content.Context
import android.graphics.Color
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.label(text: String, size: Float = 14f, color: Int = Color.WHITE): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
    }

fun Context.btn(text: String, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        setAllCaps(false)
        setOnClickListener { onClick() }
    }

fun Context.seek(max: Int, value: Int, onChange: (Int) -> Unit): SeekBar =
    SeekBar(this).apply {
        this.max = max
        progress = value
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) onChange(p)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
    }
