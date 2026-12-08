package com.pulsecity.app.city

import com.pulsecity.app.data.CitySky
import com.pulsecity.app.data.CitySnapshot
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.WallpaperStyle
import com.pulsecity.app.data.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CityAtmosphereTest {
    private val fear = CitySnapshot("", CitySky(12, "fear", "fear-greed"), emptyList())

    @Test fun marketLightingDoesNotChangeActualWeather() {
        val fallback = CityAtmosphere.from(SceneInput(snapshot = fear))
        assertEquals(SceneWeather.None, fallback.weather)
        assertEquals(-.76f, fallback.marketLight, .001f)
        assertFalse(fallback.liveWeather)

        val actual = CityAtmosphere.from(SceneInput(
            snapshot = fear,
            weather = LocalWeather(WeatherCondition.CLEAR, 12, true, ""),
        ))
        assertEquals(SceneWeather.Clear, actual.weather)
        assertEquals(fallback.marketLight, actual.marketLight)
        assertTrue(actual.liveWeather)
    }

    @Test fun snowfallPreservesBlueprintAndUsesLocalNight() {
        val actual = CityAtmosphere.from(SceneInput(
            snapshot = fear,
            theme = WallpaperStyle.Blueprint,
            weather = LocalWeather(WeatherCondition.SNOW, -2, false, ""),
        ))
        assertEquals(SceneTheme.Blueprint, actual.theme)
        assertEquals(SceneWeather.Snow, actual.weather)
        assertTrue(actual.liveWeather)
    }

    @Test fun illustratedStylesRetainTheirBackdropsWhenLocalWeatherChanges() {
        val styles = mapOf(
            WallpaperStyle.Aurora to SceneTheme.Aurora,
            WallpaperStyle.Porcelain to SceneTheme.Porcelain,
            WallpaperStyle.Eclipse to SceneTheme.Eclipse,
            WallpaperStyle.Coast to SceneTheme.Coast,
            WallpaperStyle.Alpine to SceneTheme.Alpine,
        )
        for ((style, scene) in styles) {
            val clear = CityAtmosphere.from(SceneInput(snapshot = fear, theme = style))
            val wet = CityAtmosphere.from(SceneInput(theme = WallpaperStyle.fromKey(style.key),
                weather = LocalWeather(WeatherCondition.RAIN, 6, false, "")))
            assertEquals(scene, clear.theme)
            assertEquals(scene, wet.theme)
            assertTrue(scene.artwork?.endsWith("${style.key}.webp") == true)
            assertEquals(SceneWeather.None, clear.weather)
            assertEquals(SceneWeather.Rain, wet.weather)
            assertTrue(wet.liveWeather)
        }
    }
}
