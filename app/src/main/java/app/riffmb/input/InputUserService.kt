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

    /** Jalankan perintah shell dan pastikan semua pipa + proses ditutup (versi lama membocorkan file descriptor). */
    private fun sh(cmd: String): String {
        var p: Process? = null
        return try {
            p = ProcessBuilder("timeout", "2", "sh", "-c", cmd).redirectErrorStream(true).start()
            p.outputStream.close()
            val out = p.inputStream.bufferedReader().use { it.readText().trim() }
            p.waitFor()
            out
        } catch (e: Exception) {
            ""
        } finally {
            try { p?.destroy() } catch (e: Exception) { }
        }
    }

    private val tasks by lazy {
        val type = Class.forName("android.app.IActivityTaskManager")
        type to Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
    }

    /** Tanya langsung ke sistem; dumpsys hanya cadangan. */
    private fun focused(): String? = try {
        val (type, atm) = tasks
        val name = if (android.os.Build.VERSION.SDK_INT >= 31) "getFocusedRootTaskInfo" else "getFocusedStackInfo"
        val info = type.getMethod(name).invoke(atm)
        (info?.javaClass?.getField("topActivity")?.get(info) as? android.content.ComponentName)?.packageName
    } catch (e: Exception) { null }

    /** Sinyal "layar berubah". Isi pesannya tidak dibaca, cukup jadi pemicu cek ulang. */
    private val taskSignal = object : android.os.Binder() {
        override fun onTransact(code: Int, data: android.os.Parcel, reply: android.os.Parcel?, flags: Int): Boolean {
            if (code > android.os.IBinder.LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            try { cb?.onEvent(100, 0, 0) } catch (e: Exception) { }
            return true
        }
    }
    private var listening = false

    @Synchronized override fun watchTasks(): Boolean {
        if (listening) return true
        listening = try {
            val kind = Class.forName("android.app.ITaskStackListener")
            val proxy = java.lang.reflect.Proxy.newProxyInstance(kind.classLoader, arrayOf(kind)) { self, method, args ->
                when (method.name) {
                    "asBinder" -> taskSignal
                    "hashCode" -> System.identityHashCode(self)
                    "equals" -> self === args?.get(0)
                    "toString" -> "RiffTaskListener"
                    else -> null
                }
            }
            tasks.first.getMethod("registerTaskStackListener", kind).invoke(tasks.second, proxy)
            true
        } catch (e: Exception) { false }
        return listening
    }

    override fun topApp(): String {
        // Jendela yang sedang fokus = yang benar-benar tampil di layar
        val win = sh("dumpsys window | grep -m1 mCurrentFocus")
        Regex(" ([A-Za-z0-9_.]+)/").find(win)?.let { return it.groupValues[1] }
        focused()?.let { return it }
        val line = sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity|ResumedActivity:'")
        return Regex(" ([A-Za-z0-9_.]+)/").find(line)?.groupValues?.get(1) ?: ""
    }

    override fun alive(pkg: String): Boolean = sh("pidof " + pkg.filter { it.isLetterOrDigit() || it in "._" }).isNotEmpty()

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
            val head = if (android.os.Process.is64Bit()) 16 else 8
            val buf = ByteArray(head + 8)
            var grabbed = false
            var mouse = false
            while (true) {
                if (grabbed && !wantGrab) {   // tutup lalu buka lagi untuk melepas mouse
                    Os.close(fd); fd = Os.open(path, OsConstants.O_RDONLY, 0); grabbed = false
                }
                if (!grabbed && wantGrab && mouse) { grabbed = true; grabFd(fd!!) }
                val p = StructPollfd().also { it.fd = fd; it.events = OsConstants.POLLIN.toShort() }
                if (Os.poll(arrayOf(p), 200) <= 0) continue
                if (Os.read(fd, buf, 0, buf.size) != buf.size) break
                val b = ByteBuffer.wrap(buf, head, 8).order(ByteOrder.nativeOrder())
                val type = b.short.toInt()
                val code = b.short.toInt()
                val value = b.int
                if (type == 2 && code <= 1) mouse = true
                if (type <= 2) cb?.onEvent(type, code, value)
            }
        } catch (e: Exception) {
        } finally {
            try { if (fd != null) Os.close(fd) } catch (e: Exception) { }
            synchronized(seen) { seen.remove(path) }
        }
    }

    /** EVIOCGRAB: kursor sistem tidak ikut bergerak. Kalau ditolak ROM, mapping tetap jalan. */
    private fun grabFd(fd: FileDescriptor) {
        try {
            val m = Os::class.java.methods.first { it.name == "ioctlInt" }
            if (m.parameterTypes.size == 2) m.invoke(null, fd, 0x40044590)
            else m.invoke(null, fd, 0x40044590,
                m.parameterTypes[2].getConstructor(Int::class.javaPrimitiveType).newInstance(1))
        } catch (e: Exception) { }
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

    private fun inject(e: MotionEvent) { injector.second.invoke(injector.first, e, 0) }
}
