package me.avinas.tempo.data.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GamificationLevelBadgeXpTest {
    @Test
    fun levelBadgeRewardsReachStableXpAtEveryTierBoundary() {
        val definitions = GamificationEngine.ALL_BADGE_DEFINITIONS.filter { it.category == "LEVEL" }
        val bases = definitions.flatMap { definition ->
            GamificationEngine.starThresholds(definition).flatMap { level ->
                val threshold = GamificationEngine.cumulativeXpForLevel(level)
                listOf(threshold - 1, threshold, threshold + 1)
            }
        }.plus(0L).distinct().sorted()

        var previousXp = 0L
        for (base in bases) {
            val state = GamificationEngine.resolveLevelBadgeXp(base)
            val bonus = definitions.sumOf { definition ->
                GamificationEngine.getBadgeXpContribution(
                    definition.badgeId,
                    GamificationEngine.computeStars(state.level, definition),
                )
            }
            assertEquals(base + bonus, state.totalXp)
            assertEquals(GamificationEngine.computeLevel(state.totalXp), state.level)
            assertTrue(state.totalXp >= previousXp)
            previousXp = state.totalXp
        }
    }

    @Test
    fun levelBadgeCannotBootstrapItsOwnUnlock() {
        val threshold = GamificationEngine.cumulativeXpForLevel(5)
        assertEquals(4, GamificationEngine.resolveLevelBadgeXp(threshold - 1).level)
        assertEquals(5, GamificationEngine.resolveLevelBadgeXp(threshold).level)
        assertEquals(0L, GamificationEngine.resolveLevelBadgeXp(0).totalXp)
    }
}
