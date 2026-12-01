package com.bido.basecamp.theme

/**
 * The theme the Budget phone app reported in its snapshot (`theme` in sync contract v2, phone app 1.20+). Every field is
 * optional: older phones send no `theme` at all, and a reader must cope with any part missing or malformed.
 */
data class PhoneTheme(
    val mode: ThemeMode? = null,
    val preset: String? = null,
    /** 0xFFRRGGBB, or null when absent or not a colour. */
    val accent: Int? = null,
    val bannerStart: Int? = null,
    val bannerEnd: Int? = null,
    val dynamicColor: Boolean = false,
)

/** Picks what BaseCamp draws: its own Appearance choice, or the phone's theme when following it. Pure, so it is unit tested. */
object ThemeSource {
    /** "#1B7F5C" or "1B7F5C" as 0xFF1B7F5C; null for anything else. */
    fun parseHex(text: String?): Int? {
        val t = text?.trim()?.removePrefix("#") ?: return null
        if (t.length != 6 || t.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return (0xFF shl 24) or t.toInt(16)
    }

    fun parseMode(text: String?): ThemeMode? = ThemeMode.values().firstOrNull { it.name.equals(text?.trim(), ignoreCase = true) }

    /**
     * The choice to draw. With [followPhone] on and a usable [phone] theme, the phone wins (its mode too):
     * - a known preset is used as the hand-tuned preset itself, so both screens match exactly;
     * - a custom theme, wallpaper colours (dynamicColor) or an unknown preset is rebuilt from the resolved accent and
     *   banner stops the phone sent, through the same derivation the phone uses for Custom;
     * - nothing usable (no theme, or neither a known preset nor an accent) falls back to [own].
     */
    fun effective(own: ThemeChoice, followPhone: Boolean, phone: PhoneTheme?): ThemeChoice {
        if (!followPhone || phone == null) return own
        val mode = phone.mode ?: own.mode
        val known = phone.preset?.let { Themes.preset(it) }
        return when {
            known != null && !phone.dynamicColor -> ThemeChoice(mode = mode, preset = known.id)
            phone.accent != null -> ThemeChoice(
                mode = mode, preset = Themes.CUSTOM, accent = phone.accent,
                bannerStart = phone.bannerStart ?: 0, bannerEnd = phone.bannerEnd ?: 0,
            )
            known != null -> ThemeChoice(mode = mode, preset = known.id)
            else -> own
        }
    }

    /** True when [effective] would use the phone's theme rather than BaseCamp's own. */
    fun followsPhone(followPhone: Boolean, phone: PhoneTheme?): Boolean =
        followPhone && phone != null && (phone.accent != null || phone.preset?.let { Themes.preset(it) } != null)
}
