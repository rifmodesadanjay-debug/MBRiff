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

/** Semua jendela melayang: ikon R, menu, dan editor tata letak. */
class Overlay(private val svc: RiffService) {

    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private fun dp(v: Int) = Ui.dp(svc, v)

    private var bubble: View? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private var menu: View? = null

    private var editor: FrameLayout? = null
    private var canvas: EditorCanvas? = null
    private var promptView: TextView? = null
    private var selScroll: HorizontalScrollView? = null
    private var selRow: LinearLayout? = null

    private val baseFlags =
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

    private fun params(w: Int, h: Int, extra: Int = 0) =
        WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            baseFlags or extra, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun safeRemove(v: View?) {
        if (v == null) return
        try { wm.removeView(v) } catch (e: Exception) { }
    }

    // ---------------- Ikon melayang ----------------

    fun showBubble() {
        if (bubble != null) return
        val size = dp(46)
        val v = LogoView(svc, circle = true, crop = true)
        v.alpha = 0.92f
        val p = params(size, size)
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.y = dp(4)
        v.setOnTouchListener(DragListener(p, v))
        try {
            wm.addView(v, p)
            bubble = v
            bubbleLp = p
            RiffState.bubble = true
            RiffState.lastError = null
        } catch (e: Exception) {
            RiffState.lastError = "Ikon gagal tampil: " + e.javaClass.simpleName + " " + (e.message ?: "")
            Toast.makeText(svc, RiffState.lastError, Toast.LENGTH_LONG).show()
        }
        RiffState.changed()
    }

    fun hideBubble() {
        hideMenu()
        safeRemove(bubble)
        bubble = null
        bubbleLp = null
        RiffState.bubble = false
        RiffState.changed()
    }

