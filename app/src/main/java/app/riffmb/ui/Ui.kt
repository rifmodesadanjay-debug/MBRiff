package app.riffmb

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.TextView

object Ui {
    val BG = Color.parseColor("#0B0B0D")
    val SURFACE = Color.parseColor("#17171B")
    val LINE = Color.parseColor("#3A1519")
    val PINK = Color.parseColor("#E5192E")
    val AMBER = Color.parseColor("#FF5A66")
    val TEXT = Color.parseColor("#F5F5F5")
    val MUTED = Color.parseColor("#9A9AA2")

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun rect(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeW > 0) setStroke(strokeW, strokeColor)
        }

    fun corners(color: Int, tl: Float, tr: Float, br: Float, bl: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
        }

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
        }
}
