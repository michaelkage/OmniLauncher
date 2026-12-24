package dev.omni.launcher.apps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class WeatherRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lat = prefs.getString(KEY_LAT, null)?.toDoubleOrNull() ?: return Result.success()
        val lon = prefs.getString(KEY_LON, null)?.toDoubleOrNull() ?: return Result.success()
        return runCatching {
            val weather = WeatherService.fetch(lat, lon)
            prefs.edit()
                .putString(KEY_WEATHER_TEMP, weather.temperatureC.toString())
                .putString(KEY_WEATHER_CODE, weather.description)
                .putLong(KEY_WEATHER_UPDATED, System.currentTimeMillis())
                .apply()
        }.fold({ Result.success() }, { Result.retry() })
    }

    companion object {
        const val PREFS = "omni_weather"
        const val KEY_LAT = "latitude"
        const val KEY_LON = "longitude"
        const val KEY_WEATHER_TEMP = "temperature_c"
        const val KEY_WEATHER_CODE = "description"
        const val KEY_WEATHER_UPDATED = "updated_at"
        private const val UNIQUE_WORK = "omni_weather_refresh"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<WeatherRefreshWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
        }
    }
}

data class WeatherSnapshot(val temperatureC: Double, val description: String)

object WeatherService {
    fun fetch(latitude: Double, longitude: Double): WeatherSnapshot {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        val url = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code")
        val connection = url.openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.requestMethod = "GET"
        try {
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val root = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject
            val current = root["current"]!!.jsonObject
            val temperature = current["temperature_2m"]!!.jsonPrimitive.content.toDouble()
            val code = current["weather_code"]!!.jsonPrimitive.content.toInt()
            return WeatherSnapshot(temperature, weatherDescription(code))
        } finally {
            connection.disconnect()
        }
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Mostly clear"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Weather"
    }
}
