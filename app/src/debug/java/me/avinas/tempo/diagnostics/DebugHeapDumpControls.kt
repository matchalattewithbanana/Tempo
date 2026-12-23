package me.avinas.tempo.diagnostics

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import leakcanary.LeakCanary
import me.avinas.tempo.R
import me.avinas.tempo.designsystem.TempoSettingsGroup
import me.avinas.tempo.designsystem.TempoSettingsToggle

internal object HeapDumpSettings {
    private const val PREFS = "debug_heap_dump"
    private const val KEY = "automatic_dumps"

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun apply(context: Context) {
        LeakCanary.config = LeakCanary.config.copy(dumpHeap = enabled(context))
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled)
            .apply()
        LeakCanary.config = LeakCanary.config.copy(dumpHeap = enabled)
    }
}

@Composable
internal fun DebugHeapDumpControls() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(HeapDumpSettings.enabled(context)) }
    TempoSettingsGroup {
        TempoSettingsToggle(
            title = stringResource(R.string.debug_automatic_heap_dumps),
            subtitle = stringResource(R.string.debug_automatic_heap_dumps_desc),
            checked = enabled,
            onCheckedChange = {
                enabled = it
                HeapDumpSettings.setEnabled(context, it)
            }
        )
    }
}
