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
    private fun radiusPx(e: Element) = when (e.type) {
        ElType.TAP -> max(e.r * side(), 20f * d)
        ElType.LOOK -> 30f * d
        else -> e.r * side()
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float) {
        txt.textSize = size
        c.drawText(s, x, y - (txt.descent() + txt.ascent()) / 2f, txt)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xA6000000.toInt())
        for (e in profile.elements) {
            val cx = e.x * width
            val cy = e.y * height
            val r = radiusPx(e)
            val sel = e === selected
            val col = if (sel) 0xFFFF5A66.toInt() else 0xFFE5192E.toInt()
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
                    stroke.pathEffect = null
                    if (!sel) stroke.color = 0xCCFFFFFF.toInt()
                    fill.color = 0x99000000.toInt()
                    c.drawCircle(cx, cy, r, fill)
                    c.drawCircle(cx, cy, r, stroke)
                    c.drawCircle(cx, cy, r * 0.4f, stroke)
                    val o = r * 0.7f
                    label(c, "\u25B2", cx, cy - o, 16f * d); label(c, "\u25BC", cx, cy + o, 16f * d)
                    label(c, "\u25C0", cx - o, cy, 16f * d); label(c, "\u25B6", cx + o, cy, 16f * d)
                }
                else -> {
                    stroke.pathEffect = null
                    fill.color = 0x99000000.toInt()
                    c.drawCircle(cx, cy, r, fill)
                    c.drawCircle(cx, cy, r, stroke)
                    label(c, "\uD83D\uDDB1", cx, cy, 20f * d)
                    for ((side, name, v) in listOf(Triple(-1, "X", RiffState.sens), Triple(1, "Y", RiffState.sensY))) {
                        val x = cx + side * 56f * d
                        label(c, "\u25B2", x, cy - 34f * d, 14f * d)
                        txt.color = 0xFFFF5A66.toInt()
                        label(c, name, x, cy - 11f * d, 14f * d)
                        txt.color = 0xFFFFFFFF.toInt()
                        label(c, "%.2f".format(v), x, cy + 9f * d, 15f * d)
                        label(c, "\u25BC", x, cy + 34f * d, 14f * d)
                    }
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

    /** Panah di samping ikon mouse mengubah sensitivitas. */
    private fun stepSens(x: Float, y: Float): Boolean {
        val look = profile.elements.firstOrNull { it.type == ElType.LOOK } ?: return false
        val ox = x - look.x * width
        val oy = y - look.y * height
        if (Math.abs(Math.abs(ox) - 56f * d) > 24f * d || Math.abs(Math.abs(oy) - 34f * d) > 18f * d) return false
        val step = if (oy < 0) 0.05f else -0.05f
        if (ox < 0) Store.saveSens(context, (RiffState.sens + step).coerceIn(0.1f, 5f))
        else Store.saveSensY(context, (RiffState.sensY + step).coerceIn(0.1f, 5f))
        return true
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (stepSens(ev.x, ev.y)) { selected = null; onSelect(null); invalidate(); return true }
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
