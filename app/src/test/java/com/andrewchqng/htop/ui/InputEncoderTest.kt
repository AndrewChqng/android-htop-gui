package com.andrewchqng.htop.ui

import android.view.KeyEvent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.charset.StandardCharsets

class InputEncoderTest {

    private fun ascii(bytes: ByteArray?): String? =
        bytes?.let { String(it, StandardCharsets.US_ASCII) }

    @Test
    fun testSgrMouseEncoding() {
        assertEquals(
            "\u001B[<0;12;34M",
            ascii(InputEncoder.encodeMouse(InputEncoder.MOUSE_LEFT, 12, 34, pressed = true, sgrMode = true, mouseTrackingMode = 1000)),
        )
        assertEquals(
            "\u001B[<0;12;34m",
            ascii(InputEncoder.encodeMouse(InputEncoder.MOUSE_LEFT, 12, 34, pressed = false, sgrMode = true, mouseTrackingMode = 1000)),
        )
        assertEquals(
            "\u001B[<64;5;10M",
            ascii(InputEncoder.encodeMouse(InputEncoder.MOUSE_WHEEL_UP, 5, 10, pressed = true, sgrMode = true, mouseTrackingMode = 1000)),
        )
        assertEquals(
            "\u001B[<65;5;10M",
            ascii(InputEncoder.encodeMouse(InputEncoder.MOUSE_WHEEL_DOWN, 5, 10, pressed = false, sgrMode = true, mouseTrackingMode = 1000)),
        )
        assertNull(
            InputEncoder.encodeMouse(InputEncoder.MOUSE_LEFT, 5, 10, pressed = true, sgrMode = true, mouseTrackingMode = 0),
        )
    }

    @Test
    fun testX10MouseFallback() {
        val press = InputEncoder.encodeMouse(
            button = InputEncoder.MOUSE_LEFT,
            col = 10,
            row = 20,
            pressed = true,
            sgrMode = false,
            mouseTrackingMode = 1000,
        )
        assertArrayEquals(
            byteArrayOf(0x1B, '['.code.toByte(), 'M'.code.toByte(), 32, 42, 52),
            press,
        )
        val release = InputEncoder.encodeMouse(
            button = InputEncoder.MOUSE_LEFT,
            col = 10,
            row = 20,
            pressed = false,
            sgrMode = false,
            mouseTrackingMode = 1000,
        )
        assertArrayEquals(
            byteArrayOf(0x1B, '['.code.toByte(), 'M'.code.toByte(), 35, 42, 52),
            release,
        )
    }

    @Test
    fun testFunctionAndArrowKeys() {
        assertEquals(
            "\u001BOP",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_F1, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[15~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_F5, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[21~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_F10, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[A",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DPAD_UP, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001BOA",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DPAD_UP, 0, ctrl = false, alt = false, shift = false, appCursorKeys = true)),
        )
        assertEquals(
            "\u001B[1;5C",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT, 0, ctrl = true, alt = false, shift = false, appCursorKeys = true)),
        )
        assertEquals(
            "\u001B[Z",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_TAB, 0, ctrl = false, alt = false, shift = true, appCursorKeys = false)),
        )
    }

    @Test
    fun testControlAndAltAndTextEncoding() {
        assertArrayEquals(
            byteArrayOf(0x03),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_C, 0, ctrl = true, alt = false, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf('a'.code.toByte()),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_A, 'a'.code, ctrl = false, alt = false, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf(0x1B, 'x'.code.toByte()),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_X, 'x'.code, ctrl = false, alt = true, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf(0x0C),
            InputEncoder.encodeText("l", ctrl = true, alt = false),
        )
        assertArrayEquals(
            byteArrayOf(0x7F),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DEL, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false),
        )
    }

    @Test
    fun testTvRemoteAndGamepadKeys() {
        assertEquals(
            "\r",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DPAD_CENTER, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\r",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_BUTTON_A, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[5~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_CHANNEL_UP, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[5~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_MEDIA_REWIND, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[6~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_CHANNEL_DOWN, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
        assertEquals(
            "\u001B[6~",
            ascii(InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, 0, ctrl = false, alt = false, shift = false, appCursorKeys = false)),
        )
    }

    @Test
    fun testCtrlBackspaceAndCtrlDigitFallback() {
        assertArrayEquals(
            byteArrayOf(0x08),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DEL, 0, ctrl = true, alt = false, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf(0x1B, 0x08),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_DEL, 0, ctrl = true, alt = true, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf(0x00),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_2, 0, ctrl = true, alt = false, shift = false, appCursorKeys = false),
        )
        assertArrayEquals(
            byteArrayOf(0x1F),
            InputEncoder.encodeKeyEvent(KeyEvent.KEYCODE_7, 0, ctrl = true, alt = false, shift = false, appCursorKeys = false),
        )
    }

    @Test
    fun testMouseX10OverflowAndModifiers() {
        assertEquals(
            null,
            InputEncoder.encodeMouse(
                button = 0,
                col = 224,
                row = 1,
                pressed = true,
                sgrMode = false,
                mouseTrackingMode = 1000,
            ),
        )
        assertArrayEquals(
            "\u001B[<28;5;3M".toByteArray(StandardCharsets.US_ASCII),
            InputEncoder.encodeMouse(
                button = 0,
                col = 5,
                row = 3,
                pressed = true,
                sgrMode = true,
                mouseTrackingMode = 1000,
                modifiers = 4 or 8 or 16,
            ),
        )
    }

    @Test
    fun testRepeatedArrowsAndPasteAndAppKeypad() {
        assertEquals(
            "\u001B[B\u001B[B\u001B[B",
            ascii(InputEncoder.encodeRepeatedArrow(KeyEvent.KEYCODE_DPAD_DOWN, 3, appCursorKeys = false)),
        )
        assertEquals(
            "\u001BOA\u001BOA",
            ascii(InputEncoder.encodeRepeatedArrow(KeyEvent.KEYCODE_DPAD_UP, 2, appCursorKeys = true)),
        )
        assertNull(InputEncoder.encodeRepeatedArrow(KeyEvent.KEYCODE_DPAD_UP, 0, appCursorKeys = false))
        assertNull(InputEncoder.encodeRepeatedArrow(KeyEvent.KEYCODE_A, 2, appCursorKeys = false))

        assertEquals(
            "hello",
            ascii(InputEncoder.encodePaste("hello", bracketedPasteMode = false)),
        )
        assertEquals(
            "\u001B[200~hello\u001B[201~",
            ascii(InputEncoder.encodePaste("hello", bracketedPasteMode = true)),
        )
        assertEquals(0, InputEncoder.encodePaste("", bracketedPasteMode = true).size)

        assertEquals(
            "\u001BOp",
            ascii(
                InputEncoder.encodeKeyEvent(
                    KeyEvent.KEYCODE_NUMPAD_0,
                    0,
                    ctrl = false,
                    alt = false,
                    shift = false,
                    appCursorKeys = false,
                    appKeypad = true,
                ),
            ),
        )
        assertEquals(
            "\u001BOM",
            ascii(
                InputEncoder.encodeKeyEvent(
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    0,
                    ctrl = false,
                    alt = false,
                    shift = false,
                    appCursorKeys = false,
                    appKeypad = true,
                ),
            ),
        )
    }
}
