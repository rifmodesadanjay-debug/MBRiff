package app.riffmb

import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

/** Jalankan perintah sebagai shell Shizuku. newProcess privat di API 13, jadi lewat refleksi. */
fun shizukuShell(cmd: String): Process {
    val m = Shizuku::class.java.getDeclaredMethod("newProcess",
        Array<String>::class.java, Array<String>::class.java, String::class.java)
    m.isAccessible = true
    return m.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
}

/** Sisi aplikasi dari InputServer. */
class ShellInput(apk: String) : IInput.Stub() {
    private val proc = shizukuShell(
        "CLASSPATH='$apk' exec app_process /system/bin --nice-name=riffmb_input app.riffmb.InputServer")
    private val writer = proc.outputStream.bufferedWriter()
    @Volatile private var info = "Pembaca input: memulai"
    @Volatile var error = "-"
        private set

    fun listen(cb: IEvents, ready: () -> Unit, dead: () -> Unit) {
        thread {
            try {
                proc.errorStream.bufferedReader().forEachLine { if (it.isNotBlank()) error = it.trim() }
            } catch (e: Exception) { }
        }
        thread {
            try {
                proc.inputStream.bufferedReader().forEachLine { line ->
                    when {
                        line.startsWith("E ") -> {
                            val p = line.split(' ')
                            cb.onEvent(p[1].toInt(), p[2].toInt(), p[3].toInt())
                        }
                        line.startsWith("X ") -> info = line.substring(2).replace('|', '\n')
                        line.startsWith("P ") -> RiffState.rate = maxOf(RiffState.rate, line.substring(2).toInt())
                        line == "R" -> ready()
                    }
                }
            } catch (e: Exception) { error = e.toString() }
            dead()
        }
    }

    @Synchronized private fun send(line: String) {
        try { writer.write(line); writer.newLine(); writer.flush() }
        catch (e: Exception) { error = e.toString() }
    }

    override fun start(cb: IEvents) { }
    override fun grab(on: Boolean) = send("G " + if (on) "1" else "0")
    override fun touch(action: Int, slot: Int, x: Float, y: Float) = send("T $action $slot $x $y")
    override fun look(cfg: FloatArray) = send(("L " + cfg.joinToString(" ")).trim())
    override fun status(): String = info
    override fun destroy() {
        try { writer.close() } catch (e: Exception) { }
        try { proc.destroy() } catch (e: Exception) { }
    }
}
