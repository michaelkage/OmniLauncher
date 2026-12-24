package dev.omni.launcher.preset

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/**
 * Platform actions are deliberately allowlisted. Preset data can select an action ID,
 * but cannot provide an arbitrary intent, component, URI, or executable payload.
 */
object LauncherActionRegistry {
    val supportedActions: Set<String> = setOf("open_alarms", "open_calendar")

    fun perform(context: Context, actionId: String): Boolean {
        val intent = when (actionId) {
            "open_alarms" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            "open_calendar" -> Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
            else -> return false
        }
        if (intent.resolveActivity(context.packageManager) == null) return false
        return runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
