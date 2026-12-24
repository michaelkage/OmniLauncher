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

    private fun fixture(name: String): String =
        javaClass.getResourceAsStream("/preset-fixtures/$name")!!
            .bufferedReader().use { it.readText() }

    @Test
    fun sharedValidFixtureDecodesAndPassesKotlinValidation() {
        val document = json.decodeFromString<PresetDocument>(fixture("valid-nested.json"))

        assertEquals(1, document.schemaVersion)
        assertEquals("shared-fixture", document.metadata.id)
        assertEquals("vertical_scroll_stack", document.layout.type)
        assertEquals(listOf("clock_widget", "date_widget", "stack"), document.layout.components.map { it.type })
        assertEquals("grid", document.layout.components[2].children.single().type)
        assertFalse(document.layout.components[2].children.single().showSearch)
        assertTrue(PresetDocumentValidator.validate(document).isEmpty())
    }

    @Test
    fun sharedInvalidComponentFixtureIsRejectedByKotlinValidation() {
        val document = json.decodeFromString<PresetDocument>(fixture("invalid-component.json"))
        val issues = PresetDocumentValidator.validate(document)

        assertTrue(issues.any { it.path == "$.layout_hierarchy.components[0].type" })
    }

    @Test
    fun negativeNumericValuesAreDecodedAndRejectedSemantically() {
        val negativeColumns = fixture("valid-nested.json")
            .replace("\"columns\": 4", "\"columns\": -1")
        val columnsDocument = json.decodeFromString<PresetDocument>(negativeColumns)
        assertTrue(PresetDocumentValidator.validate(columnsDocument)
            .any { it.path.endsWith(".columns") })

        val negativePadding = fixture("valid-nested.json")
            .replace("\"top\": 12", "\"top\": -1")
        val paddingDocument = json.decodeFromString<PresetDocument>(negativePadding)
        assertTrue(PresetDocumentValidator.validate(paddingDocument)
            .any { it.path == "$.layout_hierarchy.padding" })
    }
}
