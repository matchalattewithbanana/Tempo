package me.avinas.tempo.service

import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.util.Log
import kotlinx.coroutines.awaitCancellation

/** Registers Android's audio callback only for an active local trace. Main-thread owned. */
internal class TrackingAudioObserver(
    private val audioManager: AudioManager,
    private val trace: TrackingTrace,
    private val isListenerConnected: () -> Boolean,
    private val hasPlayingSession: () -> Boolean
) {
    private val evidence = TrackingAudioEvidence { event -> trace.record(event) }

    private var observing = false

    suspend fun observe() {
        val callback = object : AudioManager.AudioPlaybackCallback() {
            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
                sample()
            }
        }
        try {
            audioManager.registerAudioPlaybackCallback(callback, null)
            observing = true
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Could not register trace audio observer", failure)
            return
        }
        try {
            sample()
            awaitCancellation()
        } finally {
            observing = false
            try {
                audioManager.unregisterAudioPlaybackCallback(callback)
            } catch (failure: RuntimeException) {
                Log.w(TAG, "Could not unregister trace audio observer", failure)
            }
        }
    }

    fun sample() {
        if (!observing || !trace.enabled.value) return
        val musicActive = try {
            audioManager.isMusicActive
        } catch (failure: RuntimeException) {
            Log.w(TAG, "Could not read aggregate music activity", failure)
            return
        }
        evidence.sample(musicActive, isListenerConnected(), hasPlayingSession())
    }

    private companion object {
        const val TAG = "TrackingAudioObserver"
    }
}
