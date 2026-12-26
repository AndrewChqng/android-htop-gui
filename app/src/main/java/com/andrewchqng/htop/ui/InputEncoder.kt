package com.andrewchqng.htop.ui

import android.view.KeyCharacterMap
import android.view.KeyEvent

object InputEncoder {

    const val MOUSE_LEFT = 0
    const val MOUSE_MIDDLE = 1
    const val MOUSE_RIGHT = 2
    const val MOUSE_WHEEL_UP = 64
    const val MOUSE_WHEEL_DOWN = 65

    private val ESC_BYTES = byteArrayOf(0x1B)
    private val ENTER_BYTES = byteArrayOf('\r'.code.toByte())
    private val TAB_BYTES = byteArrayOf('\t'.code.toByte())
    private val SHIFT_TAB_BYTES = "\u001B[Z".toByteArray(Charsets.US_ASCII)
    private val DEL_BYTES = byteArrayOf(0x7F)
    private val CTRL_DEL_BYTES = byteArrayOf(0x08)
    private val ALT_DEL_BYTES = byteArrayOf(0x1B, 0x7F)
    private val CTRL_ALT_DEL_BYTES = byteArrayOf(0x1B, 0x08)
    private val SPACE_BYTES = byteArrayOf(' '.code.toByte())
    private val CTRL_SPACE_BYTES = byteArrayOf(0x00)
    private val ALT_SPACE_BYTES = byteArrayOf(0x1B, ' '.code.toByte())
    private val CTRL_ALT_SPACE_BYTES = byteArrayOf(0x1B, 0x00)
    private val BRACKETED_PASTE_START = "\u001B[200~".toByteArray(Charsets.US_ASCII)
    private val BRACKETED_PASTE_END = "\u001B[201~".toByteArray(Charsets.US_ASCII)

    private val CSI_UP = "\u001B[A".toByteArray(Charsets.US_ASCII)
    private val CSI_DOWN = "\u001B[B".toByteArray(Charsets.US_ASCII)
    private val CSI_RIGHT = "\u001B[C".toByteArray(Charsets.US_ASCII)
    private val CSI_LEFT = "\u001B[D".toByteArray(Charsets.US_ASCII)
    private val CSI_HOME = "\u001B[H".toByteArray(Charsets.US_ASCII)
    private val CSI_END = "\u001B[F".toByteArray(Charsets.US_ASCII)

    private val SS3_UP = "\u001BOA".toByteArray(Charsets.US_ASCII)
    private val SS3_DOWN = "\u001BOB".toByteArray(Charsets.US_ASCII)
    private val SS3_RIGHT = "\u001BOC".toByteArray(Charsets.US_ASCII)
    private val SS3_LEFT = "\u001BOD".toByteArray(Charsets.US_ASCII)
    private val SS3_HOME = "\u001BOH".toByteArray(Charsets.US_ASCII)
    private val SS3_END = "\u001BOF".toByteArray(Charsets.US_ASCII)

    private val PGUP_BYTES = "\u001B[5~".toByteArray(Charsets.US_ASCII)
    private val PGDN_BYTES = "\u001B[6~".toByteArray(Charsets.US_ASCII)

    private val F_KEY_BYTES = arrayOf(
        "\u001BOP".toByteArray(Charsets.US_ASCII),
        "\u001BOQ".toByteArray(Charsets.US_ASCII),
        "\u001BOR".toByteArray(Charsets.US_ASCII),
        "\u001BOS".toByteArray(Charsets.US_ASCII),
        "\u001B[15~".toByteArray(Charsets.US_ASCII),
        "\u001B[17~".toByteArray(Charsets.US_ASCII),
        "\u001B[18~".toByteArray(Charsets.US_ASCII),
        "\u001B[19~".toByteArray(Charsets.US_ASCII),
        "\u001B[20~".toByteArray(Charsets.US_ASCII),
        "\u001B[21~".toByteArray(Charsets.US_ASCII),
        "\u001B[23~".toByteArray(Charsets.US_ASCII),
        "\u001B[24~".toByteArray(Charsets.US_ASCII),
    )

