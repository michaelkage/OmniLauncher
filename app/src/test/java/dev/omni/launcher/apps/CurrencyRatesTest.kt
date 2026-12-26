package dev.omni.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyRatesTest {
    @Test
    fun parsesSupportedCurrenciesAndIgnoresUnrequestedRates() {
        val rates = CurrencyRates.parseDisplayedRates(
            """{"result":"success","rates":{"USD":1.0,"NGN":1550.25,"EUR":0.92,"GBP":0.79,"JPY":149.5,"CAD":1.35}}"""
        )
        assertEquals(mapOf("NGN" to 1550.25, "EUR" to 0.92, "GBP" to 0.79, "JPY" to 149.5), rates)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsUnsuccessfulCurrencyResponse() {
        CurrencyRates.parseDisplayedRates("""{"result":"error","rates":{}}""")
    }
}
