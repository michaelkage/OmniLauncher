package dev.omni.launcher.preset

import org.junit.Assert.assertEquals
import org.junit.Test

class AppOrderingTest {
    @Test
    fun alphabeticalBehaviorSortsLabelsWithoutCaseSensitivity() {
        val apps = listOf("YouTube", "calendar", "Browser", "camera")

        assertEquals(
            listOf("Browser", "calendar", "camera", "YouTube"),
            orderApps(apps, "alphabetical") { it }
        )
    }

    @Test
    fun unspecifiedBehaviorPreservesLauncherOrder() {
        val apps = listOf("YouTube", "calendar", "Browser")

        assertEquals(apps, orderApps(apps, null) { it })
        assertEquals(apps, orderApps(apps, "recent") { it })
    }
}
