package app.riffmb

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/** State bersama antara UI dan service. */
object RiffState {
    @Volatile var connected = false   // layanan aksesibilitas menyala
    @Volatile var active = false      // mapping sedang jalan
    @Volatile var game: String? = null
    @Volatile var sens = 1.0f    // sumbu X
    @Volatile var sensY = 1.0f
    @Volatile var accel = 0f
    @Volatile var bubble = false      // ikon melayang sedang tampil
    @Volatile var lastError: String? = null

    val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val h = Handler(Looper.getMainLooper())

    fun changed() {
        h.post { for (l in listeners) l() }
    }
}
