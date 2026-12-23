package app.riffmb

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/** Aplikasi di depan lewat izin "Akses penggunaan". Tidak bergantung pada Shizuku. */
object Usage {
    private var last = ""
    private var from = 0L

    fun allowed(c: Context): Boolean = try {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val op = AppOpsManager.OPSTR_GET_USAGE_STATS
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(op, Process.myUid(), c.packageName)
            else ops.checkOpNoThrow(op, Process.myUid(), c.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    @Synchronized fun reset() { last = ""; from = 0L }

    /** Kosong = belum diketahui. */
    @Suppress("DEPRECATION")
    @Synchronized fun top(c: Context): String {
        val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val begin = if (from == 0L) now - 3_600_000L else from - 5000L
        val events = usm.queryEvents(begin, now) ?: return last
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) last = e.packageName
        }
        from = now
        return last
    }
}
