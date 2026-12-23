package me.avinas.tempo.diagnostics

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import leakcanary.LeakCanary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class HeapDumpSettingsTest {
    @Test
    fun toggleUpdatesAndRestoresThePersistedSetting() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = HeapDumpSettings.enabled(context)
        try {
            HeapDumpSettings.setEnabled(context, false)
            assertFalse(HeapDumpSettings.enabled(context))
            assertFalse(LeakCanary.config.dumpHeap)
            HeapDumpSettings.apply(context)
            assertFalse(LeakCanary.config.dumpHeap)
            HeapDumpSettings.setEnabled(context, true)
            assertTrue(HeapDumpSettings.enabled(context))
            assertTrue(LeakCanary.config.dumpHeap)
        } finally {
            HeapDumpSettings.setEnabled(context, original)
        }
    }
}
