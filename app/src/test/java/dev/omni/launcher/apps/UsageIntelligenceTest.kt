package dev.omni.launcher.apps

import android.graphics.drawable.ColorDrawable
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageIntelligenceTest {
    private fun app(name: String) = LaunchableApp(
        label = name,
        packageName = "dev.test.$name",
        activityName = "$name.Main",
        icon = ColorDrawable()
    )

    @Test
    fun ranksByUsageAndAllocatesTwoLargeFourMediumTiles() {
        val apps = (0 until 8).map { app("app$it") }
        val now = 10_000_000L
        val usage = apps.mapIndexed { index, item ->
            item.packageName to AppUsageSignal(
                packageName = item.packageName,
                foregroundMillis = (8 - index) * 60_000L,
                lastUsedEpochMillis = now - index * 1_000L
            )
        }.toMap()

        val ranked = UsageIntelligence.rank(apps, usage, now)
        assertEquals("app0", ranked[0].app.label)
        assertEquals(AdaptiveTileSize.LARGE, ranked[0].tileSize)
        assertEquals(AdaptiveTileSize.LARGE, ranked[1].tileSize)
        repeat(4) { assertEquals(AdaptiveTileSize.MEDIUM, ranked[it + 2].tileSize) }
        assertEquals(AdaptiveTileSize.SMALL, ranked[6].tileSize)
    }

    @Test
    fun missingUsagePreservesCatalogueOrderAndUsesSmallTiles() {
        val apps = listOf(app("first"), app("second"))
        val ranked = UsageIntelligence.rank(apps, emptyMap(), 10_000L)
        assertEquals(apps, ranked.map { it.app })
        assertEquals(listOf(AdaptiveTileSize.SMALL, AdaptiveTileSize.SMALL), ranked.map { it.tileSize })
    }

    @Test
    fun pinnedAppWinsRanking() {
        val apps = listOf(app("heavy"), app("pinned"))
        val usage = mapOf(
            apps[0].packageName to AppUsageSignal(apps[0].packageName, 60 * 60_000L, 9_000L),
            apps[1].packageName to AppUsageSignal(apps[1].packageName, 0L, 0L, pinned = true)
        )
        assertEquals("pinned", UsageIntelligence.rank(apps, usage, 10_000L).first().app.label)
    }
}
