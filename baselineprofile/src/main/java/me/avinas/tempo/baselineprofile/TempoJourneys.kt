package me.avinas.tempo.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

internal const val TEMPO_PACKAGE = "me.avinas.tempo"
internal const val HOME = 0
internal const val STATS = 1
internal const val HISTORY = 2

internal fun MacrobenchmarkScope.awaitDestination(index: Int) {
    check(device.wait(Until.hasObject(By.res("tempo_nav_$index").selected(true)), 15_000)) {
        "Tempo destination $index not selected. Complete onboarding, dismiss overlays and use a dedicated test device."
    }
}

internal fun MacrobenchmarkScope.openDestination(index: Int) {
    val item = checkNotNull(device.wait(Until.findObject(By.res("tempo_nav_$index")), 15_000)) {
        "Tempo navigation missing: complete onboarding and dismiss overlays before profiling."
    }
    item.click()
    awaitDestination(index)
}

internal fun MacrobenchmarkScope.awaitFixtureTrack() {
    val track = By.textContains("Tempo fixture track ")
    if (device.wait(Until.hasObject(track), 5_000)) return
    val x = device.displayWidth / 2
    device.swipe(x, device.displayHeight * 7 / 10, x, device.displayHeight * 3 / 10, 20)
    check(device.wait(Until.hasObject(track), 10_000)) {
        "The installed profiling build could not display the synthetic listening fixture."
    }
}

internal fun MacrobenchmarkScope.scrollViewport() {
    // Keep gestures inside the content area, away from the dock and system gestures.
    val x = device.displayWidth * 3 / 5
    val top = device.displayHeight * 3 / 10
    val bottom = device.displayHeight * 7 / 10
    check(device.swipe(x, bottom, x, top, 20))
    device.waitForIdle()
    check(device.swipe(x, top, x, bottom, 20))
    device.waitForIdle()
}
