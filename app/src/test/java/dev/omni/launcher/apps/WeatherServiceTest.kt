package dev.omni.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherServiceTest {
    @Test
    fun parsesWeatherSnapshotAndMapsWeatherCode() {
        val snapshot = WeatherService.parseWeather("""{"current":{"temperature_2m":28.4,"weather_code":61}}""")
        assertEquals(28.4, snapshot.temperatureC, 0.0)
        assertEquals("Rain", snapshot.description)
    }

    @Test
    fun parsesGeocodedCityAndCoordinates() {
        val city = WeatherService.parseGeocodedCity("""{"results":[{"name":"Lagos","country":"Nigeria","latitude":6.5244,"longitude":3.3792}]}""")
        assertEquals("Lagos", city.name)
        assertEquals("Nigeria", city.country)
        assertEquals(6.5244, city.latitude, 0.00001)
        assertEquals(3.3792, city.longitude, 0.00001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyCitySearchResults() {
        WeatherService.parseGeocodedCity("""{"results":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfRangeCityCoordinates() {
        WeatherService.parseGeocodedCity("""{"results":[{"name":"Bad","latitude":120,"longitude":3}]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCityResponseWithMissingCoordinates() {
        WeatherService.parseGeocodedCity("""{"results":[{"name":"Lagos","country":"Nigeria"}]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWeatherResponseWithoutCurrentConditions() {
        WeatherService.parseWeather("""{"hourly":{}}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWeatherResponseWithNonFiniteTemperature() {
        WeatherService.parseWeather("""{"current":{"temperature_2m":"NaN","weather_code":0}}""")
    }
}
