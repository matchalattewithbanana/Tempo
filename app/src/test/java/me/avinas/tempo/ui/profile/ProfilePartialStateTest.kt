package me.avinas.tempo.ui.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilePartialStateTest {
    @Test
    fun independentSectionsDoNotWaitForLevel() {
        assertTrue(ProfileUiState().isLoading)
        assertFalse(ProfileUiState(badgesLoaded = true).isLoading)
        assertFalse(ProfileUiState(challengesLoaded = true).isLoading)
        assertFalse(ProfileUiState(levelLoaded = true).isLoading)
        assertFalse(ProfileUiState(problems = setOf(ProfileProblem.LEVEL)).isLoading)
    }

    @Test
    fun challengeFailureDoesNotLookLikeAnEmptyDay() {
        assertFalse(ProfileUiState().canShowEmptyChallenges)
        val loaded = ProfileUiState(challengesLoaded = true)
        assertTrue(loaded.canShowEmptyChallenges)
        assertFalse(
            loaded.copy(problems = setOf(ProfileProblem.CHALLENGES)).canShowEmptyChallenges
        )
        assertFalse(
            loaded.copy(problems = setOf(ProfileProblem.CHALLENGE_REFRESH)).canShowEmptyChallenges
        )
        assertTrue(loaded.copy(problems = setOf(ProfileProblem.BADGES)).canShowEmptyChallenges)
    }
}
