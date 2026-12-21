package app.riffmb

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Kanvas editor: geser elemen, ketuk untuk memilih. */
class EditorCanvas(ctx: Context, private val profile: Profile) : View(ctx) {

    var selected: Element? = null
    var onSelect: (Element?) -> Unit = {}
    var onDouble: (Element) -> Unit = {}
    private var lastHit: Element? = null
    private var lastTap = 0L

    private val d = ctx.resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
    }
    private val dash = DashPathEffect(floatArrayOf(14f * d, 9f * d), 0f)
    private var dx = 0f
    private var dy = 0f

    private fun side() = min(width, height).toFloat()
    private fun radiusPx(e: Element) = if (e.type == ElType.TAP) max(e.r * side(), 20f * d) else e.r * side()

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        txt.textSize = size
        c.drawText(s, x, y - (txt.descent() + txt.ascent()) / 2f, txt)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xA6100A20.toInt())
        for (e in profile.elements) {
            val cx = e.x * width
            val cy = e.y * height
            val r = radiusPx(e)
            val sel = e === selected
            val col = if (sel) 0xFFFFB547.toInt() else 0xFFFF4F8B.toInt()
            stroke.color = col
            stroke.strokeWidth = (if (sel) 4f else 2.5f) * d
            fill.color = col
            when (e.type) {
                ElType.TAP -> {
                    stroke.pathEffect = null
                    fill.color = 0x99000000.toInt()
                    if (!sel) stroke.color = 0xCCFFFFFF.toInt()
                    c.drawCircle(cx, cy, r, fill)
                    c.drawCircle(cx, cy, r, stroke)
                    val l = e.label()
                    label(c, l, cx, cy, if (l.length > 4) 11f * d else 15f * d)
                }
                ElType.JOY -> {
                    stroke.pathEffect = dash
                    fill.alpha = 35
                    c.drawCircle(cx, cy, r, fill)
                    c.drawCircle(cx, cy, r, stroke)
                    val o = r * 0.62f
                    val offs = arrayOf(floatArrayOf(0f, -o), floatArrayOf(-o, 0f), floatArrayOf(0f, o), floatArrayOf(o, 0f))
                    for (i in 0..3) label(c, keyName(e.keys[i]).take(3), cx + offs[i][0], cy + offs[i][1], 14f * d)
                    fill.alpha = 255
                    c.drawCircle(cx, cy, 5f * d, fill)
                }
                else -> {
                    stroke.pathEffect = dash
                    fill.alpha = 25
                    c.drawCircle(cx, cy, r, fill)
                    c.drawCircle(cx, cy, r, stroke)
                    label(c, "Kamera", cx, cy - 8f * d, 15f * d)
                    label(c, "gerak mouse", cx, cy + 12f * d, 11f * d)
                }
            }
        }
        stroke.pathEffect = null
        txt.alpha = 150
        label(c, "Seret untuk memindah  -  ketuk 2 kali untuk ganti tombol", width / 2f, height - 70f * d, 12f * d)
        txt.alpha = 255
    }

    private fun hit(x: Float, y: Float): Element? {
        val list = profile.elements
        for (i in list.indices.reversed()) {
            val e = list[i]
            if (e.type != ElType.TAP) continue
            if (Math.hypot((x - e.x * width).toDouble(), (y - e.y * height).toDouble()) <= radiusPx(e)) return e
        }
        for (i in list.indices.reversed()) {
            val e = list[i]
            if (e.type == ElType.TAP) continue
            if (Math.hypot((x - e.x * width).toDouble(), (y - e.y * height).toDouble()) <= radiusPx(e)) return e
        }
        return null
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val h = hit(ev.x, ev.y)
                selected = h
                onSelect(h)
                if (h != null) { dx = h.x * width - ev.x; dy = h.y * height - ev.y }
                if (h != null && h === lastHit && ev.eventTime - lastTap < 400) {
                    onDouble(h); lastHit = null
                } else {
                    lastHit = h; lastTap = ev.eventTime
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val s = selected
                if (s != null && width > 0 && height > 0) {
                    s.x = ((ev.x + dx) / width).coerceIn(0.02f, 0.98f)
                    s.y = ((ev.y + dy) / height).coerceIn(0.02f, 0.98f)
                    invalidate()
                }
            }
        }
        return true
    }
}
