package app.riffmb

import rikka.shizuku.Shizuku

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.input.InputManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max

class MainActivity : Activity() {

    private var tab = 0
    private fun dp(v: Int) = Ui.dp(this, v)

    private val stateListener: () -> Unit = { render() }
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) { render() }
        override fun onInputDeviceRemoved(id: Int) { render() }
        override fun onInputDeviceChanged(id: Int) { render() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.loadSens(this)
        render()
    }

    override fun onResume() {
        super.onResume()
        RiffState.listeners.add(stateListener)
        (getSystemService(Context.INPUT_SERVICE) as InputManager).registerInputDeviceListener(deviceListener, null)
        render()
    }

    override fun onPause() {
        super.onPause()
        RiffState.listeners.remove(stateListener)
        (getSystemService(Context.INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(deviceListener)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        render()
    }

    // ---------------- Perangkat ----------------

    private fun scanDevices(): Pair<Boolean, Boolean> {
        var mouse = false
        var kb = false
        for (id in InputDevice.getDeviceIds()) {
            val d = InputDevice.getDevice(id) ?: continue
            if (d.isVirtual) continue
            val s = d.sources
            if ((s and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) mouse = true
            if ((s and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
                d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) kb = true
        }
        return Pair(mouse, kb)
    }

    // ---------------- Kerangka ----------------

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setOnApplyWindowInsetsListener { v, ins ->
                @Suppress("DEPRECATION")
                v.setPadding(ins.systemWindowInsetLeft, ins.systemWindowInsetTop, ins.systemWindowInsetRight, ins.systemWindowInsetBottom)
                ins
            }
        }
        root.addView(header())

        val content = FrameLayout(this)
        val page = if (tab == 0) gamesPage() else settingsPage()
        content.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(page) })
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bottomNav())
        setContentView(root)
        root.requestApplyInsets()
    }

    private fun header(): View {
        val wide = resources.configuration.screenWidthDp >= 600
        val box = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(6))
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.START
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brand.addView(LogoView(this), LinearLayout.LayoutParams(dp(46), dp(46)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        names.addView(Ui.text(this, "RiffMB", 26f, Ui.TEXT, true).apply { letterSpacing = -0.03f })
        names.addView(Ui.text(this, "Keyboard dan mouse untuk game", 12f, Ui.MUTED))
        brand.addView(names)
        box.addView(brand, if (wide) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        else LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val (mouse, kb) = scanDevices()
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chips.addView(chip("Mouse", mouse))
        chips.addView(chip("Keyboard", kb))
        val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (!wide) clp.topMargin = dp(12)
        box.addView(chips, clp)
        return box
    }

    private fun chip(name: String, ok: Boolean): View {
        val t = Ui.text(this, (if (ok) "● " else "○ ") + name + (if (ok) " tersambung" else " belum"), 12f,
            if (ok) Ui.AMBER else Ui.MUTED, true).apply {
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = Ui.rect(Ui.SURFACE, dp(16).toFloat())
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.rightMargin = dp(8)
        t.layoutParams = lp
        return t
    }

    private fun bottomNav(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun tabBtn(label: String, idx: Int) {
            val sel = tab == idx
            val t = Ui.text(this, label, 15f, if (sel) Ui.BG else Ui.MUTED, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(18))
                setBackgroundColor(if (sel) Ui.PINK else Ui.SURFACE)
                setOnClickListener { tab = idx; render() }
            }
            row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        tabBtn("Game", 0)
        tabBtn("Pengaturan", 1)
        return row
    }

    // ---------------- Halaman Game ----------------

    private fun gamesPage(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(24)) }

        missing()?.let { msg ->
            val band = Ui.text(this, msg + "\nKetuk di sini.", 15f, Ui.BG, true).apply {
                setPadding(dp(20), dp(18), dp(20), dp(18))
                background = Ui.rect(Ui.PINK, dp(20).toFloat())
                setOnClickListener { fix() }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(14)
            col.addView(band, lp)
        }

        if (RiffState.connected) col.addView(statusCard())

        val add = Ui.pill(this, "+  Tambah game", Ui.SURFACE, Ui.TEXT).apply { setOnClickListener { pickGame() } }
        col.addView(add, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val games = Store.games(this)
        if (games.isEmpty()) {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(36)
            col.addView(Ui.text(this, "Belum ada game.\nKetuk Tambah game, pilih game yang mau dimainkan dengan keyboard dan mouse.", 14f, Ui.MUTED), lp)
            return col
        }

        val cols = max(2, (resources.configuration.screenWidthDp - 40) / 190)
        var i = 0
        while (i < games.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until cols) {
                val pkg = games.getOrNull(i + k)
                val cell: View = if (pkg != null) gameCard(pkg) else View(this)
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.setMargins(dp(5), dp(5), dp(5), dp(5))
                row.addView(cell, lp)
            }
            val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            rlp.topMargin = if (i == 0) dp(14) else 0
            col.addView(row, rlp)
            i += cols
        }
        col.addView(Ui.text(this, "Tahan kartu game untuk menghapus dari daftar.", 12f, Ui.MUTED).apply { setPadding(dp(5), dp(12), 0, 0) })
        return col
    }

    private fun statusCard(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = Ui.rect(Ui.SURFACE, dp(16).toFloat())
        }
        fun line(k: String, v: String, ok: Boolean) {
            box.addView(Ui.text(this, "$k: $v", 13f, if (ok) Ui.AMBER else Ui.MUTED))
        }
        line("Layanan", "aktif", true)
        val g = RiffState.game
        line("Game", if (g != null) appLabel(g) else "belum", g != null)
        line("Mapping", if (RiffState.active) "jalan" else "jeda", RiffState.active)
        line("Ikon melayang", if (RiffState.bubble) "tampil" else "tidak tampil", RiffState.bubble)
        RiffState.lastError?.let { box.addView(Ui.text(this, "Pesan: $it", 12f, Ui.PINK)) }
        val test = Ui.pill(this, "Matikan RiffMB", Ui.BG, Ui.TEXT, 13f).apply {
            setOnClickListener { stopService(Intent(this@MainActivity, RiffService::class.java)) }
        }
        val tlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        tlp.topMargin = dp(10)
        box.addView(test, tlp)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(14)
        box.layoutParams = lp
        return box
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) { pkg }

    private fun gameCard(pkg: String): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.corners(Ui.SURFACE, dp(24).toFloat(), dp(6).toFloat(), dp(24).toFloat(), dp(6).toFloat())
            setOnClickListener { launch(pkg) }
            setOnLongClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Hapus ${appLabel(pkg)}?")
                    .setMessage("Game dihapus dari daftar RiffMB beserta tata letaknya. Game-nya tidak dihapus dari HP.")
                    .setPositiveButton("Hapus") { _, _ -> Store.removeGame(this@MainActivity, pkg); render() }
                    .setNegativeButton("Batal", null)
                    .show()
                true
            }
        }
        val icon = ImageView(this).apply {
            try { setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (e: PackageManager.NameNotFoundException) { }
        }
        val ilp = LinearLayout.LayoutParams(dp(64), dp(64))
        ilp.topMargin = dp(18)
        card.addView(icon, ilp)
        val nm = Ui.text(this, appLabel(pkg), 15f, Ui.TEXT, true).apply {
            gravity = Gravity.CENTER; maxLines = 2; setPadding(dp(10), dp(10), dp(10), dp(14))
        }
        card.addView(nm)
        val go = Ui.text(this, "Mulai game", 14f, Ui.BG, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(12))
            background = Ui.corners(Ui.PINK, 0f, 0f, dp(24).toFloat(), dp(6).toFloat())
        }
        card.addView(go, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun pickGame() {
        val pm = packageManager
        val added = Store.games(this)
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(q, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName && it.first !in added }
            .sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) { Toast.makeText(this, "Tidak ada aplikasi yang bisa ditambah", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this)
            .setTitle("Pilih game")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i ->
                Store.addGame(this, apps[i].first)
                render()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun launch(pkg: String) {
        if (missing() != null) { fix(); return }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) { Toast.makeText(this, "Game tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startForegroundService(Intent(this, RiffService::class.java).putExtra("pkg", pkg))
        startActivity(i)
    }

    private fun shizukuRunning() = try { Shizuku.pingBinder() } catch (e: Exception) { false }

    private fun missing(): String? = when {
        !shizukuRunning() -> "Shizuku belum jalan. Buka Shizuku, mulai lewat Debugging nirkabel."
        Shizuku.checkSelfPermission() != 0 -> "Izinkan RiffMB di Shizuku."
        !Settings.canDrawOverlays(this) -> "Izinkan tampil di atas aplikasi lain."
        else -> null
    }

    private fun fix() {
        when {
            !shizukuRunning() -> {
                val i = packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                if (i != null) startActivity(i)
                else Toast.makeText(this, "Pasang Shizuku dari Play Store dulu", Toast.LENGTH_LONG).show()
            }
            Shizuku.checkSelfPermission() != 0 -> Shizuku.requestPermission(1)
            !Settings.canDrawOverlays(this) -> startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")))
        }
    }

    // ---------------- Halaman Pengaturan ----------------

    private fun settingsPage(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(24)) }

        col.addView(Ui.text(this, "Sensitivitas mouse", 16f, Ui.TEXT, true))
        val val_ = Ui.text(this, "%.1fx".format(RiffState.sens), 15f, Ui.AMBER, true)
        val bar = SeekBar(this).apply {
            max = 27
            progress = ((RiffState.sens - 0.3f) * 10f).toInt().coerceIn(0, 27)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = 0.3f + p / 10f
                    RiffState.sens = v
                    val_.text = "%.1fx".format(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { Store.saveSens(this@MainActivity, RiffState.sens) }
            })
        }
        val sRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sRow.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        sRow.addView(val_)
        col.addView(sRow)

        col.addView(section("Pintasan saat main"))
        col.addView(Ui.text(this, "F1  mulai / jeda mapping\nF2  buka menu RiffMB\nIkon R melayang: ketuk untuk menu, seret untuk pindah.", 14f, Ui.MUTED).apply { setLineSpacing(0f, 1.25f) })

        col.addView(section("Tata letak"))
        col.addView(Ui.pill(this, "Reset semua tata letak game", Ui.SURFACE, Ui.PINK).apply {
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Reset semua tata letak?")
                    .setMessage("Semua tombol yang sudah kamu atur kembali ke bawaan.")
                    .setPositiveButton("Reset") { _, _ -> Store.resetAllProfiles(this@MainActivity); Toast.makeText(this@MainActivity, "Sudah direset", Toast.LENGTH_SHORT).show() }
                    .setNegativeButton("Batal", null)
                    .show()
            }
        })

        col.addView(Ui.text(this, "Aktivasi lewat Shizuku.\nRiffMB v${packageManager.getPackageInfo(packageName, 0).versionName}", 12f, Ui.MUTED).apply { setPadding(0, dp(28), 0, 0); setLineSpacing(0f, 1.3f) })
        return col
    }

    private fun section(s: String): View =
        Ui.text(this, s, 16f, Ui.TEXT, true).apply { setPadding(0, dp(26), 0, dp(10)) }
}
