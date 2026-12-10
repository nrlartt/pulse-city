package com.pulsecity.app.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId

class WeatherStore private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("pulse-city-weather", Context.MODE_PRIVATE)
    private val lock = Any()
    private val refreshMutex = Mutex()
    private var area = readArea()
    private var revision = 0L
    private var lastAttempt: Long? = null
    private val mutableState = MutableStateFlow(initialState())
    val state = mutableState.asStateFlow()

    suspend fun searchCities(query: String): List<WeatherPlace> = withContext(Dispatchers.IO) {
        val name = query.trim().take(80)
        if (name.length < 2) return@withContext emptyList()
        val encoded = URLEncoder.encode(name, Charsets.UTF_8.name())
        val language = weatherSearchLanguage(name, context.resources.configuration.locales[0])
        requestJson("$GEOCODE?name=$encoded&count=8&language=$language&format=json").body.toWeatherPlaces()
    }

    suspend fun selectPlace(place: WeatherPlace) {
        setArea(place.area)
        refresh(force = true)
    }

    fun hasLocationPermission(): Boolean = ApproximateWeatherLocation.hasPermission(context)

    /** Called from an explicit foreground action. Wallpaper refreshes use the stored area. */
    internal suspend fun useDeviceLocation(): WeatherLocationStatus {
        val initialRevision = synchronized(lock) { revision }
        val approximate = when (val result = ApproximateWeatherLocation.read(context)) {
            WeatherLocationResult.PermissionRequired -> return WeatherLocationStatus.PermissionRequired
            WeatherLocationResult.LocationOff -> return WeatherLocationStatus.LocationOff
            WeatherLocationResult.Unavailable -> return WeatherLocationStatus.Unavailable
            is WeatherLocationResult.Found -> WeatherArea.create(result.location.latitude, result.location.longitude, "Near me")
        }
        if (approximate == null) return WeatherLocationStatus.Unavailable
        synchronized(lock) {
            if (revision == initialRevision) setArea(approximate)
        }
        return WeatherLocationStatus.Idle
    }

    fun clearLocation() = setArea(null)

    suspend fun refreshWhileVisible() {
        while (true) {
            refresh()
            delay(if (state.value.error == null) REFRESH_INTERVAL else RETRY_INTERVAL)
        }
    }

    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            val (selected, version) = synchronized(lock) {
                val configured = area ?: return@withLock
                val minimum = when {
                    force -> FORCE_INTERVAL
                    state.value.error != null -> RETRY_INTERVAL
                    else -> REFRESH_INTERVAL
                }
                val now = SystemClock.elapsedRealtime()
                if (lastAttempt?.let { now - it < minimum } == true) return@withLock
                lastAttempt = now
                mutableState.value = state.value.copy(isRefreshing = true, error = null)
                configured to revision
            }
            try {
                val weather = readCurrent(selected)
                synchronized(lock) {
                    if (version == revision) {
                        saveWeather(weather)
                        mutableState.value = state.value.copy(weather = weather, isCached = false, error = null)
                    }
                }
            } catch (cancelled: CancellationException) {
                synchronized(lock) {
                    if (version == revision && state.value.weather == null) lastAttempt = null
                }
                throw cancelled
            } catch (_: Exception) {
                synchronized(lock) {
                    if (version == revision) {
                        val fallback = state.value.weather?.takeIf(::isRecent)
                        mutableState.value = state.value.copy(weather = fallback, isCached = fallback != null,
                            error = "Weather is temporarily unavailable.")
                    }
                }
            } finally {
                synchronized(lock) {
                    if (version == revision) mutableState.value = state.value.copy(isRefreshing = false)
                }
            }
        }
    }

    private fun setArea(next: WeatherArea?) = synchronized(lock) {
        if (next == area && next != null) return@synchronized
        area = next
        revision++
        lastAttempt = null
        preferences.edit().clear().apply {
            next?.let {
                putString(LATITUDE, it.latitude.toString())
                putString(LONGITUDE, it.longitude.toString())
                putString(AREA_LABEL, it.label)
                putString(AREA_TIME_ZONE, it.zoneId?.id)
            }
        }.apply()
        mutableState.value = LocalWeatherState(areaLabel = next?.label, areaZoneId = next?.zoneId)
    }

    private fun readArea(): WeatherArea? {
        val latitude = preferences.getString(LATITUDE, null)?.toDoubleOrNull() ?: return null
        val longitude = preferences.getString(LONGITUDE, null)?.toDoubleOrNull() ?: return null
        val label = preferences.getString(AREA_LABEL, null) ?: return null
        return WeatherArea.create(latitude, longitude, label, weatherZone(preferences.getString(AREA_TIME_ZONE, null)))
    }

    private fun initialState(): LocalWeatherState {
        val cached = area?.let { readWeather() }
        return LocalWeatherState(
            weather = cached, areaLabel = area?.label, isCached = cached != null, areaZoneId = area?.zoneId,
        )
    }

    private fun readWeather(): LocalWeather? {
        val condition = WeatherCondition.entries.find { it.name == preferences.getString(CONDITION, null) } ?: return null
        val timestamp = preferences.getString(OBSERVED_AT, null) ?: return null
        val temp = preferences.getInt(TEMPERATURE, MISSING_TEMPERATURE).takeUnless { it == MISSING_TEMPERATURE }
        val zone = weatherZone(preferences.getString(TIME_ZONE, null))
        return LocalWeather(
            condition, temp, preferences.getBoolean(DAYLIGHT, true), timestamp, zone,
            zone?.let(::readSolarDays).orEmpty(),
            weatherLatitude(preferences.getString(FORECAST_LATITUDE, null)?.toDoubleOrNull()),
            preferences.getInt(SNOW_DEPTH_CM, -1).takeIf { it >= 0 },
            preferences.getString(SNOWFALL_CM, null)?.toDoubleOrNull()?.let(::weatherSnowfallCm),
        ).takeIf(::isRecent)
    }

    private fun readSolarDays(zone: ZoneId): List<LocalSolarDay> =
        preferences.getStringSet(SOLAR_DAYS, null).orEmpty().mapNotNull { entry ->
            val sunrise = entry.substringBefore('/').toLongOrNull() ?: return@mapNotNull null
            val sunset = entry.substringAfter('/', "").toLongOrNull() ?: return@mapNotNull null
            localSolarDay(zone, sunrise, sunset)
        }.sortedBy(LocalSolarDay::date).distinctBy(LocalSolarDay::date)

    private fun saveWeather(weather: LocalWeather) = preferences.edit()
        .putString(CONDITION, weather.condition.name)
        .putInt(TEMPERATURE, weather.temperatureC ?: MISSING_TEMPERATURE)
        .putBoolean(DAYLIGHT, weather.isDay)
        .putString(OBSERVED_AT, weather.updatedAt)
        .putString(TIME_ZONE, weather.zoneId?.id)
        .putString(FORECAST_LATITUDE, weather.latitude?.toString())
        .putInt(SNOW_DEPTH_CM, weather.snowDepthCm ?: -1)
        .putString(SNOWFALL_CM, weather.snowfallCm?.toString())
        .putStringSet(SOLAR_DAYS, weather.solarDays.mapTo(mutableSetOf()) {
            "${it.sunrise.epochSecond}/${it.sunset.epochSecond}"
        })
        .apply()

    private fun readCurrent(selected: WeatherArea): LocalWeather {
        val coordinates = "latitude=${selected.latitude}&longitude=${selected.longitude}"
        val observations = "current=temperature_2m,is_day,weather_code,snow_depth,snowfall&daily=sunrise,sunset"
        val timing = "timeformat=unixtime&timezone=auto&past_days=1&forecast_days=2"
        return requestJson("$FORECAST?$coordinates&$observations&$timing").body.toLocalWeather().takeIf(::isRecent)
            ?: throw IOException("Current weather observation expired")
    }

    private fun isRecent(weather: LocalWeather): Boolean = runCatching {
        val age = System.currentTimeMillis() - Instant.parse(weather.updatedAt).toEpochMilli()
        age in -REFRESH_INTERVAL..MAX_CACHE_AGE
    }.getOrDefault(false)

    companion object {
        private const val GEOCODE = "https://geocoding-api.open-meteo.com/v1/search"
        private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
        private const val LATITUDE = "latitude"
        private const val LONGITUDE = "longitude"
        private const val AREA_LABEL = "area_label"
        private const val AREA_TIME_ZONE = "area_time_zone"
        private const val CONDITION = "condition"
        private const val TEMPERATURE = "temperature"
        private const val DAYLIGHT = "daylight"
        private const val OBSERVED_AT = "observed_at"
        private const val TIME_ZONE = "time_zone"
        private const val SOLAR_DAYS = "solar_days"
        private const val FORECAST_LATITUDE = "forecast_latitude"
        private const val SNOW_DEPTH_CM = "snow_depth_cm"
        private const val SNOWFALL_CM = "snowfall_cm"
        private const val MISSING_TEMPERATURE = Int.MIN_VALUE
        private const val FORCE_INTERVAL = 20_000L
        private const val RETRY_INTERVAL = 5 * 60_000L
        private const val REFRESH_INTERVAL = 30 * 60_000L
        private const val MAX_CACHE_AGE = 3 * 60 * 60_000L

        @Volatile private var instance: WeatherStore? = null
        fun get(context: Context): WeatherStore = instance ?: synchronized(this) {
            instance ?: WeatherStore(context.applicationContext).also { instance = it }
        }
    }
}
