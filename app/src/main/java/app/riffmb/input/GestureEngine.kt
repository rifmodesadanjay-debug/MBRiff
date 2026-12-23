package app.riffmb

/** Tiap "jari" (joystik, kamera, tombol) punya slot sentuhan sendiri. */
class GestureEngine(private val remote: () -> IInput?) {
    private class Held(val slot: Int, var x: Float, var y: Float)
    private val held = HashMap<String, Held>()

    private fun send(a: Int, h: Held) { try { remote()?.touch(a, h.slot, h.x, h.y) } catch (e: Exception) { } }
    fun isHeld(id: String) = id in held
    fun press(id: String, x: Float, y: Float) {
        if (id in held) return
        val slot = (0 until LookPad.FIRST_SLOT).firstOrNull { s -> held.values.none { it.slot == s } } ?: return
        val h = Held(slot, x, y); held[id] = h; send(0, h)
    }
    fun moveTo(id: String, x: Float, y: Float) { val h = held[id] ?: return; h.x = x; h.y = y; send(1, h) }
    fun release(id: String) { send(2, held.remove(id) ?: return) }
    fun restartAt(id: String, x: Float, y: Float) { release(id); press(id, x, y) }
    fun releaseAll() { held.keys.toList().forEach { release(it) } }
}