    fun encodePaste(text: CharSequence, bracketedPasteMode: Boolean): ByteArray {
        if (text.isEmpty()) {
            return ByteArray(0)
        }
        val payload = text.toString().toByteArray(Charsets.UTF_8)
        if (!bracketedPasteMode) {
            return payload
        }
        val out = ByteArray(BRACKETED_PASTE_START.size + payload.size + BRACKETED_PASTE_END.size)
        BRACKETED_PASTE_START.copyInto(out, 0)
        payload.copyInto(out, BRACKETED_PASTE_START.size)
        BRACKETED_PASTE_END.copyInto(out, BRACKETED_PASTE_START.size + payload.size)
        return out
    }

    fun encodeRepeatedArrow(keyCode: Int, count: Int, appCursorKeys: Boolean): ByteArray? {
        if (count <= 0) {
            return null
        }
        val seq = unmodifiedArrowBytes(keyCode, appCursorKeys) ?: return null
        if (count == 1) {
            return seq
        }
        val out = ByteArray(seq.size * count)
        var offset = 0
        repeat(count) {
            seq.copyInto(out, offset)
            offset += seq.size
        }
        return out
    }

    private fun unmodifiedArrowBytes(keyCode: Int, appCursorKeys: Boolean): ByteArray? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> if (appCursorKeys) SS3_UP else CSI_UP
        KeyEvent.KEYCODE_DPAD_DOWN -> if (appCursorKeys) SS3_DOWN else CSI_DOWN
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (appCursorKeys) SS3_RIGHT else CSI_RIGHT
        KeyEvent.KEYCODE_DPAD_LEFT -> if (appCursorKeys) SS3_LEFT else CSI_LEFT
        KeyEvent.KEYCODE_MOVE_HOME -> if (appCursorKeys) SS3_HOME else CSI_HOME
        KeyEvent.KEYCODE_MOVE_END -> if (appCursorKeys) SS3_END else CSI_END
        else -> null
    }

    fun encodeMouse(
        button: Int,
        col: Int,
        row: Int,
        pressed: Boolean,
        sgrMode: Boolean,
        mouseTrackingMode: Int,
        modifiers: Int = 0,
    ): ByteArray? {
        if (mouseTrackingMode == 0) {
            return null
        }
        val c = col.coerceAtLeast(1)
        val r = row.coerceAtLeast(1)
        val cb = (button and 0xFF) or modifiers

        if (sgrMode) {
            val suffix = if (pressed || button >= 64) 'M' else 'm'
            return "\u001B[<$cb;$c;$r$suffix".toByteArray(Charsets.US_ASCII)
        }

        if (c > 223 || r > 223) {
            return null
        }
        val x10Cb = if (!pressed && button < 64) (3 or modifiers) else cb
        return byteArrayOf(
            0x1B,
            '['.code.toByte(),
            'M'.code.toByte(),
            (32 + x10Cb).toByte(),
            (32 + c).toByte(),
            (32 + r).toByte(),
        )
    }

    fun encodeText(text: CharSequence, ctrl: Boolean, alt: Boolean): ByteArray {
        if (text.isEmpty()) {
            return ByteArray(0)
        }
        if (ctrl && text.length == 1) {
            val ctrlByte = mapCharToControlByte(text[0].code)
            if (ctrlByte != null) {
                return if (alt) byteArrayOf(0x1B, ctrlByte.toByte()) else byteArrayOf(ctrlByte.toByte())
            }
        }
        val utf8 = text.toString().toByteArray(Charsets.UTF_8)
        return if (alt) byteArrayOf(0x1B) + utf8 else utf8
    }

    fun encodeKeyEvent(
        keyCode: Int,
        unicodeChar: Int,
        ctrl: Boolean,
        alt: Boolean,
        shift: Boolean,
        appCursorKeys: Boolean,
        appKeypad: Boolean = false,
    ): ByteArray? {
        val mod = 1 +
            (if (shift) 1 else 0) +
            (if (alt) 2 else 0) +
            (if (ctrl) 4 else 0)

        if (mod == 1) {
            unmodifiedArrowBytes(keyCode, appCursorKeys)?.let { return it }
            when (keyCode) {
                KeyEvent.KEYCODE_ESCAPE -> return ESC_BYTES
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_BUTTON_A -> return ENTER_BYTES
                KeyEvent.KEYCODE_TAB -> return TAB_BYTES
                KeyEvent.KEYCODE_DEL -> return DEL_BYTES
                KeyEvent.KEYCODE_SPACE -> return SPACE_BYTES
                KeyEvent.KEYCODE_PAGE_UP,
                KeyEvent.KEYCODE_CHANNEL_UP,
                KeyEvent.KEYCODE_MEDIA_REWIND -> return PGUP_BYTES
                KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_CHANNEL_DOWN,
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> return PGDN_BYTES
                in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 ->
                    return F_KEY_BYTES[keyCode - KeyEvent.KEYCODE_F1]
            }
        }

        if (appKeypad && mod == 1) {
            val keypadFinal = when (keyCode) {
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
                    ('p'.code + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)).toChar()
                KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> 'j'
                KeyEvent.KEYCODE_NUMPAD_ADD -> 'k'
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> 'm'
                KeyEvent.KEYCODE_NUMPAD_DOT -> 'n'
                KeyEvent.KEYCODE_NUMPAD_DIVIDE -> 'o'
                KeyEvent.KEYCODE_NUMPAD_ENTER -> 'M'
                else -> null
            }
            if (keypadFinal != null) {
                return "\u001BO$keypadFinal".toByteArray(Charsets.US_ASCII)
            }
        }

        val special = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> encodeCursorKey('A', mod, appCursorKeys)
            KeyEvent.KEYCODE_DPAD_DOWN -> encodeCursorKey('B', mod, appCursorKeys)
            KeyEvent.KEYCODE_DPAD_RIGHT -> encodeCursorKey('C', mod, appCursorKeys)
            KeyEvent.KEYCODE_DPAD_LEFT -> encodeCursorKey('D', mod, appCursorKeys)
            KeyEvent.KEYCODE_MOVE_HOME -> encodeCursorKey('H', mod, appCursorKeys)
            KeyEvent.KEYCODE_MOVE_END -> encodeCursorKey('F', mod, appCursorKeys)

            KeyEvent.KEYCODE_INSERT -> encodeTildeKey(2, mod)
            KeyEvent.KEYCODE_FORWARD_DEL -> encodeTildeKey(3, mod)
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_MEDIA_REWIND -> encodeTildeKey(5, mod)
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> encodeTildeKey(6, mod)

            KeyEvent.KEYCODE_F1 -> encodeSs3OrCsiKey('P', mod)
            KeyEvent.KEYCODE_F2 -> encodeSs3OrCsiKey('Q', mod)
            KeyEvent.KEYCODE_F3 -> encodeSs3OrCsiKey('R', mod)
            KeyEvent.KEYCODE_F4 -> encodeSs3OrCsiKey('S', mod)
            KeyEvent.KEYCODE_F5 -> encodeTildeKey(15, mod)
            KeyEvent.KEYCODE_F6 -> encodeTildeKey(17, mod)
            KeyEvent.KEYCODE_F7 -> encodeTildeKey(18, mod)
            KeyEvent.KEYCODE_F8 -> encodeTildeKey(19, mod)
            KeyEvent.KEYCODE_F9 -> encodeTildeKey(20, mod)
            KeyEvent.KEYCODE_F10 -> encodeTildeKey(21, mod)
            KeyEvent.KEYCODE_F11 -> encodeTildeKey(23, mod)
            KeyEvent.KEYCODE_F12 -> encodeTildeKey(24, mod)

            KeyEvent.KEYCODE_ESCAPE -> "\u001B"
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_A ->
                if (alt) "\u001B\r" else "\r"
            KeyEvent.KEYCODE_TAB -> when {
                shift -> return SHIFT_TAB_BYTES
                alt -> "\u001B\t"
                else -> "\t"
            }
            KeyEvent.KEYCODE_DEL -> return when {
                ctrl && alt -> CTRL_ALT_DEL_BYTES
                ctrl -> CTRL_DEL_BYTES
                alt -> ALT_DEL_BYTES
                else -> DEL_BYTES
            }
            KeyEvent.KEYCODE_SPACE -> when {
                ctrl -> return if (alt) CTRL_ALT_SPACE_BYTES else CTRL_SPACE_BYTES
                alt -> return ALT_SPACE_BYTES
                else -> return SPACE_BYTES
            }
            else -> null
        }

        if (special != null) {
            return special.toByteArray(Charsets.US_ASCII)
        }

        if (ctrl) {
            val resolvedCode = if (unicodeChar > 0) unicodeChar else fallbackKeyCodeChar(keyCode)
            val ctrlByte = resolvedCode?.let { mapCharToControlByte(it) }
            if (ctrlByte != null) {
                return if (alt) byteArrayOf(0x1B, ctrlByte.toByte()) else byteArrayOf(ctrlByte.toByte())
            }
        }

        if ((unicodeChar and KeyCharacterMap.COMBINING_ACCENT) == 0) {
            val cleanChar = unicodeChar and KeyCharacterMap.COMBINING_ACCENT_MASK
            if (cleanChar > 0) {
                val str = String(Character.toChars(cleanChar))
                val utf8 = str.toByteArray(Charsets.UTF_8)
                return if (alt) byteArrayOf(0x1B) + utf8 else utf8
            }
        }

        return null
    }

    private fun encodeCursorKey(finalChar: Char, mod: Int, appCursorKeys: Boolean): String = when {
        mod > 1 -> "\u001B[1;$mod$finalChar"
        appCursorKeys -> "\u001BO$finalChar"
        else -> "\u001B[$finalChar"
    }

    private fun encodeSs3OrCsiKey(finalChar: Char, mod: Int): String =
        if (mod > 1) "\u001B[1;$mod$finalChar" else "\u001BO$finalChar"

    private fun encodeTildeKey(code: Int, mod: Int): String =
        if (mod > 1) "\u001B[$code;$mod~" else "\u001B[$code~"

    private fun mapCharToControlByte(ch: Int): Int? = when {
        ch == ' '.code || ch == '@'.code || ch == '2'.code -> 0x00
        ch in 'a'.code..'z'.code -> ch - 'a'.code + 1
        ch in 'A'.code..'Z'.code -> ch - 'A'.code + 1
        ch == '['.code || ch == '3'.code -> 0x1B
        ch == '\\'.code || ch == '4'.code -> 0x1C
        ch == ']'.code || ch == '5'.code -> 0x1D
        ch == '^'.code || ch == '6'.code -> 0x1E
        ch == '_'.code || ch == '-'.code || ch == '/'.code || ch == '7'.code -> 0x1F
        ch == '?'.code || ch == '8'.code -> 0x7F
        else -> null
    }

    private fun fallbackKeyCodeChar(keyCode: Int): Int? = when (keyCode) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 'a'.code + (keyCode - KeyEvent.KEYCODE_A)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0'.code + (keyCode - KeyEvent.KEYCODE_0)
        KeyEvent.KEYCODE_LEFT_BRACKET -> '['.code
        KeyEvent.KEYCODE_BACKSLASH -> '\\'.code
        KeyEvent.KEYCODE_RIGHT_BRACKET -> ']'.code
        KeyEvent.KEYCODE_MINUS -> '-'.code
        KeyEvent.KEYCODE_SLASH -> '/'.code
        KeyEvent.KEYCODE_AT -> '@'.code
        else -> null
    }
}
