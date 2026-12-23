package app.riffmb

import android.app.*
import android.content.Intent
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
    private var slow = false   // tahan Caps Lock = jalan pelan
    private var free = false   // mode kursor: kamera berhenti, mouse jadi kursor
    private var relX = 0
    private var relY = 0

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
        override fun onEvent(type: Int, code: Int, value: Int) {
            handler.post { handle(type, code, value) }
        }
    }
    private var link: ShellInput? = null
    private var linkAt = 0L
    @Volatile private var linkError = "-"

    /** Nyalakan pembaca input. Dipanggil di thread utama. */
    private fun connect() {
        if (!running || remote != null) return
        val now = android.os.SystemClock.uptimeMillis()
        if (link != null) {
            if (now - linkAt < 12000) return   // masih menunggu yang sebelumnya
            linkError = "tidak menjawab: ${link?.error}"
            link?.destroy(); link = null
        }
        try {
            val l = ShellInput(applicationInfo.sourceDir)
            link = l; linkAt = now
            l.listen(events, {
                handler.post {
                    if (running && link === l) {
                        remote = l
                        RiffState.lastError = null
                        setActive(!editing && !hidden)
                    }
                }
            }, {
                handler.post {
                    if (running && link === l) {
                        linkError = l.error
                        engine.releaseAll()
                        remote = null; link = null
                        RiffState.changed()
                    }
                }
            })
        } catch (e: Exception) {
            linkError = (e.cause ?: e).toString()
            RiffState.lastError = "Shizuku gagal: $linkError"
        }
    }

    // ---- Ikon hanya tampil saat game di depan; game ditutup = RiffMB mati ----
    var slot = 1
    private var hidden = false
    private var resume = true
    @Volatile private var running = true

    @Volatile private var lastTop = "-"
    @Volatile private var lastCheck = 0L
    @Volatile private var watchError = "-"

    fun diagnosis(): String {
        val ago = if (lastCheck == 0L) "belum pernah" else "${(android.os.SystemClock.uptimeMillis() - lastCheck) / 1000} detik lalu"
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        return "Versi: $version\nKursor di atas panel: ${if (CursorAccess.instance != null) "AKTIF" else "TIDAK"}\n" +
            "Mapping: ${if (RiffState.active) "nyala" else "jeda"}, mode kursor: ${if (free) "ya" else "tidak"}\n" +
            "Terbaca di depan: ${lastTop.ifEmpty { "(kosong)" }}\nGame: $game\nCek terakhir: $ago\n" +
            "Akses penggunaan: ${if (Usage.allowed(this)) "ada" else "TIDAK ADA"}\nGalat: $watchError\n" +
            "Kontrol (Shizuku): ${if (remote != null) "tersambung" else "BELUM tersambung"}\n${shizukuInfo()}\n" +
            "Input diterima app: $received\n${inputStatus()}\n" +
            "Pesan: ${RiffState.lastError ?: "-"}"
    }

    private fun inputStatus(): String = try { remote?.status() ?: "Pembaca input: mati ($linkError)" }
        catch (e: Exception) { "Pembaca input: $e" }

    /** Salin diagnosa dan log sistem terkait ke papan klip. */
    fun copyLog() {
        android.widget.Toast.makeText(this, "Mengambil log, tunggu 8 detik...", android.widget.Toast.LENGTH_LONG).show()
        connect()
        kotlin.concurrent.thread {
            Thread.sleep(8000)
            val log = try {
                val p = shizukuShell("ps -A | grep -i riffmb; logcat -d -t 4000 2>&1 | " +
                    "grep -iE 'riffmb|shizuku|AndroidRuntime|app_process' | tail -n 150")
                val out = p.inputStream.bufferedReader().use { it.readText() }
                p.destroy()
                out.ifBlank { "(log kosong)" }
            } catch (e: Exception) { "Gagal ambil log: ${e.cause ?: e}" }
            handler.post {
                val text = "RiffMB log\n${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}\n" +
                    diagnosis() + "\n\n" + log
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("RiffMB log", text))
                android.widget.Toast.makeText(this, "Log tersalin. Tempel di chat.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun shizukuInfo(): String = try {
        if (!Shizuku.pingBinder()) "Server Shizuku: tidak jalan"
        else "Server Shizuku: v${Shizuku.getVersion()} uid ${Shizuku.getUid()}, izin ${if (Shizuku.checkSelfPermission() == 0) "ada" else "TIDAK ADA"}"
    } catch (e: Exception) { "Server Shizuku: $e" }

    /** Cek aplikasi di depan hanya lewat Akses penggunaan; sekalian sambung ulang kontrol bila putus. */
    private fun watch() = kotlin.concurrent.thread {
        var since = android.os.SystemClock.uptimeMillis()
        while (running) {
            Thread.sleep(500)
            val now = android.os.SystemClock.uptimeMillis()
            if (remote != null) since = now
            else if (now - since >= 6000) { since = now; handler.post { connect() } }
            val g = game ?: continue
            try {
                val top = Usage.top(this)
                lastTop = top; lastCheck = now
                handler.post { if (running && g == game) onTop(top) }
            } catch (e: Exception) { watchError = e.toString() }
        }
    }

    private fun onTop(top: String) {
        if (top.isEmpty()) return
        val front = top == game
        if (front && hidden) {
            hidden = false
            ui.showBubble()
            setActive(resume)
        } else if (!front && !hidden) {
            if (editing) closeEditor(false)
            resume = RiffState.active
            hidden = true
            setActive(false)
            ui.hideAll()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) { stopSelf() }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        measure()
        pushLook()
        if (curX >= 0f) curX = curX.coerceIn(0f, scrW - 1f)
        if (curY >= 0f) curY = curY.coerceIn(0f, scrH - 1f)
        if (!editing && !hidden && game != null) ui.refreshLabels()
    }

    private fun key() = if (slot == 1) "$game" else "$game#$slot"

    private fun keyOf(n: Int) = if (n == 1) "$game" else "$game#$n"

    /** Profil yang sudah dibuat. Profil 1 selalu ada. */
    fun slots() = (1..3).filter { it == 1 || it == slot || Store.hasProfile(this, keyOf(it)) }

    fun selectProfile(n: Int) {
        val was = RiffState.active
        setActive(false)
        slot = n
        profile = Store.loadProfile(this, key())
        compile()
        ui.refreshLabels()
        setActive(was)
    }

    fun addProfile() {
        val n = (2..3).firstOrNull { it !in slots() } ?: return
        Store.saveProfile(this, keyOf(n), profile)   // salinan profil yang sedang dipakai
        selectProfile(n)
    }

    fun deleteProfile() {
        if (slot == 1) return
        Store.deleteSlot(this, key())
        selectProfile(1)
    }

    fun nextProfile() { val l = slots(); selectProfile(l[(l.indexOf(slot) + 1) % l.size]) }

    fun resetLayout() {
        Store.saveProfile(this, key(), Profile.default())
        selectProfile(slot)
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
        val off = PendingIntent.getService(this, 1,
            Intent(this, RiffService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "riff")
            .setContentTitle("RiffMB aktif")
            .setContentText("Ketuk untuk membuka RiffMB")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_launcher_foreground), "Matikan", off).build())
            .setSmallIcon(R.drawable.ic_launcher_foreground).build())
        instance = this
        RiffState.connected = true
        watch()
        connect()
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val pkg = i?.getStringExtra("pkg")
        if (pkg == null) {
            if (game == null) stopSelf()   // tidak ada game: jangan biarkan layanan menganggur
            return START_NOT_STICKY
        }
        if (editing) closeEditor(false)
        engine.releaseAll()
        measure()
        game = pkg
        RiffState.game = pkg
        slot = 1; hidden = true; resume = true
        ui.hideAll()
        setActive(false)
        profile = Store.loadProfile(this, pkg)
        compile()
        Usage.reset()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        ui.hideAll()
        setActive(false)
        link?.destroy()
        link = null; remote = null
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
            dirs.fill(false)
            slow = false
            relX = 0; relY = 0
            free = false
            RiffState.cursorOn = false
            stopCursor()
            for (k in turbo.keys.toList()) stopTurbo(k)
            for (r in releases.values) handler.removeCallbacks(r)
            releases.clear()
            engine.releaseAll()
        }
        try { remote?.grab(on) } catch (e: Exception) { }
        pushLook()
        RiffState.changed()
    }

    fun openEditor() {
        if (game == null) return
        setActive(false)
        editing = true
        editBackup = profile.toJson()
        ui.hideBubble()
        ui.showEditor()
        if (!ui.hasEditor()) closeEditor(false)   // izin overlay dicabut / jendela gagal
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
        if (!hidden) {
            ui.showBubble()
            setActive(true)
        }
    }

    /** Keyboard yang dibaca langsung oleh jendela editor (cadangan tanpa Shizuku). */
    fun systemKey(key: Int) { if (editing && assignCb != null) onKey(key, true) }

    private var assigned = 0
    private var assignedAt = 0L
    private var received = 0

    /** Dipanggil dari menu ikon melayang. */
    fun toggleCursor() { if (RiffState.active) setFree(!free) }

    // ---------------- Input ----------------

    private fun handle(type: Int, code: Int, value: Int) {
        if (game == null) return
        if (type != 0) received++
        when {
            type == 2 && code == 0 -> relX += value
            type == 2 && code == 1 -> relY += value
            type == 2 && code == 8 -> { if (value != 0) onWheel(if (value > 0) 1 else -1) }
            type == 0 -> {
                flushMouse()
            }
            type == 1 && value != 2 && code in 272..276 -> onMouseButton(code, value)
            type == 1 && value != 2 -> ScanCodes.map[code]?.let { onKey(it, value == 1) }
        }
    }

    private fun flushMouse() {
        if (!movePending && (relX != 0 || relY != 0)) {
            movePending = true
            nextFrame()
        }
    }

    // Kursor RiffMB: gabungkan laporan mouse jadi satu gerakan per frame layar.
    // Gerakan kamera diproses langsung di proses Shizuku (LookPad).
    private fun nextFrame() = android.view.Choreographer.getInstance().postFrameCallback(applyMove)
    private var movePending = false
    private val applyMove: android.view.Choreographer.FrameCallback = android.view.Choreographer.FrameCallback {
        movePending = false
        if (RiffState.active && free && RiffState.virtualCursor && (relX != 0 || relY != 0)) {
            moveCursor(relX * RiffState.cursorSpeed, relY * RiffState.cursorSpeed)
        }
        relX = 0; relY = 0
    }

    /** Kirim posisi dan area kamera ke proses Shizuku; kosong = kamera mati. */
    private fun pushLook() {
        val l = look
        var cfg = FloatArray(0)
        if (RiffState.active && !free && l != null) {
            measure()
            val cx = px(l.x)
            val cy = py(l.y)
            // Jari boleh bergeser hampir selayar (menggeser lewat tombol tidak menekannya),
            // supaya jarang diangkat dan diulang dari tengah
            cfg = floatArrayOf(cx, cy,
                minOf(cx, 0.02f * scrW), maxOf(cx, 0.98f * scrW),
                minOf(cy, 0.03f * scrH), maxOf(cy, 0.97f * scrH),
                l.sx, l.sy, l.ac)
        }
        try { remote?.look(cfg) } catch (e: Exception) { }
    }

    private fun onMouseButton(code: Int, value: Int) {
        val cb = assignCb   // tombol tengah/samping bisa dipakai saat assign
        if (cb != null && code >= 274) {
            if (value == 1) { assignCb = null; cb(-(1 shl (code - 272))) }
            return
        }
        val bit = 1 shl (code - 272)   // kiri=1, kanan=2, tengah=4
        if (RiffState.active && value == 1 && look?.mouse == bit) { setFree(!free); return }
        // Bawaan: klik tengah memunculkan / menyembunyikan kursor, selama tidak dipakai tombol lain
        if (RiffState.active && value == 1 && bit == 4 && (look?.mouse ?: 0) == 0 && mouseMap[4].isNullOrEmpty()) {
            setFree(!free); return
        }
        if (!RiffState.active) return
        // Lepas tombol mapping selalu diteruskan, walau mode kursor sudah menyala
        if (value == 0) for (el in mouseMap[bit].orEmpty()) fire(el, false)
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
        for (el in mouseMap[if (dir > 0) 32 else 64].orEmpty()) {
            if (el.mode in 2..4) fire(el, true) else pulse(el)
        }
    }

    private fun onKey(key: Int, down: Boolean) {
        if (hidden) return   // game tidak di depan: F1/F2 di aplikasi lain tidak boleh memicu RiffMB
        // Satu tekanan bisa datang dua kali (Android dan Shizuku): abaikan yang kedua
        if (down && editing && key == assigned && android.os.SystemClock.uptimeMillis() - assignedAt < 300) return
        val cb = assignCb
        if (cb != null && key != RiffState.toggleKey) {
            if (down) {
                if (key == RiffState.menuKey || key == RiffState.cursorKey || key == RiffState.profileKey) {
                    ui.setPrompt("Tombol itu dipakai pintasan. Pilih tombol lain.  (Esc batal)")
                    return
                }
                assignCb = null
                assigned = key; assignedAt = android.os.SystemClock.uptimeMillis()
                if (key == KeyEvent.KEYCODE_ESCAPE) ui.setPrompt(null) else cb(key)
            }
            return
        }
        if (key == RiffState.toggleKey) { if (down && !editing) setActive(!RiffState.active); return }
        if (key == RiffState.menuKey) { if (down && !editing) ui.toggleMenu(); return }
        if (key == RiffState.profileKey) { if (down && !editing && RiffState.active) nextProfile(); return }
        if (!RiffState.active) return
        if (key == RiffState.cursorKey) {
            setFree(down)
            return
        }

        if (key == KeyEvent.KEYCODE_CAPS_LOCK && key !in keyMap && look?.key != key && joy?.keys?.contains(key) != true) {
            slow = down
            updateJoystick()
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
                engine.release(id)   // ketukan sebelumnya belum lepas: akhiri dulu
                engine.press(id, px(el.x), py(el.y))
                releaseLater(id, 50)
                if (el.mode == 2) setFree(!free)
                if (el.mode == 3) handler.postDelayed({ setActive(false) }, 80)
            }
        }
    }

    /** Satu ketukan singkat (untuk roda mouse yang tidak punya event lepas). */
    private fun pulse(el: Element) {
        val id = "e${el.id}"
        engine.release(id)
        engine.press(id, px(el.x), py(el.y))
        releaseLater(id, 50)
    }

    /** Lepas sentuhan setelah jeda; ketukan berikutnya pada tombol yang sama mengganti jadwal lama. */
    private val releases = HashMap<String, Runnable>()
    private fun releaseLater(id: String, ms: Long) {
        releases.remove(id)?.let { handler.removeCallbacks(it) }
        val r = Runnable { releases.remove(id); engine.release(id) }
        releases[id] = r
        handler.postDelayed(r, ms)
    }

    private fun startTurbo(el: Element, id: String) {
        if (turbo.containsKey(id)) return
        val r = object : Runnable {
            override fun run() {
                engine.press(id, px(el.x), py(el.y))
                releaseLater(id, 35)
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
        pushLook()
        if (on) {
            if (RiffState.virtualCursor) startCursor()
        } else {
            stopCursor()
        }
        // Kursor RiffMB: mouse tetap ditangkap supaya kursor sistem diam.
        try { remote?.grab(RiffState.virtualCursor || !on) } catch (e: Exception) { }
        RiffState.changed()
    }

    /** Nyalakan layanan aksesibilitas kursor lewat Shizuku; kalau gagal, buka Setelan. */
    fun enableTopCursor() {
        fun run(cmd: String): String {
            val p = shizukuShell(cmd)
            val out = p.inputStream.bufferedReader().use { it.readText() }
            p.waitFor(); p.destroy()
            return out.trim()
        }
        val me = "$packageName/${CursorAccess::class.java.name}"
        kotlin.concurrent.thread {
            try {
                // Layanan aksesibilitas lain yang sudah menyala dipertahankan
                val list = run("settings get secure enabled_accessibility_services")
                    .split(':').filter { it.isNotBlank() && it != "null" && it != me } + me
                run("settings put secure enabled_accessibility_services '${list.joinToString(":")}'")
                run("settings put secure accessibility_enabled 1")
            } catch (e: Exception) { RiffState.lastError = "Aksesibilitas: ${e.cause ?: e}" }
            handler.postDelayed({
                if (CursorAccess.instance != null) toast("Kursor sekarang tampil di atas notifikasi")
                else {
                    toast("Nyalakan manual: Aksesibilitas > Kursor RiffMB")
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) { }
                }
            }, 2000)
        }
    }

    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    private fun startCursor() {
        measure()
        if (curX < 0f || curY < 0f || curX > scrW || curY > scrH) { curX = scrW / 2f; curY = scrH / 2f }
        if (RiffState.cursorShape != 3) ui.showCursor(curX, curY)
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
        val r = j.r * side() * (if (slow) j.walk / 100f else 1f)
        val cx = px(j.x)
        val cy = py(j.y)
        if (!engine.isHeld(JOY)) engine.press(JOY, cx, cy)
        engine.moveTo(JOY, cx + vx / len * r, cy + vy / len * r)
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

    private fun measure() { val b = bounds(); scrW = b.width().toFloat(); scrH = b.height().toFloat() }
    private fun px(f: Float) = f * scrW
    private fun py(f: Float) = f * scrH
    private fun side() = min(scrW, scrH)

    companion object {
        @Volatile var instance: RiffService? = null
        private const val JOY = "joy"
        private const val CUR = "cursor"
        const val ACTION_STOP = "app.riffmb.STOP"
    }
}
