package me.avinas.tempo.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(
        packageName = TEMPO_PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        awaitDestination(HOME)
    }

    @Test
    fun primaryJourneys() = rule.collect(packageName = TEMPO_PACKAGE) {
        pressHome()
        startActivityAndWait()
        awaitDestination(HOME)
        scrollViewport()
        openDestination(HISTORY)
        awaitFixtureTrack()
        scrollViewport()
        openDestination(STATS)
        awaitFixtureTrack()
        scrollViewport()
        openDestination(HOME)
    }
}
