package me.avinas.tempo.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.os.trace
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.avinas.tempo.MainActivity
import me.avinas.tempo.R
import me.avinas.tempo.data.DefaultMusicApps
import me.avinas.tempo.data.TrackingDecision
import me.avinas.tempo.data.analytics.AnalyticsDailyReporter
import me.avinas.tempo.data.local.dao.ManualContentMarkDao
import me.avinas.tempo.data.local.dao.UserPreferencesDao
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.preferences.TrackingRulesPreferences
import me.avinas.tempo.data.repository.ArtistLinkingService
import me.avinas.tempo.data.repository.EnrichedMetadataRepository
import me.avinas.tempo.data.repository.ListeningRepository
import me.avinas.tempo.data.repository.RefreshCoordinator
import me.avinas.tempo.data.repository.RoomStatsRepository
import me.avinas.tempo.data.repository.StatsRepository
import me.avinas.tempo.data.repository.TrackAliasRepository
import me.avinas.tempo.data.repository.TrackRepository
import me.avinas.tempo.receiver.BatteryStateReceiver
import me.avinas.tempo.ui.permissions.isNotificationListenerEnabled
import me.avinas.tempo.utils.BatteryUtils
import me.avinas.tempo.utils.ForegroundNotificationGuard
import me.avinas.tempo.utils.TrackCandidate
import me.avinas.tempo.utils.TrackMatcher
import me.avinas.tempo.worker.EnrichmentWorker

/**
 * Captures listening events from music apps: notification callbacks are the primary source and
 * MediaSessionManager playback state the fallback, with play, pause, skip and resume folded into
 * an accurate listening duration.
 *
 * Dependencies arrive through a manual Hilt EntryPoint because NotificationListenerService is
 * managed by the system lifecycle.
 */
class MusicTrackingService : NotificationListenerService() {
    /** Entry point for dependency injection outside Fragment/Activity lifecycle. */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface MusicTrackingServiceEntryPoint {
        fun trackRepository(): TrackRepository

        fun listeningRepository(): ListeningRepository

        fun enrichedMetadataRepository(): EnrichedMetadataRepository

        fun statsRepository(): StatsRepository

        fun artistLinkingService(): ArtistLinkingService

        fun trackAliasRepository(): TrackAliasRepository

        fun userPreferencesDao(): UserPreferencesDao

        fun manualContentMarkDao(): ManualContentMarkDao

        fun appPreferenceDao(): me.avinas.tempo.data.local.dao.AppPreferenceDao

        fun detectedAppDao(): me.avinas.tempo.data.local.dao.DetectedAppDao

        fun refreshCoordinator(): RefreshCoordinator

        fun analyticsDailyReporter(): AnalyticsDailyReporter
    }

    companion object {
        private const val TAG = "MusicTrackingService"
        private val persistenceRuns = TrackingPersistenceHandoff()
        private const val CHANNEL_ID = "tempo_tracking_channel"

        /**
         * Every channel a tracking notification can name: the active-tracking channel and the
         * silent channel used while idle or paused for battery.
         *
         * Both must exist before promoting to foreground, because the framework validates the
         * posted notification's channel asynchronously and kills the process if it is missing.
         */
        private val TRACKING_CHANNEL_IDS = listOf(CHANNEL_ID, CHANNEL_ID + "_silent")
        private const val NOTIFICATION_ID = 1001

        /** Sent by [BatteryStateReceiver] to trigger a re-scan of active media sessions. */
        const val ACTION_BATTERY_RECOVERED = "me.avinas.tempo.ACTION_BATTERY_RECOVERED"

        /**
         * Self-heal the listener component on any process start.
         *
         * [me.avinas.tempo.worker.ServiceHealthWorker] restarts a dead listener by
         * toggling this component DISABLED → ENABLED. If the process dies in that
         * window (or the re-enable throws), the component is left DISABLED and
         * tracking stays dead until the user reinstalls — the exact failure users
         * report as "it stopped tracking and never came back".
         *
         * This runs on every app process start. Cheap (two PackageManager calls), no battery
         * impact, and it makes the kill window self-recovering instead of permanent.
         */
        fun ensureComponentEnabled(context: Context) {
            try {
                val componentName = ComponentName(context, MusicTrackingService::class.java)
                val state = context.packageManager.getComponentEnabledSetting(componentName)
                if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                    Log.w(TAG, "Listener component found DISABLED — re-enabling (self-heal)")
                    context.packageManager.setComponentEnabledSetting(
                        componentName,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP
                    )
                    try {
                        requestRebind(componentName)
                    } catch (e: Exception) {
                        Log.w(TAG, "requestRebind after self-heal failed", e)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "ensureComponentEnabled failed", e)
            }
        }

        // App allow/block taxonomy lives in me.avinas.tempo.data.DefaultMusicApps and is applied
        // by AppTrackingPolicy. These sets used to be duplicated here; the copies drifted from the
        // seeded lists, which is how apps could be blocked by one and allowed by the other.

        // Typical music duration range (used for music detection)

        // Notification extras keys for music metadata
        private const val EXTRA_TITLE = Notification.EXTRA_TITLE
        private const val EXTRA_TEXT = Notification.EXTRA_TEXT
        private const val EXTRA_SUB_TEXT = Notification.EXTRA_SUB_TEXT
        private const val EXTRA_INFO_TEXT = Notification.EXTRA_INFO_TEXT
        private const val EXTRA_BIG_TEXT = Notification.EXTRA_BIG_TEXT

        // Replay detection: maximum time between plays to consider it a replay (5 minutes)
        private const val REPLAY_THRESHOLD_MS = 5 * 60 * 1000L

        // Polling intervals adjusted by song duration and playback progress
        // First 30s: poll every 1.5s (skip detection)
        private const val POLL_INTERVAL_SONG_START_MS = 1_500L
        private const val POLL_INTERVAL_SONG_MIDDLE_MS = 2_500L // Middle: poll every 2.5s

        // Last 30s: poll every 1.5s (completion detection)
        private const val POLL_INTERVAL_SONG_END_MS = 1_500L
        private const val POLL_INTERVAL_SHORT_TRACK_MS = 2_000L // Tracks <90s: poll every 2s

        // Unknown duration: balanced polling
        private const val POLL_INTERVAL_UNKNOWN_DURATION_MS = 2_000L

        // Song phase thresholds
        private const val SONG_START_PHASE_MS = 30_000L // First 30 seconds
        private const val SONG_END_PHASE_MS = 30_000L // Last 30 seconds
        private const val SHORT_TRACK_THRESHOLD_MS = 90_000L // Tracks under 90 seconds

        // Skip threshold: plays under 30% completion are considered skips
        private const val SKIP_COMPLETION_THRESHOLD = 30

        // Full play threshold: plays over 80% completion are considered full plays
        private const val FULL_PLAY_COMPLETION_THRESHOLD = 80

        // Minimum gap between inbox writes for the same unrecognized package. Bounds the write
        // rate when an unknown app keeps producing media, without hiding the app from the user.
        private const val DETECTION_RECORD_THROTTLE_MS = 10_000L

        // Maximum lifetime of the asynchronous final flush after service teardown.
        // The lifecycle thread never waits for this work. A frozen recovery snapshot is
        // persisted first; timeout/failure therefore leaves the next run a recovery path.
        private const val SHUTDOWN_FLUSH_TIMEOUT_MS = 5_000L

        // Track matching threshold for deduplication
        private const val TRACK_MATCH_THRESHOLD = 0.85
    }

    // Dependencies - initialized in onCreate via Hilt EntryPoint
    private lateinit var trackRepository: TrackRepository
    private lateinit var listeningRepository: ListeningRepository
    private lateinit var trackingDependencies: MusicTrackingServiceEntryPoint
    private val enrichedMetadataRepository by lazy {
        trackingDependencies.enrichedMetadataRepository()
    }
    private val statsRepository by lazy { trackingDependencies.statsRepository() }
    private val artistLinkingService by lazy { trackingDependencies.artistLinkingService() }
    private lateinit var userPreferencesDao: UserPreferencesDao
    private val trackAliasRepository by lazy { trackingDependencies.trackAliasRepository() }
    private lateinit var manualContentMarkDao: ManualContentMarkDao
    private lateinit var appPreferenceDao: me.avinas.tempo.data.local.dao.AppPreferenceDao
    private lateinit var detectedAppDao: me.avinas.tempo.data.local.dao.DetectedAppDao
    private lateinit var refreshCoordinator: RefreshCoordinator
    private val analyticsDailyReporter by lazy { trackingDependencies.analyticsDailyReporter() }
    private lateinit var trackingRules: TrackingRulesPreferences

    private lateinit var trackingPolicy: TrackingRuntimePolicy
    private lateinit var mediaSessionClassifier: MediaSessionContentClassifier

