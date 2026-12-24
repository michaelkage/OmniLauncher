package dev.omni.launcher.apps

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import java.time.ZonedDateTime

data class AppUsageSignal(
    val packageName: String,
    val foregroundMillis: Long,
    val lastUsedEpochMillis: Long,
    val pinned: Boolean = false
)

enum class AdaptiveTileSize { LARGE, MEDIUM, SMALL }

data class RankedLaunchableApp(
    val app: LaunchableApp,
    val score: Double,
    val tileSize: AdaptiveTileSize
)

object UsageIntelligence {
    private const val RESET_HOUR = 4
    private const val RECENCY_HALF_LIFE_MILLIS = 6.0 * 60 * 60 * 1_000
    private const val USAGE_WEIGHT = 1.0
    private const val RECENCY_WEIGHT = 0.35

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    /** Reads only today's local 04:00-to-now usage totals; never persists or transmits them. */
    fun readToday(context: Context, now: ZonedDateTime = ZonedDateTime.now()): Map<String, AppUsageSignal> {
        if (!hasUsageAccess(context)) return emptyMap()
        val zone = now.zone
        val todayReset = now.toLocalDate().atTime(RESET_HOUR, 0).atZone(zone)
        val start = if (now.isBefore(todayReset)) todayReset.minusDays(1) else todayReset
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val stats = runCatching {
            manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                start.toInstant().toEpochMilli(),
                now.toInstant().toEpochMilli()
            ).orEmpty()
        }.getOrDefault(emptyList())
        return stats.groupBy { it.packageName }
            .mapValues { (packageName, buckets) ->
                AppUsageSignal(
                    packageName = packageName,
                    foregroundMillis = buckets.sumOf { it.totalTimeInForeground },
                    lastUsedEpochMillis = buckets.maxOfOrNull { it.lastTimeUsed } ?: 0L
                )
            }
            .filterValues { it.foregroundMillis > 0L || it.lastUsedEpochMillis > 0L }
    }

    fun rank(
        apps: List<LaunchableApp>,
        usage: Map<String, AppUsageSignal>,
        nowEpochMillis: Long = System.currentTimeMillis(),
        largeCount: Int = 2,
        mediumCount: Int = 4
    ): List<RankedLaunchableApp> {
        val rankedPackages = rankPackages(
            apps.map { it.packageName }, usage, nowEpochMillis, largeCount, mediumCount
        ).associateBy { it.packageName }
        return apps.mapNotNull { app ->
            rankedPackages[app.packageName]?.let { RankedLaunchableApp(app, it.score, it.tileSize) }
        }.sortedBy { rankedPackages[it.app.packageName]?.let { rank -> rank.rank } ?: Int.MAX_VALUE }
    }

    data class RankedPackage(
        val packageName: String,
        val rank: Int,
        val score: Double,
        val tileSize: AdaptiveTileSize
    )

    /** Pure ranking API used by tests and the Rust parity boundary. */
    fun rankPackages(
        packages: List<String>,
        usage: Map<String, AppUsageSignal>,
        nowEpochMillis: Long,
        largeCount: Int = 2,
        mediumCount: Int = 4
    ): List<RankedPackage> {
        val ranked = packages.mapIndexed { index, packageName ->
            val signal = usage[packageName]
            val usageMinutes = (signal?.foregroundMillis ?: 0L).coerceAtLeast(0L) / 60_000.0
            val age = (nowEpochMillis - (signal?.lastUsedEpochMillis ?: 0L)).coerceAtLeast(0L)
            val recency = if (signal == null) 0.0 else Math.pow(2.0, -age / RECENCY_HALF_LIFE_MILLIS)
            val score = kotlin.math.ln1p(usageMinutes) * USAGE_WEIGHT +
                recency * RECENCY_WEIGHT +
                if (signal?.pinned == true) 1_000_000.0 else 0.0
            Triple(index, packageName, score)
        }.sortedWith(compareByDescending<Triple<Int, String, Double>> { it.third }.thenBy { it.first })

        return ranked.mapIndexed { rank, (_, packageName, score) ->
            val size = when {
                usage.isEmpty() || packageName !in usage -> AdaptiveTileSize.SMALL
                rank < largeCount -> AdaptiveTileSize.LARGE
                rank < largeCount + mediumCount -> AdaptiveTileSize.MEDIUM
                else -> AdaptiveTileSize.SMALL
            }
            RankedPackage(packageName, rank, score, size)
        }
    }
}
