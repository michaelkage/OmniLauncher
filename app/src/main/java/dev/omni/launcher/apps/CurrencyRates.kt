package dev.omni.launcher.apps

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Small, bounded currency snapshot fetcher. Call from Dispatchers.IO only.
 * The public endpoint returns the full USD base-rate table; the UI chooses
 * which currencies to surface and never blocks the main thread.
 */
object CurrencyRates {
    private const val ENDPOINT = "https://open.er-api.com/v6/latest/USD"
    private val displayedCurrencies = listOf("NGN", "EUR", "GBP", "JPY")

    fun fetchDisplayedRates(): Map<String, Double> {
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Accept", "application/json")
        }
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Currency service returned HTTP ${connection.responseCode}"
            }
            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            return parseDisplayedRates(payload)
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseDisplayedRates(payload: String): Map<String, Double> {
        val root = Json.parseToJsonElement(payload).jsonObject
        check(root["result"]?.jsonPrimitive?.content == "success") {
            "Currency service did not return rates."
        }
        val rates = root.getValue("rates").jsonObject
        return displayedCurrencies.mapNotNull { code ->
            rates[code]?.let { code to it.jsonPrimitive.double }
        }.toMap()
    }
}
