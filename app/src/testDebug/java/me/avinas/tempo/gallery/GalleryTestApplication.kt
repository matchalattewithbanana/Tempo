package me.avinas.tempo.gallery

import android.app.Application
import android.provider.Settings

/** Use a stationary frame for animated indicators and transitions in screenshot tests. */
class GalleryTestApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.Global.putFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }
}
