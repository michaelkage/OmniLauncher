package dev.omni.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureActionsTest {
    @Test
    fun resolvesOnlySwipesThatReachThreshold() {
        assertEquals("open_search", resolveHorizontalSwipeAction(-90f, 72f, "open_search", "open_settings"))
        assertEquals("open_settings", resolveHorizontalSwipeAction(90f, 72f, "open_search", "open_settings"))
        assertNull(resolveHorizontalSwipeAction(71.9f, 72f, "open_search", "open_settings"))
        assertNull(resolveHorizontalSwipeAction(-71.9f, 72f, "open_search", "open_settings"))
    }

    @Test
    fun rejectsInvalidDistanceAndThreshold() {
        assertNull(resolveHorizontalSwipeAction(Float.NaN, 72f, "open_search", "open_settings"))
        assertNull(resolveHorizontalSwipeAction(100f, Float.POSITIVE_INFINITY, "open_search", "open_settings"))
        assertNull(resolveHorizontalSwipeAction(100f, 0f, "open_search", "open_settings"))
    }

    @Test
    fun sanitizesUnknownOrNullActionsToNoOp() {
        assertEquals("none", sanitizeGestureAction(null))
        assertEquals("none", sanitizeGestureAction("launch_arbitrary_intent"))
        assertEquals("open_settings", sanitizeGestureAction("open_settings"))
        assertEquals("none", resolveHorizontalSwipeAction(-90f, 72f, "tampered", "open_settings"))
    }
}
