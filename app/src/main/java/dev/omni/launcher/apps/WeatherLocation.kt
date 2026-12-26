package dev.omni.launcher.apps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import kotlin.coroutines.resume

object WeatherLocation {
    private const val MAX_CACHE_AGE_MS = 6L * 60L * 60L * 1000L

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun saveLastKnownLocationIfPermitted(context: Context): Boolean {
        if (!hasPermission(context)) return false
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val now = System.currentTimeMillis()
        val location = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .asSequence()
            .filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .filter { it.time > 0L && now - it.time in 0..MAX_CACHE_AGE_MS }
            .maxByOrNull { it.time } ?: return false
        save(context, location.latitude, location.longitude, "device")
        return true
    }

    suspend fun refreshCurrentLocation(context: Context): Boolean {
        if (!hasPermission(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return saveLastKnownLocationIfPermitted(context)
        }
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
            ?: return saveLastKnownLocationIfPermitted(context)
        val signal = CancellationSignal()
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                manager.getCurrentLocation(provider, signal, Executor { it.run() }) { location ->
                    if (continuation.isActive) {
                        if (location != null) {
                            save(context, location.latitude, location.longitude, "device")
                            continuation.resume(true)
                        } else continuation.resume(saveLastKnownLocationIfPermitted(context))
                    }
                }
            } catch (_: SecurityException) {
                if (continuation.isActive) continuation.resume(false)
            } catch (_: RuntimeException) {
                if (continuation.isActive) continuation.resume(saveLastKnownLocationIfPermitted(context))
            }
        }
    }

    fun saveCity(context: Context, city: GeocodedCity) {
        save(context, city.latitude, city.longitude, "city")
        context.getSharedPreferences(WeatherRefreshWorker.PREFS, Context.MODE_PRIVATE).edit()
            .putString(WeatherRefreshWorker.KEY_CITY, listOf(city.name, city.country).filter { it.isNotBlank() }.joinToString(", "))
            .apply()
    }

    private fun save(context: Context, latitude: Double, longitude: Double, mode: String) {
        context.getSharedPreferences(WeatherRefreshWorker.PREFS, Context.MODE_PRIVATE).edit()
            .putString(WeatherRefreshWorker.KEY_LAT, latitude.toString())
            .putString(WeatherRefreshWorker.KEY_LON, longitude.toString())
            .putString(WeatherRefreshWorker.KEY_LOCATION_MODE, mode)
            .apply()
    }
}
