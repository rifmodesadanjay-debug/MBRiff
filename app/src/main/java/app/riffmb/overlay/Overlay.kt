package app.riffmb

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Choreographer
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
        refreshLabels()
        if (bubble != null) return
        val v = FrameLayout(svc)
        v.addView(LogoView(svc, circle = true, crop = true), FrameLayout.LayoutParams(logoPx(22), logoPx(22), Gravity.CENTER))
        val p = params(logoPx(64), logoPx(30))
        p.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE   // tetap di bawah bilah status
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.x = Store.bubbleX(svc, 0)
        p.y = Store.bubbleY(svc, 0)
        shapeBubble(v, p.y)
        v.setOnTouchListener(DragListener(p, v))
        p.alpha = Store.logoAlpha(svc)   // maks 0.8, Android 12+: jendela overlay lebih pekat dari 0.8 membuat sentuhan di bawahnya diblokir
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

    private fun logoPx(base: Int) = (dp(base) * Store.logoSize(svc)).toInt()

    private fun applyLogo() {
        val v = bubble as? FrameLayout ?: return
        val p = bubbleLp ?: return
        p.width = logoPx(64); p.height = logoPx(30); p.alpha = Store.logoAlpha(svc)
        v.getChildAt(0).layoutParams = FrameLayout.LayoutParams(logoPx(22), logoPx(22), Gravity.CENTER)
        try { wm.updateViewLayout(v, p) } catch (e: Exception) { }
    }

    private fun logoMenu() {
        hideMenu()
        val box = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(14), dp(18), dp(14)) }
        box.addView(Ui.text(svc, "Logo melayang", 19f, Ui.TEXT, true))
        fun slider(title: String, key: String, lo: Float, hi: Float, now: Float) {
            val label = Ui.text(svc, "", 14f, Ui.TEXT).apply { setPadding(0, dp(12), 0, 0) }
            fun show(v: Float) { label.text = "$title: %.0f%%".format(v * 100) }
            show(now)
            val bar = SeekBar(svc)
            bar.max = 100
            bar.progress = ((now - lo) / (hi - lo) * 100).toInt()
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = lo + (hi - lo) * p / 100f
                    Store.saveLogo(svc, key, v); show(v); applyLogo()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            box.addView(label)
            box.addView(bar, LinearLayout.LayoutParams(-1, dp(44)))
        }
        slider("Ukuran", "lsize", 0.6f, 1.6f, Store.logoSize(svc))
        slider("Kepekatan", "lalpha", 0.2f, 0.8f, Store.logoAlpha(svc))
        box.addView(Ui.text(svc, "Diagnosa\n" + svc.diagnosis(), 12f, Ui.MUTED).apply { setPadding(0, dp(14), 0, 0) })
        box.addView(chip("Salin log") { svc.copyLog() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        box.addView(chip("\u2039  Kembali") { showMenu() }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        openPanel(box, false)
    }

    fun hideBubble() {
        hideMenu()
        safeRemove(labels); labels = null
        safeRemove(bubble)
        bubble = null
        bubbleLp = null
        RiffState.bubble = false
        RiffState.changed()
    }

    private var labels: View? = null

    fun refreshLabels() {
        safeRemove(labels); labels = null
        if (!Store.labels(svc)) return
        val v = LabelView(svc, svc.profile.elements.toList())
        val p = params(-1, -1, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            p.fitInsetsTypes = 0
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        p.alpha = 0.6f
        if (cursor != null && !cursorFull) v.visibility = View.GONE
        try { wm.addView(v, p); labels = v } catch (e: Exception) { }
    }

    /** Di tepi atas berbentuk tab yang menyatu dengan layar; di tempat lain bulat lonjong. */
    private fun shapeBubble(v: View, y: Int) {
        val r = dp(16).toFloat()
        val top = if (y <= 0) 0f else r
        v.background = Ui.corners(Ui.SURFACE, top, top, r, r).apply { setStroke(dp(1), Ui.PINK) }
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
                    if (moved) {
                        if (p.y < dp(24)) p.y = 0   // dekat tepi atas: tempelkan
                        shapeBubble(v, p.y)
                        try { wm.updateViewLayout(v, p) } catch (ex: Exception) { }
                        Store.saveBubble(svc, p.x, p.y)
                    } else toggleMenu()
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

    private var mouseY = 0

    private fun showMenu(mouse: Boolean = false) {
        hideMenu()
        val box = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        box.addView(Ui.text(svc, "RiffMB", 20f, Ui.TEXT, true))
        if (mouse) {
            fun slider(name: String, min: Float, max: Float, start: Float, save: (Float) -> Unit) {
                val label = Ui.text(svc, "$name: %.2f".format(start), 14f, Ui.TEXT)
                box.addView(label)
                box.addView(SeekBar(svc).apply {
                    this.max = 100
                    progress = ((start - min) / (max - min) * 100).toInt()
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                            val v = min + (max - min) * p / 100f
                            save(v); label.text = "$name: %.2f".format(v)
                        }
                        override fun onStartTrackingTouch(s: SeekBar?) {}
                        override fun onStopTrackingTouch(s: SeekBar?) {}
                    })
                }, LinearLayout.LayoutParams(-1, dp(44)))
            }
            if (CursorAccess.instance == null) {
                box.addView(Ui.text(svc, "Kursor masih tertutup panel notifikasi. Ketuk tombol di bawah sekali saja.", 12f, Ui.MUTED)
                    .apply { setPadding(0, dp(6), 0, dp(6)) })
                addBtn(box, "Tampilkan di atas notifikasi", true) { hideMenu(); svc.enableTopCursor() }
            } else {
                box.addView(Ui.text(svc, "Kursor tampil di atas notifikasi dan panel kontrol.", 12f, Ui.MUTED)
                    .apply { setPadding(0, dp(6), 0, dp(6)) })
            }
            if (RiffState.virtualCursor) {
                slider("Kecepatan kursor", 0.2f, 6f, RiffState.cursorSpeed) { Store.saveCursorSpeed(svc, it) }
                slider("Ukuran kursor", 0.6f, 2.5f, RiffState.cursorSize) { Store.saveCursorSize(svc, it); refreshCursor() }
                fun pick(title: String, n: Int, sel: Int, make: (Int) -> View, set: (Int) -> Unit) {
                    box.addView(Ui.text(svc, title, 14f, Ui.AMBER, true).apply { setPadding(0, dp(10), 0, dp(4)) })
                    val row = LinearLayout(svc)
                    for (k in 0 until n) {
                        val cell = FrameLayout(svc).apply {
                            background = Ui.rect(Ui.SURFACE, dp(8).toFloat(), if (k == sel) Ui.AMBER else Ui.LINE, dp(if (k == sel) 3 else 1))
                            setOnClickListener { mouseY = (menu as? android.widget.ScrollView)?.scrollY ?: 0; set(k); refreshCursor(); showMenu(true) }
                        }
                        cell.addView(make(k))
                        row.addView(cell, LinearLayout.LayoutParams(0, dp(56), 1f).apply { rightMargin = dp(4) })
                    }
                    box.addView(row)
                }
                fun label(t: String) = Ui.text(svc, t, 12f, Ui.TEXT, true).apply {
                    gravity = Gravity.CENTER; layoutParams = FrameLayout.LayoutParams(-1, -1)
                }
                fun image(shape: Int, color: Int): View {
                    if (shape == 3) return label("Tanpa")
                    val v = CursorView(svc, dp(24).toFloat(), shape, color)
                    val size = (v.s + v.pad * 2).toInt()
                    v.layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
                    return v
                }
                pick("Bentuk kursor", 5, RiffState.cursorShape, { image(it, RiffState.cursorColor) }) { Store.saveMouse(svc, "cshape", it) }
                pick("Warna kursor", CursorView.COLORS.size, RiffState.cursorColor, { k ->
                    View(svc).apply {
                        background = Ui.rect(CursorView.COLORS[k], dp(14).toFloat())
                        layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
                    }
                }) { Store.saveMouse(svc, "ccolor", it) }
            }
            box.addView(Ui.text(svc, "Polling rate mouse: " + (if (RiffState.rate > 0) "\u00B1${RiffState.rate} Hz" else "gerakkan mouse dulu"), 14f, Ui.AMBER, true))
            addBtn(box, "Ukur ulang", false) { RiffState.rate = 0; showMenu(true) }
            addBtn(box, "Kembali", true) { showMenu() }
        } else {
            val tiles = listOf<Pair<String, () -> Unit>>(
                "\u2328\nKeymap" to { keymapMenu() },
                "\u2630\nProfil ${svc.slot}" to { profileMenu() },
                "\uD83D\uDDB1\nMouse" to { showMenu(true) },
                (if (RiffState.active) "\u25B6\nMapping: nyala" else "\u23F8\nMapping: jeda") to {
                    toggleSub("Mapping", "Nyala", "Jeda", RiffState.active) { svc.setActive(it) } },
                "\u2316\nKursor" to {
                    toggleSub("Kursor", "Nyala", "Mati", RiffState.cursorOn) { if (it && !RiffState.active) svc.setActive(true); if (it != RiffState.cursorOn) svc.toggleCursor() } },
                "Aa\nLabel" to {
                    toggleSub("Label tombol", "Tampil", "Sembunyi", Store.labels(svc)) { Store.setLabels(svc, it); refreshLabels() } },
                "\u25C9\nLogo" to { logoMenu() },
                "\u23FB\nMatikan" to { subMenu("Matikan RiffMB?", listOf(Triple("Ya, matikan", false, { svc.stopSelf() }))) })
            var row = LinearLayout(svc)
            tiles.forEachIndexed { i, tile ->
                if (i % 2 == 0) { row = LinearLayout(svc); box.addView(row) }
                val t = Ui.text(svc, tile.first, 14f, Ui.TEXT).apply {
                    gravity = Gravity.CENTER
                    background = Ui.rect(Ui.SURFACE, dp(16).toFloat(), Ui.LINE, dp(1))
                    Ui.soft(this, dp(20).toFloat())
                    setOnClickListener { tile.second() }
                }
                row.addView(t, LinearLayout.LayoutParams(0, dp(96), 1f).apply { setMargins(dp(6), dp(8), dp(6), 0) })
            }
        }
        openPanel(box, mouse)
    }

    private fun subMenu(title: String, items: List<Triple<String, Boolean, () -> Unit>>) {
        hideMenu()
        val box = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)) }
        box.addView(Ui.text(svc, title, 19f, Ui.TEXT, true).apply { setPadding(dp(4), 0, 0, dp(10)) })
        fun add(label: String, on: Boolean, action: () -> Unit) {
            box.addView(chip(label, on) { action() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        items.forEach { add(it.first, it.second, it.third) }
        add("\u2039  Kembali", false) { showMenu() }
        openPanel(box, false)
    }

    private fun toggleSub(title: String, yes: String, no: String, now: Boolean, set: (Boolean) -> Unit) {
        subMenu(title, listOf(true, false).map { v ->
            Triple(if (v) yes else no, v == now, { set(v); toggleSub(title, yes, no, v, set) })
        })
    }

    private fun profileMenu() {
        val have = svc.slots()
        val items = ArrayList<Triple<String, Boolean, () -> Unit>>()
        have.forEach { n -> items.add(Triple("Profil $n", n == svc.slot, { svc.selectProfile(n); profileMenu() })) }
        if (have.size < 3) items.add(Triple("+ Tambah profil", false, { svc.addProfile(); profileMenu() }))
        if (svc.slot != 1) items.add(Triple("Hapus profil ${svc.slot}", false, {
            subMenu("Hapus profil ${svc.slot}?", listOf(Triple("Ya, hapus", false, { svc.deleteProfile(); profileMenu() })))
        }))
        subMenu("Profil", items)
    }

    private fun keymapMenu() {
        subMenu("Keymap", listOf(
            Triple("Edit tombol", false, { hideMenu(); svc.openEditor() }),
            Triple("Kembalikan bawaan", false, {
                subMenu("Reset tata letak profil ${svc.slot}?", listOf(Triple("Ya, reset", false, { svc.resetLayout(); keymapMenu() })))
            })))
    }

    private fun openPanel(box: LinearLayout, mouse: Boolean) {
        val panel = android.widget.ScrollView(svc).apply { background = android.graphics.drawable.InsetDrawable(Ui.rect(0xF20F1020.toInt(), dp(20).toFloat(), Ui.LINE, dp(1)), dp(8)); addView(box) }
        panel.alpha = 0f; panel.translationX = -dp(24).toFloat()
        panel.animate().alpha(1f).translationX(0f).setDuration(160).start()
        panel.setOnTouchListener { _, ev -> if (ev.action == MotionEvent.ACTION_OUTSIDE) hideMenu(); false }
        val p = params(min(dp(320), svc.bounds().width() * 3 / 4), WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        try {
            wm.addView(panel, p)
            menu = panel
            refreshCursor()   // jendela kursor dipasang ulang agar di atas panel
            if (mouse) panel.post { panel.scrollTo(0, mouseY) }
        } catch (e: Exception) {
            RiffState.lastError = "Menu gagal tampil: " + e.javaClass.simpleName
            RiffState.changed()
        }
    }

    // ---------------- Kursor virtual ----------------

    private var cursor: View? = null       // jendela kursor
    private var arrow: CursorView? = null  // gambar panahnya
    private var cursorLp: WindowManager.LayoutParams? = null
    private var cursorWm: WindowManager? = null   // pemilik jendela kursor saat ini
    private var cursorFull = false   // jendela selayar, panah digeser di dalamnya
    private var curPx = 0f
    private var curPy = 0f
    private var curQueued = false

    fun showCursor(x: Float, y: Float) {
        curPx = x; curPy = y
        if (cursor != null) { applyCursor(); return }
        // Lewat aksesibilitas: di atas panel sistem dan boleh pekat penuh
        val acc = CursorAccess.instance
        val host: Context = acc ?: svc
        val hostWm = host.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val a = CursorView(host, dp(26) * RiffState.cursorSize)
        val size = (a.s + a.pad * 2).toInt()
        // Jendela selayar hanya aman di lapisan aksesibilitas (tidak memblokir sentuhan)
        val full = acc != null
        val v: View = if (full) FrameLayout(host).apply { addView(a, FrameLayout.LayoutParams(size, size)) } else a
        val p = params(if (full) -1 else size, if (full) -1 else size,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            p.fitInsetsTypes = 0
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        if (full) {
            p.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            a.translationX = x - a.pad
            a.translationY = y - a.pad
        } else {
            p.x = (x - a.pad).toInt()
            p.y = (y - a.pad).toInt()
        }
        p.alpha = if (full) 1f else 0.8f
        try {
            hostWm.addView(v, p)
            cursorWm = hostWm
            cursor = v
            arrow = a
            cursorLp = p
            cursorFull = full
            // Label + kursor biasa yang bertumpuk membuat Android memblokir klik
            if (!full) labels?.visibility = View.GONE
        } catch (e: Exception) {
            RiffState.lastError = "Kursor gagal tampil: " + e.javaClass.simpleName
        }
    }

    /** Gerakan kursor digabung per frame supaya tidak membebani layar. */
    fun moveCursor(x: Float, y: Float) {
        curPx = x; curPy = y
        if (cursor == null || curQueued) return
        curQueued = true
        Choreographer.getInstance().postFrameCallback { curQueued = false; applyCursor() }
    }

    private fun applyCursor() {
        val v = cursor ?: return
        val a = arrow ?: return
        if (cursorFull) {
            a.translationX = curPx - a.pad
            a.translationY = curPy - a.pad
            return
        }
        val p = cursorLp ?: return
        p.x = (curPx - a.pad).toInt()
        p.y = (curPy - a.pad).toInt()
        try { cursorWm?.updateViewLayout(v, p) } catch (e: Exception) { }
    }

    fun hideCursor() {
        cursor?.let { try { cursorWm?.removeView(it) } catch (e: Exception) { } }
        cursorWm = null
        cursor = null
        arrow = null
        cursorLp = null
        labels?.visibility = View.VISIBLE
    }

    fun rehostCursor() = refreshCursor()

    /** Gambar ulang di posisi yang sama (ukuran atau lapisan berubah). */
    private fun refreshCursor() {
        if (cursor == null) return
        val x = curPx
        val y = curPy
        hideCursor()
        showCursor(x, y)
    }

    // ---------------- Editor ----------------

    fun showEditor() {
        if (editor != null) return
        val prof = svc.profile
        val root = object : FrameLayout(svc) {
            override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
                if (svc.assignCb == null || e.keyCode !in ScanCodes.map.values) return super.dispatchKeyEvent(e)
                if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) svc.systemKey(e.keyCode)
                return true
            }
        }
        root.isFocusableInTouchMode = true
        val cv = EditorCanvas(svc, prof)
        root.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // Bar atas di tengah
        val topRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(4), dp(8))
            background = Ui.rect(0xE6141528.toInt(), dp(16).toFloat())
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
        val row = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(8), dp(4), dp(8)) }
        val scroll = HorizontalScrollView(svc).apply {
            isHorizontalScrollBarEnabled = false
            background = Ui.rect(0xE6141528.toInt(), dp(18).toFloat())
            addView(row)
            visibility = View.GONE
        }
        root.addView(scroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(10) })

        editor = root; canvas = cv; promptView = prompt; selScroll = scroll; selRow = row

        cv.onSelect = { rebuildSel(it) }

        cv.onDouble = { el ->
            if (el.type == ElType.TAP) assignKey(el) else if (el.type == ElType.JOY) assignJoy(el, 0)
        }

        fun top(label: String, accent: Boolean = false, onClick: () -> Unit) = addBtn(topRow, label, accent, onClick)
        fun mainBar() {
            topRow.removeAllViews()
            top("  +  ") { showGrid() }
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
        // Editor boleh fokus supaya keyboard terbaca walau Shizuku bermasalah
        full.flags = full.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        try {
            wm.addView(root, full)
            root.requestFocus()
            refreshCursor()
        } catch (e: Exception) {
            RiffState.lastError = "Editor gagal tampil: " + e.javaClass.simpleName
            editor = null; canvas = null; promptView = null; selScroll = null; selRow = null
            RiffState.changed()
        }
    }

    fun hasEditor() = editor != null

    fun hideEditor() {
        safeRemove(editor)
        grid = null; panel = null
        editor = null; canvas = null; promptView = null; selScroll = null; selRow = null
    }

    fun hideAll() {
        hideEditor()
        hideBubble()
        hideCursor()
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

    private var grid: View? = null
    private var panel: View? = null
    private val green = 0xFF2A2D4A.toInt()

    private fun closePopups() {
        grid?.let { editor?.removeView(it) }; grid = null
        panel?.let { editor?.removeView(it) }; panel = null
    }

    private fun showGrid() {
        val open = grid != null
        closePopups()
        if (open) return
        val box = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8))
            background = Ui.rect(0xF2141528.toInt(), dp(16).toFloat())
        }
        val items = listOf<Pair<String, () -> Element>>(
            "\u2725\nJoystick" to { Element(ElType.JOY, 0.5f, 0.5f, 0.14f) },
            "\uD83D\uDDB1\nFPS Look" to { Element(ElType.LOOK, 0.5f, 0.5f, 0.20f) },
            "\uD83D\uDC46\nSentuh" to { Element(ElType.TAP, 0.5f, 0.5f, 0.045f) })
        val row = LinearLayout(svc)
        box.addView(row)
        items.forEach { item ->
            val t = Ui.text(svc, item.first, 14f, Ui.TEXT, true).apply {
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 14f)
                gravity = Gravity.CENTER
                minimumHeight = dp(76)
                setPadding(dp(4), dp(10), dp(4), dp(10))
                background = Ui.rect(green, dp(12).toFloat())
                setOnClickListener { closePopups(); addElement(item.second()) }
            }
            row.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        addBtn(box, "Reset tata letak", false) {
            closePopups()
            svc.profile.elements.clear()
            svc.profile.elements.addAll(Profile.default().elements)
            canvas?.selected = null; rebuildSel(null); canvas?.invalidate()
        }
        val wrap = android.widget.ScrollView(svc).apply { addView(box) }
        editor?.addView(wrap, FrameLayout.LayoutParams(min(dp(340), svc.bounds().width() - dp(24)), -2, Gravity.CENTER))
        grid = wrap
    }

    private fun tint(t: TextView, on: Boolean) {
        t.setTextColor(if (on) Ui.BG else Ui.TEXT)
        t.background = Ui.rect(if (on) Ui.PINK else Ui.TRACK, dp(12).toFloat())
    }

    private fun chip(label: String, on: Boolean = false, onClick: (TextView) -> Unit): TextView {
        val t = Ui.text(svc, label, 13f, Ui.TEXT, true)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(10), dp(11), dp(10), dp(11))
        tint(t, on)
        Ui.soft(t, dp(16).toFloat())
        t.setOnClickListener { onClick(t) }
        return t
    }

    /** Pilihan dua kolom; yang aktif berwarna. */
    private fun choices(box: LinearLayout, names: List<String>, sel: Int, pick: (Int) -> Unit) {
        val all = ArrayList<TextView>()
        var row = LinearLayout(svc)
        names.forEachIndexed { i, n ->
            if (i % 2 == 0) { row = LinearLayout(svc); box.addView(row) }
            val t = chip(n, i == sel) { pick(i); all.forEachIndexed { k, v -> tint(v, k == i) } }
            all.add(t)
            row.addView(t, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
    }

    private fun section(box: LinearLayout, title: String): LinearLayout {
        val c = Ui.card(svc)
        c.addView(Ui.text(svc, title, 12f, Ui.MUTED, true).apply { setPadding(dp(3), 0, 0, dp(6)) })
        box.addView(c)
        return c
    }

    private fun showSettings(el: Element) {
        closePopups()
        val box = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), dp(12)) }
        val look = el.type == ElType.LOOK

        val head = LinearLayout(svc).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, dp(10)) }
        val name = if (look) "Kamera" else if (el.type == ElType.JOY) "Joystik" else "Tombol " + el.label()
        head.addView(Ui.text(svc, name, 19f, Ui.TEXT, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(chip("\u2715") { closePopups() }, LinearLayout.LayoutParams(dp(42), -2))
        box.addView(head)

        fun slider(to: LinearLayout, title: String, lo: Float, hi: Float, start: Float, set: (Float) -> Unit) {
            val top = LinearLayout(svc).apply { setPadding(dp(3), dp(6), dp(3), 0) }
            val value = Ui.text(svc, "", 14f, Ui.AMBER, true)
            fun show(v: Float) { value.text = if (hi >= 100f) "%.0f%%".format(v) else "%.2f".format(v) }
            show(start)
            top.addView(Ui.text(svc, title, 14f, Ui.TEXT), LinearLayout.LayoutParams(0, -2, 1f))
            top.addView(value)
            val bar = SeekBar(svc)
            bar.max = 100
            bar.progress = ((start - lo) / (hi - lo) * 100).toInt()
            bar.progressTintList = android.content.res.ColorStateList.valueOf(Ui.PINK)
            bar.thumbTintList = android.content.res.ColorStateList.valueOf(Ui.PINK)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = lo + (hi - lo) * p / 100f
                    set(v); show(v); canvas?.invalidate()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
            val row = LinearLayout(svc).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(chip("\u2212") { bar.progress -= 1 }, LinearLayout.LayoutParams(dp(40), -2))
            row.addView(bar, LinearLayout.LayoutParams(0, dp(44), 1f))
            row.addView(chip("+") { bar.progress += 1 }, LinearLayout.LayoutParams(dp(40), -2))
            to.addView(top); to.addView(row)
        }

        val keys = section(box, if (look) "TOMBOL PEMICU" else "TOMBOL")
        if (el.type == ElType.JOY) {
            keys.addView(chip(el.label() + "  \u2022  ubah 4 arah") { closePopups(); assignJoy(el, 0) })
        } else {
            fun now() = if (el.key != 0) keyName(el.key) else if (el.mouse != 0) mouseName(el.mouse) else "Belum ada"
            val cur = chip(now() + "  \u2022  tekan untuk ganti") { closePopups(); assignKey(el) }
            keys.addView(cur)
            if (el.type == ElType.TAP) {
                val codes = listOf(1, 2, 32, 64)
                choices(keys, codes.map { mouseName(it) }, codes.indexOf(el.mouse)) {
                    el.mouse = codes[it]; el.key = 0
                    cur.text = now() + "  \u2022  tekan untuk ganti"
                    canvas?.invalidate()
                }
                choices(section(box, "CARA KERJA"), modeNames.toList(), el.mode) { el.mode = it }
            }
        }

        val tune = section(box, "PENYESUAIAN")
        if (look) {
            slider(tune, "Sensitivitas X", 0.1f, 5f, el.sx) { el.sx = it }
            slider(tune, "Sensitivitas Y", 0.1f, 5f, el.sy) { el.sy = it }
            slider(tune, "Akselerasi", 0f, 20f, el.ac) { el.ac = it }
        }
        if (el.type == ElType.JOY) slider(tune, "Jalan pelan (Caps Lock)", 10f, 100f, el.walk) { el.walk = it }
        if (!look) slider(tune, "Ukuran", 0.02f, 0.4f, el.r) { el.r = it }

        val scroll = android.widget.ScrollView(svc).apply {
            background = android.graphics.drawable.InsetDrawable(Ui.rect(0xF5101122.toInt(), dp(18).toFloat(), Ui.LINE, dp(1)), dp(8))
            addView(box)
        }
        // Panel muncul di sisi berlawanan supaya elemen yang diatur tetap terlihat
        val side = if (el.x > 0.5f) Gravity.START else Gravity.END
        editor?.addView(scroll, FrameLayout.LayoutParams(min(dp(340), svc.bounds().width() / 2), -1, side))
        scroll.alpha = 0f
        scroll.animate().alpha(1f).setDuration(150).start()
        panel = scroll
    }

    private fun assignKey(el: Element) {
        setPrompt("Tekan tombol keyboard / mouse samping...  (Esc batal)")
        svc.assignCb = { code ->
            if (code > 0) { svc.profile.clearKey(code, el); el.key = code; el.mouse = 0 }
            else { el.mouse = -code; el.key = 0 }
            setPrompt(null)
            canvas?.invalidate()
            rebuildSel(el)
        }
    }

    private val dirNames = arrayOf("ATAS", "KIRI", "BAWAH", "KANAN")

    private fun assignJoy(el: Element, i: Int) {
        if (i > 3) { setPrompt(null); rebuildSel(el); return }
        setPrompt("Tekan tombol untuk ${dirNames[i]}  (Esc batal)")
        svc.assignCb = here@{ code ->
            if (code < 0) { assignJoy(el, i); return@here }
            svc.profile.clearKey(code, el)
            el.keys[i] = code
            canvas?.invalidate()
            assignJoy(el, i + 1)
        }
    }

    private fun rebuildSel(el: Element?) {
        val row = selRow ?: return
        val scroll = selScroll ?: return
        closePopups()
        row.removeAllViews()
        if (el == null) { scroll.visibility = View.GONE; return }
        scroll.visibility = View.VISIBLE
        val cv = canvas

        val title = when (el.type) {
            ElType.JOY -> "Joystik " + el.label()
            ElType.LOOK -> "Kamera"
            else -> "Tombol " + el.label()
        }
        row.addView(Ui.text(svc, title, 15f, Ui.TEXT, true).apply { setPadding(dp(8), 0, dp(18), 0) })
        addBtn(row, "\u2699 Setelan", true) { showSettings(el) }
        addBtn(row, "Hapus", false) {
            svc.assignCb = null; setPrompt(null)   // batalkan "tekan tombol" yang masih menunggu
            svc.profile.elements.remove(el)
            cv?.selected = null
            rebuildSel(null); cv?.invalidate()
        }
    }
}

