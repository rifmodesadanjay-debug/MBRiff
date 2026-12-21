package app.riffmb

import android.app.*
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Rect
import android.os.IBinder
import rikka.shizuku.Shizuku
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import kotlin.math.hypot
import kotlin.math.min

class RiffService : Service() {

    lateinit var engine: GestureEngine
    lateinit var ui: Overlay
    private val handler = Handler(Looper.getMainLooper())

    var profile: Profile = Profile.default()
    var game: String? = null
    var editing = false
    var assignCb: ((Int) -> Unit)? = null
    private var editBackup: String? = null

    // Hasil kompilasi profil
    private val keyMap = HashMap<Int, Element>()
    private val mouseMap = HashMap<Int, MutableList<Element>>()
    private var joy: Element? = null
    private var look: Element? = null

    private val dirs = BooleanArray(4)   // atas, kiri, bawah, kanan
    private var free = false   // mode kursor: kamera berhenti, mouse jadi kursor
    private var relX = 0
    private var relY = 0
    private var lookActive = false
    private var lookX = 0f
    private var lookY = 0f
    private val lookIdle = Runnable { engine.release(LOOK); lookActive = false }

    // Kursor virtual
    private var curX = -1f
    private var curY = -1f
    private var scrW = 1f
    private var scrH = 1f
    private var curDown = false
    private var scrolling = false

    // Mode turbo: pengulang ketukan per elemen
    private val turbo = HashMap<String, Runnable>()

    private var remote: IInput? = null

