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

        val actual = CityAtmosphere.from(SceneInput(
            snapshot = fear,
            weather = LocalWeather(WeatherCondition.CLEAR, 12, true, ""),
        ))
        assertEquals(SceneWeather.Clear, actual.weather)
        assertEquals(fallback.marketLight, actual.marketLight)
    }

    @Test fun snowfallPreservesBlueprintAndUsesLocalNight() {
        val actual = CityAtmosphere.from(SceneInput(
            snapshot = fear,
            theme = WallpaperStyle.Blueprint,
            weather = LocalWeather(WeatherCondition.SNOW, -2, false, ""),
        ))
        assertEquals(SceneTheme.Blueprint, actual.theme)
        assertEquals(SceneWeather.Snow, actual.weather)
        assertTrue(actual.fallingSnow)
        assertEquals(0f, actual.snowCover)
    }

    @Test fun snowCoverAndFallingSnowFollowIndependentLocalMeasurements() {
        val clear = LocalWeather(WeatherCondition.CLEAR, -10, true, "", snowDepthCm = 15, snowfallCm = 0.0)
        val covered = CityAtmosphere.from(SceneInput(weather = clear))
        assertEquals(SceneWeather.Clear, covered.weather)
        assertTrue(covered.snowCover > .75f)
        assertFalse(covered.fallingSnow)

        val cold = CityAtmosphere.from(SceneInput(weather = clear.copy(snowDepthCm = null)))
        assertEquals(0f, cold.snowCover)
        assertFalse(cold.fallingSnow)

        val flurries = CityAtmosphere.from(SceneInput(weather = clear.copy(snowfallCm = .02)))
        assertEquals(SceneWeather.Clear, flurries.weather)
        assertTrue(flurries.fallingSnow)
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
        }
    }
}
