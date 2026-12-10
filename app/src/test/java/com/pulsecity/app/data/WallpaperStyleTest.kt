package com.pulsecity.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperStyleTest {
    @Test fun seekerCollectionContainsOnlyTheFourExclusiveStyles() {
        val collection = WallpaperStyle.entries.filter(WallpaperStyle::requiresSeeker)
        assertEquals(listOf(WallpaperStyle.Coast, WallpaperStyle.Alpine, WallpaperStyle.Aurora, WallpaperStyle.Eclipse),
            collection)
    }

    @Test fun previewAndWallpaperResolveAccessWithoutDiscardingTheSavedStyle() {
        for (style in WallpaperStyle.entries) {
            val saved = CitySettings(theme = style.key, seekerUnlocked = true)
            val locked = saved.copy(seekerUnlocked = false)
            assertEquals(style.key, saved.effectiveTheme)
            assertEquals(style.key, locked.theme)
            val expected = if (style.requiresSeeker) WallpaperStyle.Market.key else style.key
            assertEquals(expected, locked.effectiveTheme)
        }
    }
}
