package dev.omni.launcher.preset

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherActionRegistryTest {
    @Test
    fun exposesOnlyExplicitPlatformActions() {
        assertEquals(setOf("open_alarms", "open_calendar"), LauncherActionRegistry.supportedActions)
    }
}
