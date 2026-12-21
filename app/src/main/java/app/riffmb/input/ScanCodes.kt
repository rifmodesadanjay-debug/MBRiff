package app.riffmb

import android.view.KeyEvent

/** Scancode Linux -> keycode Android. */
object ScanCodes {
    val map: Map<Int, Int> = HashMap<Int, Int>().apply {
        fun row(start: Int, chars: String) = chars.forEachIndexed { i, c -> put(start + i, KeyEvent.keyCodeFromString("KEYCODE_$c")) }
        row(2, "1234567890"); row(16, "QWERTYUIOP"); row(30, "ASDFGHJKL"); row(44, "ZXCVBNM")
        listOf(1 to "ESCAPE", 14 to "DEL", 15 to "TAB", 28 to "ENTER", 29 to "CTRL_LEFT", 41 to "GRAVE",
            42 to "SHIFT_LEFT", 54 to "SHIFT_RIGHT", 56 to "ALT_LEFT", 57 to "SPACE", 58 to "CAPS_LOCK",
            97 to "CTRL_RIGHT", 100 to "ALT_RIGHT", 103 to "DPAD_UP", 105 to "DPAD_LEFT", 106 to "DPAD_RIGHT",
            108 to "DPAD_DOWN").forEach { put(it.first, KeyEvent.keyCodeFromString("KEYCODE_" + it.second)) }
        for (i in 1..10) put(58 + i, KeyEvent.KEYCODE_F1 + i - 1)
    }
}
