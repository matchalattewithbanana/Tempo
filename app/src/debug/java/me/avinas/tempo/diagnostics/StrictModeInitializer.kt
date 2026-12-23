package me.avinas.tempo.diagnostics

import android.app.Application
import android.content.Context
import android.os.StrictMode
import androidx.startup.Initializer

class StrictModeInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        HeapDumpSettings.apply(context.applicationContext)
        (context.applicationContext as Application)
            .registerActivityLifecycleCallbacks(JankLoggingCallbacks())
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build()
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build()
        )
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