    private val events = object : IEvents.Stub() {
        override fun onEvent(type: Int, code: Int, value: Int) { handler.post { handle(type, code, value) } }
    }
    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            remote = IInput.Stub.asInterface(b)
            remote?.start(events)
            setActive(!editing)
        }
        override fun onServiceDisconnected(n: ComponentName?) {
            remote = null
            RiffState.lastError = "Koneksi Shizuku terputus"
            stopSelf()
        }
    }
    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, InputUserService::class.java.name))
            .daemon(false).processNameSuffix("input").version(2)
    }

    // ---- Ikon hanya tampil saat game di depan; game ditutup = RiffMB mati ----
    var slot = 1
    private var hidden = false
    private var resume = true
    private var seen = false
    @Volatile private var running = true

    private fun watch() = kotlin.concurrent.thread {
        while (running) {
            Thread.sleep(1500)
            val r = remote ?: continue
            val g = game ?: continue
            try {
                val top = r.topApp()
                val alive = r.alive(g)
                handler.post { if (running && g == game) onTop(top, alive) }
            } catch (e: Exception) { }
        }
    }

    private fun onTop(top: String, alive: Boolean) {
        if (alive) seen = true
        else if (seen && top != game) { stopSelf(); return }
        if (top.isEmpty()) return
        if (top != game && !hidden) {
            if (editing) closeEditor(false)
            resume = RiffState.active
            hidden = true
            setActive(false)
            ui.hideAll()
        } else if (top == game && hidden) {
            hidden = false
            ui.showBubble()
            setActive(resume)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) { stopSelf() }

    private fun key() = if (slot == 1) "$game" else "$game#$slot"

    fun nextProfile() {
        slot = slot % 3 + 1
        setActive(false)
        profile = Store.loadProfile(this, key())
        compile()
        setActive(true)
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        engine = GestureEngine { remote }
        ui = Overlay(this)
        Store.loadSens(this)
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("riff", "RiffMB", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "riff")
            .setContentTitle("RiffMB aktif")
            .setContentText("Ketuk untuk membuka RiffMB")
            .setContentIntent(open)
            .setSmallIcon(R.drawable.ic_launcher_foreground).build())
        instance = this
        RiffState.connected = true
        watch()
        try { Shizuku.bindUserService(args, conn) } catch (e: Exception) {
            RiffState.lastError = "Shizuku gagal: ${e.message}"
        }
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val pkg = i?.getStringExtra("pkg") ?: return START_NOT_STICKY
        if (editing) closeEditor(false)
        engine.releaseAll()
        game = pkg
        RiffState.game = pkg
        slot = 1; hidden = false; seen = false
        profile = Store.loadProfile(this, pkg)
        compile()
        ui.showBubble()
        setActive(true)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        ui.hideAll()
        setActive(false)
        try { Shizuku.unbindUserService(args, conn, true) } catch (e: Exception) { }
        instance = null
        game = null
        RiffState.connected = false
        RiffState.game = null
        RiffState.changed()
        super.onDestroy()
    }

    private fun compile() {
        keyMap.clear(); mouseMap.clear(); joy = null; look = null
        for (e in profile.elements) {
            when (e.type) {
                ElType.TAP -> {
                    if (e.key != 0) keyMap[e.key] = e
                    if (e.mouse != 0) mouseMap.getOrPut(e.mouse) { mutableListOf() }.add(e)
                }
                ElType.JOY -> if (joy == null) joy = e
                ElType.LOOK -> if (look == null) look = e
            }
        }
    }

    // ---------------- Mulai / jeda / editor ----------------

    fun setActive(on: Boolean) {
        RiffState.active = on
        if (!on) {
            handler.removeCallbacks(lookIdle)
            lookActive = false
            dirs.fill(false)
            relX = 0; relY = 0
            free = false
            RiffState.cursorOn = false
            stopCursor()
            for (k in turbo.keys.toList()) stopTurbo(k)
            engine.releaseAll()
        }
        try { remote?.grab(on) } catch (e: Exception) { }
        RiffState.changed()
    }

    fun openEditor() {
        if (game == null) return
        setActive(false)
        editing = true
        editBackup = profile.toJson()
        ui.hideBubble()
        ui.showEditor()
    }

    fun closeEditor(save: Boolean) {
        assignCb = null
        ui.setPrompt(null)
        val g = game
        if (save && g != null) {
            Store.saveProfile(this, key(), profile)
        } else {
            editBackup?.let { profile = Profile.fromJson(it) }
        }
        compile()
        editing = false
        ui.hideEditor()
        ui.showBubble()
        setActive(true)
    }

    /** Dipanggil dari menu ikon melayang. */
    fun toggleCursor() { if (RiffState.active) setFree(!free) }

    // ---------------- Input ----------------

    private fun handle(type: Int, code: Int, value: Int) {
        if (game == null) return
        when {
            type == 2 && code == 0 -> relX += value
            type == 2 && code == 1 -> relY += value
            type == 2 && code == 8 -> { if (value != 0) onWheel(if (value > 0) 1 else -1) }
            type == 0 -> {
                if (RiffState.active && (relX != 0 || relY != 0)) {
                    val g = 1f + RiffState.accel * hypot(relX.toFloat(), relY.toFloat()) / 500f
                    if (!free) doLook(relX * RiffState.sens * g, relY * RiffState.sensY * g)
                    else if (RiffState.virtualCursor) moveCursor(relX * RiffState.cursorSpeed * g, relY * RiffState.cursorSpeed * g)
                }
                relX = 0; relY = 0
            }
            type == 1 && value != 2 && code in 272..276 -> onMouseButton(code, value)
            type == 1 && value != 2 -> ScanCodes.map[code]?.let { onKey(it, value == 1) }
        }
    }

    private fun onMouseButton(code: Int, value: Int) {
        val cb = assignCb   // tombol tengah/samping bisa dipakai saat assign
        if (cb != null && code >= 274) {
            if (value == 1) { assignCb = null; cb(-(1 shl (code - 272))) }
            return
        }
        val bit = 1 shl (code - 272)   // kiri=1, kanan=2, tengah=4
        if (RiffState.active && value == 1 && look?.mouse == bit) { setFree(!free); return }
        if (!RiffState.active) return
        if (free && RiffState.virtualCursor) {
            if (code == 272) cursorClick(value == 1)   // klik kiri = sentuh di kursor
            return
        }
        if (free && value == 1) return
        for (el in mouseMap[bit].orEmpty()) fire(el, value == 1)
    }

    /** Roda mouse: dir +1 = putar ke atas, -1 = ke bawah. */
    private fun onWheel(dir: Int) {
        val cb = assignCb
        if (cb != null) { assignCb = null; cb(if (dir > 0) -32 else -64); return }
        if (!RiffState.active) return
        if (free) {
            if (RiffState.virtualCursor) scrollAt(dir)
            return
        }
        for (el in mouseMap[if (dir > 0) 32 else 64].orEmpty()) pulse(el)
    }

    private fun onKey(key: Int, down: Boolean) {
        val cb = assignCb
        if (cb != null && key != RiffState.toggleKey) {
            if (down) {
                assignCb = null
                if (key == KeyEvent.KEYCODE_ESCAPE) ui.setPrompt(null) else cb(key)
            }
            return
        }
        if (key == RiffState.toggleKey) { if (down && !editing) setActive(!RiffState.active); return }
        if (key == RiffState.menuKey) { if (down && !editing) ui.toggleMenu(); return }
        if (!RiffState.active) return
        if (key == RiffState.cursorKey) {
            setFree(down)
            return
        }

        val j = joy
        val idx = if (j != null) j.keys.indexOf(key) else -1
        if (idx >= 0) {
            dirs[idx] = down
            updateJoystick()
            return
        }

        if (look?.key == key) { if (down) setFree(!free); return }
        val el = keyMap[key] ?: return
        fire(el, down)
    }

    private fun fire(el: Element, down: Boolean) {
        val id = "e${el.id}"
        when (el.mode) {
            0 -> if (down) engine.press(id, px(el.x), py(el.y)) else engine.release(id)
            4 -> if (down) {   // toggle: tekan = tahan, tekan lagi = lepas
                if (engine.isHeld(id)) engine.release(id) else engine.press(id, px(el.x), py(el.y))
            }
            5 -> if (down) startTurbo(el, id) else stopTurbo(id)
            else -> if (down) {
                engine.press(id, px(el.x), py(el.y))
                handler.postDelayed({ engine.release(id) }, 50)
                if (el.mode == 2) setFree(!free)
                if (el.mode == 3) handler.postDelayed({ setActive(false) }, 80)
            }
        }
    }

    /** Satu ketukan singkat (untuk roda mouse yang tidak punya event lepas). */
    private fun pulse(el: Element) {
        val id = "e${el.id}"
        engine.press(id, px(el.x), py(el.y))
        handler.postDelayed({ engine.release(id) }, 50)
    }

    private fun startTurbo(el: Element, id: String) {
        if (turbo.containsKey(id)) return
        val r = object : Runnable {
            override fun run() {
                engine.press(id, px(el.x), py(el.y))
                handler.postDelayed({ engine.release(id) }, 35)
                handler.postDelayed(this, 80)
            }
        }
        turbo[id] = r
        handler.post(r)
    }

    private fun stopTurbo(id: String) {
        turbo.remove(id)?.let { handler.removeCallbacks(it) }
        engine.release(id)
    }

    // ---------------- Kursor ----------------

    private fun setFree(on: Boolean) {
        if (free == on) return
        free = on
        RiffState.cursorOn = on
        if (on) {
            engine.release(LOOK); lookActive = false
            if (RiffState.virtualCursor) startCursor()
        } else {
            stopCursor()
        }
        // Kursor RiffMB: mouse tetap ditangkap supaya kursor sistem diam.
        try { remote?.grab(RiffState.virtualCursor || !on) } catch (e: Exception) { }
        RiffState.changed()
    }

    private fun startCursor() {
        val b = bounds()
        scrW = b.width().toFloat()
        scrH = b.height().toFloat()
        if (curX < 0f || curY < 0f || curX > scrW || curY > scrH) { curX = scrW / 2f; curY = scrH / 2f }
        if (RiffState.cursorVisible) ui.showCursor(curX, curY)
    }

    private fun stopCursor() {
        if (curDown) { curDown = false; engine.release(CUR) }
        ui.hideCursor()
    }

    private fun moveCursor(dx: Float, dy: Float) {
        curX = (curX + dx).coerceIn(0f, scrW - 1f)
        curY = (curY + dy).coerceIn(0f, scrH - 1f)
        ui.moveCursor(curX, curY)
        if (curDown) engine.moveTo(CUR, curX, curY)
    }

    private fun cursorClick(down: Boolean) {
        if (down) {
            if (!curDown) { curDown = true; engine.press(CUR, curX, curY) }
        } else if (curDown) {
            curDown = false
            engine.release(CUR)
        }
    }

    /** Roda mouse saat mode kursor = geser jari singkat di posisi kursor. */
    private fun scrollAt(dir: Int) {
        if (scrolling) return
        scrolling = true
        val id = "scroll"
        val x = curX
        val y0 = curY
        val dist = 0.12f * min(scrW, scrH)
        engine.press(id, x, y0)
        for (i in 1..5) {
            handler.postDelayed({
                engine.moveTo(id, x, (y0 + dir * dist * i / 5f).coerceIn(0f, scrH - 1f))
            }, 16L * i)
        }
        handler.postDelayed({ engine.release(id); scrolling = false }, 16L * 6 + 20)
    }

    private fun updateJoystick() {
        val j = joy ?: return
        val vx = (if (dirs[3]) 1f else 0f) - (if (dirs[1]) 1f else 0f)
        val vy = (if (dirs[2]) 1f else 0f) - (if (dirs[0]) 1f else 0f)
        if (vx == 0f && vy == 0f) {
            engine.release(JOY)
            return
        }
        val len = hypot(vx, vy)
        val r = j.r * side()
        val cx = px(j.x)
        val cy = py(j.y)
        if (!engine.isHeld(JOY)) engine.press(JOY, cx, cy)
        engine.moveTo(JOY, cx + vx / len * r, cy + vy / len * r)
    }

    private fun doLook(dx: Float, dy: Float) {
        val l = look ?: return
        val cx = px(l.x)
        val cy = py(l.y)
        val range = l.r * side()

        if (!lookActive) {
            lookX = cx; lookY = cy
            engine.press(LOOK, cx, cy)
            lookActive = true
        }
        lookX += dx
        lookY += dy
        if (hypot(lookX - cx, lookY - cy) > range) {
            lookX = cx; lookY = cy
            engine.restartAt(LOOK, cx, cy)
        } else {
            engine.moveTo(LOOK, lookX, lookY)
        }
        handler.removeCallbacks(lookIdle)
        handler.postDelayed(lookIdle, 300)
    }

    // ---------------- Layar ----------------

    @Suppress("DEPRECATION")
    fun bounds(): Rect {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 30) return wm.maximumWindowMetrics.bounds
        val p = android.graphics.Point()
        wm.defaultDisplay.getRealSize(p)
        return Rect(0, 0, p.x, p.y)
    }

    private fun px(f: Float) = f * bounds().width()
    private fun py(f: Float) = f * bounds().height()
    private fun side() = min(bounds().width(), bounds().height()).toFloat()

    companion object {
        @Volatile var instance: RiffService? = null
        private const val JOY = "joy"
        private const val LOOK = "look"
        private const val CUR = "cursor"
    }
}
