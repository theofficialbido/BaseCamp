package com.bido.basecamp

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference

/**
 * Paints the native Windows title bar in the app's colors, so it reads as part of the app instead of a white strip.
 * The bar stays native: snap layouts, edge resizing and double-click to maximize keep working. Colors need Windows 11;
 * on Windows 10 only the dark mode applies, and anywhere else this does nothing.
 */
object TitleBar {
    @Suppress("FunctionName")
    private interface Dwm : Library {
        fun DwmSetWindowAttribute(hwnd: Pointer, attribute: Int, value: IntByReference, size: Int): Int
    }

    private const val USE_IMMERSIVE_DARK_MODE = 20
    private const val BORDER_COLOR = 34
    private const val CAPTION_COLOR = 35
    private const val TEXT_COLOR = 36

    private val dwm: Dwm? by lazy {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) null
        else runCatching { Native.load("dwmapi", Dwm::class.java) }.getOrNull()
    }

    fun apply(window: java.awt.Window, dark: Boolean, caption: Color, text: Color) {
        val api = dwm ?: return
        val hwnd = runCatching { Native.getWindowPointer(window) }.getOrNull() ?: return
        fun set(attribute: Int, value: Int) = runCatching { api.DwmSetWindowAttribute(hwnd, attribute, IntByReference(value), 4) }
        set(USE_IMMERSIVE_DARK_MODE, if (dark) 1 else 0)
        set(CAPTION_COLOR, colorRef(caption))
        set(BORDER_COLOR, colorRef(caption))
        set(TEXT_COLOR, colorRef(text))
    }

    /** Windows wants 0x00BBGGRR. */
    private fun colorRef(c: Color): Int {
        val argb = c.toArgb()
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (b shl 16) or (g shl 8) or r
    }
}
