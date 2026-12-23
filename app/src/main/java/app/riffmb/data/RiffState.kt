package app.riffmb

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import java.util.concurrent.CopyOnWriteArrayList

/** State bersama antara UI dan service. */
object RiffState {
    @Volatile var connected = false   // layanan RiffMB menyala
    @Volatile var active = false      // mapping sedang jalan
    @Volatile var game: String? = null
    @Volatile var sens = 1.0f    // sumbu X
    @Volatile var sensY = 1.0f
    @Volatile var accel = 0f
    @Volatile var bubble = false      // ikon melayang sedang tampil
    @Volatile var lastError: String? = null

    // v2.0: kursor virtual (mirip kursor Nebula Mouse Pro)
    @Volatile var cursorOn = false          // mode kursor sedang menyala
    @Volatile var virtualCursor = false     // true: kursor RiffMB, false: kursor sistem (di atas notifikasi)
    @Volatile var cursorShape = 0
    @Volatile var cursorColor = 0
    @Volatile var rate = 0   // 0 = penuh
    @Volatile var cursorSpeed = 1.5f
    @Volatile var cursorSize = 1.0f

    // v2.0: pintasan keyboard yang bisa diganti
    @Volatile var toggleKey = KeyEvent.KEYCODE_F1        // mulai / jeda
    @Volatile var menuKey = KeyEvent.KEYCODE_F2          // buka menu
    @Volatile var cursorKey = KeyEvent.KEYCODE_ALT_LEFT  // tahan = kursor
    @Volatile var profileKey = KeyEvent.KEYCODE_F3       // ganti profil 1/2/3

    val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val h = Handler(Looper.getMainLooper())

    fun changed() {
        h.post { for (l in listeners) l() }
    }
}
