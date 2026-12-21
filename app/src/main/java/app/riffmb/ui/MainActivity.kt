package app.riffmb

import rikka.shizuku.Shizuku

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max

class MainActivity : Activity() {

    private var tab = 0
    private val scrolls = IntArray(3)
    private var scroller: ScrollView? = null
    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun dp(v: Int) = Ui.dp(this, v)

    private val stateListener: () -> Unit = { refresh() }
    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) { refresh() }
        override fun onInputDeviceRemoved(id: Int) { refresh() }
        override fun onInputDeviceChanged(id: Int) { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.loadSens(this)
        render()
        if (Build.VERSION.SDK_INT >= 33 && !Store.askedNotif(this) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            Store.setAskedNotif(this)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: Exception) { "" }

    override fun onResume() {
        super.onResume()
        RiffState.listeners.add(stateListener)
        (getSystemService(Context.INPUT_SERVICE) as InputManager).registerInputDeviceListener(deviceListener, null)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        RiffState.listeners.remove(stateListener)
        (getSystemService(Context.INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(deviceListener)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refresh()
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

    /** Gambar ulang sambil menjaga posisi gulir tab yang sedang terbuka. */
    private fun refresh() {
        scroller?.let { scrolls[tab] = it.scrollY }
        render()
    }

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

        val sv = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val page = when (tab) {
            0 -> gamesPage()
            1 -> settingsPage()
            else -> guidePage()
        }
        sv.addView(page)
        scroller = sv
        root.addView(sv, LinearLayout.LayoutParams(MATCH, 0, 1f))
        root.addView(bottomNav())
        setContentView(root)
        root.requestApplyInsets()
        val keep = scrolls[tab]
        if (keep > 0) sv.post { sv.scrollTo(0, keep) }
    }

    private fun header(): View {
        val wide = resources.configuration.screenWidthDp >= 600
        val box = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(12))
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.START
            background = Ui.gradient(Color.parseColor("#2A0C12"), Ui.BG)
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        brand.addView(LogoView(this), LinearLayout.LayoutParams(dp(46), dp(46)))
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        val title = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        title.addView(Ui.text(this, "RiffMB", 26f, Ui.TEXT, true).apply { letterSpacing = -0.03f })
        title.addView(Ui.text(this, "v" + versionName(), 11f, Ui.AMBER, true).apply {
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = Ui.rect(Ui.LINE, dp(10).toFloat())
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
        names.addView(title)
        names.addView(Ui.text(this, "Main game pakai keyboard dan mouse", 12f, Ui.MUTED))
        brand.addView(names)
        box.addView(brand, if (wide) LinearLayout.LayoutParams(0, WRAP, 1f) else LinearLayout.LayoutParams(WRAP, WRAP))

        val (mouse, kb) = scanDevices()
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chips.addView(chip("Mouse", mouse))
        chips.addView(chip("Keyboard", kb))
        val clp = LinearLayout.LayoutParams(WRAP, WRAP)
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
        val lp = LinearLayout.LayoutParams(WRAP, WRAP)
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
                background = if (sel) Ui.accent(0f) else Ui.rect(Ui.SURFACE, 0f)
                setOnClickListener {
                    scroller?.let { scrolls[tab] = it.scrollY }
                    tab = idx
                    render()
                }
            }
            row.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        tabBtn("\u25B6  Game", 0)
        tabBtn("\u2699  Pengaturan", 1)
        tabBtn("?  Panduan", 2)
        return row
    }

    // ---------------- Dialog bergaya RiffMB ----------------

    private fun sheet(content: View): Dialog {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val frame = FrameLayout(this).apply {
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = Ui.rect(Ui.SURFACE, dp(24).toFloat(), Ui.LINE, dp(1))
        }
        frame.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        d.setContentView(frame)
        d.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return d
    }

    private fun showSheet(d: Dialog) {
        d.show()
        val w = resources.displayMetrics.widthPixels
        d.window?.setLayout(minOf((w * 0.92f).toInt(), dp(420)), WRAP)
    }

    private fun confirm(title: String, msg: String, ok: String, action: () -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Ui.text(this, title, 19f, Ui.TEXT, true))
        box.addView(Ui.text(this, msg, 14f, Ui.MUTED).apply { setPadding(0, dp(10), 0, dp(16)) })
        val d = sheet(box)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        row.addView(Ui.pill(this, "Batal", Ui.BG, Ui.TEXT, 14f).apply { setOnClickListener { d.dismiss() } })
        row.addView(Ui.pill(this, ok, Ui.PINK, Ui.BG, 14f).apply { setOnClickListener { d.dismiss(); action() } },
            LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) })
        box.addView(row)
        showSheet(d)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    // ---------------- Halaman Game ----------------

    private fun shizukuRunning() = try { Shizuku.pingBinder() } catch (e: Exception) { false }

    private fun shizukuAllowed(): Boolean {
        if (!shizukuRunning()) return false
        return try { Shizuku.checkSelfPermission() == 0 } catch (e: Exception) { false }
    }

    private fun gamesPage(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(24)) }

        col.addView(setupCard())
        if (RiffState.connected) col.addView(statusCard())

        val add = Ui.pill(this, "+  Tambah game", Ui.SURFACE, Ui.TEXT).apply { setOnClickListener { pickGame() } }
        col.addView(add, LinearLayout.LayoutParams(WRAP, WRAP))

        val games = Store.games(this)
        if (games.isEmpty()) {
            val empty = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            empty.addView(LogoView(this).apply { alpha = 0.55f }, LinearLayout.LayoutParams(dp(84), dp(84)))
            empty.addView(Ui.text(this, "Belum ada game", 17f, Ui.TEXT, true).apply { setPadding(0, dp(14), 0, dp(4)) })
            empty.addView(Ui.text(this, "Ketuk Tambah game, pilih game yang mau dimainkan dengan keyboard dan mouse.", 13f, Ui.MUTED).apply { gravity = Gravity.CENTER })
            col.addView(empty, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(40) })
            return col
        }

        val cols = max(2, (resources.configuration.screenWidthDp - 40) / 190)
        var i = 0
        while (i < games.size) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0 until cols) {
                val pkg = games.getOrNull(i + k)
                val cell: View = if (pkg != null) gameCard(pkg) else View(this)
                val lp = LinearLayout.LayoutParams(0, WRAP, 1f)
                lp.setMargins(dp(5), dp(5), dp(5), dp(5))
                row.addView(cell, lp)
            }
            val rlp = LinearLayout.LayoutParams(MATCH, WRAP)
            rlp.topMargin = if (i == 0) dp(14) else 0
            col.addView(row, rlp)
            i += cols
        }
        col.addView(Ui.text(this, "Tahan kartu game untuk opsi: salin / tempel tata letak, reset, hapus.", 12f, Ui.MUTED).apply { setPadding(dp(5), dp(12), 0, 0) })
        return col
    }

    /** Daftar langkah persiapan. Hilang jadi satu baris "Siap" kalau semuanya beres. */
    private fun setupCard(): View {
        val run = shizukuRunning()
        val allowed = shizukuAllowed()
        val overlay = Settings.canDrawOverlays(this)
        val card = Ui.card(this)
        card.setOnClickListener { fix() }
        if (run && allowed && overlay) {
            card.addView(Ui.text(this, "✓  Siap dipakai. Pilih game lalu ketuk Mulai game.", 14f, Ui.AMBER, true))
            return card
        }
        card.addView(Ui.text(this, "Persiapan", 16f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(6)) })
        fun step(ok: Boolean, label: String, hint: String) {
            card.addView(Ui.text(this, (if (ok) "✓  " else "○  ") + label, 14f, if (ok) Ui.AMBER else Ui.TEXT, true).apply { setPadding(0, dp(5), 0, 0) })
            if (!ok) card.addView(Ui.text(this, hint, 12f, Ui.MUTED).apply { setPadding(dp(22), 0, 0, 0) })
        }
        step(run, "Shizuku berjalan", "Buka Shizuku lalu mulai lewat Debugging nirkabel.")
        step(allowed, "Izin Shizuku untuk RiffMB", "Ketuk kartu ini untuk memberi izin.")
        step(overlay, "Tampil di atas aplikasi lain", "Ketuk kartu ini untuk membuka pengaturan izin.")
        return card
    }

    private fun statusCard(): View {
        val box = Ui.card(this)
        fun line(k: String, v: String, ok: Boolean) {
            box.addView(Ui.text(this, "$k: $v", 13f, if (ok) Ui.AMBER else Ui.MUTED))
        }
        line("Layanan", "aktif", true)
        val g = RiffState.game
        line("Game", if (g != null) appLabel(g) else "belum", g != null)
        line("Mapping", if (RiffState.active) "jalan" else "jeda", RiffState.active)
        line("Kursor", if (RiffState.cursorOn) "nyala" else "mati (tahan ${keyName(RiffState.cursorKey)} untuk menyalakan)", RiffState.cursorOn)
        line("Ikon melayang", if (RiffState.bubble) "tampil" else "tidak tampil", RiffState.bubble)
        RiffState.lastError?.let { box.addView(Ui.text(this, "Pesan: $it", 12f, Ui.PINK)) }
        val off = Ui.pill(this, "Matikan RiffMB", Ui.BG, Ui.TEXT, 13f).apply {
            setOnClickListener { stopService(Intent(this@MainActivity, RiffService::class.java)) }
        }
        val tlp = LinearLayout.LayoutParams(WRAP, WRAP)
        tlp.topMargin = dp(10)
        box.addView(off, tlp)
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
            setOnLongClickListener { gameOptions(pkg); true }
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
            background = Ui.accent(0f).apply { cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, dp(24).toFloat(), dp(24).toFloat(), dp(6).toFloat(), dp(6).toFloat()) }
        }
        card.addView(go, LinearLayout.LayoutParams(MATCH, WRAP))
        return card
    }

    private fun gameOptions(pkg: String) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Ui.text(this, appLabel(pkg), 20f, Ui.TEXT, true))
        val d = sheet(box)
        fun item(label: String, fg: Int, action: () -> Unit) {
            box.addView(Ui.pill(this, label, Ui.BG, fg, 14f).apply { setOnClickListener { d.dismiss(); action() } },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(8) })
        }
        item("Salin tata letak", Ui.TEXT) { copyLayout(pkg) }
        item("Bagikan tata letak", Ui.TEXT) { shareLayout(pkg) }
        item("Tempel tata letak", Ui.TEXT) { pasteLayout(pkg) }
        item("Reset tata letak game ini", Ui.TEXT) {
            confirm("Reset tata letak?", "Semua tombol ${appLabel(pkg)} kembali ke bawaan (semua profil).", "Reset") {
                Store.resetProfile(this@MainActivity, pkg); toast("Sudah direset")
            }
        }
        item("Hapus dari daftar", Ui.PINK) {
            confirm("Hapus ${appLabel(pkg)}?", "Game dihapus dari daftar RiffMB beserta tata letaknya. Game-nya tidak dihapus dari HP.", "Hapus") {
                Store.removeGame(this@MainActivity, pkg); refresh()
            }
        }
        showSheet(d)
    }

    private fun copyLayout(pkg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("RiffMB layout", Store.exportProfile(this, pkg)))
        toast("Tata letak disalin. Tempel di game lain atau kirim ke teman.")
    }

    private fun shareLayout(pkg: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Tata letak RiffMB - " + appLabel(pkg))
            .putExtra(Intent.EXTRA_TEXT, Store.exportProfile(this, pkg))
        try { startActivity(Intent.createChooser(send, "Bagikan tata letak")) }
        catch (e: Exception) { toast("Tidak ada aplikasi untuk berbagi") }
    }

    private fun pasteLayout(pkg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this).toString() else ""
        if (Store.importProfile(this, pkg, text)) toast("Tata letak dipasang ke profil 1")
        else toast("Isi clipboard bukan tata letak RiffMB")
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
        if (apps.isEmpty()) { toast("Tidak ada aplikasi yang bisa ditambah"); return }

        var shown = apps
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Ui.text(this, "Pilih game", 20f, Ui.TEXT, true))
        val search = EditText(this).apply {
            hint = "Cari aplikasi"
            setSingleLine()
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = Ui.rect(Ui.BG, dp(14).toFloat())
        }
        box.addView(search, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10); bottomMargin = dp(8) })
        val list = ListView(this).apply { divider = null }
        val listH = minOf(dp(360), (resources.displayMetrics.heightPixels * 0.5f).toInt())
        box.addView(list, LinearLayout.LayoutParams(MATCH, listH))
        val dialog = sheet(box)

        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, convert: View?, parent: ViewGroup?): View {
                val (pkg, label) = shown[i]
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                }
                val ic = ImageView(this@MainActivity)
                try { ic.setImageDrawable(pm.getApplicationIcon(pkg)) } catch (e: PackageManager.NameNotFoundException) { }
                row.addView(ic, LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(Ui.text(this@MainActivity, label, 15f, Ui.TEXT).apply { setPadding(dp(14), 0, 0, 0); maxLines = 1 })
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, i, _ ->
            Store.addGame(this, shown[i].first)
            dialog.dismiss()
            refresh()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val k = s?.toString().orEmpty().trim().lowercase()
                shown = if (k.isEmpty()) apps else apps.filter { it.second.lowercase().contains(k) }
                adapter.notifyDataSetChanged()
            }
        })
        showSheet(dialog)
    }

    private fun launch(pkg: String) {
        if (missing() != null) { fix(); return }
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) { toast("Game tidak bisa dibuka"); return }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startForegroundService(Intent(this, RiffService::class.java).putExtra("pkg", pkg))
        startActivity(i)
    }

    private fun missing(): String? = when {
        !shizukuRunning() -> "Shizuku belum jalan. Buka Shizuku, mulai lewat Debugging nirkabel."
        !shizukuAllowed() -> "Izinkan RiffMB di Shizuku."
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
            !shizukuAllowed() -> Shizuku.requestPermission(1)
            !Settings.canDrawOverlays(this) -> startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:$packageName")))
        }
    }

    // ---------------- Halaman Pengaturan ----------------

    private fun settingsPage(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(24)) }

        col.addView(section("Mouse"))
        val mouse = Ui.card(this)
        mouse.addView(Ui.slider(this, "Sensitivitas X", 0.1f, 5f, RiffState.sens) { Store.saveSens(this, it) })
        mouse.addView(Ui.slider(this, "Sensitivitas Y", 0.1f, 5f, RiffState.sensY) { Store.saveSensY(this, it) })
        mouse.addView(Ui.slider(this, "Akselerasi", 0f, 20f, RiffState.accel) { Store.saveAccel(this, it) })
        col.addView(mouse)

        col.addView(section("Kursor"))
        val cur = Ui.card(this)
        cur.addView(Ui.switchRow(this, "Kursor RiffMB",
            "Kursor sendiri yang ikut gerakan mouse. Klik kiri = sentuh, roda = geser layar. Matikan untuk memakai kursor sistem.",
            RiffState.virtualCursor) { Store.saveVirtualCursor(this, it) })
        cur.addView(Ui.switchRow(this, "Tampilkan gambar kursor",
            "Matikan kalau game terasa berat. Klik tetap jalan di posisi kursor.",
            RiffState.cursorVisible) { Store.saveCursorVisible(this, it) })
        cur.addView(Ui.slider(this, "Kecepatan kursor", 0.2f, 6f, RiffState.cursorSpeed) { Store.saveCursorSpeed(this, it) })
        cur.addView(Ui.slider(this, "Ukuran kursor", 0.6f, 2.5f, RiffState.cursorSize) { Store.saveCursorSize(this, it) })
        col.addView(cur)

        col.addView(section("Pintasan keyboard"))
        val keys = Ui.card(this)
        keys.addView(keyRow("Mulai / jeda mapping", RiffState.toggleKey) { RiffState.toggleKey = it })
        keys.addView(keyRow("Buka menu RiffMB", RiffState.menuKey) { RiffState.menuKey = it })
        keys.addView(keyRow("Kursor (tahan)", RiffState.cursorKey) { RiffState.cursorKey = it })
        keys.addView(keyRow("Ganti profil 1/2/3", RiffState.profileKey) { RiffState.profileKey = it })
        keys.addView(Ui.pill(this, "Kembalikan pintasan bawaan", Ui.BG, Ui.TEXT, 13f).apply {
            setOnClickListener { Store.resetKeys(this@MainActivity); refresh() }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(8) })
        col.addView(keys)

        col.addView(section("Tata letak"))
        col.addView(Ui.pill(this, "Reset semua tata letak game", Ui.SURFACE, Ui.PINK).apply {
            setOnClickListener {
                confirm("Reset semua tata letak?", "Semua tombol yang sudah kamu atur kembali ke bawaan.", "Reset") {
                    Store.resetAllProfiles(this@MainActivity); toast("Sudah direset")
                }
            }
        }, LinearLayout.LayoutParams(WRAP, WRAP))

        col.addView(Ui.text(this, "Aktivasi lewat Shizuku.\nRiffMB v${versionName()}", 12f, Ui.MUTED).apply { setPadding(0, dp(28), 0, 0); setLineSpacing(0f, 1.3f) })
        return col
    }

    /** Baris pintasan: judul, tombol kecil berisi nama tombol, ketuk untuk mengganti. */
    private fun keyRow(title: String, code: Int, set: (Int) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(Ui.text(this, title, 15f, Ui.TEXT, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        row.addView(Ui.pill(this, keyName(code), Ui.BG, Ui.AMBER, 13f).apply {
            setOnClickListener {
                captureKey(title) { k ->
                    val taken = listOf(RiffState.toggleKey, RiffState.menuKey, RiffState.cursorKey, RiffState.profileKey)
                    if (k != code && k in taken) toast("Tombol itu sudah dipakai pintasan lain")
                    else { set(k); Store.saveKeys(this@MainActivity); refresh() }
                }
            }
        })
        return row
    }

    private fun captureKey(title: String, onKey: (Int) -> Unit) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Ui.text(this, title, 19f, Ui.TEXT, true))
        box.addView(Ui.text(this, "Tekan tombol di keyboard fisik...\nEsc untuk batal.", 14f, Ui.AMBER).apply { setPadding(0, dp(12), 0, dp(6)) })
        val d = sheet(box)
        d.setOnKeyListener { dlg, code, ev ->
            if (ev.action != KeyEvent.ACTION_DOWN || code == KeyEvent.KEYCODE_BACK) {
                false
            } else {
                dlg.dismiss()
                if (code != KeyEvent.KEYCODE_ESCAPE) onKey(code)
                true
            }
        }
        showSheet(d)
    }

    private fun section(s: String): View =
        Ui.text(this, s, 16f, Ui.TEXT, true).apply { setPadding(0, dp(20), 0, dp(10)) }

    // ---------------- Halaman Panduan ----------------

    private fun guidePage(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(24)) }
        val t = keyName(RiffState.toggleKey)
        val m = keyName(RiffState.menuKey)
        val c = keyName(RiffState.cursorKey)
        val pf = keyName(RiffState.profileKey)

        fun info(title: String, body: String) {
            val card = Ui.card(this)
            card.addView(Ui.text(this, title, 16f, Ui.TEXT, true).apply { setPadding(0, 0, 0, dp(6)) })
            card.addView(Ui.text(this, body, 13f, Ui.MUTED).apply { setLineSpacing(0f, 1.3f) })
            col.addView(card)
        }
        col.addView(section("Mulai cepat"))
        info("5 langkah",
            "1. Pasang Shizuku, jalankan lewat Debugging nirkabel.\n" +
            "2. Buka RiffMB, ketuk kartu Persiapan sampai semua centang.\n" +
            "3. Colok mouse dan keyboard (OTG atau Bluetooth).\n" +
            "4. Tambah game, ketuk Mulai game.\n" +
            "5. Ketuk ikon R melayang atau tekan $m untuk menu dan Edit keymap.")
        info("Pintasan saat main",
            "$t  mulai / jeda mapping\n$m  buka menu RiffMB\n$c (tahan)  nyalakan kursor\n$pf  ganti profil 1/2/3\n" +
            "Ikon R: ketuk untuk menu, seret untuk pindah.\n" +
            "Notifikasi RiffMB punya tombol Matikan.")
        info("Kursor",
            "Tahan $c, kamera berhenti dan kursor RiffMB muncul. Klik kiri menyentuh layar di posisi kursor, " +
            "tahan lalu geser untuk menyeret, roda mouse menggeser daftar. Lepas $c untuk kembali ke kamera. " +
            "Atur kecepatan dan ukuran kursor di Pengaturan.")
        info("Jenis tombol di editor",
            "Joystick: 4 tombol arah (biasanya WASD).\n" +
            "FPS Look: gerak mouse jadi geser kamera.\n" +
            "Sentuh: satu tombol keyboard atau klik mouse jadi ketukan di titik layar.\n" +
            "Mengetik: ketuk kolom chat lalu mapping berhenti supaya kamu bisa mengetik, tekan $t untuk lanjut.")
        info("Mode tombol Sentuh",
            "Tahan: ditekan selama tombol ditahan.\n" +
            "Ketuk sekali: satu ketukan per tekan.\n" +
            "Buka tas/peta: ketuk lalu kursor menyala.\n" +
            "Toggle: tekan sekali = tahan, tekan lagi = lepas (cocok untuk lari otomatis).\n" +
            "Turbo: mengetuk berulang selama ditahan (tembak cepat).\n" +
            "Roda mouse atas/bawah juga bisa dipasang ke tombol Sentuh.")
        info("Kalau ada masalah",
            "Game berat saat kursor tampil: matikan Tampilkan gambar kursor di Pengaturan.\n" +
            "Mapping tidak jalan: pastikan kartu Persiapan semua centang dan Shizuku masih aktif (cek lagi setelah HP restart).\n" +
            "Kamera terlalu cepat atau lambat: ubah Sensitivitas X dan Y.\n" +
            "Tombol salah tempat: buka Edit keymap, seret tombol ke posisi yang benar.")
        return col
    }
}