    /**
     * Re-evaluates active sessions whenever a tracking rule changes in Settings.
     *
     * Covers duration rules and the "track unrecognized apps" escape hatch, which share this
     * preference file. Toggling the escape hatch must take effect immediately: turning it on has
     * to start tracking an app already playing, and turning it off has to stop one.
     */
    private val durationRulesListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            serviceScope.launch {
                // One combined pass, not two: the same change can both disallow a package (the
                // unrecognized-apps switch) and change what counts as music (duration rules).
                // reevaluateActiveContent already rescans sessions and notifications, which are
                // binder IPCs, so running a second sweep alongside it doubled that cost.
                dropDisallowedSessions()
                reevaluateActiveContent()
            }
        }

    /**
     * Last time each package was written to the detected-apps inbox, for throttling.
     * Bounded by the number of distinct unknown packages seen in one service lifetime.
     */
    private val lastDetectionRecordedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    // Enhanced tracking components
    private lateinit var trackingManager: MusicTrackingManager
    private lateinit var sessionJournal: ActiveSessionJournal
    private var persistenceTicket: TrackingPersistenceHandoff.Ticket? = null
    private lateinit var durationEstimator: SmartDurationEstimator
    private lateinit var localAlbumArtStore: LocalAlbumArtStore

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // MusicTrackingManager owns durable batching/retry work that may need to outlive this
    // service's callback scope briefly during teardown. Keeping it on a dedicated scope lets
    // onDestroy cancel UI/listener observers immediately without cancelling the final durable
    // queue drain. The scope is cancelled by the teardown worker after flush completes.
    private val trackingIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Teardown work must never block NotificationListenerService.onDestroy(). This scope owns
    // only the bounded final checkpoint/flush and cancels itself when that work finishes.
    private val shutdownScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun PlaybackSession.transitionSnapshot() = PlaybackTransitionPolicy.Existing(
        title = title,
        artist = artist,
        listenedMs = calculateCurrentPlayDuration(),
        positionProgressMs = accumulatedPositionMs,
        lastKnownPositionMs = lastKnownPosition,
        estimatedDurationMs = estimatedDurationMs
    )

    // Android MediaSession manager/token/callback ownership lives behind this registry.
    private lateinit var mediaSessions: MediaSessionRegistry

    // Track current playback state per app - ConcurrentHashMap for thread-safe operations
    private val playbackStates = java.util.concurrent.ConcurrentHashMap<String, PlaybackSession>()
    private val pendingFinalizations = PendingSessionFinalizations()

    private fun recoverableSessions(): List<PlaybackSession> =
        pendingFinalizations.including(playbackStates.values)

    // Notification removals may arrive stripped of their original MediaStyle metadata. Match
    // their stable key instead of ending a play for any unrelated alert from the same app.
    private val observedMediaNotificationKeys =
        java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()

    // Lock for complex session operations that span multiple map operations
    // Use this for operations that need to read, decide, and write atomically
    private val sessionOperationLock = Any()

    // Track listener connection state to prevent duplicate processing
    @Volatile
    private var isListenerConnected = false
    private val connectionLock = Any()
    private var listenerRebindJob: Job? = null
    private var trackingAudioObserver: TrackingAudioObserver? = null

    @Volatile
    private var trackingOverlapEvidence: TrackingOverlapEvidence? = null

    // Cheap liveness signal for ServiceHealthWorker. This avoids heavier polling
    // while still letting the app notice when OEM battery management kills the listener.
    private var heartbeatJob: Job? = null

    // Service uptime tracking
    private val serviceStartTime = AtomicLong(0)

    // Recent plays cache for replay detection (trackId -> lastPlayTimestamp)
    private val recentPlaysCache = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    // Estimated durations cache (title+artist hash -> duration) for when MediaSession doesn't provide duration.
    // LruCache is both thread-safe (read on the notification thread, written from IO
    // coroutines) and bounded, so a long-lived listener can't accumulate entries forever.
    private val durationEstimateCache = android.util.LruCache<String, Long>(512)

    // Notification debouncing - prevents excessive notification updates
    private var lastNotificationUpdate = 0L
    private var lastNotificationContent = ""

    // Cache for local MediaSession metadata by trackId
    // Used as ultimate fallback for genre when external sources fail
    // Music players often send metadata in stages, so we keep updating this.
    // Bounded, thread-safe LRU: entries can hold album-art bitmaps, so an unbounded
    // map would retain one bitmap per unique track played for the service's lifetime
    // (the listener can stay alive for weeks).
    private val localMetadataCache = LocalMetadataCache { metadata ->
        val bitmap = metadata.albumArtBitmap
        bitmap == null || localAlbumArtStore.save(bitmap, metadata.title, metadata.artist) != null
    }

    // Dedup sets to prevent log spam

    // Bounded set of track titles for which we've already logged artist extraction failures.
    //
    // `LruCache` rather than an access-ordered `LinkedHashMap`: these are read from the main
    // thread (notification/media callbacks) and cleared from `serviceScope` coroutines on
    // Dispatchers.IO, and an access-ordered LinkedHashMap relinks entries even on `get`, so
    // concurrent structural mutation could corrupt its buckets or spin. LruCache is internally
    // synchronized and bounded, which is exactly the semantics wanted here. `put` also returns
    // the previous value, making the "log only the first time" test atomic in one call.

    // Bounded set of titles for which we've logged "Skipping likely advertisement"
    private val loggedAdvertisementSkips = android.util.LruCache<String, Boolean>(50)

    // Track restart log debouncing - only log once per track per 5 seconds
    private var lastTrackRestartLog: Pair<String, Long>? = null
    private val trackRestartLogDebounceMs = 5_000L

    /** Receiver unregistered on service teardown. */
    private var batteryStateReceiver: BatteryStateReceiver? = null

    /** Additional Spotify-only event source; shares the regular listening-session pipeline. */
    private var spotifyBroadcastBridge: SpotifyBroadcastBridge? = null

    @Volatile
    private var lastSpotifyBroadcastAtMs = 0L

    /**
     * On Android 8-13 broadcast sender identity is unavailable. A third-party
     * app can spoof Spotify's action strings, so use Spotify's independently
     * authenticated Android MediaSession as the source of track identity.
     * If the controller has not caught up yet, ignore the broadcast and let
     * standard MediaSession/notification tracking handle the transition.
     */
    private fun trustedSpotifyBroadcastTrack(track: SpotifyBroadcastBridge.Track?): Boolean {
        val proposed = track ?: return false
        val controller = mediaSessions["com.spotify.music"] ?: return false
        return try {
            val metadata = controller.metadata ?: return false
            val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                ?: return false
            val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: return false
            TrustedSpotifyBroadcastMatch.matches(
                sessionTitle = title,
                sessionArtist = artist,
                broadcastTitle = proposed.title,
                broadcastArtist = proposed.artist
            )
        } catch (e: Exception) {
            // A just-destroyed MediaSession can fail its binder call while
            // a broadcast is arriving. Fall back instead of crashing tracking.
            Log.w(TAG, "Could not verify Spotify broadcast against MediaSession", e)
            false
        }
    }

    private fun startSpotifyBroadcastTracking() {
        spotifyBroadcastBridge = SpotifyBroadcastBridge(
            context = this,
            onPlayback = { track, playing, positionMs ->
                // MediaSession callbacks also mutate playbackStates on the main thread.
                // Serialize broadcast updates on that same thread to avoid races.
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (!SpotifyBroadcastPresence.enabled(this)) return@post
                    processSpotifyBroadcastEvent(track, playing, positionMs)
                }
            },
            onQueueChanged = {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    mediaSessions.rescan()
                }
            },
            allowLegacyBroadcast = { proposed -> trustedSpotifyBroadcastTrack(proposed) }
        ).also { it.start() }
    }

    private fun processSpotifyBroadcastEvent(
        track: SpotifyBroadcastBridge.Track,
        playing: Boolean,
        positionMs: Long
    ) {
        lastSpotifyBroadcastAtMs = android.os.SystemClock.elapsedRealtime()
        // Broadcast length is documented in seconds, but some Spotify
        // versions emit milliseconds. Trust Android's catalog duration
        // when available; this avoids treating a 5-second clip as an
        // 83-minute track. Do not copy its potentially stale play/pause.
        val controllerDurationMs =
            mediaSessions["com.spotify.music"]
                ?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)
                ?.takeIf { it in 1L..86_400_000L }
        val reliableDurationMs = controllerDurationMs ?: track.durationMs
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, reliableDurationMs)
            .build()
        val playbackState = PlaybackState.Builder()
            .setState(
                if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                positionMs,
                if (playing) 1f else 0f
            ).build()
        processPlaybackMetadata(
            "com.spotify.music",
            metadata,
            playbackState,
            TrackingCapturePath.PLAYER_BROADCAST
        )
        updateServiceLifecycle()
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "MusicTrackingService created")
        serviceStartTime.set(System.currentTimeMillis())
        TrackingServiceHeartbeat.markServiceCreated(this)
        TrackingTrace.local.record(TrackingTrace.Event.SERVICE_STARTED)
        serviceScope.launch(Dispatchers.Main) {
            TrackingTrace.local.enabled.collectLatest { enabled ->
                if (!enabled) return@collectLatest
                recordPowerState()
                trackingOverlapEvidence = TrackingOverlapEvidence { activePlayers ->
                    TrackingTrace.local.record(
                        TrackingTrace.Event.PLAYER_OVERLAP,
                        state = activePlayers
                    )
                }
                sampleTrackingOverlap()
                try {
                    val audioManager = getSystemService(AudioManager::class.java)
                    if (audioManager != null) {
                        val observer = TrackingAudioObserver(
                            audioManager,
                            TrackingTrace.local,
                            { isListenerConnected },
                            { playbackStates.values.any { it.isPlaying } }
                        )
                        trackingAudioObserver = observer
                        observer.observe()
                    }
                    awaitCancellation()
                } finally {
                    trackingAudioObserver = null
                    trackingOverlapEvidence = null
                }
            }
        }
        startHeartbeat()
        trackingRules = TrackingRulesPreferences(applicationContext)

        // Promote to foreground before blocking operations (like database migrations in
        // initializeDependencies) to satisfy the foreground service start window.
        trace("Tempo tracking foreground promotion") {
            createNotificationChannel()
            if (!startForegroundServiceWithNotification()) {
                // Nothing usable can be posted, so there is no legal way to hold foreground state.
                //
                // Keep initializing anyway. A `startForegroundService()` obligation cannot be retired
                // from here — only a `startForeground()` call reaching the system server clears
                // `ServiceRecord.fgRequired` — and this instance may have been bound by the system as a
                // notification listener (no obligation, no deadline) where tracking below is still the
                // whole point of running. onStartCommand retries the promotion with the same deadline
                // headroom the framework gave the start.
                Log.w(TAG, "Could not enter the foreground; continuing without a notification")
            }
        }

        mediaSessions =
            MediaSessionRegistry(
                context = applicationContext,
                listenerComponent = ComponentName(this, MusicTrackingService::class.java),
                onControllersChanged = ::onActiveSessionsChanged
            )

        // @AndroidEntryPoint does not work for a system-managed NotificationListenerService,
        // so dependencies come in through the Hilt EntryPoint.
        trace("Tempo tracking dependency setup") { initializeDependencies() }

        trace("Tempo tracking component setup") { initializeTrackingComponents() }
        trackingRules.registerListener(durationRulesListener)

        // Recover any persisted sessions from previous runs
        recoverPersistedSessions()

        trace("Tempo media session registration") { mediaSessions.initialize() }
        startSpotifyBroadcastTracking()

        // Register dynamically so the receiver only fires while this service runs, and arm it
        // after registering: ACTION_BATTERY_CHANGED is sticky, so Android delivers it immediately
        // with the current level, which must not read as a recovery.
        val receiver = BatteryStateReceiver { applyBatteryPolicy() }
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_OKAY)
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_POWER_CONNECTED)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
                addAction(Intent.ACTION_BATTERY_LOW)
            }
        // RECEIVER_NOT_EXPORTED is required on Android 14+ (API 34+) for dynamic receivers
        // that aren't exported; without it registerReceiver throws SecurityException, which
        // crashes onCreate before startForeground can run → BadForegroundServiceNotificationException.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        batteryStateReceiver = receiver
        // Signal receiver that the startup-sticky delivery has passed
        receiver.markReady(this)
        Log.d(TAG, "BatteryStateReceiver registered")

        // Initial check for service lifecycle
        updateServiceLifecycle()
    }

    private fun initializeDependencies() {
        try {
            val entryPoint =
                EntryPointAccessors.fromApplication(
                    applicationContext,
                    MusicTrackingServiceEntryPoint::class.java
                )
            trackingDependencies = entryPoint
            trackRepository = entryPoint.trackRepository()
            listeningRepository = entryPoint.listeningRepository()
            userPreferencesDao = entryPoint.userPreferencesDao()
            manualContentMarkDao = entryPoint.manualContentMarkDao()
            appPreferenceDao = entryPoint.appPreferenceDao()
            detectedAppDao = entryPoint.detectedAppDao()
            refreshCoordinator = entryPoint.refreshCoordinator()
            trackingPolicy = TrackingRuntimePolicy(trackingRules)
            mediaSessionClassifier = MediaSessionContentClassifier(trackingPolicy)

            // Load every independent policy source before the post-init rescan. Manual content
            // marks are part of the same eligibility contract as app/user preferences; relying on
            // a later Flow emission left a startup window where an explicit NON_MUSIC rule could
            // be ignored by the first MediaSession callback.
            serviceScope.launch {
                try {
                    coroutineScope {
                        val preferences = async { userPreferencesDao.getSync() }
                        val apps = async { appPreferenceDao.getAllApps().first() }
                        val marks = async { manualContentMarkDao.getAllSync() }

                        trackingPolicy.updateUserPreferences(preferences.await())
                        val appRows = apps.await()
                        trackingPolicy.updateAppPreferences(appRows)
                        trackingPolicy.updateManualContentMarks(marks.await())

                        Log.d(
                            TAG,
                            "Loaded tracking policy: mergeAlternateVersions=" +
                                trackingPolicy.mergeAlternateVersions +
                                ", appRows=" + appRows.size
                        )
                    }

                    // All policy state is ready before active media is evaluated.
                    withContext(Dispatchers.Main) {
                        mediaSessions.rescan()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load initial tracking policy, using safe defaults", e)
                }
            }

            Log.d(TAG, "Dependencies initialized successfully")

            // Live tracking-rule sources, including the battery pause preference.
            watchAppPreferences()
            watchUserPreferences()
            watchManualContentMarks()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize dependencies", e)
            throw e
        }
    }

    private fun startHeartbeat() {
        if (heartbeatJob?.isActive == true) return

        heartbeatJob =
            serviceScope.launch {
                while (isActive) {
                    TrackingServiceHeartbeat.markServiceAlive(applicationContext)
                    // Some OEMs silently drop MediaSession observers while keeping the
                    // foreground service alive. Reconcile controllers periodically even when
                    // there is no active play; otherwise new background plays can be missed.
                    withContext(Dispatchers.Main) {
                        if (isListenerConnected) mediaSessions.rescan()
                    }
                    // Backstop for sessions whose app vanished without a removal callback. Runs on
                    // the timer that already exists so the sweep costs no extra wakeups; it is a
                    // no-op loop over an empty map the rest of the time.
                    if (playbackStates.isNotEmpty()) reapStrandedSessions()
                    delay(TrackingServiceHeartbeat.HEARTBEAT_INTERVAL_MS)
                }
            }
    }

    /**
     * Records a rejected package in the detected-apps inbox so the user can allow it later.
     *
     * Throttled per package: an unrecognized app that keeps playing would otherwise write a row
     * per track change. The write is fire-and-forget on the service scope; losing one costs
     * nothing because the app stays detectable for as long as it keeps producing media.
     */
    private fun recordDetectedApp(
        packageName: String,
        title: String? = null,
        artist: String? = null
    ) {
        // Before the preference cache loads, a user-added app looks unrecognized because its
        // enable row has not been read yet. Recording it would fill the inbox with apps the user
        // already allowed; the post-init rescan re-evaluates them anyway.
        if (!trackingPolicy.appPreferencesReady) return

        val now = System.currentTimeMillis()
        val last = lastDetectionRecordedAt[packageName] ?: 0L
        if (now - last < DETECTION_RECORD_THROTTLE_MS) return
        lastDetectionRecordedAt[packageName] = now

        serviceScope.launch {
            try {
                detectedAppDao.record(packageName, title, artist)
                Log.i(TAG, "Recorded unrecognized app in inbox: $packageName ('$title')")
            } catch (e: Exception) {
                // A failed inbox write must never disturb tracking.
                Log.w(TAG, "Failed to record detected app $packageName", e)
            }
        }
    }

    /**
     * Clean up any active session for a package that was just disabled or blocked.
     * Saves any accumulated playtime and removes the session.
     * Called reactively when app preferences change in the database.
     */
    private fun cleanupSessionForPackage(packageName: String) {
        val session = playbackStates[packageName] ?: return

        Log.i(TAG, "Cleaning up session for disabled/blocked app: $packageName (${session.title})")

        // Save any accumulated play time before removing
        if (session.calculateCurrentPlayDuration() >= trackingPolicy.minimumPlayDurationMs) {
            saveListeningEvent(session)
        }

        // Remove the session
        playbackStates.remove(packageName)

        mediaSessions.detach(packageName)

        // Update service lifecycle (may go idle if no more sessions)
        updateServiceLifecycle()
    }

    /**
     * Atomically drops the session for [packageName] when it matches the rejected media.
     * A different in-flight session is saved instead of discarded.
     */
    private fun removeRejectedSession(
        packageName: String,
        title: String,
        artist: String,
        expectedSession: PlaybackSession? = null
    ) {
        val previous = expectedSession ?: playbackStates[packageName] ?: return
        if (!playbackStates.remove(packageName, previous)) return
        val sameRejectedMedia =
            previous.title.equals(title, ignoreCase = true) &&
                (
                    previous.artist.equals(artist, ignoreCase = true) ||
                        me.avinas.tempo.utils.ArtistParser
                            .isUnknownArtist(previous.artist) ||
                        me.avinas.tempo.utils.ArtistParser
                            .isUnknownArtist(artist)
                    )
        previous.pause()
        if (!sameRejectedMedia) {
            saveListeningEvent(previous)
        }
    }

    /**
     * Applies package policy to sessions already in flight.
     *
     * The policy decides eligibility; this service owns Android controller/session teardown.
     */
    private fun dropDisallowedSessions() {
        playbackStates.keys
            .filter { !trackingPolicy.decidePackage(it).shouldTrack }
            .forEach(::cleanupSessionForPackage)
    }

    /**
     * Keeps policy inputs live. Each Room source emits immutable snapshots; the policy owns
     * precedence and lookup details while the service owns the expensive Android rescan.
     */
    private fun watchAppPreferences() {
        serviceScope.launch {
            appPreferenceDao.getAllApps().collect { apps ->
                if (trackingPolicy.updateAppPreferences(apps)) {
                    dropDisallowedSessions()
                    reevaluateActiveContent()
                }
            }
        }
    }

    private fun watchUserPreferences() {
        serviceScope.launch {
            userPreferencesDao.preferences().collect { preferences ->
                val previousPause = cachedPauseOnLowBattery
                cachedPauseOnLowBattery = preferences?.pauseTrackingOnLowBattery ?: true
                if (previousPause != cachedPauseOnLowBattery &&
                    BatteryUtils.isCriticalBattery(this@MusicTrackingService)
                ) {
                    applyBatteryPolicy()
                }
                if (trackingPolicy.updateUserPreferences(preferences)) {
                    reevaluateActiveContent()
                }
            }
        }
    }

    private fun watchManualContentMarks() {
        serviceScope.launch {
            manualContentMarkDao.getAllMarks().collect { marks ->
                if (trackingPolicy.updateManualContentMarks(marks)) {
                    reevaluateActiveContent()
                }
            }
        }
    }

    /**
     * Re-applies content exceptions and duration rules to active sessions and active
     * sources, so corrections take effect without waiting for the next player event.
     */
    private suspend fun reevaluateActiveContent() {
        playbackStates.values.toList().forEach { session ->
            val verdict =
                trackingPolicy.evaluateMedia(
                    packageName = session.packageName,
                    title = session.title,
                    artist = session.artist,
                    durationMs = session.estimatedDurationMs ?: 0L,
                    metadata = session.trackId?.let { localMetadataCache.get(it) }
                )
            if (verdict == TrackingRuntimePolicy.MediaVerdict.REJECT) {
                removeRejectedSession(session.packageName, session.title, session.artist, session)
            }
        }

        withContext(Dispatchers.Main) {
            mediaSessions.rescan()
            mediaSessions.valuesSnapshot().forEach { controller ->
                try {
                    processMediaControllerState(controller)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to re-evaluate MediaSession after rule change", e)
                }
            }
            try {
                activeNotifications?.forEach { sbn ->
                    if (isMusicNotification(sbn)) processNotificationPosted(sbn)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to re-evaluate notifications after rule change", e)
            }
            updateServiceLifecycle()
        }
    }

    private fun initializeTrackingComponents() {
        val ticket = persistenceRuns.acquire().also { persistenceTicket = it }
        // Durable store for events that failed to reach the database — survives
        // OEM kills, crashes and reboots.
        val offlineStore =
            try {
                OfflineEventStore(applicationContext)
            } catch (e: Exception) {
                Log.w(
                    TAG,
                    "OfflineEventStore unavailable, events will not survive process death",
                    e
                )
                null
            }

        try {
            // Initialize tracking manager for batched event saving
            trackingManager = MusicTrackingManager(
                listeningRepository,
                trackingIoScope,
                offlineStore,
                awaitPreviousRun = ticket::awaitPreviousRun,
                onPersisted = { saved ->
                    if (saved.isNotEmpty()) {
                        (statsRepository as? RoomStatsRepository)?.onNewListeningEvent(
                            saved.maxOf { it.timestamp }
                        )
                        refreshCoordinator.notifyNewTrackRecorded()
                    }
                }
            )

            // Initialize session persistence only. Reading/writing its SharedPreferences
            // marker is deferred to the IO-owned recovery coroutine below so service onCreate
            // never performs a synchronous disk commit.
            sessionJournal =
                ActiveSessionJournal(applicationContext, serviceScope, ticket::awaitPreviousRun)

            // Initialize smart duration estimator
            durationEstimator = SmartDurationEstimator()
            localAlbumArtStore = LocalAlbumArtStore(applicationContext, trackRepository)

            Log.d(TAG, "Enhanced tracking components initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize tracking components", e)
            // Create fallback instances
            trackingManager = MusicTrackingManager(
                listeningRepository,
                trackingIoScope,
                offlineStore,
                awaitPreviousRun = ticket::awaitPreviousRun,
                onPersisted = { saved ->
                    if (saved.isNotEmpty()) {
                        (statsRepository as? RoomStatsRepository)?.onNewListeningEvent(
                            saved.maxOf {
                                it.timestamp
                            }
                        )
                        refreshCoordinator.notifyNewTrackRecorded()
                    }
                }
            )
            sessionJournal =
                ActiveSessionJournal(applicationContext, serviceScope, ticket::awaitPreviousRun)
            durationEstimator = SmartDurationEstimator()
            localAlbumArtStore = LocalAlbumArtStore(applicationContext, trackRepository)
        }
    }

    private val recoveryWorker = SessionRecoveryWorker(serviceScope)

    private fun recoverPersistedSessions() {
        recoveryWorker.start(onFailure = {
            Log.e(TAG, "Failed to recover persisted sessions; will retry", it)
        }) {
            val recoveredSessions = sessionJournal.beginRun()
            if (recoveredSessions.isNotEmpty()) {
                Log.i(
                    TAG,
                    "Recovered ${recoveredSessions.size} sessions after unclean shutdown"
                )

                // Process recovered sessions - they were interrupted
                for (state in recoveredSessions) {
                    // Dedup guard: if an event with this sessionId already
                    // reached the database (session ended normally but the
                    // persisted copy was stale when we were killed), do NOT
                    // re-queue it — that would double-count the play.
                    val alreadySaved =
                        listeningRepository.getEventsBySessionId(
                            state.sessionId
                        ).isNotEmpty()
                    if (alreadySaved) {
                        Log.i(
                            TAG,
                            "Skipping recovery of '${state.trackTitle}' — event already saved (session ${state.sessionId})"
                        )
                        continue
                    }

                    // FIX: Don't add time since last save - the session was interrupted
                    // and we can't know if playback actually continued after last save.
                    // Using only the persisted play time prevents inflation from device sleep.
                    val estimatedPlayTime = state.totalPlayedMs

                    // Recovered sessions keep their full accumulated play time; a
                    // fixed 1-hour cap would silently truncate legitimately long
                    // content (podcasts, mixes) that the user allows to be tracked.
                    val cappedPlayTime = estimatedPlayTime.coerceAtLeast(0L)

                    if (cappedPlayTime < trackingPolicy.minimumPlayDurationMs) continue

                    // Sessions are persisted across process death. One written by an
                    // older build (before default-deny) can reference an app that is no
                    // longer tracked — a Viber voice note, say. Replaying it would put the
                    // very content this model excludes back into the journal.
                    if (!trackingPolicy.decidePackage(state.packageName).shouldTrack) {
                        Log.i(
                            TAG,
                            "Dropping recovered session from untracked app: ${state.packageName}"
                        )
                        continue
                    }

                    // Resolve the track. Sessions persisted before their
                    // trackId was assigned (track insert still in flight when
                    // we were killed) used to be dropped here — losing the play
                    // entirely. Resolve by title/artist instead.
                    val trackId =
                        state.trackId
                            ?: getOrInsertTrack(
                                state.trackTitle,
                                state.trackArtist,
                                state.trackAlbum,
                                sourcePackage = state.packageName
                            ).id
                    check(trackId > 0L) { "Could not resolve recovered session track" }

                    // Resolve a reliable duration and apply the same content/duration
                    // rules as the live save paths before replaying a recovered session.
                    val reliableDuration =
                        state.estimatedDurationMs?.takeIf { it > 0L } ?: try {
                            trackRepository
                                .getById(trackId)
                                .first()
                                ?.duration
                                ?.takeIf { it > 0L }
                                ?: getTrackDurationFromMetadata(trackId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            null
                        }

                    if (
                        trackingPolicy.evaluateMedia(
                            packageName = state.packageName,
                            title = state.trackTitle,
                            artist = state.trackArtist,
                            durationMs = reliableDuration ?: 0L,
                            metadata = localMetadataCache.get(trackId)
                        ) == TrackingRuntimePolicy.MediaVerdict.REJECT
                    ) {
                        continue
                    }

                    // Also cap at 3x the reliable duration for sanity
                    val finalPlayTime =
                        if (reliableDuration != null && reliableDuration > 0) {
                            cappedPlayTime.coerceAtMost(reliableDuration * 3)
                        } else {
                            cappedPlayTime
                        }

                    if (finalPlayTime < trackingPolicy.minimumPlayDurationMs) continue

                    // Create a listening event for the recovered session
                    val window = PlaybackEventWindow.withObservedEnd(
                        state.startTimestamp,
                        System.currentTimeMillis(),
                        finalPlayTime
                    )
                    val event =
                        ListeningEvent(
                            track_id = trackId,
                            timestamp = window.startMs,
                            playDuration = finalPlayTime,
                            completionPercentage =
                            durationEstimator.calculateCompletionPercent(
                                finalPlayTime,
                                state.estimatedDurationMs,
                                false
                            ),
                            source = state.packageName,
                            wasSkipped = false,
                            isReplay = false,
                            estimatedDurationMs = state.estimatedDurationMs,
                            pauseCount = state.pauseCount,
                            sessionId = state.sessionId,
                            endTimestamp = window.endMs,
                            wasInterrupted = true,
                            trackingCapturePath = "session_recovery",
                            trackingDurationMethod = "session_recovery",
                            trackingConfidence = "estimated"
                        )

                    // Queue acceptance alone is not a durability acknowledgement:
                    // staging may fail and leave an event only in memory. Recovery
                    // must retain the journal until the immediate insert succeeds.
                    trackingManager.saveEventImmediate(event).getOrThrow()
                    Log.i(
                        TAG,
                        "Reconciled recovered event for '${state.trackTitle}': ${finalPlayTime}ms (was ${estimatedPlayTime}ms)"
                    )
                }
            }

            // Clear only after every recovered session was evaluated/queued successfully.
            sessionJournal.recoveryHandled()
        }
    }

    private fun startSessionAutoSave() {
        sessionJournal.ensureAutoSave { recoverableSessions() }
    }

    /**
     * Check if there is any active music playback.
     * Used to optimize polling frequency and notification behavior.
     */
    private fun hasActivePlayback(): Boolean = playbackStates.values.any { session ->
        session.isPlaying && session.isLikelyMusic
    }

    // Position polling job for accurate duration tracking
    private var positionPollingJob: Job? = null
    private val metadataReconciliation = MediaMetadataReconciliation()

    /**
     * One-shot sweep armed when service activity settles, so a session whose source app
     * disappeared clears shortly after rather than waiting for the next heartbeat tick.
     * See [scheduleStrandedSessionReap].
     */
    private var strandedReapJob: Job? = null

    /**
     * Start polling MediaSession controllers for position updates.
     * Only runs when there is active playback.
     */
    private fun startPositionPolling() {
        // Only start if not already running
        if (positionPollingJob?.isActive == true) return

        Log.d(TAG, "Starting position polling (active playback detected)")

        positionPollingJob =
            serviceScope.launch {
                while (isActive) {
                    if (!hasActivePlayback()) {
                        Log.d(TAG, "No active playback, stopping position polling")
                        break
                    }

                    // An unexpected failure outside an individual controller must not
                    // terminate polling for the remainder of this playback session.
                    val interval = trackingPollInterval(
                        retryIntervalMs = POLL_INTERVAL_UNKNOWN_DURATION_MS,
                        poll = {
                            pollMediaSessionPositions()
                            calculateSmartPollingInterval()
                        },
                        onFailure = { Log.w(TAG, "Position poll failed; retrying", it) }
                    )
                    delay(interval)
                }
            }
    }

    /**
     * Polling interval by song phase: tightest at the start (skip detection) and the end
     * (completion detection), loosest in the middle, where the MediaSession callbacks already
     * catch state changes.
     *
     * ~50% fewer polls for a 3-4 minute song than a fixed interval, keeping the accuracy where it
     * matters most (skip/completion detection).
     */
    private fun calculateSmartPollingInterval(): Long {
        val activeSession =
            playbackStates.values.firstOrNull { it.isPlaying && it.isLikelyMusic }
                ?: return POLL_INTERVAL_UNKNOWN_DURATION_MS

        val estimatedDuration = activeSession.estimatedDurationMs
        val currentPosition = activeSession.lastRecordedPosition

        // Case 1: Unknown duration - use balanced polling
        if (estimatedDuration == null || estimatedDuration <= 0) {
            return POLL_INTERVAL_UNKNOWN_DURATION_MS
        }

        // Case 2: Short track - needs consistent accuracy throughout
        if (estimatedDuration < SHORT_TRACK_THRESHOLD_MS) {
            return POLL_INTERVAL_SHORT_TRACK_MS
        }

        // Case 3: Determine song phase for longer tracks
        val remainingTime = estimatedDuration - currentPosition

        return when {
            // Start phase: first 30 seconds - critical for skip detection
            currentPosition < SONG_START_PHASE_MS -> POLL_INTERVAL_SONG_START_MS

            // End phase: last 30 seconds - critical for completion detection
            remainingTime > 0 && remainingTime < SONG_END_PHASE_MS -> POLL_INTERVAL_SONG_END_MS

            // Middle phase: battery efficient polling
            else -> POLL_INTERVAL_SONG_MIDDLE_MS
        }
    }

    private fun sampleTrackingOverlap() {
        trackingOverlapEvidence?.sample(playbackStates.values.mapNotNull { it.overlapCandidate() })
        trackingAudioObserver?.sample()
    }

    private fun updateServiceLifecycle() {
        sampleTrackingOverlap()
        val hasActive = hasActivePlayback()

        if (hasActive) {
            startPositionPolling()
            startSessionAutoSave()
        } else {
            // Stop jobs if running
            if (positionPollingJob?.isActive == true) {
                Log.d(TAG, "Stopping position polling (no active playback)")
                positionPollingJob?.cancel()
                positionPollingJob = null
            }

            if (playbackStates.isEmpty()) {
                // Remove the final stale recovery snapshot when the last session ends.
                sessionJournal.stopAutoSaveAndCheckpoint { recoverableSessions() }
            } else {
                startSessionAutoSave()
            }

            // FIX: Check if we still have a valid (paused) session
            // Only retain it when the policy still allows the source app. The "keep showing the
            // paused session" behaviour exists so pausing music does not blank the notification;
            // it must not be a route for an app Tempo refuses to track to stay on screen.
            val currentSession = playbackStates.values.firstOrNull {
                trackingPolicy.decidePackage(it.packageName).shouldTrack
            }
            if (currentSession != null) {
                // We have a session (likely paused), keep showing it
                // This resolves the user complaint "it stopped tracking on pause"
                updateTrackingNotification(currentSession.title, currentSession.artist)
            } else {
                // No sessions at all -> Idle
                updateTrackingNotification(null, null)
            }
        }

        // A session can outlive its source: the app is killed, its notification disappears, and
        // the removal callback never arrives (or arrives stripped of the metadata that made it
        // recognizable). Nothing above would notice, so the notification stays pinned to a
        // finished item indefinitely. The reaper is the backstop.
        scheduleStrandedSessionReap()
    }

    /**
     * Arms a single delayed sweep that evicts sessions whose source app is gone, so a finished
     * item cannot stay pinned to the foreground notification.
     *
     * Two independent conditions trigger eviction:
     *
     * 1. **Below the minimum play duration and paused.** Such a session can never be saved —
     *    `saveListeningEvent` discards it — so dropping it loses nothing. This is the voice-note
     *    case: too short to journal, but previously left in memory driving the notification.
     * 2. **No live MediaController and no posted notification for the package.** The app is gone
     *    (killed, or it retracted its notification) but Tempo still holds the session.
     *
     * A legitimately paused track survives both: its media notification is still posted, and once
     * it has played past the minimum it is no longer eligible under rule 1.
     *
     * Deliberately one-shot and event-driven. The recurring backstop is the service heartbeat,
     * which already ticks every five minutes, so this adds no second long-lived timer: a session
     * is swept shortly after activity stops, and again on each heartbeat if anything survives.
     * Re-arming happens only from [updateServiceLifecycle], never from the sweep itself.
     */
    private fun scheduleStrandedSessionReap() {
        if (playbackStates.isEmpty()) return
        if (strandedReapJob?.isActive == true) return

        strandedReapJob =
            serviceScope.launch {
                delay(StrandedSessionRules.STRANDED_SESSION_GRACE_MS + 5_000L)
                reapStrandedSessions()
            }
    }

    /**
     * Drops every session that meets the eviction rules in [scheduleStrandedSessionReap].
     * Returns true when at least one session was removed.
     *
     * A session evicted because its app vanished is *saved* first — losing the removal callback
     * is exactly the case this sweeps up, and the play it was holding is usually legitimate. A
     * session evicted for being too short to count is discarded, because the save path would
     * reject it anyway.
     */
    private fun reapStrandedSessions(): Boolean {
        if (playbackStates.isEmpty()) return false

        val now = SystemPlaybackClock.elapsedTimeMillis()
        val minimumPlayDuration = trackingPolicy.minimumPlayDurationMs

        // Fetched at most once per sweep, and only when a session actually needs it: reading
        // `activeNotifications` is a binder IPC that marshals the whole notification list, so
        // calling it per session would be the expensive part of this loop.
        var postedPackages: Set<String>? = null
        var reaped = false

        playbackStates.toMap().forEach { (packageName, session) ->
            val reason =
                StrandedSessionRules.reapReason(
                    snapshot =
                    StrandedSessionRules.Snapshot(
                        packageName = packageName,
                        isPlaying = session.isPlaying,
                        playDurationMs = session.calculateCurrentPlayDuration(),
                        lastUpdateAt = session.lastSignalElapsedMs(),
                        hasLiveController = hasLiveController(packageName)
                    ),
                    minimumPlayDurationMs = minimumPlayDuration,
                    now = now,
                    // Rule 1 is decided by local state alone, so the IPC is deferred until a
                    // session gets past it.
                    postedNotificationPackages = {
                        if (postedPackages == null) postedPackages = postedNotificationPackages()
                        postedPackages
                    }
                ) ?: return@forEach

            if (playbackStates.remove(packageName, session)) {
                reaped = true
                session.pause()
                Log.i(
                    TAG,
                    "Reaping stranded session for $packageName ('${session.title}'): ${reason.description}"
                )
                if (reason == StrandedSessionRules.Reason.SOURCE_GONE) {
                    saveListeningEvent(session)
                }
            }
        }

        if (reaped) {
            val next = playbackStates.values.firstOrNull {
                trackingPolicy.decidePackage(it.packageName).shouldTrack
            }
            updateTrackingNotification(next?.title, next?.artist)
        }
        return reaped
    }

    /** True when a live MediaController is registered for the package. */
    private fun hasLiveController(packageName: String): Boolean =
        mediaSessions.contains(packageName)

    /**
     * Package names that currently have a posted notification.
     *
     * Returns null when the listener is disconnected: the answer is unknown, and assuming "gone"
     * would evict sessions during a listener outage.
     */
    private fun postedNotificationPackages(): Set<String>? {
        if (!isListenerConnected) return null
        val posted = activeNotifications ?: return null
        return posted.mapTo(mutableSetOf()) { it.packageName }
    }

    /**
     * Poll all active MediaSession controllers for position updates.
     * Updates the corresponding PlaybackSession with accurate position data.
     */
    private fun extrapolatedPlaybackPosition(
        state: PlaybackState?,
        durationMs: Long? = null
    ): Long {
        if (state == null) return -1L
        return PlaybackPositionEstimator.estimate(
            positionMs = state.position,
            lastPositionUpdateElapsedMs = state.lastPositionUpdateTime,
            observedElapsedMs = android.os.SystemClock.elapsedRealtime(),
            speed = state.playbackSpeed,
            playing = state.state == PlaybackState.STATE_PLAYING,
            durationMs = durationMs
        )
    }

    private fun pollMediaSessionPositions() {
        // ConcurrentHashMap provides weakly consistent iteration that won't throw
        // ConcurrentModificationException. Create a copy to avoid issues with
        // entries being removed during iteration.
        val controllerSnapshot = mediaSessions.entriesSnapshot()

        controllerSnapshot.forEach { (packageName, controller) ->
            try {
                // Avoid a MediaController Binder read for packages with no tracked session.
                val session = playbackStates[packageName] ?: return@forEach
                // A fresh Spotify broadcast already supplies position and pause state.
                // Skip the redundant Binder read and position calculation in that case.
                if (hasFreshSpotifyBroadcast(packageName)) return@forEach
                val playbackState = controller.playbackState ?: return@forEach
                val now = android.os.SystemClock.elapsedRealtime()
                if (metadataReconciliation.shouldRead(packageName, now)) {
                    val observed = controller.metadata?.let {
                        LocalMediaMetadata.fromMediaMetadata(
                            it,
                            packageName,
                            includeArtwork = false
                        )
                    }
                    if (metadataReconciliation.observe(
                            packageName,
                            session.sessionId,
                            session.title,
                            observed?.title,
                            playbackState.state == PlaybackState.STATE_PLAYING,
                            now
                        )
                    ) {
                        // Use the ordinary callback path and re-read current metadata on the main
                        // thread. A token/session replacement may have raced the sampled result.
                        serviceScope.launch(Dispatchers.Main) {
                            if (mediaSessions[packageName] !== controller ||
                                playbackStates[packageName]?.sessionId != session.sessionId ||
                                hasFreshSpotifyBroadcast(packageName)
                            ) {
                                return@launch
                            }
                            val latestMetadata = controller.metadata ?: return@launch
                            val latest = LocalMediaMetadata.fromMediaMetadata(
                                latestMetadata,
                                packageName,
                                includeArtwork = false
                            ) ?: return@launch
                            val latestState = controller.playbackState ?: return@launch
                            if (latest.title == observed?.title &&
                                latestState.state == PlaybackState.STATE_PLAYING
                            ) {
                                processPlaybackMetadata(
                                    packageName,
                                    latestMetadata,
                                    latestState,
                                    TrackingCapturePath.MEDIA_SESSION
                                )
                                updateServiceLifecycle()
                            }
                        }
                        return@forEach
                    }
                }

                val currentPosition = extrapolatedPlaybackPosition(
                    playbackState,
                    session.estimatedDurationMs
                )
                val isPlaying = playbackState.state == PlaybackState.STATE_PLAYING

                session.updatePosition(currentPosition, isPlaying, playbackState.playbackSpeed)
                if (isPlaying && !session.isPlaying) {
                    session.resume()
                } else if (!isPlaying && session.isPlaying) {
                    session.pause()
                    serviceScope.launch {
                        sessionJournal.checkpointCurrent { recoverableSessions() }
                    }
                }
                SpotifyBroadcastPresence.publishFromLocal(
                    packageName = packageName,
                    title = session.title,
                    artist = session.artist,
                    album = session.album,
                    playing = session.isPlaying,
                    positionMs = currentPosition.coerceAtLeast(0L),
                    durationMs = session.estimatedDurationMs ?: 0L,
                    listenedMs = session.calculateCurrentPlayDuration()
                )

                // Log periodically for debugging (every ~30 seconds of accumulated play time)
                if (isPlaying && session.accumulatedPositionMs > 0 &&
                    session.accumulatedPositionMs % 30000 < 10000
                ) {
                    Log.d(
                        TAG,
                        "Position poll: '${session.title}' - position: ${currentPosition}ms, accumulated: ${session.accumulatedPositionMs}ms"
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error polling position for $packageName", e)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand: action=${intent?.action}")

        // Always (re-)assert the foreground state here. If the system restarts the service
        // to deliver an intent (e.g. ACTION_BATTERY_RECOVERED via startForegroundService) and
        // onCreate's startForeground didn't land within the ANR/low-memory restart window,
        // the system throws BadForegroundServiceNotificationException. Asserting here makes
        // the foreground promotion idempotent and deadline-safe on Android 14+.
        if (!startForegroundServiceWithNotification()) {
            // onCreate may already have failed to promote; retrying here is still worthwhile so a
            // channel that has since been recreated is picked up.
            //
            // Do NOT stopSelf() here. If this instance was started with startForegroundService() and
            // startForeground() never reached the system server, ServiceRecord.fgRequired is still
            // set, and bringing the service down while it is set makes the system crash the process
            // (ActiveServices.bringDownServiceLocked → SERVICE_FOREGROUND_CRASH_MSG → a
            // RemoteServiceException thrown from ActivityThread$H.handleMessage). Staying alive keeps
            // the one non-crashing outcome — a later startForeground() — reachable.
            Log.e(
                TAG,
                "Could not enter the foreground yet; leaving the service running for a retry"
            )
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_BATTERY_RECOVERED -> {
                BatteryUtils.invalidateCache()
                applyBatteryPolicy()
            }
        }
        return START_STICKY // Restart if killed
    }

    override fun onBind(intent: Intent?): IBinder? {
        Log.d(TAG, "onBind: ${intent?.action}")
        return super.onBind(intent)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()

        synchronized(connectionLock) {
            if (isListenerConnected) {
                Log.e(
                    TAG,
                    "onListenerConnected called on an already connected service! This can result in duplicate events."
                )
                return
            }
            isListenerConnected = true
        }
        listenerRebindJob?.cancel()
        TrackingServiceHeartbeat.markListenerConnected(this)
        TrackingTrace.local.record(TrackingTrace.Event.LISTENER_CONNECTED)
        trackingAudioObserver?.sample()

        Log.i(TAG, "NotificationListener connected - scanning active notifications")

        // Scan existing notifications for music that's already playing
        // Delay briefly to allow system binder registration before querying notifications
        serviceScope.launch {
            delay(500) // Wait for system to fully register the listener
            withContext(Dispatchers.Main) {
                if (!isListenerConnected) return@withContext
                observedMediaNotificationKeys.clear()
                // Resolve controller play/pause state before interpreting a possibly stale
                // media notification. In particular, a paused notification must not
                // start a fresh running timer when the app comes back from background.
                mediaSessions.rescan()
                try {
                    activeNotifications?.forEach { sbn ->
                        if (isMusicNotification(sbn)) {
                            rememberMediaNotification(sbn)
                            processNotificationPosted(sbn)
                        }
                    }
                } catch (e: SecurityException) {
                    Log.w(
                        TAG,
                        "SecurityException scanning notifications - listener may have been rebound",
                        e
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Error scanning active notifications", e)
                }

                // If permissions are still settling, retry after the binding completes.
                if (!mediaSessions.isInitialized) {
                    serviceScope.launch {
                        delay(2_000L)
                        if (isListenerConnected) mediaSessions.rescan()
                    }
                }

                // Update lifecycle after initial scan using the correct context
                updateServiceLifecycle()
            }
        }
    }

    override fun onListenerDisconnected() {
        synchronized(connectionLock) {
            isListenerConnected = false
        }
        TrackingServiceHeartbeat.markListenerDisconnected(this)
        TrackingTrace.local.record(TrackingTrace.Event.LISTENER_DISCONNECTED)
        trackingAudioObserver?.sample()
        observedMediaNotificationKeys.clear()
        if (::mediaSessions.isInitialized) mediaSessions.release()
        // Without a connected listener we cannot know whether the player is still
        // playing; stop the monotonic clocks rather than counting an unobserved gap.
        playbackStates.values.forEach { it.pause() }
        sampleTrackingOverlap()
        serviceScope.launch { sessionJournal.checkpointCurrent { recoverableSessions() } }

        super.onListenerDisconnected()
        Log.w(TAG, "NotificationListener disconnected - attempting reconnect")

        if (listenerRebindJob?.isActive == true) return
        listenerRebindJob = serviceScope.launch(Dispatchers.Main) {
            ListenerRebindPolicy.run(
                shouldContinue = {
                    !isListenerConnected &&
                        isNotificationListenerEnabled(applicationContext)
                }
            ) {
                try {
                    requestRebind(
                        ComponentName(this@MusicTrackingService, MusicTrackingService::class.java)
                    )
                    TrackingTrace.local.record(TrackingTrace.Event.LISTENER_REBIND)
                } catch (failure: RuntimeException) {
                    Log.w(TAG, "Listener rebind request failed", failure)
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (!isMusicNotification(sbn)) return
        rememberMediaNotification(sbn)
        TrackingServiceHeartbeat.markNotificationCallback(this)
        TrackingTrace.local.record(TrackingTrace.Event.NOTIFICATION_POSTED)

        Log.d(TAG, "Music notification posted: ${sbn.packageName}")
        processNotificationPosted(sbn)
        updateServiceLifecycle()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn ?: return

        // Do not treat every alert removed by a music app as its playback ending.
        // Removal notifications can be stripped of MediaStyle fields, so remember the key
        // when posted and recognize that exact notification on removal.
        val packageKeys = observedMediaNotificationKeys[sbn.packageName]
        val wasObservedMedia = packageKeys?.remove(sbn.key) == true
        if (!wasObservedMedia && !isMusicNotification(sbn)) return
        if (packageKeys?.isEmpty() == true) {
            observedMediaNotificationKeys.remove(sbn.packageName, packageKeys)
        }
        if (packageKeys?.isNotEmpty() == true) return

        TrackingServiceHeartbeat.markNotificationCallback(this)
        TrackingTrace.local.record(TrackingTrace.Event.NOTIFICATION_REMOVED)
        // Some players briefly replace their notification while their media session keeps
        // playing. The session callback, not an unrelated notification, ends the play.
        val controllerPlaying = try {
            mediaSessions[sbn.packageName]?.playbackState?.state == PlaybackState.STATE_PLAYING
        } catch (e: Exception) {
            false
        }
        if (controllerPlaying) return

        Log.d(TAG, "Music notification removed: ${sbn.packageName}")
        processNotificationRemoved(sbn)
        updateServiceLifecycle()
    }

    private fun rememberMediaNotification(sbn: StatusBarNotification) {
        observedMediaNotificationKeys.computeIfAbsent(sbn.packageName) {
            java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        }.add(sbn.key)
    }

    /**
     * Decides whether a posted notification is a music-source notification.
     *
     * The allowlist is consulted first; only then does the notification shape matter:
     * - An allowed app (curated, user-added, or opted-in unknown) is a candidate source.
     * - A blocked or never-tracked app is rejected outright — and never offered in the inbox.
     * - An unrecognized app is rejected and recorded so the user can allow it in one tap.
     */
    private fun isMusicNotification(sbn: StatusBarNotification): Boolean {
        val packageName = sbn.packageName
        val notification = sbn.notification
        val category = notification.category

        // Shape check shared by every branch: Android marks media notifications with a transport
        // or service category plus an embedded MediaSession token.
        val looksLikeMedia =
            notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) &&
                (
                    category == Notification.CATEGORY_TRANSPORT ||
                        category == Notification.CATEGORY_SERVICE
                    )

        return when (val decision = trackingPolicy.decidePackage(packageName)) {
            TrackingDecision.ALLOW -> true

            TrackingDecision.BLOCKED, TrackingDecision.NEVER_TRACKED -> {
                if (looksLikeMedia) {
                    Log.d(
                        TAG,
                        "Ignoring media notification from ${decision.label} app: $packageName"
                    )
                }
                false
            }

            TrackingDecision.UNKNOWN -> {
                if (looksLikeMedia) {
                    Log.i(TAG, "Refusing media notification from unrecognized app: $packageName")
                    recordDetectedApp(
                        packageName = packageName,
                        title = notification.extras.getCharSequence(
                            EXTRA_TITLE
                        )?.toString()?.trim()
                    )
                }
                false
            }
        }
    }

    private fun processNotificationPosted(sbn: StatusBarNotification) {
        if (shouldPauseForBattery()) {
            Log.d(
                TAG,
                "Tracking paused (low battery) — ignoring notification from ${sbn.packageName}"
            )
            // Save any in-progress session so no listening data is lost
            val session = playbackStates.remove(sbn.packageName)
            if (session != null) {
                session.pause()
                saveListeningEvent(session)
            }
            // Reflect paused-for-battery state in foreground notification
            updateTrackingNotification(null, null)
            return
        }

        val packageName = sbn.packageName
        val notification = sbn.notification
        val extras = notification.extras
        val controllerState = try {
            mediaSessions[packageName]?.playbackState?.state
        } catch (e: Exception) {
            null
        }
        if (controllerState == PlaybackState.STATE_STOPPED ||
            controllerState == PlaybackState.STATE_NONE
        ) {
            return
        }

        val notificationMetadata =
            LocalMediaMetadata.fromNotificationExtras(extras, packageName)
        if (notificationMetadata == null) {
            Log.d(TAG, "Ignoring notification with empty title from $packageName")
            return
        }
        val title = notificationMetadata.title
        val artist = notificationMetadata.artist
        val album = notificationMetadata.album

        // Apply every policy decision available from notification metadata before creating a session.
        if (
            trackingPolicy.evaluateMedia(
                packageName = packageName,
                title = title,
                artist = artist,
                metadata = notificationMetadata
            ) == TrackingRuntimePolicy.MediaVerdict.REJECT
        ) {
            removeRejectedSession(packageName, title, artist)
            updateTrackingNotification(null, null)
            updateServiceLifecycle()
            return
        }

        // Album art is extracted lazily, inside the new-session branch below, for two reasons:
        //   * `extras.getParcelable(EXTRA_LARGE_ICON)` unparcels the notification's big picture
        //     into a heap Bitmap. On the notification callback (main) thread that is the largest
        //     allocation in this path, and it used to happen before the branch even though the
        //     bitmap is only needed when a session is actually created.
        //   * the update branch never uses it, so art for an already-known track was being
        //     decoded and thrown away on every notification.
        // The Notification is a plain Parcelable and is safe to read off the main thread.

        // Synchronized because notification and MediaSession callbacks can fire simultaneously
        // for the same track: both could see existingSession=null, create sessions, and one would
        // overwrite the other.
        val (sessionAction, existingSession) =
            synchronized(sessionOperationLock) {
                val existing = playbackStates[packageName]
                val decision =
                    PlaybackTransitionPolicy.fromNotification(
                        existing = existing?.transitionSnapshot(),
                        title = title,
                        artist = artist
                    )
                if (decision.replayDetected && existing != null) {
                    Log.d(
                        TAG,
                        "Notification replay detected for '${existing.title}' after " +
                            "${existing.calculateCurrentPlayDuration()}ms"
                    )
                }
                decision.action to existing
            }

        when (sessionAction) {
            PlaybackTransitionPolicy.Action.UPDATE -> {
                // Same track - update artist if we now have a better one
                val session = existingSession!!
                if (me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(session.artist) &&
                    !me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(artist)
                ) {
                    Log.d(
                        TAG,
                        "Notification: Updating session artist from '${session.artist}' to '$artist' for '$title'"
                    )
                    session.artist = artist

                    // Update the track in database if we have a trackId
                    session.trackId?.let { trackId ->
                        serviceScope.launch {
                            try {
                                val track = trackRepository.getById(trackId).first()
                                if (track != null &&
                                    me.avinas.tempo.utils.ArtistParser
                                        .isUnknownArtist(track.artist)
                                ) {
                                    Log.i(
                                        TAG,
                                        "Updating track $trackId artist from '${track.artist}' to '$artist' (via notification)"
                                    )
                                    val updatedTrack = track.copy(artist = artist)
                                    trackRepository.update(updatedTrack)

                                    // Re-link artists and trigger enrichment
                                    artistLinkingService.linkArtistsForTrack(updatedTrack)
                                    EnrichmentWorker.enqueueImmediate(applicationContext, trackId)
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to update track artist from notification", e)
                            }
                        }
                    }

                    updateTrackingNotification(title, artist)
                }

                // A notification refresh does not prove that a paused player resumed.
                // Prefer its actual MediaSession state when available.
                when (controllerState) {
                    PlaybackState.STATE_PAUSED,
                    PlaybackState.STATE_BUFFERING,
                    PlaybackState.STATE_CONNECTING,
                    PlaybackState.STATE_ERROR,
                    PlaybackState.STATE_SKIPPING_TO_NEXT,
                    PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> {
                        if (session.isPlaying) {
                            session.pause()
                            serviceScope.launch {
                                sessionJournal.checkpointCurrent { recoverableSessions() }
                            }
                        }
                    }

                    PlaybackState.STATE_PLAYING -> session.resume()
                    null -> if (!session.isPlaying) session.resume() // notification-only source
                }
                return
            }

            PlaybackTransitionPolicy.Action.IGNORE -> return

            PlaybackTransitionPolicy.Action.NEW -> {
                // Check if this is likely an advertisement - skip tracking ads
                if (artist.isNotBlank() &&
                    !me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(artist) &&
                    notificationMetadata.isLikelyAdvertisement()
                ) {
                    if (loggedAdvertisementSkips.put(title, true) == null) {
                        Log.d(TAG, "Skipping likely advertisement: '$title' from $packageName")
                    }
                    return
                }

                // Detach previous session before saving to prevent duplicate saves on subsequent returns.
                if (existingSession != null) {
                    playbackStates.remove(packageName, existingSession)
                    existingSession.pause()
                    saveListeningEvent(existingSession)
                }

                // Try to get cached duration estimate for this track
                val cachedDurationKey = PlaybackIdentityKey.of(title, artist)
                val cachedDuration = durationEstimateCache.get(cachedDurationKey)

                // Re-apply policy when a reliable cached duration is available.
                if (
                    cachedDuration != null &&
                    trackingPolicy.evaluateMedia(
                        packageName = packageName,
                        title = title,
                        artist = artist,
                        durationMs = cachedDuration
                    ) == TrackingRuntimePolicy.MediaVerdict.REJECT
                ) {
                    Log.d(
                        TAG,
                        "Rejecting content by tracking policy (cached duration): '$title' by '$artist'"
                    )
                    removeRejectedSession(packageName, title, artist)
                    updateTrackingNotification(null, null)
                    return
                }

                // Clear log debounce caches for fresh logging on new track
                loggedAdvertisementSkips.evictAll()

                val newSession =
                    PlaybackSession(
                        packageName = packageName,
                        title = title,
                        artist = artist,
                        album = album,
                        isPlaying = controllerState == null ||
                            controllerState == PlaybackState.STATE_PLAYING,
                        estimatedDurationMs = cachedDuration,
                        accumulatedPositionMs = 0,
                        lastRecordedPosition = 0,
                        isLikelyMusic = true,
                        capturePath = TrackingCapturePath.NOTIFICATION
                    )

                // Atomic put - thread-safe even without the outer lock
                playbackStates[packageName] = newSession
                updateTrackingNotification(title, artist)

                // Asynchronously resolve and insert track before persisting child records
                serviceScope.launch {
                    try {
                        val track =
                            getOrInsertTrack(title, artist, album, sourcePackage = packageName)
                        newSession.trackId = track.id

                        // Try to get duration from track or enriched metadata
                        val duration =
                            track.duration?.takeIf { it > 0L }
                                ?: getTrackDurationFromMetadata(track.id)
                        if (duration != null && duration > 0) {
                            // Duration only became known now — re-apply content/duration rules
                            // before this session can be saved.
                            if (
                                trackingPolicy.evaluateMedia(
                                    packageName = packageName,
                                    title = title,
                                    artist = artist,
                                    durationMs = duration
                                ) == TrackingRuntimePolicy.MediaVerdict.REJECT
                            ) {
                                removeRejectedSession(packageName, title, artist, newSession)
                                updateTrackingNotification(null, null)
                                updateServiceLifecycle()
                                return@launch
                            }
                            newSession.estimatedDurationMs = duration
                            // Also cache it for future use
                            durationEstimateCache.put(cachedDurationKey, duration)
                        }

                        Log.d(
                            TAG,
                            "Track ID ${track.id} assigned for '$title' (duration: " +
                                "${
                                    newSession.estimatedDurationMs?.let {
                                        "${it / 1000}s"
                                    } ?: "unknown"
                                })"
                        )

                        // Extract + save the art off the notification callback (main) thread —
                        // unparcelling the bitmap, JPEG encoding and the file write were all a
                        // jank/ANR risk on rapid track skips.
                        val localArtUrl =
                            localAlbumArtStore.extractAndSave(notification, title, artist)
                        if (localArtUrl != null) {
                            Log.d(TAG, "Saved notification art for '$title' by '$artist'")
                        }

                        // If we have local album art, schedule a delayed update
                        // This gives enrichment time to complete first (MusicBrainz is preferred)
                        if (localArtUrl != null) {
                            // Wait for enrichment to complete (give it 10 seconds)
                            delay(10_000)
                            localAlbumArtStore.applyFallbackIfMissing(track.id, localArtUrl)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error inserting track", e)
                    }
                }
            }
        }
    }

    /**
     * Try to get track duration from enriched metadata.
     */
    private suspend fun getTrackDurationFromMetadata(trackId: Long): Long? = try {
        enrichedMetadataRepository.forTrackSync(trackId)?.trackDurationMs
    } catch (e: Exception) {
        Log.w(TAG, "Could not get duration from metadata for track $trackId", e)
        null
    }

    private fun processNotificationRemoved(sbn: StatusBarNotification) {
        val packageName = sbn.packageName
        val session = playbackStates.remove(packageName) ?: return

        session.pause()
        saveListeningEvent(session)

        // Update notification
        if (playbackStates.isEmpty()) {
            updateTrackingNotification(null, null)
        } else {
            // Show the next active session
            val nextSession = playbackStates.values.firstOrNull()
            updateTrackingNotification(nextSession?.title, nextSession?.artist)
        }
    }

    private suspend fun getOrInsertTrack(
        title: String,
        artist: String,
        album: String?,
        sourcePackage: String,
        metadata: LocalMediaMetadata? = null
    ): Track {
        val trace = TrackingTrace.local
        if (trace.enabled.value &&
            YouTubeTrackingMetadata.preview(sourcePackage, title, artist) != null
        ) {
            trace.record(TrackingTrace.Event.YOUTUBE_METADATA_CANDIDATE)
        }

        val cleanTitle =
            me.avinas.tempo.utils.ArtistParser
                .cleanTrackTitle(title)

        val exactMatch = trackRepository.findByTitleAndArtist(title, artist)

        if (exactMatch != null) {
            Log.d(TAG, "Found exact match for track ${exactMatch.id}: '$title' by '$artist'")
            return handleExistingTrack(exactMatch, artist, album)
        }

        val alias = trackAliasRepository.findAlias(title, artist)
        if (alias != null) {
            val targetTrack = trackRepository.getById(alias.targetTrackId).first()
            if (targetTrack != null) {
                Log.i(
                    TAG,
                    "Smart Alias found: '$title' -> mapped to '${targetTrack.title}' (ID: ${targetTrack.id})"
                )
                return handleExistingTrack(targetTrack, artist, album)
            } else {
                Log.w(TAG, "Orphaned alias found for '$title', ignoring")
            }
        }

        val fuzzyArtistMatch = trackRepository.findByTitleAndArtistFuzzy(title, artist)
        if (fuzzyArtistMatch != null) {
            Log.d(
                TAG,
                "Found fuzzy artist match for track ${fuzzyArtistMatch.id}: '$title' by '$artist'"
            )
            return handleExistingTrack(fuzzyArtistMatch, artist, album)
        }

        val titleCandidates = trackRepository.findCandidatesByTitle(title)
        val cleanTitleMatch =
            titleCandidates.find { track ->
                track.title.equals(cleanTitle, ignoreCase = true) &&
                    me.avinas.tempo.utils.ArtistParser
                        .hasAnyMatchingArtist(track.artist, artist)
            }

        if (cleanTitleMatch != null) {
            Log.d(
                TAG,
                "Found clean title match for track ${cleanTitleMatch.id}: '$title' by '$artist'"
            )
            return handleExistingTrack(cleanTitleMatch, artist, album)
        }

        val strictMatching = !trackingPolicy.mergeAlternateVersions

        val candidates =
            trackRepository.findFuzzyCandidates(title, artist).map { track ->
                TrackCandidate(
                    id = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album
                )
            }

        val matchResult = TrackMatcher.findBestMatch(title, artist, candidates, strictMatching)

        if (matchResult != null && matchResult.second.overallScore >= TRACK_MATCH_THRESHOLD) {
            val (candidate, result) = matchResult
            val existingTrack = trackRepository.getById(candidate.id).first()

            if (existingTrack != null) {
                Log.d(
                    TAG,
                    "Found fuzzy match for track ${existingTrack.id}: '$title' by '$artist' " +
                        "(score: ${
                            String.format(
                                java.util.Locale.US,
                                "%.2f",
                                result.overallScore
                            )
                        }, type: ${result.matchType})"
                )
                return handleExistingTrack(existingTrack, artist, album)
            }
        }

        return insertNewTrack(title, artist, album, metadata)
    }

    /**
     * Update metadata and link artists for an existing track record.
     */
    private suspend fun handleExistingTrack(
        existingTrack: Track,
        newArtist: String,
        newAlbum: String?
    ): Track {
        // Update artist if the existing track has unknown artist but new one has real artist
        if (me.avinas.tempo.utils.ArtistParser
                .isUnknownArtist(existingTrack.artist) &&
            !me.avinas.tempo.utils.ArtistParser
                .isUnknownArtist(newArtist)
        ) {
            Log.i(
                TAG,
                "Updating track ${existingTrack.id} artist from '${existingTrack.artist}' to '$newArtist'"
            )
            val updatedTrack = existingTrack.copy(
                artist = newArtist,
                album =
                newAlbum ?: existingTrack.album
            )
            trackRepository.update(updatedTrack)

            // Re-link artists now that we have the real artist name
            artistLinkingService.linkArtistsForTrack(updatedTrack)

            // Re-trigger enrichment now that we have the real artist
            EnrichmentWorker.enqueueImmediate(applicationContext, existingTrack.id)

            return updatedTrack
        }

        // Link artists for tracks imported prior to relational artist schema
        if (existingTrack.primaryArtistId == null &&
            !me.avinas.tempo.utils.ArtistParser
                .isUnknownArtist(existingTrack.artist)
        ) {
            serviceScope.launch {
                try {
                    artistLinkingService.linkArtistsForTrack(existingTrack)
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to link artists for existing track ${existingTrack.id}", e)
                }
            }
        }

        return existingTrack
    }

    /**
     * Insert a new track into the database.
     */
    private suspend fun insertNewTrack(
        title: String,
        artist: String,
        album: String?,
        metadata: LocalMediaMetadata? = null
    ): Track {
        Log.d(TAG, "Inserting new track: '$title' by '$artist'")

        // Determine content type from metadata if available, otherwise default to MUSIC
        val contentType = metadata?.getContentType()?.toString() ?: "MUSIC"

        val newTrack =
            Track(
                title = title,
                artist = artist,
                album = album,
                duration = null,
                albumArtUrl = null,
                spotifyId = null,
                musicbrainzId = null,
                contentType = contentType
            )

        val id = trackRepository.insert(newTrack)
        Log.i(TAG, "Inserted new track with ID $id: '$title' by '$artist'")

        if (id <= 0) {
            Log.e(TAG, "Failed to insert track - got invalid ID: $id")
        }

        val insertedTrack = newTrack.copy(id = id)

        // Link artists for the new track (creates Artist records and TrackArtist links)
        if (!me.avinas.tempo.utils.ArtistParser
                .isUnknownArtist(artist)
        ) {
            try {
                val linkedTrack = artistLinkingService.linkArtistsForTrack(insertedTrack)

                // Create pending enrichment entry for new track
                enrichedMetadataRepository.createPendingIfNotExists(id)

                // Trigger background enrichment
                EnrichmentWorker.enqueueImmediate(applicationContext, id)

                return linkedTrack
            } catch (e: Exception) {
                Log.e(TAG, "Failed to link artists for track $id", e)
            }
        } else {
            Log.d(
                TAG,
                "Deferring artist linking for track $id - artist is unknown, waiting for metadata to settle"
            )

            // Create pending enrichment entry for new track
            enrichedMetadataRepository.createPendingIfNotExists(id)

            // DON'T trigger immediate enrichment for unknown artists - wait for metadata to settle
            // The artist often arrives shortly after via notification or MediaSession update
            // Enrichment will be triggered when the artist is discovered and the track is updated
            // This prevents wasted API calls searching for "Unknown Artist"

            return insertedTrack
        }

        // Fallback: this should only be reached if artistLinkingService.linkArtistsForTrack throws
        // Create pending enrichment entry for new track (enrichment will correct artist if needed)
        enrichedMetadataRepository.createPendingIfNotExists(id)

        return insertedTrack
    }

    /**
     * Save rich local metadata as a fallback for when external enrichment fails.
     * This is called after a delay to give MusicBrainz/Spotify a chance first.
     *
     * Key insight: Even if external enrichment succeeded, it might not have found genres.
     * In that case, we should still use local genre if available.
     */
    // Track IDs we've already logged as enriched (gates a log message only).
    // Bounded LRU + lock: written from IO coroutines on multiple threads, and an
    // unbounded set would grow for the lifetime of the listener service.
    private val loggedEnrichedTracks =
        object : LinkedHashMap<Long, Boolean>(128, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<Long, Boolean>
            ): Boolean = size > 256
        }

    private suspend fun saveLocalMetadataFallback(
        trackId: Long,
        localMetadata: LocalMediaMetadata
    ) {
        try {
            // Always update the local metadata cache (music players send metadata in stages)
            val cachedMetadata = localMetadataCache.get(trackId)
            val updatedLocalMetadata =
                if (cachedMetadata != null) {
                    // Merge: prefer non-null values from latest metadata
                    cachedMetadata.copy(
                        genre = localMetadata.genre ?: cachedMetadata.genre,
                        album = localMetadata.album ?: cachedMetadata.album,
                        year = localMetadata.year ?: cachedMetadata.year,
                        durationMs = localMetadata.durationMs ?: cachedMetadata.durationMs,
                        albumArtBitmap =
                        localMetadata.albumArtBitmap ?: cachedMetadata.albumArtBitmap,
                        albumArtUri = localMetadata.albumArtUri ?: cachedMetadata.albumArtUri
                    )
                } else {
                    localMetadata
                }
            localMetadataCache.put(trackId, updatedLocalMetadata)

            // Cache local bitmap to storage as offline backup even if remote URL exists
            val savedLocalArtUrl =
                updatedLocalMetadata.albumArtBitmap?.let {
                    localAlbumArtStore.save(
                        it,
                        updatedLocalMetadata.title,
                        updatedLocalMetadata.artist
                    )
                }

            // Check if track already has enriched metadata from external sources
            val existingMetadata = enrichedMetadataRepository.forTrackSync(trackId)

            // Check if enriched art URL exists and is a remote URL
            val enrichedArtUrl = existingMetadata?.albumArtUrl
            val enrichedArtIsRemoteUrl = enrichedArtUrl?.startsWith("http") == true

            // Strategy for album art:
            // - If we have enriched hotlink: Store enriched in EnrichedMetadata, local in Track (as backup)
            // - If no enriched hotlink: Store local in both
            // - UI will try enriched first, fall back to local if it fails, and delete local on success

            // Determine what we should fill in from local metadata
            val hasLocalArt = savedLocalArtUrl != null || updatedLocalMetadata.albumArtUri != null
            val needsAlbumArt = enrichedArtUrl.isNullOrBlank() && hasLocalArt
            val needsGenre =
                existingMetadata?.genres.isNullOrEmpty() && updatedLocalMetadata.genre != null
            val needsAlbum =
                existingMetadata?.albumTitle.isNullOrBlank() && updatedLocalMetadata.album != null
            val needsYear =
                existingMetadata?.releaseYear == null &&
                    updatedLocalMetadata.getReleaseYear() != null
            val needsDuration =
                existingMetadata?.trackDurationMs == null && updatedLocalMetadata.durationMs != null

            val shouldUpdate =
                existingMetadata == null || needsAlbumArt || needsGenre || needsAlbum ||
                    needsYear ||
                    needsDuration

            // Keep local art as fallback in Track table when enriched remote hotlink exists
            if (!shouldUpdate) {
                val track = trackRepository.getById(trackId).first()
                if (track != null && track.albumArtUrl.isNullOrBlank() &&
                    savedLocalArtUrl != null
                ) {
                    // Store local art in Track table as immediate backup
                    Log.i(
                        TAG,
                        "Storing local art as backup in Track table while enriched hotlink exists"
                    )
                    trackRepository.updateAutomaticAlbumArtUrl(trackId, savedLocalArtUrl)
                } else if (track != null && enrichedArtIsRemoteUrl && savedLocalArtUrl != null) {
                    // We have both enriched hotlink and local backup
                    // Keep current setup but log for tracking
                    Log.d(
                        TAG,
                        "Track $trackId: Has enriched hotlink '${
                            enrichedArtUrl?.take(
                                30
                            )
                        }...' and local backup saved: $savedLocalArtUrl"
                    )
                }

                // Only log once per track to reduce spam
                val shouldLogEnriched =
                    synchronized(loggedEnrichedTracks) {
                        if (loggedEnrichedTracks.containsKey(trackId)) {
                            false
                        } else {
                            loggedEnrichedTracks[trackId] = true
                            true
                        }
                    }
                if (shouldLogEnriched) {
                    val hasGenres = !existingMetadata?.genres.isNullOrEmpty()
                    val localHasGenre = updatedLocalMetadata.genre != null
                    if (!hasGenres && !localHasGenre) {
                        Log.d(
                            TAG,
                            "Track $trackId: No genres from external sources or local metadata (local genre was null)"
                        )
                    } else {
                        Log.d(
                            TAG,
                            "Track $trackId: Already has enriched metadata. " +
                                "Enriched art: '${
                                    enrichedArtUrl?.take(
                                        20
                                    )
                                }...', Local backup saved: $savedLocalArtUrl"
                        )
                    }
                }
                return
            }

            // Use already-saved local art URL, or get from URI
            val localArtUrl = savedLocalArtUrl ?: updatedLocalMetadata.getBestAlbumArtSource()

            // Update the enriched metadata with local data (only fill in missing fields)
            val updatedMetadata =
                (
                    existingMetadata ?: me.avinas.tempo.data.local.entities
                        .EnrichedMetadata(trackId = trackId)
                    ).copy(
                    albumTitle = existingMetadata?.albumTitle ?: updatedLocalMetadata.album,
                    albumArtUrl = existingMetadata?.albumArtUrl ?: localArtUrl,
                    // Set source as LOCAL when using local album art - this allows API sources to replace it later
                    albumArtSource =
                    if (needsAlbumArt && localArtUrl != null) {
                        me.avinas.tempo.data.local.entities.AlbumArtSource.LOCAL
                    } else {
                        existingMetadata?.albumArtSource
                            ?: me.avinas.tempo.data.local.entities.AlbumArtSource.NONE
                    },
                    releaseYear =
                    existingMetadata?.releaseYear ?: updatedLocalMetadata.getReleaseYear(),
                    trackDurationMs =
                    existingMetadata?.trackDurationMs ?: updatedLocalMetadata.durationMs,
                    genres =
                    if (existingMetadata?.genres.isNullOrEmpty() &&
                        updatedLocalMetadata.genre != null
                    ) {
                        listOf(updatedLocalMetadata.genre)
                    } else {
                        existingMetadata?.genres ?: emptyList()
                    },
                    // Mark as having local metadata if we filled in any fields
                    cacheTimestamp = System.currentTimeMillis()
                )

            enrichedMetadataRepository.upsertFromAutomaticEnrichment(updatedMetadata)

            // Log what we filled in
            val filledFields = mutableListOf<String>()
            if (needsGenre) filledFields.add("genre='${updatedLocalMetadata.genre}'")
            if (needsAlbumArt && localArtUrl != null) filledFields.add("albumArt")
            if (needsAlbum) filledFields.add("album='${updatedLocalMetadata.album}'")
            if (needsYear) filledFields.add("year=${updatedLocalMetadata.getReleaseYear()}")

            if (filledFields.isNotEmpty()) {
                Log.i(
                    TAG,
                    "Local metadata fallback for track $trackId: ${filledFields.joinToString(", ")}"
                )
            }

            // Also update the Track table with album art for display
            if (localArtUrl != null) {
                val track = trackRepository.getById(trackId).first()
                if (track != null && track.albumArtUrl.isNullOrBlank()) {
                    val updatedTrack =
                        track.copy(
                            album =
                            track.album.takeUnless { it.isNullOrBlank() }
                                ?: updatedLocalMetadata.album,
                            duration = track.duration ?: updatedLocalMetadata.durationMs
                        )
                    trackRepository.update(updatedTrack)
                    trackRepository.updateAutomaticAlbumArtUrl(trackId, localArtUrl)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving local metadata fallback for track $trackId", e)
        }
    }

    private fun saveListeningEvent(session: PlaybackSession) {
        if (!pendingFinalizations.register(session)) return
        serviceScope.launch {
            // Protect the ended session before potentially failing storage work.
            // Retry even when playback is idle; the journal remains the recovery
            // source until the tracking manager durably accepts the play.
            while (isActive) {
                sessionJournal.checkpointCurrent { recoverableSessions() }
                try {
                    saveListeningEventSuspend(session)
                    pendingFinalizations.complete(session)
                    break
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Log.e(
                        TAG,
                        "Listening session finalization failed; retaining for retry",
                        failure
                    )
                    delay(30_000L)
                }
            }
        }
    }

    /**
     * Suspend variant that performs the save inline (no internal coroutine launch).
     *
     * The normal hot path calls it via [saveListeningEvent] on [serviceScope].
     * The teardown worker can also call it directly after listener callbacks have been
     * cancelled; durable session state is checkpointed first so a process kill remains
     * recoverable without blocking the lifecycle thread.
     */
    private suspend fun saveListeningEventSuspend(
        session: PlaybackSession,
        requireFinalization: Boolean = false
    ) {
        val playDuration = session.calculateCurrentPlayDuration()

        // Don't save plays shorter than the configured minimum.
        if (playDuration < trackingPolicy.minimumPlayDurationMs) {
            Log.d(TAG, "Skipping short play: ${playDuration}ms for '${session.title}'")
            return
        }

        // Apply every policy decision available before resolving the track row.
        if (
            trackingPolicy.evaluateMedia(
                packageName = session.packageName,
                title = session.title,
                artist = session.artist,
                durationMs = session.estimatedDurationMs ?: 0L
            ) == TrackingRuntimePolicy.MediaVerdict.REJECT
        ) {
            return
        }

        // The play cleared the minimum-duration and rule checks, so the user genuinely
        // listened — one of the two things that count as using Tempo today, and therefore
        // what opens the day in the active-user metrics. Launched rather than awaited so a
        // reporting write can never delay saving the listen itself.
        serviceScope.launch { analyticsDailyReporter.reportPresenceIfDue() }

        var trackId = session.trackId
        if (trackId == null) {
            Log.w(
                TAG,
                "No trackId for session '${session.title}', deferring save for ${playDuration}ms play"
            )
            // Wait briefly for the async track insertion to resolve the ID
            var retries = 0
            val maxRetries = 5
            while (!requireFinalization && session.trackId == null && retries < maxRetries) {
                delay(500) // Wait for track insertion
                retries++
            }

            trackId = session.trackId
            if (trackId == null) {
                // Try to find the track by title/artist as a last resort
                try {
                    val track = getOrInsertTrack(
                        session.title,
                        session.artist,
                        session.album,
                        sourcePackage = session.packageName
                    )
                    Log.d(
                        TAG,
                        "Found/created track ${track.id} for deferred save of '${session.title}'"
                    )
                    trackId = track.id
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to save deferred listening event for '${session.title}'", e)
                    throw e
                }
            } else {
                Log.d(
                    TAG,
                    "TrackId resolved after ${retries * 500}ms, saving event for '${session.title}'"
                )
            }
        }

        // A notification-only session can start with an unknown duration. Resolve a reliable
        // DB/enrichment duration at save time and re-apply the maximum then; never reject an
        // unknown duration merely because it was unknown at session start.
        if (session.estimatedDurationMs == null || session.estimatedDurationMs!! <= 0L) {
            val reliableDuration =
                try {
                    trackRepository
                        .getById(trackId)
                        .first()
                        ?.duration
                        ?.takeIf { it > 0L }
                        ?: getTrackDurationFromMetadata(trackId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    null
                }
            if (reliableDuration != null && reliableDuration > 0L) {
                session.estimatedDurationMs = reliableDuration
            }
        }

        if (
            trackingPolicy.evaluateMedia(
                packageName = session.packageName,
                title = session.title,
                artist = session.artist,
                durationMs = session.estimatedDurationMs ?: 0L,
                metadata = localMetadataCache.get(trackId)
            ) == TrackingRuntimePolicy.MediaVerdict.REJECT
        ) {
            return
        }

        // Claim the session. If already claimed, skip saving to prevent duplicate listening events.
        if (!session.eventSaveClaimed.compareAndSet(false, true)) {
            Log.w(
                TAG,
                "Blocked duplicate save for session ${session.sessionId} " +
                    "('${session.title}' by '${session.artist}') — session was already saved"
            )
            return
        }

        try {
            insertListeningEvent(trackId, session)
        } catch (e: CancellationException) {
            session.eventSaveClaimed.set(false)
            throw e
        } catch (e: Exception) {
            session.eventSaveClaimed.set(false)
            throw e
        }
    }

    private suspend fun insertListeningEvent(trackId: Long, session: PlaybackSession) {
        var playDuration = session.calculateCurrentPlayDuration()
        val window = session.eventWindow()
        val currentTime = SystemPlaybackClock.elapsedTimeMillis()

        // Final check for play duration
        if (playDuration < trackingPolicy.minimumPlayDurationMs) {
            Log.d(TAG, "Skipping short play in insert: ${playDuration}ms for '${session.title}'")
            return
        }

        // Also cap at 3x estimated duration (if available) as sanity check
        session.estimatedDurationMs?.let { estimated ->
            if (estimated > 0) {
                val maxReasonable = estimated * 3
                if (playDuration > maxReasonable) {
                    Log.w(
                        TAG,
                        "ANOMALY: Duration ${playDuration}ms is >3x estimated ${estimated}ms, capping to ${maxReasonable}ms for '${session.title}'"
                    )
                    playDuration = maxReasonable
                }
            }
        }

        session.traceFinalized(playDuration)

        // Completion is unknown when the player never supplied a reliable
        // track duration. Guessing a typical 3.5-minute song can mislabel
        // genuine listens as full plays or skips.
        val reliableDuration = session.estimatedDurationMs?.takeIf { it > 0L }
        val completionPct = if (reliableDuration != null) {
            session.calculateCompletionPercent()
        } else {
            0
        }

        // Zero coverage can mean unavailable position data, not a skip.
        val wasSkipped = session.wasSkipped()

        // Check if this is a replay (same track played within 5 minutes)
        val isReplay =
            recentPlaysCache[trackId]?.let { lastPlayTime ->
                (currentTime - lastPlayTime) in 0L until REPLAY_THRESHOLD_MS
            } ?: false

        // Update recent plays cache
        recentPlaysCache[trackId] = currentTime

        // Clean old entries from cache (older than replay threshold)
        val oldThreshold = currentTime - REPLAY_THRESHOLD_MS
        recentPlaysCache.entries.removeIf { it.value < oldThreshold }

        // Record duration with smart estimator for future learning (only full plays are reliable)
        // Record duration with smart estimator for future learning (only full plays are reliable)
        val isFullPlay = completionPct >= FULL_PLAY_COMPLETION_THRESHOLD
        val currentEstimatedDuration = session.estimatedDurationMs
        if (isFullPlay && currentEstimatedDuration != null && currentEstimatedDuration > 0) {
            durationEstimator.recordObservedDuration(
                title = session.title,
                artist = session.artist,
                durationMs = currentEstimatedDuration,
                wasFullPlay = true,
                album = session.album
            )
        }

        // Legacy duration cache update for backward compatibility
        session.estimatedDurationMs?.let { duration ->
            if (duration > 0) {
                val key = PlaybackIdentityKey.of(session.title, session.artist)
                durationEstimateCache.put(key, duration)
            }
        }

        val event =
            ListeningEvent(
                track_id = trackId,
                timestamp = window.startMs,
                playDuration = playDuration,
                completionPercentage = completionPct,
                source = session.packageName,
                wasSkipped = wasSkipped,
                isReplay = isReplay,
                estimatedDurationMs = reliableDuration,
                pauseCount = session.pauseCount,
                sessionId = session.sessionId,
                endTimestamp = window.endMs,
                tzOffsetMinutes = session.startOffsetMinutes,
                // NEW: Enhanced tracking fields
                totalPauseDurationMs = session.totalPauseDurationMs,
                seekCount = session.seekCount,
                positionUpdatesCount = session.positionUpdatesCount,
                wasInterrupted = session.wasInterrupted,
                trackingCapturePath = session.capturePath?.wireValue,
                trackingDurationMethod = "elapsed_playback",
                trackingConfidence = when (session.capturePath) {
                    TrackingCapturePath.MEDIA_SESSION, TrackingCapturePath.PLAYER_BROADCAST ->
                        "player_reported"
                    TrackingCapturePath.NOTIFICATION -> "inferred"
                    null -> null
                },
                volumeLevel =
                (
                    getSystemService(
                        Context.AUDIO_SERVICE
                    ) as android.media.AudioManager
                    ).getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            )

        // Device troubleshooting: privacy-preserving session accounting only.
        // No track title, artist, OAuth credential or package UID in this log.
        // Compare this finalized wall-clock listening time with History's raw
        // playDuration to locate "1 minute per song" reporting regressions.
        Log.i(
            TAG,
            "Finalized listening session id=${session.sessionId} " +
                "listenedMs=$playDuration positionCoverageMs=${session.accumulatedPositionMs} " +
                "positionCallbacks=${session.positionUpdatesCount} " +
                "pauses=${session.pauseCount} seeks=${session.seekCount}"
        )

        // VALIDATION: Validate event before saving
        if (!session.validatePlayDuration()) {
            Log.w(
                TAG,
                "Validation failed for '${session.title}': invalid play duration, capping to max"
            )
            // Still save but with capped duration
        }

        if (!session.validateCompletionPercentage()) {
            Log.w(TAG, "Validation failed for '${session.title}': invalid completion percentage")
        }

        // ANOMALY DETECTION: Log any anomalies for debugging (don't block save)
        val anomalies = session.detectAnomalies()
        if (anomalies.isNotEmpty()) {
            Log.i(TAG, "Anomalies detected for '${session.title}': ${anomalies.joinToString("; ")}")
        }

        try {
            // Use tracking manager for batched saving with retry logic
            val queued = trackingManager.queueEvent(event, session.sessionId)

            if (queued) {
                val eventDetails =
                    buildString {
                        append("'${session.title}' played for ${playDuration / 1000}s")
                        append(" ($completionPct%)")
                        if (wasSkipped) append(" [SKIPPED]")
                        if (isReplay) append(" [REPLAY]")
                        if (session.pauseCount > 0) append(" [${session.pauseCount} pauses]")
                    }
                Log.i(TAG, "Queued listening event: $eventDetails")

                // The manager refreshes statistics only AFTER the event is
                // actually committed to Room (rather than while it sits queued).
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.e(TAG, "Failed to queue listening event, falling back to direct insert", e)
            // Fallback to direct insert — routed through the manager so the
            // session-identity dedup applies on this path as well.
            try {
                val result = trackingManager.saveEventImmediate(event)
                if (result.isFailure) {
                    throw result.exceptionOrNull() ?: IllegalStateException("Immediate save failed")
                }
                if (result.getOrDefault(0L) > 0L) {
                    Log.d(TAG, "Fallback event written to Room")
                    // onPersisted handles refresh for successful direct inserts.
                }
            } catch (fallbackError: Exception) {
                Log.e(
                    TAG,
                    "Direct insert also failed; session claim will be released",
                    fallbackError
                )
                throw fallbackError
            }
        }
    }

    // MediaSession fallback policy; platform registration lives in MediaSessionRegistry.

    private fun onActiveSessionsChanged(controllers: List<MediaController>?) {
        val currentControllers = controllers.orEmpty()
        val newPackageNames = currentControllers.map { it.packageName }.toSet()
        val removedPackages = mediaSessions.packagesSnapshot() - newPackageNames

        removedPackages.forEach { packageName ->
            mediaSessions.detach(packageName)
            metadataReconciliation.forget(packageName)
            val session = playbackStates.remove(packageName)
            if (session != null) {
                Log.d(TAG, "Session ended for '$packageName' (controller removed)")
                session.pause()
                saveListeningEvent(session)
            }
        }

        currentControllers.forEach { controller ->
            val packageName = controller.packageName

            // Android may replace a token for the same package during reconnect/cast handoff.
            // The registry detaches only the stale token and its callback.
            mediaSessions.detachIfTokenChanged(controller)

            if (!mediaSessions.contains(packageName)) {
                when (val decision = trackingPolicy.decidePackage(packageName)) {
                    TrackingDecision.ALLOW -> {
                        val callback = PackageSpecificCallback(packageName)
                        mediaSessions.attach(controller, callback)
                        processMediaControllerState(controller)
                    }

                    TrackingDecision.UNKNOWN -> {
                        val metadata = controller.metadata
                        if (mediaSessionClassifier.isMusic(controller)) {
                            Log.i(TAG, "Refusing media session from unrecognized app: $packageName")
                            recordDetectedApp(
                                packageName = packageName,
                                title =
                                metadata
                                    ?.getString(MediaMetadata.METADATA_KEY_TITLE)
                                    ?.trim(),
                                artist =
                                metadata
                                    ?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                                    ?.trim()
                            )
                        }
                    }

                    TrackingDecision.BLOCKED, TrackingDecision.NEVER_TRACKED -> {
                        Log.d(TAG, "Skipping ${decision.label} app: $packageName")
                    }
                }
            }
        }

        if (playbackStates.isEmpty()) {
            updateTrackingNotification(null, null)
        }
        updateServiceLifecycle()
    }

    private fun hasFreshSpotifyBroadcast(packageName: String): Boolean {
        if (packageName != "com.spotify.music" ||
            !SpotifyBroadcastPresence.enabled(this)
        ) {
            return false
        }
        val last = lastSpotifyBroadcastAtMs
        return last > 0L && android.os.SystemClock.elapsedRealtime() - last in 0L until 2_500L
    }

    private fun processMediaControllerState(controller: MediaController) {
        // Android may dispatch an older MediaSession snapshot immediately after
        // a fresher Spotify device broadcast. Favor the latter briefly, but fall
        // back to MediaSession if Spotify stops broadcasting.
        if (hasFreshSpotifyBroadcast(controller.packageName)) return
        processPlaybackMetadata(
            controller.packageName,
            controller.metadata,
            controller.playbackState,
            TrackingCapturePath.MEDIA_SESSION
        )
    }

    private fun processPlaybackMetadata(
        packageName: String,
        metadata: MediaMetadata?,
        playbackState: PlaybackState?,
        capturePath: TrackingCapturePath
    ) {
        if (shouldPauseForBattery()) {
            SpotifyBroadcastPresence.clearForPackage(packageName)
            Log.d(
                TAG,
                "Tracking paused (low battery) — ignoring MediaController update from $packageName"
            )
            val session = playbackStates.remove(packageName)
            if (session != null) {
                session.pause()
                saveListeningEvent(session)
            }
            updateTrackingNotification(null, null)
            return
        }

        val state = playbackState?.state

        // Handle stopped/ended states - save the session and remove it
        if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE) {
            SpotifyBroadcastPresence.clearForPackage(packageName)
            val session = playbackStates.remove(packageName)
            if (session != null) {
                Log.d(
                    TAG,
                    "Playback stopped/ended for '$packageName', saving listening event for '${session.title}'"
                )
                session.pause()
                saveListeningEvent(session)

                // Update notification if no active sessions
                if (playbackStates.isEmpty()) {
                    updateTrackingNotification(null, null)
                }
            }
            return
        }

        // Transient player states can arrive with missing or next-track metadata.
        // Freeze the existing clock before identity matching can discard the callback.
        if (state != null && state != PlaybackState.STATE_PLAYING) {
            val current = playbackStates[packageName]
            if (current?.isPlaying == true) {
                current.pause()
                serviceScope.launch { sessionJournal.checkpointCurrent { recoverableSessions() } }
            }
        }

        // Need metadata to process further
        if (metadata == null) return

        val normalizedMetadata =
            LocalMediaMetadata.fromMediaMetadata(
                metadata = metadata,
                sourcePackage = packageName,
                includeArtwork = false
            )
        if (normalizedMetadata == null) {
            Log.d(TAG, "Ignoring MediaSession update with empty title from $packageName")
            return
        }
        val title = normalizedMetadata.title
        val artist = normalizedMetadata.artist
        val album = normalizedMetadata.album
        val duration = normalizedMetadata.durationMs ?: 0L

        if (
            trackingPolicy.evaluateMedia(
                packageName = packageName,
                title = title,
                artist = artist,
                durationMs = duration,
                metadata = normalizedMetadata
            ) == TrackingRuntimePolicy.MediaVerdict.REJECT
        ) {
            removeRejectedSession(packageName, title, artist)
            updateTrackingNotification(null, null)
            updateServiceLifecycle()
            return
        }

        // Get current playback position for replay detection
        val currentPosition = extrapolatedPlaybackPosition(playbackState, duration)

        val isPlaying = state == PlaybackState.STATE_PLAYING
        SpotifyBroadcastPresence.publishFromLocal(
            packageName = packageName,
            title = title,
            artist = artist,
            album = album,
            playing = isPlaying,
            positionMs = currentPosition,
            durationMs = duration,
            albumArtUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
        )

        // CRITICAL: Use synchronized block to prevent race condition when
        // notification and MediaSession callbacks fire simultaneously for the same track.
        val (sessionAction, session) =
            synchronized(sessionOperationLock) {
                val existing = playbackStates[packageName]
                val decision =
                    PlaybackTransitionPolicy.fromMediaSession(
                        existing = existing?.transitionSnapshot(),
                        title = title,
                        artist = artist,
                        isPlaying = isPlaying,
                        currentPositionMs = currentPosition,
                        reportedDurationMs = duration
                    )

                if (decision.replayDetected && existing != null) {
                    Log.d(
                        TAG,
                        "Replay detected for '${existing.title}': position reset from " +
                            "${existing.lastKnownPosition}ms to ${currentPosition}ms"
                    )
                }

                // Position belongs to mutable session bookkeeping, not transition policy.
                existing?.lastKnownPosition = currentPosition
                decision.action to existing
            }

        when (sessionAction) {
            PlaybackTransitionPolicy.Action.UPDATE -> {
                // Same track - update play state and potentially update artist
                val currentSession = session!!

                // Local metadata is parsed *inside* the coroutine below, not here: this is the
                // "same track" branch, which every playback-state callback hits (a player can
                // emit 10-40 of them per track), and `fromMediaMetadata` reads ~10 metadata keys
                // and unparcels + bilinearly rescales album art. That was happening on the main
                // thread on every callback even though the result only feeds `localMetadataCache`,
                // and even when `hasNewData` below decided there was nothing to store.
                val trackId = currentSession.trackId
                if (trackId != null) {
                    // Update cache and check if we should apply local metadata fallback
                    serviceScope.launch {
                        try {
                            // Music players often send metadata in stages — genre, year, etc.
                            // may arrive in later updates.
                            val cachedBefore = localMetadataCache.get(trackId)
                            val localMetadata = LocalMediaMetadata.fromMediaMetadata(
                                metadata,
                                packageName,
                                includeArtwork = cachedBefore?.albumArtBitmap == null
                            ) ?: return@launch

                            // Read again: another callback may have filled the cache during parsing.
                            val cached = localMetadataCache.get(trackId)
                            val hasNewData =
                                cached == null ||
                                    (localMetadata.genre != null && cached.genre == null) ||
                                    (localMetadata.year != null && cached.year == null) ||
                                    (localMetadata.album != null && cached.album == null) ||
                                    (
                                        localMetadata.durationMs != null &&
                                            cached.durationMs == null
                                        ) ||
                                    (
                                        localMetadata.albumArtBitmap != null &&
                                            cached.albumArtBitmap == null
                                        ) ||
                                    (
                                        localMetadata.albumArtUri != null &&
                                            cached.albumArtUri == null
                                        )

                            if (hasNewData) {
                                // Always update the cache with latest data
                                localMetadataCache.put(
                                    trackId,
                                    if (cached != null) {
                                        cached.copy(
                                            genre = localMetadata.genre ?: cached.genre,
                                            album = localMetadata.album ?: cached.album,
                                            year = localMetadata.year ?: cached.year,
                                            durationMs =
                                            localMetadata.durationMs ?: cached.durationMs,
                                            albumArtBitmap =
                                            localMetadata.albumArtBitmap
                                                ?: cached.albumArtBitmap,
                                            albumArtUri =
                                            localMetadata.albumArtUri ?: cached.albumArtUri
                                        )
                                    } else {
                                        localMetadata
                                    }
                                )
                                Log.d(
                                    TAG,
                                    "Updated local metadata cache for track $trackId (genre: ${localMetadata.genre}, album: ${localMetadata.album})"
                                )
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Error updating local metadata cache", e)
                        }
                    }

                    // Schedule a delayed metadata retry after 1 minute if not already scheduled
                    // This catches metadata that streaming apps send late (after initial batch)
                    if (!currentSession.delayedMetadataRetryScheduled) {
                        currentSession.delayedMetadataRetryScheduled = true
                        serviceScope.launch {
                            delay(60_000) // Wait 1 minute
                            // Only proceed if this track is still playing (same session)
                            val stillSameSession =
                                playbackStates[packageName]?.let {
                                    it.trackId == trackId &&
                                        it.sessionId == currentSession.sessionId
                                } ?: false

                            if (stillSameSession) {
                                Log.d(
                                    TAG,
                                    "Performing delayed metadata retry for track $trackId after 1 minute"
                                )
                                val latestCachedMetadata = localMetadataCache.get(trackId)
                                if (latestCachedMetadata != null) {
                                    saveLocalMetadataFallback(trackId, latestCachedMetadata)
                                }
                            }
                        }
                    }
                }

                // Update artist if we now have a better one
                if (me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(currentSession.artist) &&
                    !me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(artist)
                ) {
                    Log.d(
                        TAG,
                        "Updating session artist from '${currentSession.artist}' to '$artist' for '$title'"
                    )
                    currentSession.artist = artist

                    // Update the track in database if we have a trackId
                    currentSession.trackId?.let { trackId ->
                        serviceScope.launch {
                            try {
                                val track = trackRepository.getById(trackId).first()
                                if (track != null &&
                                    me.avinas.tempo.utils.ArtistParser
                                        .isUnknownArtist(track.artist)
                                ) {
                                    Log.i(
                                        TAG,
                                        "Updating track $trackId artist from '${track.artist}' to '$artist'"
                                    )
                                    val updatedTrack = track.copy(artist = artist)
                                    trackRepository.update(updatedTrack)

                                    // Re-link artists and trigger enrichment
                                    artistLinkingService.linkArtistsForTrack(updatedTrack)
                                    EnrichmentWorker.enqueueImmediate(applicationContext, trackId)
                                }
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to update track artist", e)
                            }
                        }
                    }

                    updateTrackingNotification(title, artist)
                }

                // KEY: Update position tracking with actual MediaSession position
                // This is the core of position-based tracking
                currentSession.updatePosition(
                    currentPosition,
                    isPlaying,
                    playbackState?.playbackSpeed ?: 1f
                )

                if (isPlaying && !currentSession.isPlaying) {
                    currentSession.resume()
                    Log.d(TAG, "Resumed: '$title' at position ${currentPosition}ms")
                } else if (!isPlaying && currentSession.isPlaying) {
                    currentSession.pause()
                    serviceScope.launch {
                        sessionJournal.checkpointCurrent { recoverableSessions() }
                    }
                    Log.d(
                        TAG,
                        "Paused: '$title' at position ${currentPosition}ms, accumulated: ${currentSession.accumulatedPositionMs}ms"
                    )
                }
                if (duration > 0) {
                    currentSession.estimatedDurationMs = duration
                }
            }

            PlaybackTransitionPolicy.Action.IGNORE -> return

            PlaybackTransitionPolicy.Action.NEW -> {
                // Detach previous session before saving so subsequent callbacks cannot re-save it.
                session?.let {
                    playbackStates.remove(packageName, it)
                    it.pause()
                    saveListeningEvent(it)
                }

                val localMetadata = normalizedMetadata

                if (
                    trackingPolicy.evaluateMedia(
                        packageName = packageName,
                        title = title,
                        artist = artist,
                        durationMs = duration,
                        metadata = localMetadata
                    ) == TrackingRuntimePolicy.MediaVerdict.REJECT
                ) {
                    Log.d(
                        TAG,
                        "Content rejected by tracking policy: '$title' by '$artist' from $packageName"
                    )
                    return
                }

                // Check if this is likely an advertisement - skip tracking ads
                if (artist.isNotBlank() &&
                    !me.avinas.tempo.utils.ArtistParser
                        .isUnknownArtist(artist) &&
                    localMetadata.isLikelyAdvertisement()
                ) {
                    if (loggedAdvertisementSkips.put(title, true) == null) {
                        Log.d(TAG, "Skipping likely advertisement: '$title' from $packageName")
                    }
                    return
                }

                loggedAdvertisementSkips.evictAll()

                val newSession =
                    PlaybackSession(
                        packageName = packageName,
                        title = title,
                        artist = artist,
                        album = album,
                        isPlaying = true,
                        estimatedDurationMs = if (duration > 0) duration else null,
                        playbackStartPosition = currentPosition,
                        lastKnownPosition = currentPosition,
                        lastRecordedPosition = currentPosition,
                        accumulatedPositionMs = 0,
                        isLikelyMusic = true,
                        capturePath = capturePath
                    )

                // Add to playback states immediately so we start tracking time
                playbackStates[packageName] = newSession
                updateTrackingNotification(title, artist)

                // Insert track asynchronously
                serviceScope.launch {
                    try {
                        val richMetadata =
                            LocalMediaMetadata.fromMediaMetadata(metadata, packageName)
                                ?: localMetadata
                        val track = getOrInsertTrack(
                            title,
                            artist,
                            album,
                            sourcePackage = packageName,
                            metadata = richMetadata
                        )
                        newSession.trackId = track.id
                        Log.d(TAG, "Track ID ${track.id} assigned for '$title' (via MediaSession)")

                        // Save the extracted art off the MediaController callback (main) thread —
                        // JPEG encode + file write there was a jank/ANR risk on rapid track skips.
                        val localArtUrl =
                            richMetadata.albumArtBitmap
                                ?.let { localAlbumArtStore.save(it, title, artist) }

                        // Cache local art URI for downstream metadata fallback
                        if (localArtUrl != null) {
                            val currentCache = localMetadataCache.get(track.id) ?: richMetadata
                            localMetadataCache.put(
                                track.id,
                                currentCache.copy(albumArtUri = localArtUrl)
                            )
                            Log.d(TAG, "Updated local metadata cache with art URI: $localArtUrl")
                        }

                        // A committed file can replace the bitmap held across the delay.
                        val fallbackMetadata = richMetadata.forDeferredFallback(localArtUrl)
                        // Save local metadata as fallback (delayed to let external enrichment run first)
                        if (fallbackMetadata.hasRichMetadata()) {
                            delay(30_000)
                            val latestMetadata =
                                localMetadataCache.get(track.id) ?: fallbackMetadata
                            saveLocalMetadataFallback(track.id, latestMetadata)
                        } else if (localArtUrl != null) {
                            delay(20_000)
                            localAlbumArtStore.applyFallbackIfMissing(track.id, localArtUrl)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error inserting track", e)
                    }
                }
            }

            PlaybackTransitionPolicy.Action.IGNORE -> {
                // Not playing and not same track - nothing to do
            }
        }

        // The callback path must update live time after applying position and
        // pause/resume transitions. The notification was updated earlier with
        // the previous count, and position polling stops when paused.
        playbackStates[packageName]?.takeIf {
            it.title == title && it.artist == artist
        }?.let { active ->
            SpotifyBroadcastPresence.publishFromLocal(
                packageName = packageName,
                title = active.title,
                artist = active.artist,
                album = active.album,
                playing = active.isPlaying,
                positionMs = active.lastRecordedPosition,
                durationMs = active.estimatedDurationMs ?: 0L,
                listenedMs = active.calculateCurrentPlayDuration(),
                albumArtUri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            )
        }
    }

    inner class PackageSpecificCallback(private val packageName: String) :
        MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            val trace = TrackingTrace.local
            if (trace.enabled.value) {
                val info = runCatching { mediaSessions[packageName]?.playbackInfo }.getOrNull()
                trace.record(
                    TrackingTrace.Event.PLAYER_STATE,
                    remote = info?.let {
                        it.playbackType ==
                            MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
                    },
                    muted = info?.takeIf {
                        it.maxVolume > 0 &&
                            it.volumeControl != android.media.VolumeProvider.VOLUME_CONTROL_FIXED
                    }?.let {
                        it.currentVolume ==
                            0
                    },
                    state = state?.state,
                    positionMs = state?.position,
                    speed = state?.playbackSpeed
                )
            }
            TrackingServiceHeartbeat.markMediaSessionCallback(applicationContext)
            mediaSessions[packageName]?.let { controller ->
                processMediaControllerState(controller)
                updateServiceLifecycle()
            }
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            TrackingTrace.local.record(TrackingTrace.Event.PLAYER_METADATA_CHANGED)
            TrackingServiceHeartbeat.markMediaSessionCallback(applicationContext)
            mediaSessions[packageName]?.let { controller ->
                processMediaControllerState(controller)
                updateServiceLifecycle()
            }
        }

        override fun onSessionDestroyed() {
            super.onSessionDestroyed()
            // A destroyed old token may race a replacement registration. Only the callback still
            // owned by this package is allowed to detach the controller/session.
            if (!mediaSessions.detachIfCurrent(packageName, this)) return
            TrackingTrace.local.record(TrackingTrace.Event.PLAYER_DESTROYED)

            TrackingServiceHeartbeat.markMediaSessionCallback(applicationContext)
            Log.d(TAG, "Session destroyed for $packageName")
            val session = playbackStates.remove(packageName)
            if (session != null) {
                session.pause()
                saveListeningEvent(session)
                updateTrackingNotification(null, null)
            }
            updateServiceLifecycle()
        }
    }

    // Foreground service notification

    /**
     * Creates or refreshes both notification channels without throwing.
     */
    private fun createNotificationChannel() {
        try {
            // Main channel for when actively tracking music
            val trackingChannel =
                NotificationChannel(
                    CHANNEL_ID,
                    "Music Tracking",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows when Tempo is actively tracking your music"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }

            // Silent channel for background monitoring (minimal visibility)
            val silentChannel =
                NotificationChannel(
                    CHANNEL_ID + "_silent",
                    "Background Monitoring",
                    // Minimal importance - won't show on status bar
                    NotificationManager.IMPORTANCE_MIN
                ).apply {
                    description = "Silent notification when waiting for music"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                }

            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(trackingChannel)
            manager.createNotificationChannel(silentChannel)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create notification channels", e)
        }
    }

    /**
     * Checks that both notification channels exist, recreating them if wiped by the system.
     * Posting a foreground notification without a valid channel triggers BadForegroundServiceNotificationException.
     */
    private fun ensureNotificationChannelsExist(): Boolean =
        ForegroundNotificationGuard.ensureChannelsExist(this, TRACKING_CHANNEL_IDS, TAG)

    /**
     * Promotes the service to the foreground, returning whether it succeeded.
     *
     * A `false` result means no notification could be posted on any channel at all (neither the
     * tracking channels nor the guard's own fallback), or that `startForeground()` itself threw.
     *
     * A `false` result must never be turned into `stopSelf()`: `startForegroundService()` creates an
     * obligation that only a `startForeground()` call reaching the system server clears
     * (`ServiceRecord.fgRequired`, cleared in `ActiveServices.setServiceForegroundInnerLocked`). A
     * service brought down while that flag is still set crashes the process with
     * `android.app.RemoteServiceException` from `ActivityThread$H.handleMessage`
     * (`ActiveServices.bringDownServiceLocked` posts `SERVICE_FOREGROUND_CRASH_MSG` → the app-side
     * `ActivityThread.throwRemoteServiceException`). The framework's own start deadline does the same
     * thing, so the only non-crashing outcome is to satisfy the obligation.
     */
    private fun startForegroundServiceWithNotification(): Boolean {
        // The framework validates the notification asynchronously, on the ActivityManager handler
        // thread (ServiceRecord.postNotification), so a rejection cannot be caught around
        // startForeground() — it stops the service and kills the process. Verify here that the
        // notification names an existing channel and has a small icon, the two conditions the
        // framework kills for.
        //
        // The fallback channel is what keeps a failure here from becoming the crash described above:
        // a plain notification on a channel this app owns is always acceptable to the framework.
        val notification =
            ForegroundNotificationGuard.buildPromotableOrFallback(this, TRACKING_CHANNEL_IDS, TAG) {
                buildTrackingNotificationSafely(null, null)
            }
        if (notification == null) {
            Log.e(TAG, "Skipping foreground promotion: no acceptable notification available")
            return false
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Exception) {
            // A transient failure (e.g. foreground-start window lapsed, or the system
            // forbids the type) must not crash the service. Stop cleanly instead.
            Log.e(TAG, "Failed to enter foreground state", e)
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {
            }
            false
        }
    }

    /**
     * Builds the tracking notification, falling back to a minimal notification if state lookups fail.
     */
    private fun buildTrackingNotificationSafely(
        currentTrack: String?,
        currentArtist: String?
    ): Notification = try {
        buildTrackingNotification(currentTrack, currentArtist)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to build tracking notification; using minimal fallback", e)
        NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setContentTitle("Tempo")
            .setContentText("Waiting for music...")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun buildTrackingNotification(
        currentTrack: String?,
        currentArtist: String?
    ): Notification {
        val contentIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        // If we are paused specifically due to low battery, show a clear status.
        // This keeps users informed instead of silently showing "Waiting for music..."
        if (shouldPauseForBattery()) {
            val batteryLevel = BatteryUtils.getBatteryLevel(this)
            return NotificationCompat
                .Builder(this, CHANNEL_ID + "_silent")
                .setContentTitle(getString(R.string.tracking_battery_paused_title))
                .setContentText(
                    getString(
                        R.string.tracking_battery_paused_message,
                        batteryLevel,
                        BatteryUtils.CRITICAL_BATTERY_LEVEL
                    )
                )
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(contentIntent)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET)
                .setSilent(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }

        // Count music sessions being actively tracked
        val activeMusicSessions = playbackStates.count {
            it.value.isLikelyMusic &&
                it.value.isPlaying
        }
        val isActivelyTracking = currentTrack != null || activeMusicSessions > 0

        // Use silent channel when not actively tracking music
        val channelId = if (isActivelyTracking) CHANNEL_ID else CHANNEL_ID + "_silent"

        return if (isActivelyTracking) {
            // ACTIVE TRACKING: Show meaningful notification
            val contentText =
                if (currentTrack != null && currentArtist != null) {
                    val session = playbackStates.values.find {
                        it.title == currentTrack &&
                            it.artist == currentArtist
                    }
                    val timeInfo =
                        session?.let {
                            val secs = it.accumulatedPositionMs / 1000
                            if (secs > 0) " (${secs}s)" else ""
                        } ?: ""

                    // Anti-gaming warning: muted playback does not earn XP.
                    val volume = getCurrentMusicStreamVolume()
                    val mutedWarning = if (volume ==
                        0
                    ) {
                        " [Muted playback detected - XP paused]"
                    } else {
                        ""
                    }

                    "🎵 $currentTrack - $currentArtist$timeInfo$mutedWarning"
                } else {
                    "🎵 Tracking $activeMusicSessions music session(s)"
                }

            NotificationCompat
                .Builder(this, channelId)
                .setContentTitle("Tempo is tracking music")
                .setContentText(contentText)
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(contentIntent)
                // Show on lock screen when tracking
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        } else {
            // NOT TRACKING: Minimal silent notification (required by Android for foreground service)
            NotificationCompat
                .Builder(this, channelId)
                .setContentTitle("Tempo")
                .setContentText("Waiting for music...")
                .setSmallIcon(R.drawable.ic_notification)
                .setOngoing(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_MIN) // Minimum priority
                .setContentIntent(contentIntent)
                .setVisibility(NotificationCompat.VISIBILITY_SECRET) // Hide from lock screen
                .setSilent(true) // No sound/vibration
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }

    private fun updateTrackingNotification(currentTrack: String?, currentArtist: String?) {
        // Debounce against elapsed time, not a wall clock that can jump on sync.
        val now = android.os.SystemClock.elapsedRealtime()
        val currentVolume = getCurrentMusicStreamVolume()
        val isPausedForBattery = shouldPauseForBattery()

        // Publish the existing notification-tracking session as a fallback for
        // players that do not expose MediaSession callbacks (or Spotify broadcast).
        // This is independent of foreground-notification throttling.
        val presenceSession = if (!currentTrack.isNullOrBlank()) {
            playbackStates.values.firstOrNull {
                it.title == currentTrack && it.artist == currentArtist
            }
        } else {
            null
        }
        if (presenceSession != null) {
            SpotifyBroadcastPresence.publishFromLocal(
                packageName = presenceSession.packageName,
                title = presenceSession.title,
                artist = presenceSession.artist,
                album = presenceSession.album,
                playing = presenceSession.isPlaying,
                positionMs = presenceSession.lastRecordedPosition,
                durationMs = presenceSession.estimatedDurationMs ?: 0L,
                listenedMs = presenceSession.calculateCurrentPlayDuration()
            )
        } else if (playbackStates.isEmpty()) {
            SpotifyBroadcastPresence.clearLocalIfNoSession()
        }

        // Create notification content identifier for comparison.
        // Include isPausedForBattery so the "🪫" notification always appears immediately
        // when battery drops and disappears immediately when it recovers — the debounce
        // must not suppress a battery-state transition.
        val contentId =
            "$currentTrack|$currentArtist|${hasActivePlayback()}|" +
                "$currentVolume|$isPausedForBattery"

        // Debounce: skip update if content hasn't changed and updated within last 2 seconds
        // Increased from 1s to 2s to reduce notification spam during rapid MediaSession callbacks
        if (contentId == lastNotificationContent &&
            now - lastNotificationUpdate in 0L until 2_000L
        ) {
            // Silent skip - no logging needed for normal debounce behavior
            return
        }

        // Verify channels exist to prevent SecurityException on foreground service notifications.
        if (!ensureNotificationChannelsExist()) return

        val notification = buildTrackingNotificationSafely(currentTrack, currentArtist)

        // Re-notifying the foreground notification id re-runs the framework's async validation
        // (ServiceRecord.postNotification), so the same checks that gate promotion apply here.
        ForegroundNotificationGuard.rejectionReason(this, notification)?.let { reason ->
            Log.e(TAG, "Skipping notification update: $reason")
            return
        }

        val manager = getSystemService(NotificationManager::class.java)
        try {
            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update tracking notification", e)
            return
        }

        // Track last update
        lastNotificationUpdate = now
        lastNotificationContent = contentId

        Log.v(TAG, "Notification updated: ${if (hasActivePlayback()) "tracking" else "idle"}")
    }

    private fun getCurrentMusicStreamVolume(): Int {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        return audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        localMetadataCache.onTrimMemory(level)
    }

    override fun onDestroy() {
        TrackingTrace.local.record(TrackingTrace.Event.SERVICE_STOPPED)
        Log.i(TAG, "MusicTrackingService destroyed - saving active sessions")

        if (::trackingRules.isInitialized) trackingRules.unregisterListener(durationRulesListener)

        // Stop journal scheduling and position polling so no further state changes arrive.
        if (::sessionJournal.isInitialized) sessionJournal.cancelAutoSave()
        positionPollingJob?.cancel()
        strandedReapJob?.cancel()

        spotifyBroadcastBridge?.stop()
        spotifyBroadcastBridge = null
        SpotifyBroadcastPresence.clearForStoppedTrackingService()

        // Unregister battery state receiver
        batteryStateReceiver?.let {
            try {
                unregisterReceiver(it)
                Log.d(TAG, "BatteryStateReceiver unregistered")
            } catch (e: Exception) {
                Log.w(TAG, "Error unregistering BatteryStateReceiver", e)
            }
            batteryStateReceiver = null
        }

        // Reset connection state
        synchronized(connectionLock) {
            isListenerConnected = false
        }

        // Release both the manager observer and per-token callbacks. onDestroy can run after
        // an early onCreate failure, before the registry was assigned.
        if (::mediaSessions.isInitialized) mediaSessions.release()
        observedMediaNotificationKeys.clear()

        // Freeze active sessions before tearing down callback scopes. A recovery snapshot is
        // written before any final event conversion, so a process death during the async flush
        // leaves enough durable state for the next service instance to recover the play.
        val playbackSnapshot = playbackStates.values.toList()
        playbackSnapshot.forEach { it.pause() }
        playbackStates.clear()

        // Listener/policy observers belong to the service lifecycle and should stop immediately.
        // MusicTrackingManager uses its own IO scope, so its durable queue remains available to
        // the teardown worker below.
        heartbeatJob?.cancel()
        heartbeatJob = null
        serviceScope.cancel()

        shutdownScope.launch {
            try {
                // Cancelled callbacks must finish before teardown snapshots are written.
                serviceScope.coroutineContext[Job]?.join()
                if (!::sessionJournal.isInitialized ||
                    !::trackingManager.isInitialized
                ) {
                    return@launch
                }
                val flushed =
                    try {
                        withTimeoutOrNull(SHUTDOWN_FLUSH_TIMEOUT_MS) {
                            // This is intentionally off the lifecycle thread. Commit the final recovery
                            // snapshot first; only clear it after every final event and pending queue
                            // entry has reached durable database/offline storage.
                            val finalSessions = pendingFinalizations.including(playbackSnapshot)
                            finalSessions.forEach { it.pause() }
                            sessionJournal.checkpointSnapshot(
                                finalSessions.associate { it.sessionId to it.recoverySnapshot() }
                            )
                            finalSessions.forEach { session ->
                                saveListeningEventSuspend(session, requireFinalization = true)
                            }
                            trackingManager.flushAll()
                            true
                        } ?: false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Log.e(TAG, "Error during asynchronous shutdown flush", failure)
                        false
                    }

                if (flushed) {
                    try {
                        if (sessionJournal.completeCleanShutdown()) {
                            Log.i(
                                TAG,
                                "Shutdown flush complete, metrics: ${trackingManager.getMetrics()}"
                            )
                        } else {
                            Log.w(
                                TAG,
                                "Shutdown flushed live events; unfinished recovery remains journaled"
                            )
                        }
                    } catch (failure: Exception) {
                        // Keep the service-active marker on failure so recovery remains conservative.
                        Log.w(TAG, "Error clearing persisted sessions on shutdown", failure)
                    }
                } else {
                    Log.w(TAG, "Shutdown flush incomplete — persisted sessions left for recovery")
                }
            } finally {
                // Keep the handoff closed until even a timed-out older manager has stopped.
                withContext(NonCancellable) {
                    trackingIoScope.coroutineContext[Job]?.cancelAndJoin()
                    persistenceTicket?.finish()
                }
                shutdownScope.cancel()
            }
        }

        // Log service uptime
        val uptime = System.currentTimeMillis() - serviceStartTime.get()
        if (::durationEstimator.isInitialized) {
            Log.i(
                TAG,
                "Service uptime: ${uptime / 1000}s, Duration estimator stats: ${durationEstimator.getStats()}"
            )
        }

        TrackingServiceHeartbeat.markListenerDisconnected(this)
        super.onDestroy()
    }

    /**
     * Cached preference value — whether to pause tracking when battery is low.
     * Updated from the service's coroutine scope every time preferences change.
     * Defaults to true so the first check (before prefs load) is conservative.
     */
    @Volatile
    private var cachedPauseOnLowBattery: Boolean = true

    private fun recordPowerState() {
        val trace = TrackingTrace.local
        if (!trace.enabled.value) return
        val power = BatteryUtils.snapshot(this)
        val event = if (power.externallyPowered) {
            TrackingTrace.Event.EXTERNAL_POWER
        } else {
            TrackingTrace.Event.ON_BATTERY
        }
        trace.record(event, state = power.level)
    }

    /** Battery broadcasts already arrive in this running service; no foreground-service restart. */
    private fun applyBatteryPolicy() {
        recordPowerState()
        serviceScope.launch {
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (shouldPauseForBattery()) {
                    TrackingTrace.local.record(TrackingTrace.Event.LOW_BATTERY_PAUSE)
                    for (session in playbackStates.values.toList()) {
                        if (playbackStates.remove(session.packageName, session)) {
                            SpotifyBroadcastPresence.clearForPackage(session.packageName)
                            session.pause()
                            saveListeningEvent(session)
                        }
                    }
                    updateServiceLifecycle()
                } else {
                    TrackingTrace.local.record(TrackingTrace.Event.CAPTURE_AVAILABLE)
                    // Existing controllers may not emit a new callback on power connection.
                    reevaluateActiveContent()
                }
            }
        }
    }

    private fun shouldPauseForBattery(): Boolean {
        if (!cachedPauseOnLowBattery) return false
        return BatteryUtils.isCriticalBattery(this)
    }

    /**
     * Get service health information for debugging.
     */
    fun getServiceHealth(): ServiceHealth = ServiceHealth(
        isListenerConnected = isListenerConnected,
        activeSessionCount = playbackStates.size,
        trackingMetrics = trackingManager.getMetrics(),
        durationEstimatorStats = durationEstimator.getStats(),
        uptimeMs = System.currentTimeMillis() - serviceStartTime.get()
    )
}

internal class SessionRecoveryWorker(
    private val scope: CoroutineScope,
    private val retryDelayMs: Long = 30_000L
) {
    private var job: Job? = null

    @Synchronized
    fun start(onFailure: (Exception) -> Unit, recover: suspend () -> Unit) {
        if (job?.isActive == true) return
        val worker = scope.launch(start = CoroutineStart.LAZY) {
            while (isActive) {
                try {
                    recover()
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    onFailure(failure)
                    delay(retryDelayMs)
                }
            }
        }
        job = worker
        worker.start()
    }
}

/**
 * Service health information for debugging and monitoring.
 */
data class ServiceHealth(
    val isListenerConnected: Boolean,
    val activeSessionCount: Int,
    val trackingMetrics: TrackingMetrics,
    val durationEstimatorStats: EstimatorStats,
    val uptimeMs: Long
)

/**
 * Eviction rules for sessions whose source app has gone. Extracted from the service so the
 * policy is unit-testable without an Android `Service` instance.
 *
 * A session can outlive its app: the app is killed or retracts its notification and the removal
 * callback either never arrives or arrives stripped of the metadata that made it recognizable as
 * media. Because a paused session is deliberately kept on screen (so pausing music does not blank
 * the notification), that stranded entry then pinned the permanent notification to a finished
 * item — for hours, and surviving a force-stop of the source app. These rules are the backstop.
 */
internal object StrandedSessionRules {

    /** Why a session was evicted. */
    internal enum class Reason(val description: String) {
        PAUSED_BELOW_MINIMUM("paused below the minimum play duration"),
        SOURCE_GONE("source app has no controller or notification")
    }

    /**
     * Minimum idle time before a paused session that has not reached the minimum play duration
     * is dropped. Such a session can never be saved — `saveListeningEvent` discards it — so
     * evicting it loses nothing. This is the voice-note case: too short to journal, but
     * previously left in memory driving the notification.
     */
    const val BELOW_MINIMUM_PAUSE_TTL_MS = 2 * 60 * 1000L

    /**
     * Grace period before a session with no live MediaController and no posted notification is
     * treated as stranded. Long enough to survive a momentary gap while an app rebuilds its
     * notification (track change, process restart).
     */
    const val STRANDED_SESSION_GRACE_MS = 60_000L

    /**
     * The session facts the rules need. Keeps this object free of [MusicTrackingService] types
     * so it stays trivially constructible in tests.
     */
    internal data class Snapshot(
        val packageName: String,
        val isPlaying: Boolean,
        val playDurationMs: Long,
        val lastUpdateAt: Long,
        val hasLiveController: Boolean
    )

    /**
     * Returns why [snapshot] should be evicted, or null when the session is still legitimate.
     *
     * A genuinely paused track survives both rules: its media notification is still posted, and
     * once it has played past the minimum it is no longer eligible under the first rule.
     *
     * @param postedNotificationPackages resolves the packages with a posted notification. It is
     *   a lambda on purpose: reading it costs a binder IPC that marshals the entire notification
     *   list, so the first rule — which is decided by local state alone — must return before it
     *   is ever invoked. Returning null means "unknown" (listener disconnected), which keeps the
     *   session rather than evicting on a guess.
     */
    fun reapReason(
        snapshot: Snapshot,
        minimumPlayDurationMs: Long,
        now: Long,
        postedNotificationPackages: () -> Set<String>?
    ): Reason? {
        val idleForMs = now - snapshot.lastUpdateAt

        if (!snapshot.isPlaying &&
            snapshot.playDurationMs < minimumPlayDurationMs &&
            idleForMs >= BELOW_MINIMUM_PAUSE_TTL_MS
        ) {
            return Reason.PAUSED_BELOW_MINIMUM
        }

        val postedPackages = postedNotificationPackages() ?: return null

        if (!snapshot.hasLiveController &&
            snapshot.packageName !in postedPackages &&
            idleForMs >= STRANDED_SESSION_GRACE_MS
        ) {
            return Reason.SOURCE_GONE
        }

        return null
    }
}
