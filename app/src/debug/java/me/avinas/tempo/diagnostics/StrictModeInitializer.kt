package me.avinas.tempo.diagnostics

import android.content.Context
import android.os.StrictMode
import androidx.startup.Initializer

class StrictModeInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy
                .Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}
