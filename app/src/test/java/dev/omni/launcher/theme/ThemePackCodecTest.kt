package dev.omni.launcher.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ThemePackCodecTest {
    private val sample = ThemePack(
        schemaVersion = 1,
        metadata = ThemePackMetadata(id = "org.omni.theme.midnight", name = "Midnight"),
        palettes = ThemePackPalettes(
            light = ThemePalette("#336699", "#445566", "#667788", "#F7F9FC", "#FFFFFF"),
            dark = ThemePalette("#99CCFF", "#AABBCC", "#DDEEFF", "#101820", "#18232D")
        )
    )

    @Test
    fun roundTripsAValidDeclarativePack() {
        assertEquals(sample, ThemePackCodec.decode(ThemePackCodec.encode(sample)))
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            ThemePackCodec.validate(sample.copy(schemaVersion = 2))
        }
    }

    @Test
    fun rejectsUnsafePackIdentifiers() {
        assertThrows(IllegalArgumentException::class.java) {
            ThemePackCodec.validate(sample.copy(metadata = sample.metadata.copy(id = "../outside")))
        }
    }

    @Test
    fun rejectsMalformedColourTokens() {
        val invalid = sample.copy(
            palettes = sample.palettes.copy(
                dark = sample.palettes.dark.copy(primary = "red")
            )
        )
        assertThrows(IllegalArgumentException::class.java) { ThemePackCodec.validate(invalid) }
    }

    @Test
    fun rejectsOversizedInputBeforeDecoding() {
        assertThrows(IllegalArgumentException::class.java) {
            ThemePackCodec.decode(" ".repeat(ThemePackCodec.MAX_PACK_BYTES + 1))
        }
    }

    @Test
    fun rejectsUnknownFields() {
        val source = ThemePackCodec.encode(sample).replace(
            "\"schema_version\": 1,",
            "\"schema_version\": 1,\\n  \"run_script\": \"not-supported\","
        )
        assertThrows(IllegalArgumentException::class.java) { ThemePackCodec.decode(source) }
    }

    @Test
    fun listingSkipsDamagedOversizedAndMismatchedFiles() {
        val directory = Files.createTempDirectory("omni-theme-list").toFile()
        try {
            File(directory, "${sample.metadata.id}.json").writeText(ThemePackCodec.encode(sample))
            File(directory, "broken.json").writeText("{not-json")
            File(directory, "oversized.json").writeText(" ".repeat(ThemePackCodec.MAX_PACK_BYTES + 1))
            File(directory, "wrong-name.json").writeText(
                ThemePackCodec.encode(sample.copy(metadata = sample.metadata.copy(id = "different-id")))
            )

            assertEquals(listOf(sample.metadata), listThemePackMetadata(directory))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun listingMissingDirectoryReturnsEmpty() {
        val directory = Files.createTempDirectory("omni-theme-missing").toFile()
        try {
            val child = File(directory, "not-created")
            assertEquals(emptyList<ThemePackMetadata>(), listThemePackMetadata(child))
        } finally {
            directory.deleteRecursively()
        }
    }
}
