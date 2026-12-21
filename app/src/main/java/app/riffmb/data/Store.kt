package app.riffmb

import android.content.Context

/** Penyimpanan sederhana: daftar game, profil per game, sensitivitas, posisi ikon. */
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
        p(c).edit().putString("games", l.joinToString(",")).remove("profile_$pkg").apply()
    }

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

    fun loadSens(c: Context) {
        RiffState.accel = p(c).getFloat("accel", 0f)
        RiffState.sens = p(c).getFloat("sens", 1.0f)
        RiffState.sensY = p(c).getFloat("sensY", RiffState.sens)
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

    fun bubbleX(c: Context, def: Int) = p(c).getInt("bx", def)
    fun bubbleY(c: Context, def: Int) = p(c).getInt("by", def)
    fun saveBubble(c: Context, x: Int, y: Int) {
        p(c).edit().putInt("bx", x).putInt("by", y).apply()
    }
}
