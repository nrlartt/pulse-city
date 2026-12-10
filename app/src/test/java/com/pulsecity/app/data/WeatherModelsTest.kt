package com.pulsecity.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

class WeatherModelsTest {
    @Test fun classifiesReportedWeatherWithoutInventingUnknownConditions() {
        assertEquals(WeatherCondition.CLEAR, weatherCondition(0))
        assertEquals(WeatherCondition.CLOUDY, weatherCondition(3))
        assertEquals(WeatherCondition.FOG, weatherCondition(48))
        assertEquals(WeatherCondition.RAIN, weatherCondition(66))
        assertEquals(WeatherCondition.SNOW, weatherCondition(86))
        assertEquals(WeatherCondition.STORM, weatherCondition(97))
        assertNull(weatherCondition(100))
    }

    @Test fun keepsOnlyApproximateValidCoordinates() {
        val area = requireNotNull(WeatherArea.create(41.0082, 28.9784, "Istanbul"))
        assertEquals(41.0, area.latitude, 0.00001)
        assertEquals(29.0, area.longitude, 0.00001)
        assertNull(WeatherArea.create(Double.NaN, 29.0, "Istanbul"))
        assertNull(WeatherArea.create(41.0, 180.1, "Istanbul"))
    }

    @Test fun looksUpPlaceNamesInTheirLocalLanguage() {
        assertEquals("tr", weatherSearchLanguage("Moskova", Locale.ENGLISH))
        assertEquals("tr", weatherSearchLanguage("Istanbul", Locale.forLanguageTag("tr-TR")))
        assertEquals("en", weatherSearchLanguage("Moscow", Locale.ROOT))
    }

    @Test fun treatsSnowDepthAndSnowfallAsSeparateOptionalMeasurements() {
        assertEquals(15, weatherSnowDepthCm(.15))
        assertEquals(0, weatherSnowDepthCm(0.0))
        assertEquals(.12, weatherSnowfallCm(.12))
        assertNull(weatherSnowDepthCm(Double.NaN))
        assertNull(weatherSnowDepthCm(-.15))
        assertNull(weatherSnowfallCm(Double.POSITIVE_INFINITY))
        assertNull(weatherSnowfallCm(-.12))
    }

    @Test fun preservesSolarInstantsAcrossDaylightSavingChanges() {
        val zone = ZoneId.of("America/New_York")
        val beforeRise = Instant.parse("2026-03-07T11:23:00Z")
        val beforeSet = Instant.parse("2026-03-07T22:55:00Z")
        val afterRise = Instant.parse("2026-03-08T11:21:00Z")
        val afterSet = Instant.parse("2026-03-08T22:56:00Z")

        val before = requireNotNull(localSolarDay(zone, beforeRise.epochSecond, beforeSet.epochSecond))
        val after = requireNotNull(localSolarDay(zone, afterRise.epochSecond, afterSet.epochSecond))

        assertEquals(LocalDate.of(2026, 3, 7), before.date)
        assertEquals(beforeRise, before.sunrise)
        assertEquals(LocalTime.of(6, 23), before.sunrise.atZone(zone).toLocalTime())
        assertEquals(LocalDate.of(2026, 3, 8), after.date)
        assertEquals(afterSet, after.sunset)
        assertEquals(LocalTime.of(7, 21), after.sunrise.atZone(zone).toLocalTime())
    }

    @Test fun ignoresUnavailableSolarTimesAndInvalidCoordinates() {
        val zone = ZoneId.of("Europe/Oslo")
        val midnight = Instant.parse("2026-12-07T23:00:00Z").epochSecond
        assertNull(localSolarDay(zone, midnight, midnight))
        assertNull(localSolarDay(zone, Long.MIN_VALUE, midnight))
        assertNull(localSolarDay(zone, midnight + 1, midnight))
        assertNull(weatherZone("Unrecognized/Zone"))
        assertNull(weatherLatitude(Double.NaN))
        assertNull(weatherLatitude(-90.01))
        assertEquals(-33.87, weatherLatitude(-33.87))
    }

    @Test fun prefersForecastZoneAndKeepsSelectedAreaZoneWhileLoading() {
        val areaZone = ZoneId.of("Europe/Istanbul")
        val forecastZone = ZoneId.of("Europe/Athens")
        val cachedWeather = LocalWeather(WeatherCondition.CLEAR, 15, true, "2026-12-08T12:00:00Z")
        val selected = LocalWeatherState(areaLabel = "Istanbul", areaZoneId = areaZone)
        assertEquals(areaZone, selected.zoneId)
        assertEquals(areaZone, selected.copy(weather = cachedWeather).zoneId)
        assertEquals(forecastZone, selected.copy(weather = cachedWeather.copy(zoneId = forecastZone)).zoneId)
        assertNull(LocalWeatherState().zoneId)
    }
}
