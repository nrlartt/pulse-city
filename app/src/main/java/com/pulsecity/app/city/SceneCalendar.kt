package com.pulsecity.app.city

import com.pulsecity.app.data.LocalWeather
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

internal data class SceneCalendar(
    val localTime: ZonedDateTime,
    val daylight: Float,
    val twilight: Float,
    val sunProgress: Float,
    val moonIllumination: Float,
    val winter: Float,
) {
    companion object {
        // Mean synodic phase for decorative lighting. This does not compute lunar rise or position.
        private val referenceNewMoon = Instant.parse("2000-01-06T18:14:00Z")
        private const val SYNODIC_SECONDS = 29.530588 * 86_400.0
        private const val TWILIGHT_SECONDS = 42.0 * 60.0

        fun at(now: Instant, weather: LocalWeather?, deviceZone: ZoneId = ZoneId.systemDefault()): SceneCalendar {
            val local = now.atZone(weather?.zoneId ?: deviceZone)
            val today = weather?.solarDays?.firstOrNull { it.date == local.toLocalDate() }
            val localSeconds = local.toLocalTime().toSecondOfDay()
            val dawn = today?.let { Duration.between(it.sunrise, now).seconds.toDouble() } ?: (localSeconds - 6 * 3600.0)
            val dusk = today?.let { Duration.between(now, it.sunset).seconds.toDouble() } ?: (18 * 3600.0 - localSeconds)
            val edge = min(dawn, dusk)
            val measuredDay = if (today == null) knownDaylight(now, weather) else null
            val daylight = when (measuredDay) {
                true -> .82f
                false -> .12f
                null -> .12f + .88f * smooth(-TWILIGHT_SECONDS, TWILIGHT_SECONDS, edge)
            }
            val twilight = if (measuredDay == null) 1f - smooth(0.0, TWILIGHT_SECONDS * 1.8, abs(edge)) else 0f
            val progress = (dawn / (dawn + dusk).coerceAtLeast(1.0)).coerceIn(0.0, 1.0).toFloat()
            val lunations = Duration.between(referenceNewMoon, now).seconds / SYNODIC_SECONDS
            val phase = lunations - floor(lunations)
            val illumination = ((1.0 - cos(2.0 * PI * phase)) / 2.0).toFloat()
            val yearAngle = (local.dayOfYear - 1) / local.toLocalDate().lengthOfYear().toDouble() * 2.0 * PI
            val latitude = weather?.latitude
            val winter = if (latitude == null) 0f else {
                val north = cos(yearAngle + .18)
                val hemisphere = if (latitude < 0) -1.0 else 1.0
                ((north * hemisphere + 1.0) / 2.0 * sin(abs(latitude) * PI / 180.0)).toFloat()
            }
            return SceneCalendar(local, daylight, twilight, progress, illumination, winter)
        }

        private fun knownDaylight(now: Instant, weather: LocalWeather?): Boolean? {
            val observed = weather?.updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
            return weather.isDay.takeIf { abs(Duration.between(observed, now).seconds) <= 45 * 60L }
        }

        private fun smooth(lower: Double, upper: Double, value: Double): Float {
            val t = ((value - lower) / (upper - lower)).coerceIn(0.0, 1.0).toFloat()
            return t * t * (3f - 2f * t)
        }
    }
}
