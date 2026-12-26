package dev.omni.launcher

/**
 * Resolves a completed horizontal swipe to its configured action.
 * The threshold is supplied in pixels by the Compose density-aware caller.
 */
internal fun resolveHorizontalSwipeAction(
    distancePx: Float,
    thresholdPx: Float,
    swipeLeftAction: String,
    swipeRightAction: String
): String? {
    if (!distancePx.isFinite() || !thresholdPx.isFinite() || thresholdPx <= 0f) return null
    return when {
        distancePx <= -thresholdPx -> sanitizeGestureAction(swipeLeftAction)
        distancePx >= thresholdPx -> sanitizeGestureAction(swipeRightAction)
        else -> null
    }
}

internal val allowedGestureActions = setOf(
    "none",
    "open_search",
    "open_settings",
    "toggle_adaptive_tiles",
    "next_preset"
)

internal fun sanitizeGestureAction(action: String?): String =
    action?.takeIf { it in allowedGestureActions } ?: "none"