    private inner class DragListener(val p: WindowManager.LayoutParams, val v: View) : View.OnTouchListener {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        override fun onTouch(view: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - sx
                    val dy = e.rawY - sy
                    if (!moved && (abs(dx) > dp(6) || abs(dy) > dp(6))) { moved = true; hideMenu() }
                    if (moved) {
                        p.x = (ox + dx).toInt()
                        p.y = (oy + dy).toInt()
                        try { wm.updateViewLayout(v, p) } catch (ex: Exception) { }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleMenu()
                }
            }
            return true
        }
    }

    // ---------------- Menu ----------------

    fun toggleMenu() { if (menu != null) hideMenu() else showMenu() }

    fun hideMenu() {
        safeRemove(menu)
        menu = null
    }

    private fun showMenu() {
        val bp = bubbleLp ?: return
        val box = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rect(0xF2251A42.toInt(), dp(20).toFloat(), Ui.LINE, dp(1))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minimumWidth = dp(230)
        }
        val head = Ui.text(svc, "RiffMB 0.6", 18f, Ui.TEXT, true)
        box.addView(head)

        fun item(label: String, accent: Boolean = false, onClick: () -> Unit) {
            val t = Ui.text(svc, label, 15f, if (accent) Ui.BG else Ui.TEXT, accent).apply {
                setPadding(dp(12), dp(11), dp(12), dp(11))
                background = Ui.rect(if (accent) Ui.PINK else Ui.BG, dp(12).toFloat())
                setOnClickListener { onClick() }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(8)
            box.addView(t, lp)
        }

        val on = RiffState.active
        item(if (on) "Jeda mapping  (F1)" else "Mulai mapping  (F1)", accent = !on) {
            svc.setActive(!RiffState.active); hideMenu()
        }
        item("Edit tata letak") { hideMenu(); svc.openEditor() }

        item("Tutup menu") { hideMenu() }

        val unspec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        box.measure(unspec, unspec)
        val s = svc.bounds()
        val bs = dp(46)
        val left = (s.width() - bs) / 2 + bp.x
        var x = left + bs + dp(8)
        if (x + box.measuredWidth > s.width()) x = left - box.measuredWidth - dp(8)
        var y = bp.y
        if (y + box.measuredHeight > s.height()) y = s.height() - box.measuredHeight - dp(8)

        val p = params(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        )
        p.x = max(0, x)
        p.y = max(0, y)
        box.setOnTouchListener { _, ev -> if (ev.action == MotionEvent.ACTION_OUTSIDE) hideMenu(); false }
        wm.addView(box, p)
        menu = box
    }

    // ---------------- Editor ----------------

    fun showEditor() {
        if (editor != null) return
        val prof = svc.profile
        val root = FrameLayout(svc)
        val cv = EditorCanvas(svc, prof)
        root.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Bar atas di tengah
        val topRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(4), dp(8))
            background = Ui.rect(0xE617102B.toInt(), dp(16).toFloat())
        }
        root.addView(topRow, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))

        // Banner petunjuk
        val prompt = Ui.text(svc, "", 15f, Ui.BG, true).apply {
            background = Ui.rect(Ui.AMBER, dp(20).toFloat())
            setPadding(dp(16), dp(9), dp(16), dp(9))
            visibility = View.GONE
        }
        val plp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        plp.topMargin = dp(72)
        root.addView(prompt, plp)

        // Bar bawah (elemen terpilih)
        val row = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(10), dp(8), dp(10), dp(8)) }
        val scroll = HorizontalScrollView(svc).apply {
            isHorizontalScrollBarEnabled = false
            background = Ui.rect(0xE617102B.toInt(), 0f)
            addView(row)
            visibility = View.GONE
        }
        root.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        editor = root; canvas = cv; promptView = prompt; selScroll = scroll; selRow = row

        cv.onSelect = { rebuildSel(it) }

        cv.onDouble = { el ->
            if (el.type == ElType.TAP) assignKey(el) else if (el.type == ElType.JOY) assignJoy(el, 0)
        }

        fun top(label: String, accent: Boolean = false, onClick: () -> Unit) = addBtn(topRow, label, accent, onClick)
        fun mainBar() {
            topRow.removeAllViews()
            top("  +  ") {
                topRow.removeAllViews()
                top("Tombol") { mainBar(); addElement(Element(ElType.TAP, 0.5f, 0.5f, 0.045f)) }
                top("Joystik") { mainBar(); addElement(Element(ElType.JOY, 0.5f, 0.5f, 0.14f)) }
                top("Kamera") { mainBar(); addElement(Element(ElType.LOOK, 0.5f, 0.5f, 0.20f)) }
                top("Reset") {
                    mainBar()
                    prof.elements.clear()
                    prof.elements.addAll(Profile.default().elements)
                    svc.assignCb = null; setPrompt(null)
                    cv.selected = null; rebuildSel(null); cv.invalidate()
                }
                top("Kembali") { mainBar() }
            }
            top("  \u2715  ") { svc.closeEditor(false) }
            top("  \u2713  ", true) { svc.closeEditor(true) }
        }
        mainBar()

        val full = params(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        if (android.os.Build.VERSION.SDK_INT >= 30) {   // penuh sampai area poni agar posisi pas
            full.fitInsetsTypes = 0
            full.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        wm.addView(root, full)
    }

    fun hideEditor() {
        safeRemove(editor)
        editor = null; canvas = null; promptView = null; selScroll = null; selRow = null
    }

    fun hideAll() {
        hideEditor()
        hideBubble()
    }

    fun setPrompt(s: String?) {
        val p = promptView ?: return
        if (s == null) p.visibility = View.GONE else { p.text = s; p.visibility = View.VISIBLE }
    }

    private fun addBtn(parent: LinearLayout, label: String, accent: Boolean, onClick: () -> Unit) {
        val t = Ui.pill(svc, label, if (accent) Ui.PINK else Ui.SURFACE, if (accent) Ui.BG else Ui.TEXT, 14f)
        t.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.rightMargin = dp(8)
        parent.addView(t, lp)
    }

    private fun addElement(el: Element) {
        val cv = canvas ?: return
        val prof = svc.profile
        val existing = if (el.type != ElType.TAP) prof.elements.firstOrNull { it.type == el.type } else null
        if (existing != null) {
            Toast.makeText(svc, "Sudah ada, geser saja", Toast.LENGTH_SHORT).show()
            cv.selected = existing; rebuildSel(existing); cv.invalidate()
            return
        }
        prof.elements.add(el)
        cv.selected = el
        rebuildSel(el)
        cv.invalidate()
        when (el.type) {
            ElType.TAP -> assignKey(el)
            ElType.JOY -> assignJoy(el, 0)
        }
    }

    private fun assignKey(el: Element) {
        setPrompt("Tekan tombol keyboard...  (Esc batal)")
        svc.assignCb = { code ->
            svc.profile.clearKey(code, el)
            el.key = code; el.mouse = 0
            setPrompt(null)
            canvas?.invalidate()
            rebuildSel(el)
        }
    }

    private val dirNames = arrayOf("ATAS", "KIRI", "BAWAH", "KANAN")

    private fun assignJoy(el: Element, i: Int) {
        if (i > 3) { setPrompt(null); rebuildSel(el); return }
        setPrompt("Tekan tombol untuk ${dirNames[i]}  (Esc batal)")
        svc.assignCb = { code ->
            svc.profile.clearKey(code, el)
            el.keys[i] = code
            canvas?.invalidate()
            assignJoy(el, i + 1)
        }
    }

    private fun rebuildSel(el: Element?) {
        val row = selRow ?: return
        val scroll = selScroll ?: return
        row.removeAllViews()
        if (el == null) { scroll.visibility = View.GONE; return }
        scroll.visibility = View.VISIBLE
        val cv = canvas

        val title = when (el.type) {
            ElType.JOY -> "Joystik  ${el.label()}"
            ElType.LOOK -> "Kamera (gerak mouse)"
            else -> "Tombol  ${el.label()}"
        }

        val lab = Ui.text(svc, title, 15f, Ui.AMBER, true).apply { setPadding(dp(4), 0, dp(14), 0); gravity = Gravity.CENTER_VERTICAL }
        row.addView(lab)

        if (el.type == ElType.LOOK) {   // setingan mouse
            fun sens(name: String, v: Float, save: (Float) -> Unit) {
                fun step(d: Float) { save((v + d).coerceIn(0.1f, 5f)); rebuildSel(el) }
                addBtn(row, "$name -", false) { step(-0.1f) }
                addBtn(row, "%.1f".format(v), true) {}
                addBtn(row, "$name +", false) { step(0.1f) }
            }
            sens("X", RiffState.sens) { Store.saveSens(svc, it) }
            sens("Y", RiffState.sensY) { Store.saveSensY(svc, it) }
        }
        if (el.type == ElType.TAP) {
            val modes = arrayOf("Tahan", "Ketuk sekali", "Buka tas/peta")
            addBtn(row, "Mode: " + modes[el.mode.coerceIn(0, 2)], true) { el.mode = (el.mode + 1) % 3; rebuildSel(el) }
            addBtn(row, "Ganti tombol", false) { assignKey(el) }
            addBtn(row, "Klik kiri", false) { el.mouse = MotionEvent.BUTTON_PRIMARY; el.key = 0; rebuildSel(el); cv?.invalidate() }
            addBtn(row, "Klik kanan", false) { el.mouse = MotionEvent.BUTTON_SECONDARY; el.key = 0; rebuildSel(el); cv?.invalidate() }
            addBtn(row, "Klik tengah", false) { el.mouse = MotionEvent.BUTTON_TERTIARY; el.key = 0; rebuildSel(el); cv?.invalidate() }
        }
        if (el.type == ElType.JOY) addBtn(row, "Atur 4 arah", false) { assignJoy(el, 0) }
        addBtn(row, "Kecil", false) { el.r = (el.r * 0.88f).coerceIn(0.02f, 0.4f); cv?.invalidate() }
        addBtn(row, "Besar", false) { el.r = (el.r * 1.14f).coerceIn(0.02f, 0.4f); cv?.invalidate() }
        addBtn(row, "Hapus", false) {
            svc.profile.elements.remove(el)
            cv?.selected = null
            rebuildSel(null); cv?.invalidate()
        }
    }
}

