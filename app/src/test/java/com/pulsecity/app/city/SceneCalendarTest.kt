package com.pulsecity.app.city

import com.pulsecity.app.data.LocalSolarDay
import com.pulsecity.app.data.LocalWeather
import com.pulsecity.app.data.WeatherCondition
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneCalendarTest {
    private val utc = ZoneId.of("UTC")

    @Test fun cityClockRespectsItsOwnDateAndSkipsTheDstGap() {
        val city = ZoneId.of("America/New_York")
        val weather = LocalWeather(WeatherCondition.CLOUDY, 8, false, "", zoneId = city)
        val before = SceneCalendar.at(Instant.parse("2026-03-08T06:59:00Z"), weather, utc)
        val after = SceneCalendar.at(Instant.parse("2026-03-08T07:00:00Z"), weather, utc)
        assertEquals(1, before.localTime.hour)
        assertEquals(3, after.localTime.hour)
        val newYear = SceneCalendar.at(Instant.parse("2027-01-01T03:00:00Z"), weather, utc)
        assertEquals(LocalDate.of(2026, 12, 31), newYear.localTime.toLocalDate())
    }

    @Test fun sunriseAndSunsetDriveLightEvenWithAnOlderHourlyFlag() {
        val date = LocalDate.of(2026, 12, 8)
        val dawn = Instant.parse("2026-12-08T08:02:00Z")
        val dusk = Instant.parse("2026-12-08T15:58:00Z")
        val weather = LocalWeather(WeatherCondition.FOG, 2, false, dawn.toString(), zoneId = utc,
            solarDays = listOf(LocalSolarDay(date, dawn, dusk)))
        val morning = SceneCalendar.at(dawn, weather, utc)
        val midday = SceneCalendar.at(Instant.parse("2026-12-08T12:00:00Z"), weather, utc)
        val evening = SceneCalendar.at(dusk.plusSeconds(3_600L), weather, utc)
        assertEquals(1f, morning.twilight, .001f)
        assertEquals(1f, midday.daylight, .001f)
        assertEquals(.5f, midday.sunProgress, .001f)
        assertEquals(.12f, evening.daylight, .001f)
    }

    @Test fun seasonFollowsHemisphereAndLunarLightFollowsTheDate() {
        val polarNight = Instant.parse("2026-12-21T00:00:00Z")
        val north = LocalWeather(WeatherCondition.CLEAR, 3, false, "", latitude = 61.0)
        val south = north.copy(latitude = -61.0)
        assertTrue(SceneCalendar.at(polarNight, north, utc).winter > .8f)
        assertTrue(SceneCalendar.at(polarNight, south, utc).winter < .08f)
        val reference = Instant.parse("2000-01-06T18:14:00Z")
        assertEquals(0f, SceneCalendar.at(reference, null, utc).moonIllumination, .001f)
        assertTrue(SceneCalendar.at(reference.plusSeconds(1_275_000L), null, utc).moonIllumination > .99f)
    }
}
