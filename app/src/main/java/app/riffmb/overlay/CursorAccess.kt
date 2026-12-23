package app.riffmb

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Hanya untuk meminjam lapisan jendela aksesibilitas, supaya kursor RiffMB tampil di atas
 * notifikasi dan panel kontrol tanpa tembus pandang. Tidak membaca isi layar.
 */
class CursorAccess : AccessibilityService() {
    override fun onServiceConnected() {
        instance = this
        RiffService.instance?.ui?.rehostCursor()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        RiffService.instance?.ui?.rehostCursor()
        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    companion object {
        @Volatile var instance: CursorAccess? = null
    }
}
