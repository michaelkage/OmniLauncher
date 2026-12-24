package dev.omni.launcher.apps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat

object WeatherLocation {
    fun saveCurrentLocationIfPermitted(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return false
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val location = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .asSequence()
            .filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
            .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
            .maxByOrNull { it.time } ?: return false
        context.getSharedPreferences(WeatherRefreshWorker.PREFS, Context.MODE_PRIVATE).edit()
            .putString(WeatherRefreshWorker.KEY_LAT, location.latitude.toString())
            .putString(WeatherRefreshWorker.KEY_LON, location.longitude.toString())
            .putString("location_mode", "device")
            .apply()
        return true
    }
}
