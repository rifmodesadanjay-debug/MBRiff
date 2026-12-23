package app.riffmb

import android.os.SystemClock
import android.system.*
import android.view.*
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Berjalan di proses shell milik Shizuku: baca /dev/input dan suntik sentuhan. */
class InputUserService : IInput.Stub() {
    @Volatile private var cb: IEvents? = null
    @Volatile private var wantGrab = false
    private var started = false

    // Untuk diagnosa: di mana alur input putus
    private val opened = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var events = 0
    @Volatile private var sent = 0
    @Volatile private var refused = 0
    @Volatile private var error = "-"
    private val locked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile private var lockError = "-"

    val pad = LookPad(::touch)
    override fun look(cfg: FloatArray) = pad.configure(cfg)

    override fun status(): String = "Perangkat input terbuka: ${opened.size}\nEvent terbaca: $events\n" +
        "Sentuhan terkirim: $sent, ditolak: $refused\nGalat input: $error\n" +
        "Mouse dikunci: ${if (locked.isEmpty()) "TIDAK" else "YA"}\nGalat kunci: $lockError"

    override fun destroy() { exitProcess(0) }
    override fun grab(on: Boolean) { wantGrab = on }

    @Synchronized override fun start(cb: IEvents) {
        this.cb = cb
        if (started) return
        started = true
        thread {
            val seen = HashSet<String>()
            while (true) {
                File("/dev/input").listFiles()?.filter { it.name.startsWith("event") }?.forEach {
                    synchronized(seen) { if (seen.add(it.path)) thread { read(it.path, seen) } }
                }
                Thread.sleep(2000)   // tangkap perangkat yang baru dicolok
            }
        }
    }

    private fun read(path: String, seen: HashSet<String>) {
        var fd: FileDescriptor? = null
        try {
            fd = Os.open(path, OsConstants.O_RDONLY, 0)
            opened.add(path)
            val head = if (android.os.Process.is64Bit()) 16 else 8
            val buf = ByteArray(head + 8)
            var grabbed = false
            var mouse = isMouse(path)   // kunci sebelum gerakan pertama sampai ke sistem
            while (true) {
                if (grabbed && !wantGrab) {   // tutup lalu buka lagi untuk melepas mouse
                    Os.close(fd); fd = Os.open(path, OsConstants.O_RDONLY, 0); grabbed = false; locked.remove(path)
                }
                if (!grabbed && wantGrab && mouse) { grabbed = true; if (grabFd(fd!!)) locked.add(path) }
                val p = StructPollfd().also { it.fd = fd; it.events = OsConstants.POLLIN.toShort() }
                if (Os.poll(arrayOf(p), 200) <= 0) continue
                if (Os.read(fd, buf, 0, buf.size) != buf.size) break
                val b = ByteBuffer.wrap(buf, head, 8).order(ByteOrder.nativeOrder())
                val type = b.short.toInt()
                val code = b.short.toInt()
                val value = b.int
                if (type == 2 && code <= 1) mouse = true
                if (type == 1 || type == 2) events++
                if (type <= 2) cb?.onEvent(type, code, value)
            }
        } catch (e: Exception) {
            error = "$path: ${e.message}"
        } finally {
            opened.remove(path)
            locked.remove(path)
            try { if (fd != null) Os.close(fd) } catch (e: Exception) { }
            synchronized(seen) { seen.remove(path) }
        }
    }

    /** Punya sumbu X, Y, dan roda = mouse. Kalau sysfs tidak terbaca, dikenali dari gerakannya. */
    private fun isMouse(path: String): Boolean = try {
        val bits = File("/sys/class/input/${path.substringAfterLast('/')}/device/capabilities/rel")
            .readText().trim().split(' ').last().toLong(16)
        (bits and 0x103L) == 0x103L
    } catch (e: Exception) { false }

    /** EVIOCGRAB: kursor sistem tidak ikut bergerak. Kalau ditolak ROM, mapping tetap jalan. */
    private fun grabFd(fd: FileDescriptor): Boolean = try {
        val m = Os::class.java.methods.first { it.name == "ioctlInt" }
        if (m.parameterTypes.size == 2) m.invoke(null, fd, 0x40044590)
        else m.invoke(null, fd, 0x40044590,
            m.parameterTypes[2].getConstructor(Int::class.javaPrimitiveType).newInstance(1))
        true
    } catch (e: Exception) {
        lockError = (e.cause ?: e).toString()
        false
    }

    private val pts = sortedMapOf<Int, Pair<Float, Float>>()
    private var downTime = 0L

    @Synchronized override fun touch(action: Int, slot: Int, x: Float, y: Float) {
        if (action != 0 && slot !in pts) return
        if (action == 0 && pts.isEmpty()) downTime = SystemClock.uptimeMillis()
        pts[slot] = x to y
        val index = pts.keys.indexOf(slot)
        val shift = index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        val act = when (action) {
            0 -> if (pts.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN or shift
            1 -> MotionEvent.ACTION_MOVE
            else -> if (pts.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP or shift
        }
        val props = pts.keys.map { k -> MotionEvent.PointerProperties().apply { id = k; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = pts.values.map { v -> MotionEvent.PointerCoords().apply { this.x = v.first; this.y = v.second; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), act, pts.size,
            props.toTypedArray(), coords.toTypedArray(), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        inject(e)
        e.recycle()
        if (action == 2) pts.remove(slot)
    }

    private val injector by lazy {
        val c = try { Class.forName("android.hardware.input.InputManagerGlobal") }
            catch (x: ClassNotFoundException) { Class.forName("android.hardware.input.InputManager") }
        c.getDeclaredMethod("getInstance").invoke(null) to
            c.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }

    private fun inject(e: MotionEvent) {
        try {
            if (injector.second.invoke(injector.first, e, 0) == true) sent++ else refused++
        } catch (x: Exception) {
            refused++
            error = "sentuh: ${x.cause ?: x}"
        }
    }
}
