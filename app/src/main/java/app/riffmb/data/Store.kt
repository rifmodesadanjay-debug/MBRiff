package app.riffmb

import android.content.Context
import android.view.KeyEvent

/** Penyimpanan sederhana: daftar game, profil per game, sensitivitas, kursor, pintasan, posisi ikon. */
object Store {
    private fun p(c: Context) = c.getSharedPreferences("riff", Context.MODE_PRIVATE)

    fun games(c: Context): List<String> =
        (p(c).getString("games", "") ?: "").split(",").filter { it.isNotBlank() }

    fun addGame(c: Context, pkg: String) {
        val l = games(c).toMutableList()
        if (pkg !in l) l.add(pkg)
        p(c).edit().putString("games", l.joinToString(",")).apply()
    }

    fun removeGame(c: Context, pkg: String) {
        val l = games(c).filter { it != pkg }
        p(c).edit().putString("games", l.joinToString(","))
            .remove("profile_$pkg").remove("profile_$pkg#2").remove("profile_$pkg#3").apply()
    }

    fun hasProfile(c: Context, pkg: String) = p(c).contains("profile_$pkg")

    fun deleteSlot(c: Context, key: String) { p(c).edit().remove("profile_$key").apply() }

    fun loadProfile(c: Context, pkg: String): Profile {
        val s = p(c).getString("profile_$pkg", null) ?: return Profile.default()
        return try { Profile.fromJson(s) } catch (e: Exception) { Profile.default() }
    }

    fun saveProfile(c: Context, pkg: String, prof: Profile) {
        p(c).edit().putString("profile_$pkg", prof.toJson()).apply()
    }

    fun resetAllProfiles(c: Context) {
        val ed = p(c).edit()
        for (k in p(c).all.keys) if (k.startsWith("profile_")) ed.remove(k)
        ed.apply()
    }

    /** Hapus semua profil (slot 1-3) satu game. */
    fun resetProfile(c: Context, pkg: String) {
        p(c).edit().remove("profile_$pkg").remove("profile_$pkg#2").remove("profile_$pkg#3").apply()
    }

    /** Tata letak profil 1 sebagai teks JSON (untuk disalin / dibagikan). */
    fun exportProfile(c: Context, pkg: String): String = loadProfile(c, pkg).toJson()

    /** Pasang tata letak dari teks JSON ke profil 1. false kalau teksnya bukan tata letak RiffMB. */
    fun importProfile(c: Context, pkg: String, json: String): Boolean = try {
        val prof = Profile.fromJson(json.trim())
        if (prof.elements.isEmpty()) false else { saveProfile(c, pkg, prof); true }
    } catch (e: Exception) { false }

    // ---------------- Pengaturan global ----------------

    fun loadSens(c: Context) {
        val s = p(c)
        RiffState.accel = s.getFloat("accel", 0f)
        RiffState.sens = s.getFloat("sens", 1.0f)
        RiffState.sensY = s.getFloat("sensY", RiffState.sens)
        RiffState.cursorSpeed = s.getFloat("cspeed", 1.5f)
        RiffState.cursorSize = s.getFloat("csize", 1.0f)
        RiffState.virtualCursor = s.getBoolean("vcursor2", false)
        RiffState.cursorShape = s.getInt("cshape", if (s.getBoolean("cvisible", true)) 0 else 3)
        RiffState.cursorColor = s.getInt("ccolor", 0)
        RiffState.toggleKey = 0   // pintasan keyboard dihapus
        RiffState.menuKey = 0   // pintasan keyboard dihapus
        RiffState.cursorKey = 0   // pintasan keyboard dihapus
        RiffState.profileKey = 0   // pintasan keyboard dihapus
    }

    fun saveSens(c: Context, v: Float) {
        RiffState.sens = v
        p(c).edit().putFloat("sens", v).apply()
    }

    fun saveSensY(c: Context, v: Float) {
        RiffState.sensY = v
        p(c).edit().putFloat("sensY", v).apply()
    }

    fun saveAccel(c: Context, v: Float) {
        RiffState.accel = v
        p(c).edit().putFloat("accel", v).apply()
    }

    fun saveCursorSpeed(c: Context, v: Float) {
        RiffState.cursorSpeed = v
        p(c).edit().putFloat("cspeed", v).apply()
    }

    fun saveCursorSize(c: Context, v: Float) {
        RiffState.cursorSize = v
        p(c).edit().putFloat("csize", v).apply()
    }

    fun saveVirtualCursor(c: Context, on: Boolean) {
        RiffState.virtualCursor = on
        p(c).edit().putBoolean("vcursor2", on).apply()
    }

    fun saveMouse(c: Context, key: String, v: Int) {
        p(c).edit().putInt(key, v).apply()
        loadSens(c)
    }

    /** Simpan tiga pintasan dari nilai RiffState saat ini. */
    fun saveKeys(c: Context) {
        p(c).edit().putInt("k_toggle", RiffState.toggleKey)
            .putInt("k_menu", RiffState.menuKey)
            .putInt("k_cursor", RiffState.cursorKey)
            .putInt("k_profile", RiffState.profileKey).apply()
    }

    fun resetKeys(c: Context) {
        RiffState.toggleKey = KeyEvent.KEYCODE_F1
        RiffState.menuKey = KeyEvent.KEYCODE_F2
        RiffState.cursorKey = KeyEvent.KEYCODE_ALT_LEFT
        RiffState.profileKey = KeyEvent.KEYCODE_F3
        saveKeys(c)
    }

    fun logoSize(c: Context) = p(c).getFloat("lsize", 1f)
    fun logoAlpha(c: Context) = p(c).getFloat("lalpha", 0.8f)
    fun saveLogo(c: Context, key: String, v: Float) { p(c).edit().putFloat(key, v).apply() }

    fun labels(c: Context) = p(c).getBoolean("labels", false)
    fun setLabels(c: Context, on: Boolean) { p(c).edit().putBoolean("labels", on).apply() }

    fun askedNotif(c: Context) = p(c).getBoolean("asked_notif", false)
    fun setAskedNotif(c: Context) { p(c).edit().putBoolean("asked_notif", true).apply() }

    fun bubbleX(c: Context, def: Int) = p(c).getInt("bx3", def)
    fun bubbleY(c: Context, def: Int) = p(c).getInt("by3", def)
    fun saveBubble(c: Context, x: Int, y: Int) {
        p(c).edit().putInt("bx3", x).putInt("by3", y).apply()
    }
}
