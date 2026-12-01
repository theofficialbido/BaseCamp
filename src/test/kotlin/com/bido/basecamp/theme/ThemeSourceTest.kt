package com.bido.basecamp.theme

import com.bido.basecamp.AppSettings
import com.bido.basecamp.DataDir
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** "Follow my phone's theme": the phone's theme when it sent one, BaseCamp's own otherwise. */
class ThemeSourceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val own = ThemeChoice(mode = ThemeMode.LIGHT, preset = "ocean")

    @Test fun hexAndModeParsing() {
        assertEquals(0xFF4F5BD5.toInt(), ThemeSource.parseHex("#4F5BD5"))
        assertEquals(0xFF4F5BD5.toInt(), ThemeSource.parseHex("4f5bd5"))
        assertNull(ThemeSource.parseHex("#12345"))
        assertNull(ThemeSource.parseHex("#GGGGGG"))
        assertNull(ThemeSource.parseHex(null))
        assertEquals(ThemeMode.DARK, ThemeSource.parseMode("dark"))
        assertNull(ThemeSource.parseMode("sepia"))
    }

    @Test fun noPhoneThemeOrNotFollowingKeepsOwn() {
        assertEquals(own, ThemeSource.effective(own, true, null))
        val phone = PhoneTheme(ThemeMode.DARK, "midnight", 0xFF4F5BD5.toInt())
        assertEquals(own, ThemeSource.effective(own, false, phone))
        assertFalse(ThemeSource.followsPhone(false, phone))
        assertFalse(ThemeSource.followsPhone(true, null))
    }

    @Test fun aKnownPresetIsUsedAsIs() {
        val phone = PhoneTheme(ThemeMode.DARK, "midnight", 0xFF4F5BD5.toInt(), 0xFF24306E.toInt(), 0xFF0B1026.toInt())
        val c = ThemeSource.effective(own, true, phone)
        assertEquals(ThemeChoice(mode = ThemeMode.DARK, preset = "midnight"), c)
        assertEquals(Themes.preset("midnight"), Themes.resolve(c))
        assertTrue(ThemeSource.followsPhone(true, phone))
    }

    @Test fun customOrWallpaperIsRebuiltFromTheSentColours() {
        val custom = PhoneTheme(null, "custom", 0xFF1565C0.toInt(), 0xFF0B5F7A.toInt(), 0)
        val c = ThemeSource.effective(own, true, custom)
        assertEquals(Themes.CUSTOM, c.preset)
        assertEquals(ThemeMode.LIGHT, c.mode)                  // no mode sent: BaseCamp's own
        assertEquals(0xFF1565C0.toInt(), c.accent)
        assertEquals(0xFF0B5F7A.toInt(), c.bannerStart)
        val dynamic = PhoneTheme(ThemeMode.SYSTEM, "emerald", 0xFF8D6E00.toInt(), dynamicColor = true)
        assertEquals(Themes.CUSTOM, ThemeSource.effective(own, true, dynamic).preset)
    }

    @Test fun nothingUsableFallsBack() {
        assertEquals(own, ThemeSource.effective(own, true, PhoneTheme(ThemeMode.DARK, "unknown-preset", null)))
    }

    @Test fun settingsPersistTheAppearanceChoices() {
        val dir = DataDir(tmp.root)
        val first = AppSettings.load(dir)
        assertTrue(first.followPhoneTheme)                     // on by default
        assertEquals(Themes.DEFAULT, first.themePreset)
        first.copy(theme = ThemeMode.DARK, themePreset = Themes.CUSTOM, themeAccent = 0xFF7B1FA2.toInt(), followPhoneTheme = false).save(dir)
        val again = AppSettings.load(dir)
        assertEquals(ThemeMode.DARK, again.theme)
        assertEquals(Themes.CUSTOM, again.themePreset)
        assertEquals(0xFF7B1FA2.toInt(), again.themeAccent)
        assertFalse(again.followPhoneTheme)
        assertEquals(ThemeChoice(ThemeMode.DARK, Themes.CUSTOM, 0xFF7B1FA2.toInt()), again.ownTheme)
    }
}
