package dev.omni.launcher.preset

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetSchemaFixtureTest {
    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        coerceInputValues = false
    }

    @Test
    fun sharedValidFixtureDecodesWithNestedComponentsAndDefaults() {
        val source = javaClass.getResourceAsStream("/preset-fixtures/valid-nested.json")!!
            .bufferedReader().use { it.readText() }
        val document = json.decodeFromString<PresetDocument>(source)

        assertEquals(1, document.schemaVersion)
        assertEquals("shared-fixture", document.metadata.id)
        assertEquals("vertical_scroll_stack", document.layout.type)
        assertEquals(listOf("clock_widget", "stack"), document.layout.components.map { it.type })
        assertEquals("grid", document.layout.components[1].children.single().type)
        assertFalse(document.layout.components[1].children.single().showSearch.not())
    }

    @Test
    fun sharedInvalidSemanticFixtureStillDecodesForValidatorParity() {
        val source = javaClass.getResourceAsStream("/preset-fixtures/invalid-component.json")!!
            .bufferedReader().use { it.readText() }
        val document = json.decodeFromString<PresetDocument>(source)

        assertEquals("unregistered_component", document.layout.components.single().type)
        assertTrue(document.layout.components.isNotEmpty())
    }
}
