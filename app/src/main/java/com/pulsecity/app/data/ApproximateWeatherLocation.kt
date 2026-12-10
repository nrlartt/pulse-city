package com.pulsecity.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal sealed interface WeatherLocationResult {
    data class Found(val location: Location) : WeatherLocationResult
    data object PermissionRequired : WeatherLocationResult
    data object LocationOff : WeatherLocationResult
    data object Unavailable : WeatherLocationResult
}

internal object ApproximateWeatherLocation {
    private const val RECENT_FIX_NANOS = 15L * 60 * 1_000_000_000
    private const val CURRENT_REQUEST_TIMEOUT_MS = 18_000L
    private const val GNSS_FALLBACK_DELAY_MS = 5_000L

    fun hasPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(context,
        Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun read(context: Context): WeatherLocationResult {
        if (!hasPermission(context)) return WeatherLocationResult.PermissionRequired
        val manager = context.getSystemService(LocationManager::class.java) ?: return WeatherLocationResult.Unavailable
        if (!LocationManagerCompat.isLocationEnabled(manager)) return WeatherLocationResult.LocationOff

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.GPS_PROVIDER)
        }.filter { provider ->
            providerCall { LocationManagerCompat.hasProvider(manager, provider) && manager.isProviderEnabled(provider) } == true
        }
        val previous = (providers + LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { provider -> providerCall { manager.getLastKnownLocation(provider) } }
            .filter { it.isRecentFix() }
            .maxByOrNull(Location::getElapsedRealtimeNanos)
        val location = previous ?: withTimeoutOrNull(CURRENT_REQUEST_TIMEOUT_MS) {
            currentLocation(context, manager, providers)
        }
        return when {
            !hasPermission(context) -> WeatherLocationResult.PermissionRequired
            !LocationManagerCompat.isLocationEnabled(manager) -> WeatherLocationResult.LocationOff
            location != null -> WeatherLocationResult.Found(location)
            else -> WeatherLocationResult.Unavailable
        }
    }

    private suspend fun currentLocation(context: Context, manager: LocationManager, providers: List<String>): Location? = coroutineScope {
        val updates = Channel<Location?>(providers.size)
        val requests = providers.map { provider ->
            launch {
                // Android coarsens GNSS results for this permission. Prefer network fixes before starting the sensor.
                if (provider == LocationManager.GPS_PROVIDER && providers.size > 1) delay(GNSS_FALLBACK_DELAY_MS)
                updates.trySend(currentFix(context, manager, provider))
            }
        }
        try {
            repeat(providers.size) {
                updates.receive()?.let { return@coroutineScope it }
            }
            null
        } finally {
            requests.forEach { it.cancel() }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentFix(context: Context, manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { result ->
            val cancel = CancellationSignal()
            result.invokeOnCancellation { cancel.cancel() }
            val registered = providerCall {
                LocationManagerCompat.getCurrentLocation(manager, provider, cancel, ContextCompat.getMainExecutor(context)) { fix ->
                    result.resume(fix?.takeIf { it.isRecentFix() })
                }
                true
            }
            if (registered == null) result.resume(null)
        }

    private fun Location.isRecentFix(): Boolean = latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
        elapsedRealtimeNanos > 0L && SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos in 0..RECENT_FIX_NANOS

    private inline fun <T> providerCall(call: () -> T): T? = try {
        call()
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: OperationCanceledException) {
        null
    }
}
