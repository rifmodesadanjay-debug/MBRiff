package app.riffmb

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Logo R RiffMB, digambar lewat kode supaya bisa dipakai di layar dan di ikon melayang. */
class LogoView(ctx: Context, private val circle: Boolean = false, private val crop: Boolean = false) : View(ctx) {

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF251A42.toInt() }
    private val pink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4F8B.toInt() }
    private val amber = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFB547.toInt() }

    private val body = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        moveTo(36f, 30f); lineTo(58f, 30f)
        cubicTo(69f, 30f, 76f, 36f, 76f, 45f)
        cubicTo(76f, 54f, 69f, 59f, 58f, 59f)
        lineTo(46f, 59f); lineTo(46f, 78f); lineTo(36f, 78f); close()
        moveTo(46f, 39f); lineTo(46f, 50f); lineTo(57f, 50f)
        cubicTo(62f, 50f, 66f, 48f, 66f, 45f)
        cubicTo(66f, 41f, 62f, 39f, 57f, 39f); close()
    }
    private val leg = Path().apply {
        moveTo(54f, 64f); lineTo(66f, 64f); lineTo(79f, 78f); lineTo(67f, 78f); close()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (circle) c.drawCircle(w / 2, h / 2, w / 2, bg)
        else c.drawRoundRect(0f, 0f, w, h, w * 0.28f, w * 0.28f, bg)
        c.save()
        if (crop) {
            val s = w / 64f
            c.translate(w / 2 - 57.5f * s, h / 2 - 54f * s)
            c.scale(s, s)
        } else {
            val s = w / 108f
            c.scale(s, s)
        }
        c.drawPath(body, pink)
        c.drawPath(leg, amber)
        c.restore()
    }
}
