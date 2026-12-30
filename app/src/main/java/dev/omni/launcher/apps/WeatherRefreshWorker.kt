package dev.omni.launcher.apps

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class WeatherRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val weatherPrefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var failed = false

        // Dashboard network data is refreshed in one persistent, connectivity-constrained job.
        try {
            val rates = withContext(Dispatchers.IO) { CurrencyRates.fetchDisplayedRates() }
            weatherPrefs.edit()
                .putString(KEY_CURRENCY_RATES, kotlinx.serialization.json.buildJsonObject {
                    rates.forEach { (code, rate) -> put(code, kotlinx.serialization.json.JsonPrimitive(rate)) }
                }.toString())
                .putLong(KEY_CURRENCY_UPDATED, System.currentTimeMillis())
                .apply()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }

        val lat = weatherPrefs.getString(KEY_LAT, null)?.toDoubleOrNull()
        val lon = weatherPrefs.getString(KEY_LON, null)?.toDoubleOrNull()
        if (lat != null && lon != null && (weatherPrefs.getString(KEY_LOCATION_MODE, "city") != "device" || WeatherLocation.hasPermission(applicationContext))) {
            try {
                val weather = withContext(Dispatchers.IO) { WeatherService.fetch(lat, lon) }
                weatherPrefs.edit()
                    .putString(KEY_WEATHER_TEMP, weather.temperatureC.toString())
                    .putString(KEY_WEATHER_CODE, weather.description)
                    .putLong(KEY_WEATHER_UPDATED, System.currentTimeMillis())
                    .apply()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            }
        }
        return if (failed) Result.retry() else Result.success()
    }

    companion object {
        const val PREFS = "omni_weather"
        const val KEY_LAT = "latitude"
        const val KEY_LON = "longitude"
        const val KEY_CITY = "city"
        const val KEY_LOCATION_MODE = "location_mode"
        const val KEY_WEATHER_TEMP = "temperature_c"
        const val KEY_WEATHER_CODE = "description"
        const val KEY_WEATHER_UPDATED = "updated_at"
        const val KEY_CURRENCY_RATES = "currency_rates"
        const val KEY_CURRENCY_UPDATED = "currency_updated_at"
        private const val UNIQUE_WORK = "omni_dashboard_refresh"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val request = PeriodicWorkRequestBuilder<WeatherRefreshWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            val manager = WorkManager.getInstance(context.applicationContext)
            manager.enqueueUniqueWork("omni_dashboard_refresh_now", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<WeatherRefreshWorker>().setConstraints(constraints).build())
            manager.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
        }
    }
}

data class WeatherSnapshot(val temperatureC: Double, val description: String)

data class GeocodedCity(val name: String, val country: String, val latitude: Double, val longitude: Double)

object WeatherService {
    fun geocode(city: String): GeocodedCity {
        val term = city.trim()
        require(term.length in 2..80) { "Enter a city name between 2 and 80 characters." }
        val url = java.net.URL("https://geocoding-api.open-meteo.com/v1/search?name=${java.net.URLEncoder.encode(term, "UTF-8")}&count=1&language=en&format=json")
        val connection = url.openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        try {
            check(connection.responseCode == 200) { "City search is temporarily unavailable." }
            return parseGeocodedCity(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }
    }

    fun fetch(latitude: Double, longitude: Double): WeatherSnapshot {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        val url = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=$latitude&longitude=$longitude&current=temperature_2m,weather_code")
        val connection = url.openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.requestMethod = "GET"
        try {
            check(connection.responseCode == 200) { "Weather service returned HTTP ${connection.responseCode}." }
            return parseWeather(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }
    }

    internal fun parseGeocodedCity(payload: String): GeocodedCity {
        val root = Json.parseToJsonElement(payload).jsonObject
        val first = root["results"] as? kotlinx.serialization.json.JsonArray
        val item = first?.firstOrNull()?.jsonObject
            ?: throw IllegalArgumentException("No matching city found.")
        val name = item["name"]?.jsonPrimitive?.content?.trim().orEmpty()
        val latitude = item["latitude"]?.jsonPrimitive?.content?.toDoubleOrNull()
            ?: throw IllegalArgumentException("City response is missing valid latitude.")
        val longitude = item["longitude"]?.jsonPrimitive?.content?.toDoubleOrNull()
            ?: throw IllegalArgumentException("City response is missing valid longitude.")
        require(name.isNotBlank()) { "City response is missing a name." }
        require(latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Invalid city coordinates." }
        return GeocodedCity(name, item["country"]?.jsonPrimitive?.content.orEmpty(), latitude, longitude)
    }

    internal fun parseWeather(payload: String): WeatherSnapshot {
        val root = Json.parseToJsonElement(payload).jsonObject
        val current = root["current"]?.jsonObject
            ?: throw IllegalArgumentException("Weather response is missing current conditions.")
        val temperature = current["temperature_2m"]?.jsonPrimitive?.content?.toDoubleOrNull()
            ?: throw IllegalArgumentException("Weather response is missing a valid temperature.")
        val code = current["weather_code"]?.jsonPrimitive?.content?.toIntOrNull()
            ?: throw IllegalArgumentException("Weather response is missing a valid condition code.")
        require(temperature.isFinite()) { "Invalid temperature." }
        return WeatherSnapshot(temperature, weatherDescription(code))
    }

    private fun weatherDescription(code: Int): String = when (code) {
        0 -> "Clear"; 1, 2 -> "Mostly clear"; 3 -> "Cloudy"; 45, 48 -> "Fog"
        51, 53, 55 -> "Drizzle"; 61, 63, 65 -> "Rain"; 71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"; 95, 96, 99 -> "Thunderstorm"; else -> "Weather"
    }
}
