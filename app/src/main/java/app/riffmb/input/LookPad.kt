package app.riffmb

import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import kotlin.math.hypot

/**
 * Gerakan kamera, dijalankan di proses shell supaya mouse tidak bolak-balik lewat aplikasi.
 * Sentuhan dikirim begitu laporan mouse datang, paling rapat tiap 4 ms (250 Hz).
 * cfg = cx, cy, minX, maxX, minY, maxY, sensX, sensY, akselerasi. Kosong = kamera mati.
 */
class LookPad(private val touch: (action: Int, slot: Int, x: Float, y: Float) -> Unit) {
    private val exec = ScheduledThreadPoolExecutor(1, ThreadFactory { r ->
        Thread({
            try { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY) }
            catch (e: Exception) { }
            r.run()
        }, "riff_look")
    })

    private var cfg = FloatArray(0)
    private var dx = 0f
    private var dy = 0f
    private var x = 0f
    private var y = 0f
    private var down = false
    private var slot = FIRST_SLOT
    private var scheduled = false
    private var idling = false
    private var lastEmit = 0L
    private var moved = false     // laporan mouse yang sedang dibaca berisi gerakan
    private var taken = false     // ... dan gerakannya dipakai di sini

    // Ukur polling rate mouse: laporan gerak per 100 ms, simpan yang tertinggi
    private var winStart = 0L
    private var winCount = 0
    private var peak = 0

    @Synchronized fun configure(new: FloatArray) {
        // Posisi/area berubah atau dimatikan: angkat jari dulu
        if (new.size != 9 || cfg.size != 9 || (0..5).any { new[it] != cfg[it] }) {
            lift()
            dx = 0f; dy = 0f
        }
        cfg = if (new.size == 9) new else FloatArray(0)
    }

    /** true kalau gerakan ini dipakai kamera (tidak perlu diteruskan ke aplikasi). */
    @Synchronized fun move(code: Int, value: Int): Boolean {
        moved = true
        if (cfg.isEmpty()) return false
        if (code == 0) dx += value else dy += value
        taken = true
        return true
    }

    /** Akhir satu laporan mouse. true kalau isinya sudah ditangani di sini. */
    @Synchronized fun sync(): Boolean {
        if (moved) {
            val now = System.nanoTime()
            if (now - winStart >= 100_000_000L) {
                peak = maxOf(peak, winCount * 10)
                winStart = now; winCount = 0
            }
            winCount++
            moved = false
        }
        val used = taken
        taken = false
        schedule()
        return used
    }

    @Synchronized fun takeRate(): Int = peak.also { peak = 0 }

    private fun schedule(wait: Long = (lastEmit + STEP - System.nanoTime()).coerceIn(0L, STEP)) {
        if (scheduled || (dx == 0f && dy == 0f)) return
        scheduled = true
        exec.schedule(Runnable { emit() }, wait, TimeUnit.NANOSECONDS)
    }

    @Synchronized private fun emit() {
        scheduled = false
        if (cfg.isEmpty() || (dx == 0f && dy == 0f)) return
        val cx = cfg[0]; val cy = cfg[1]
        val minX = cfg[2]; val maxX = cfg[3]; val minY = cfg[4]; val maxY = cfg[5]
        val now = System.nanoTime()
        // Akselerasi dihitung per 16,7 ms supaya rasanya tidak berubah dengan laju kirim
        val gap = ((now - lastEmit) / 1_000_000f).coerceIn(4f, 16.7f)
        val g = 1f + cfg[8] * hypot(dx, dy) * (16.7f / gap) / 500f
        // Satu langkah tidak boleh melewati tepi area dihitung dari tengah
        val mx = (dx * cfg[6] * g).coerceIn(minX - cx, maxX - cx)
        val my = (dy * cfg[7] * g).coerceIn(minY - cy, maxY - cy)
        lastEmit = now

        // Gerakan yang dikirim di frame yang sama dengan jari baru sering dibuang game,
        // jadi setelah meletakkan jari, tahan dulu satu frame (gerakan tetap dikumpulkan).
        val outside = x + mx < minX || x + mx > maxX || y + my < minY || y + my > maxY
        if (!down || (outside && (x != cx || y != cy))) {
            if (down) {   // sampai tepi: angkat, pakai jari lain dari tengah
                lift()
                slot = if (slot == FIRST_SLOT) FIRST_SLOT + 1 else FIRST_SLOT
            }
            x = cx; y = cy
            touch(0, slot, x, y)
            down = true
            schedule(SETTLE)
        } else {
            dx = 0f; dy = 0f
            x = (x + mx).coerceIn(minX, maxX)
            y = (y + my).coerceIn(minY, maxY)
            touch(1, slot, x, y)
        }
        if (!idling) { idling = true; exec.schedule(Runnable { idle() }, IDLE, TimeUnit.NANOSECONDS) }
    }

    /** Mouse diam cukup lama: lepas jari. */
    @Synchronized private fun idle() {
        val left = lastEmit + IDLE - System.nanoTime()
        if (down && left > 0) {
            exec.schedule(Runnable { idle() }, left, TimeUnit.NANOSECONDS)
        } else {
            idling = false
            lift()
        }
    }

    private fun lift() {
        if (!down) return
        touch(2, slot, x, y)
        down = false
    }

    companion object {
        const val FIRST_SLOT = 8   // slot 8 dan 9 khusus kamera
        private const val STEP = 4_000_000L
        private const val SETTLE = 17_000_000L
        private const val IDLE = 1_200_000_000L
    }
}
