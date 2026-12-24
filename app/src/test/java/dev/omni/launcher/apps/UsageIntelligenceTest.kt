package dev.omni.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageIntelligenceTest {
    @Test
    fun ranksByUsageAndAllocatesTwoLargeFourMediumTiles() {
        val packages = (0 until 8).map { "dev.test.app$it" }
        val now = 10_000_000L
        val usage = packages.mapIndexed { index, packageName ->
            packageName to AppUsageSignal(
                packageName = packageName,
                foregroundMillis = (8 - index) * 60_000L,
                lastUsedEpochMillis = now - index * 1_000L
            )
        }.toMap()

        val ranked = UsageIntelligence.rankPackages(packages, usage, now)
        assertEquals(packages[0], ranked[0].packageName)
        assertEquals(AdaptiveTileSize.LARGE, ranked[0].tileSize)
        assertEquals(AdaptiveTileSize.LARGE, ranked[1].tileSize)
        repeat(4) { assertEquals(AdaptiveTileSize.MEDIUM, ranked[it + 2].tileSize) }
        assertEquals(AdaptiveTileSize.SMALL, ranked[6].tileSize)
    }

    @Test
    fun missingUsagePreservesCatalogueOrderAndUsesSmallTiles() {
        val packages = listOf("first", "second")
        val ranked = UsageIntelligence.rankPackages(packages, emptyMap(), 10_000L)
        assertEquals(packages, ranked.map { it.packageName })
        assertEquals(listOf(AdaptiveTileSize.SMALL, AdaptiveTileSize.SMALL), ranked.map { it.tileSize })
    }

    @Test
    fun pinnedAppWinsRanking() {
        val packages = listOf("heavy", "pinned")
        val usage = mapOf(
            "heavy" to AppUsageSignal("heavy", 60 * 60_000L, 9_000L),
            "pinned" to AppUsageSignal("pinned", 0L, 0L, pinned = true)
        )
        assertEquals("pinned", UsageIntelligence.rankPackages(packages, usage, 10_000L).first().packageName)
    }
    @Test
    fun pinnedAppWithoutUsageHistoryStillGetsPriorityAndLargeTile() {
        val ranked = UsageIntelligence.rankPackages(
            listOf("frequent", "pinned"),
            mapOf(
                "frequent" to AppUsageSignal("frequent", 3_600_000L, 9_000L),
                "pinned" to AppUsageSignal("pinned", 0L, 0L, pinned = true)
            ),
            nowEpochMillis = 10_000L
        )
        assertEquals("pinned", ranked.first().packageName)
        assertEquals(AdaptiveTileSize.LARGE, ranked.first().tileSize)
    }

}
