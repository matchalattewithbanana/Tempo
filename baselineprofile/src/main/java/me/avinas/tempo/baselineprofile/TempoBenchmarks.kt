package me.avinas.tempo.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TempoBenchmarks {
    @get:Rule val rule = MacrobenchmarkRule()

    @Test fun coldStartupWithoutProfile() = startup(CompilationMode.None())

    @Test fun coldStartupWithProfile() = startup(
        CompilationMode.Partial(BaselineProfileMode.Require)
    )

    @Test fun historyScrollWithoutProfile() = scroll(HISTORY, CompilationMode.None())

    @Test fun historyScrollWithProfile() =
        scroll(HISTORY, CompilationMode.Partial(BaselineProfileMode.Require))

    @Test fun statsScrollWithoutProfile() = scroll(STATS, CompilationMode.None())

    @Test fun statsScrollWithProfile() =
        scroll(STATS, CompilationMode.Partial(BaselineProfileMode.Require))

    private fun startup(mode: CompilationMode) = rule.measureRepeated(
        packageName = TEMPO_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        iterations = 10,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() }
    ) {
        startActivityAndWait()
        awaitDestination(HOME)
    }

    private fun scroll(destination: Int, mode: CompilationMode) = rule.measureRepeated(
        packageName = TEMPO_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = mode,
        iterations = 10,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            awaitDestination(HOME)
            openDestination(destination)
            device.waitForIdle()
        }
    ) {
        scrollViewport()
    }
}
