package app.riffmb

import android.view.KeyEvent
import android.view.MotionEvent
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ElType {
    const val TAP = "tap"    // tombol keyboard / klik mouse -> tekan titik di layar
    const val JOY = "joy"    // 4 tombol arah -> joystik virtual
    const val LOOK = "look"  // gerak mouse -> geser kamera
}

/** Koordinat x,y relatif (0..1). r = pecahan sisi layar terpendek. */
class Element(
    val type: String,
    var x: Float,
    var y: Float,
    var r: Float,
    var key: Int = 0,
    var mouse: Int = 0,
    val keys: IntArray = IntArray(4),   // atas, kiri, bawah, kanan
    var mode: Int = 0,   // 0 tahan, 1 ketuk, 2 ketuk + kursor, 3 mengetik, 4 toggle, 5 turbo
    val id: String = UUID.randomUUID().toString().substring(0, 8),
) {
    var sx = RiffState.sens
    var sy = RiffState.sensY
    var ac = RiffState.accel
    var walk = 45f   // jalan pelan, % jarak joystik

    fun label(): String = when (type) {
        ElType.JOY -> if (keys.all { it != 0 }) keys.joinToString("") { keyName(it).take(1) } else "Joystik"
        ElType.LOOK -> "Kamera"
        else -> if (key != 0) keyName(key) else if (mouse != 0) mouseName(mouse) else "?"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type)
        .put("x", x.toDouble()).put("y", y.toDouble()).put("r", r.toDouble())
        .put("sx", sx.toDouble()).put("sy", sy.toDouble()).put("ac", ac.toDouble())
        .put("walk", walk.toDouble()).put("mode", mode).put("key", key).put("mouse", mouse)
        .put("keys", JSONArray(keys.toList()))

    companion object {
        fun fromJson(o: JSONObject): Element {
            val arr = o.optJSONArray("keys")
            val el = Element(
                type = o.getString("type"),
                x = o.getDouble("x").toFloat().coerceIn(0f, 1f),
                y = o.getDouble("y").toFloat().coerceIn(0f, 1f),
                r = o.getDouble("r").toFloat().coerceIn(0.02f, 0.4f),
                key = o.optInt("key", 0),
                mode = o.optInt("mode", 0).coerceIn(0, modeNames.size - 1),
                mouse = o.optInt("mouse", 0),
                keys = IntArray(4) { arr?.optInt(it, 0) ?: 0 },
                id = o.optString("id", UUID.randomUUID().toString().substring(0, 8)),
            )
            el.sx = o.optDouble("sx", el.sx.toDouble()).toFloat()
            el.sy = o.optDouble("sy", el.sy.toDouble()).toFloat()
            el.ac = o.optDouble("ac", el.ac.toDouble()).toFloat()
            el.walk = o.optDouble("walk", 45.0).toFloat().coerceIn(10f, 100f)
            return el
        }
    }
}

class Profile(val elements: MutableList<Element>) {

    fun toJson(): String {
        val a = JSONArray()
        elements.forEach { a.put(it.toJson()) }
        return JSONObject().put("v", 1).put("elements", a).toString()
    }

    /** Satu tombol keyboard hanya boleh dipakai satu elemen. */
    fun clearKey(code: Int, except: Element?) {
        for (e in elements) {
            if (e === except) continue
            if (e.key == code) e.key = 0
            for (i in e.keys.indices) if (e.keys[i] == code) e.keys[i] = 0
        }
    }

    companion object {
        fun fromJson(s: String): Profile {
            val a = JSONObject(s).getJSONArray("elements")
            val list = mutableListOf<Element>()
            for (i in 0 until a.length()) {
                val el = Element.fromJson(a.getJSONObject(i))
                if (el.type != ElType.TAP && el.type != ElType.JOY && el.type != ElType.LOOK) continue
                list.add(el)
            }
            return Profile(list)
        }

        fun default() = Profile(
            mutableListOf(
                Element(ElType.JOY, 0.15f, 0.72f, 0.14f,
                    keys = intArrayOf(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D)),
                Element(ElType.LOOK, 0.62f, 0.45f, 0.14f),
                Element(ElType.TAP, 0.9f, 0.72f, 0.045f, mouse = MotionEvent.BUTTON_PRIMARY),
                Element(ElType.TAP, 0.9f, 0.52f, 0.045f, mouse = MotionEvent.BUTTON_SECONDARY),
                Element(ElType.TAP, 0.8f, 0.86f, 0.045f, key = KeyEvent.KEYCODE_SPACE),
                Element(ElType.TAP, 0.72f, 0.86f, 0.045f, key = KeyEvent.KEYCODE_C),
                Element(ElType.TAP, 0.8f, 0.68f, 0.045f, key = KeyEvent.KEYCODE_R),
                Element(ElType.TAP, 0.9f, 0.3f, 0.045f, key = KeyEvent.KEYCODE_E),
                Element(ElType.TAP, 0.82f, 0.3f, 0.045f, key = KeyEvent.KEYCODE_F),
                Element(ElType.TAP, 0.15f, 0.42f, 0.045f, key = KeyEvent.KEYCODE_SHIFT_LEFT),
            )
        )
    }
}

fun keyName(code: Int): String = when (code) {
    0 -> "?"
    KeyEvent.KEYCODE_SPACE -> "Spasi"
    KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> "Shift"
    KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> "Ctrl"
    KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> "Alt"
    KeyEvent.KEYCODE_TAB -> "Tab"
    KeyEvent.KEYCODE_ENTER -> "Enter"
    else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
}

fun mouseName(b: Int): String = when (b) {
    MotionEvent.BUTTON_PRIMARY -> "Klik kiri"
    MotionEvent.BUTTON_SECONDARY -> "Klik kanan"
    MotionEvent.BUTTON_TERTIARY -> "Klik tengah"
    8 -> "Side 1"
    16 -> "Side 2"
    32 -> "Roda atas"
    64 -> "Roda bawah"
    else -> "Mouse"
}

/** Mode elemen sentuh. Urutan = nilai Element.mode. */
val modeNames = arrayOf(
    "Tahan",
    "Ketuk sekali",
    "Buka tas/peta",
    "Mengetik (jeda mapping)",
    "Toggle (tekan = tahan)",
    "Turbo (ketuk beruntun)",
)
