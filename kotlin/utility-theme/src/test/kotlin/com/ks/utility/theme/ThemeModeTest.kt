package com.ks.utility.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class ThemeModeTest {
    @Test fun storedValuesGoBothWays() {
        assertEquals(listOf("system", "light", "dark"), ThemeMode.entries.map { it.storedValue })
        for (mode in ThemeMode.entries) assertEquals(mode, ThemeMode.parse(mode.storedValue))
    }

    @Test fun aMissingOrUnknownValueIsTheSystemDefault() {
        for (bad in listOf(null, "", " ", "auto", "Black", "dark mode", "0")) assertEquals(ThemeMode.SYSTEM, ThemeMode.parse(bad), "$bad")
        assertEquals(ThemeMode.DARK, ThemeMode.parse(" DARK "))
    }

    @Test fun isDarkForAllSixCombinations() {
        assertEquals(false, ThemeMode.SYSTEM.isDark(false))
        assertEquals(true, ThemeMode.SYSTEM.isDark(true))
        assertEquals(false, ThemeMode.LIGHT.isDark(false))
        assertEquals(false, ThemeMode.LIGHT.isDark(true))
        assertEquals(true, ThemeMode.DARK.isDark(false))
        assertEquals(true, ThemeMode.DARK.isDark(true))
    }
}