/** Gambar kursor panah. Ujung panah ada di (pad, pad) = titik sentuh. */
class CursorView(ctx: Context, val s: Float, private val shape: Int = RiffState.cursorShape,
                 colorIdx: Int = RiffState.cursorColor) : View(ctx) {
    companion object {
        val COLORS = intArrayOf(-1, 0xFFFF3040.toInt(), 0xFF30E060.toInt(), 0xFF30A0FF.toInt(), 0xFFFFD020.toInt())
    }
    val pad = if (shape == 0) s * 0.1f else s * 0.5f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLORS[colorIdx] }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0xFF0B0B0D.toInt(); strokeWidth = s * 0.09f; strokeJoin = Paint.Join.ROUND
    }
    private val tip = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5192E.toInt() }
    private val arrow = Path().apply {
        moveTo(0f, 0f); lineTo(0f, s * 0.80f); lineTo(s * 0.20f, s * 0.62f); lineTo(s * 0.36f, s * 0.96f)
        lineTo(s * 0.50f, s * 0.89f); lineTo(s * 0.35f, s * 0.56f); lineTo(s * 0.62f, s * 0.56f); close()
    }

    override fun onDraw(c: Canvas) {
        c.translate(pad, pad)
        if (shape == 1) { c.drawCircle(0f, 0f, s * 0.22f, fill); c.drawCircle(0f, 0f, s * 0.22f, edge); return }
        if (shape == 2) {
            fill.strokeWidth = s * 0.08f
            c.drawLine(-s * 0.4f, 0f, s * 0.4f, 0f, fill); c.drawLine(0f, -s * 0.4f, 0f, s * 0.4f, fill); return
        }
        if (shape == 4) {
            edge.strokeWidth = s * 0.2f; c.drawCircle(0f, 0f, s * 0.32f, edge)
            fill.style = Paint.Style.STROKE; fill.strokeWidth = s * 0.1f; c.drawCircle(0f, 0f, s * 0.32f, fill); return
        }
        c.drawPath(arrow, fill)
        c.drawPath(arrow, edge)
        c.drawCircle(0f, 0f, s * 0.05f, tip)
    }
}

/** Huruf keymap transparan di atas tombol game. */
class LabelView(ctx: Context, private val items: List<Element>) : View(ctx) {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = -1; textAlign = Paint.Align.CENTER; textSize = Ui.dp(ctx, 11).toFloat()
        typeface = Typeface.DEFAULT_BOLD; setShadowLayer(6f, 0f, 0f, 0xFF000000.toInt())
    }

    override fun onDraw(c: Canvas) {
        for (e in items) if (e.type != ElType.LOOK) c.drawText(e.label(), e.x * width, e.y * height + text.textSize / 3, text)
    }
}
