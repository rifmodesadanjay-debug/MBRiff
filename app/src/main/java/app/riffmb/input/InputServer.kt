package app.riffmb

import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Dijalankan dengan app_process di proses shell Shizuku (tanpa UserService, yang crash di sebagian
 * ROM Android 16). Perintah masuk lewat stdin, event keluar lewat stdout.
 */
object InputServer {
    private val out = FileOutputStream(FileDescriptor.out).buffered()

    @Synchronized private fun send(line: String, flush: Boolean = true) {
        try {
            out.write((line + "\n").toByteArray())
            if (flush) out.flush()
        } catch (e: Exception) { exitProcess(0) }   // aplikasi sudah mati
    }

    @JvmStatic fun main(args: Array<String>) {
        @Suppress("DEPRECATION")
        android.os.Looper.prepareMainLooper()
        val input = InputUserService()
        send("R")
        input.start(object : IEvents.Stub() {
            override fun onEvent(type: Int, code: Int, value: Int) {
                send("E $type $code $value", type == 0)
            }
        })
        thread {
            while (true) {
                send("X " + input.status().replace('\n', '|'))
                Thread.sleep(1000)
            }
        }
        try {
            FileInputStream(FileDescriptor.`in`).bufferedReader().forEachLine { line ->
                val p = line.split(' ')
                when (p[0]) {
                    "G" -> input.grab(p[1] == "1")
                    "T" -> input.touch(p[1].toInt(), p[2].toInt(), p[3].toFloat(), p[4].toFloat())
                }
            }
        } catch (e: Exception) {
            System.err.println("server: $e")
        }
        exitProcess(0)   // menutup perangkat input sekaligus melepas mouse
    }
}
