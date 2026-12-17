package dev.omni.launcher.preset

import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchVisibilityTest {
    private val json = Json

    @Test
    fun legacyComponentsKeepSearchVisibleByDefault() {
        val component = json.decodeFromString<LayoutComponent>(\"\\\"type\\\":\\\"list\\\"\")

        assertTrue(component.showSearch)
    }

    @Test
    fun presetsCanExplicitlyHideSearch() {
        val component = json.decodeFromString<LayoutComponent>(
            \"\\\"type\\\":\\\"grid\\\",\\\"show_search\\\":false\"
        )

        assertFalse(component.showSearch)
    }
}
