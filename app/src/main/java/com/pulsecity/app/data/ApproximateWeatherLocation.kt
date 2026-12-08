package com.pulsecity.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal object ApproximateWeatherLocation {
    fun hasPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(context,
        Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    suspend fun read(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        return try {
            if (!LocationManagerCompat.isLocationEnabled(manager)) return null
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
            }.filter { LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it) }
            val previous = (providers + LocationManager.PASSIVE_PROVIDER)
                .mapNotNull(manager::getLastKnownLocation)
                .maxByOrNull(Location::getElapsedRealtimeNanos)
            val maxAgeNanos = 15L * 60 * 1_000_000_000
            if (previous != null && SystemClock.elapsedRealtimeNanos() - previous.elapsedRealtimeNanos in 0..maxAgeNanos) {
                return previous
            }
            val provider = providers.firstOrNull() ?: return null
            withTimeoutOrNull(7_000L) {
                suspendCancellableCoroutine { result ->
                    val cancel = CancellationSignal()
                    result.invokeOnCancellation { cancel.cancel() }
                    LocationManagerCompat.getCurrentLocation(manager, provider, cancel,
                        ContextCompat.getMainExecutor(context)) { latest -> result.resume(latest) }
                }
            }
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
