package app.riffmb

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

object Ui {
    val BG = Color.parseColor("#0F1020")
    val SURFACE = Color.parseColor("#1B1D31")
    val TRACK = Color.parseColor("#32354F")
    val LINE = Color.parseColor("#2E3150")
    val PINK = Color.parseColor("#FF4D6D")
    val AMBER = Color.parseColor("#FFB86B")
    val EMBER = Color.parseColor("#FF7A59")
    val TEXT = Color.parseColor("#F4F4FB")
    val MUTED = Color.parseColor("#A3A6C2")

    /** Efek sentuh: riak halus + sedikit mengecil. */
    fun soft(v: View, radius: Float) {
        v.foreground = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, rect(-1, radius / 1.3f))
        v.setOnTouchListener { x, e ->
            val down = e.action == android.view.MotionEvent.ACTION_DOWN
            if (down || e.action == android.view.MotionEvent.ACTION_UP || e.action == android.view.MotionEvent.ACTION_CANCEL) {
                val k = if (down) 0.95f else 1f
                x.animate().scaleX(k).scaleY(k).setDuration(90).start()
            }
            false
        }
    }

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun rect(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius * 1.3f
            if (strokeW > 0) setStroke(strokeW, strokeColor)
        }

    fun corners(color: Int, tl: Float, tr: Float, br: Float, bl: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
        }

    /** Warna utama RiffMB: gradasi merah tua ke ember. Dipakai tombol aksi dan tab aktif. */
    fun accent(radius: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PINK, EMBER)).apply { cornerRadius = radius }

    fun gradient(c1: Int, c2: Int, radius: Float = 0f): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c1, c2)).apply { cornerRadius = radius }

    fun text(c: Context, s: String, sp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(c).apply {
            text = s
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    fun pill(c: Context, s: String, bg: Int, fg: Int, sp: Float = 14f): TextView =
        text(c, s, sp, fg, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(c, 14), dp(c, 9), dp(c, 14), dp(c, 9))
            background = rect(bg, dp(c, 20).toFloat())
            soft(this, dp(c, 26).toFloat())
        }

    /** Kartu vertikal berlatar SURFACE. */
    fun card(c: Context): LinearLayout =
        LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12))
            background = rect(SURFACE, dp(c, 18).toFloat())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(c, 12) }
        }

    /** Slider berlabel nilai. onChange dipanggil hanya saat pengguna menggeser. */
    fun slider(c: Context, name: String, lo: Float, hi: Float, start: Float, onChange: (Float) -> Unit): View {
        val box = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(c, 6), 0, dp(c, 2))
        }
        val label = text(c, "", 14f, TEXT)
        val bar = SeekBar(c)
        fun show(v: Float) { label.text = name + ": " + "%.2f".format(v) }
        show(start)
        bar.max = 100
        bar.progress = ((start - lo) / (hi - lo) * 100f).toInt().coerceIn(0, 100)
        bar.progressTintList = ColorStateList.valueOf(PINK)
        bar.thumbTintList = ColorStateList.valueOf(PINK)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = lo + (hi - lo) * p / 100f
                show(v)
                if (fromUser) onChange(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(label)
        box.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 40)))
        return box
    }

    /** Baris judul + keterangan + saklar. */
    fun switchRow(c: Context, title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(c, 8), 0, dp(c, 8))
        }
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        col.addView(text(c, title, 15f, TEXT, true))
        if (desc.isNotEmpty()) col.addView(text(c, desc, 12f, MUTED))
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = Switch(c)
        sw.isChecked = checked
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(PINK, MUTED))
        sw.trackTintList = ColorStateList(states, intArrayOf(0x66FF4D6D, TRACK))
        sw.setOnCheckedChangeListener { _, on -> onChange(on) }
        row.addView(sw)
        return row
    }
}
