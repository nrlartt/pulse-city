package com.pulsecity.app.data

import org.json.JSONObject
import java.io.IOException
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

internal const val WEATHER_SOURCE_URL = "https://open-meteo.com/"

enum class WeatherCondition(val label: String) {
    CLEAR("Clear"), CLOUDY("Cloudy"), FOG("Fog"), RAIN("Rain"), SNOW("Snow"), STORM("Thunderstorm"),
}

internal enum class WeatherLocationStatus { Idle, Locating, PermissionRequired, LocationOff, Unavailable }

data class LocalWeather(
    val condition: WeatherCondition,
    val temperatureC: Int?,
    val isDay: Boolean,
    val updatedAt: String,
    val zoneId: ZoneId? = null,
    val solarDays: List<LocalSolarDay> = emptyList(),
    val latitude: Double? = null,
    val snowDepthCm: Int? = null,
    val snowfallCm: Double? = null,
)

data class LocalSolarDay(
    val date: LocalDate,
    val sunrise: Instant,
    val sunset: Instant,
)

data class LocalWeatherState(
    val weather: LocalWeather? = null,
    val areaLabel: String? = null,
    val isRefreshing: Boolean = false,
    val isCached: Boolean = false,
    val error: String? = null,
    internal val areaZoneId: ZoneId? = null,
) {
    val hasArea: Boolean get() = areaLabel != null
    val zoneId: ZoneId? get() = weather?.zoneId ?: areaZoneId
}

class WeatherPlace internal constructor(
    val id: Long,
    val name: String,
    val subtitle: String,
    internal val area: WeatherArea,
) {
    val label: String get() = area.label
}

@ConsistentCopyVisibility
internal data class WeatherArea private constructor(
    val latitude: Double,
    val longitude: Double,
    val label: String,
    val zoneId: ZoneId?,
) {
    companion object {
        fun create(latitude: Double, longitude: Double, label: String, zoneId: ZoneId? = null): WeatherArea? {
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0 || label.isBlank()) return null
            return WeatherArea((latitude * 10).roundToInt() / 10.0, (longitude * 10).roundToInt() / 10.0, label, zoneId)
        }
    }
}

internal fun weatherCondition(code: Int): WeatherCondition? = when (code) {
    0, 1 -> WeatherCondition.CLEAR
    2, 3 -> WeatherCondition.CLOUDY
    45, 48 -> WeatherCondition.FOG
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> WeatherCondition.RAIN
    71, 73, 75, 77, 85, 86 -> WeatherCondition.SNOW
    95, 96, 97, 99 -> WeatherCondition.STORM
    else -> null
}

internal fun JSONObject.toLocalWeather(): LocalWeather {
    val observed = getJSONObject("current")
    val condition = weatherCondition(observed.getInt("weather_code")) ?: throw IOException("Unknown weather code")
    val daylight = observed.getInt("is_day")
    if (daylight !in 0..1) throw IOException("Unknown daylight state")
    val zone = weatherZone(opt("timezone") as? String)
    return LocalWeather(
        condition,
        observed.optDouble("temperature_2m").takeIf { it in -100.0..75.0 }?.roundToInt(),
        daylight == 1,
        Instant.ofEpochSecond(observed.getLong("time")).toString(),
        zone,
        zone?.let { dailySolarTimes(it) }.orEmpty(),
        weatherLatitude(optDouble("latitude")),
        weatherSnowDepthCm(observed.optDouble("snow_depth")),
        weatherSnowfallCm(observed.optDouble("snowfall")),
    )
}

internal fun weatherSnowDepthCm(meters: Double): Int? =
    meters.takeIf { it in 0.0..100.0 }?.times(100)?.roundToInt()

internal fun weatherSnowfallCm(centimeters: Double): Double? =
    centimeters.takeIf { it.isFinite() && it >= 0.0 }

internal fun weatherSearchLanguage(query: String, locale: Locale): String = when {
    // The Turkish name matches a different locality when the geocoder uses English.
    query.equals("Moskova", ignoreCase = true) -> "tr"
    else -> locale.language.takeIf { it.length == 2 } ?: "en"
}

internal fun weatherZone(value: String?): ZoneId? = try {
    value?.let(ZoneId::of)
} catch (_: DateTimeException) {
    null
}

internal fun weatherLatitude(value: Double?): Double? = value?.takeIf { it in -90.0..90.0 }

internal fun localSolarDay(zone: ZoneId, sunriseEpoch: Long, sunsetEpoch: Long): LocalSolarDay? {
    // Open-Meteo returns identical midnight stamps when the sun stays above or below the horizon.
    if (sunriseEpoch >= sunsetEpoch) return null
    return try {
        val sunrise = Instant.ofEpochSecond(sunriseEpoch)
        val sunset = Instant.ofEpochSecond(sunsetEpoch)
        val date = sunrise.atZone(zone).toLocalDate()
        LocalSolarDay(date, sunrise, sunset).takeIf { sunset.atZone(zone).toLocalDate() == date }
    } catch (_: DateTimeException) {
        null
    }
}

private fun JSONObject.dailySolarTimes(zone: ZoneId): List<LocalSolarDay> {
    val daily = optJSONObject("daily") ?: return emptyList()
    val sunrise = daily.optJSONArray("sunrise") ?: return emptyList()
    val sunset = daily.optJSONArray("sunset") ?: return emptyList()
    return (0 until minOf(sunrise.length(), sunset.length())).mapNotNull { index ->
        localSolarDay(zone, sunrise.optLong(index, Long.MIN_VALUE), sunset.optLong(index, Long.MIN_VALUE))
    }.distinctBy(LocalSolarDay::date)
}

internal fun JSONObject.toWeatherPlaces(): List<WeatherPlace> {
    val rows = optJSONArray("results") ?: return emptyList()
    return (0 until minOf(rows.length(), 8)).mapNotNull { index ->
        val row = rows.optJSONObject(index) ?: return@mapNotNull null
        val name = row.label("name") ?: return@mapNotNull null
        val id = row.optLong("id").takeIf { it > 0 } ?: return@mapNotNull null
        val region = listOfNotNull(row.label("admin1"), row.label("country"))
            .filterNot { it.equals(name, ignoreCase = true) }.distinct()
        val area = WeatherArea.create(
            row.optDouble("latitude"), row.optDouble("longitude"), (listOf(name) + region).joinToString(", "),
            weatherZone(row.opt("timezone") as? String),
        ) ?: return@mapNotNull null
        WeatherPlace(id, name, region.joinToString(", "), area)
    }.distinctBy(WeatherPlace::id)
}

private fun JSONObject.label(key: String): String? = (opt(key) as? String)
    ?.filterNot(Char::isISOControl)?.trim()?.take(70)?.takeIf(String::isNotEmpty)
