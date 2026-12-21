package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import me.avinas.tempo.data.local.ArchiveTimestampCodec
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.AlbumAlias
import me.avinas.tempo.data.local.entities.AppPreference
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ArtistAlias
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.DailyChallenge
import me.avinas.tempo.data.local.entities.EnrichedMetadata
import me.avinas.tempo.data.local.entities.ImportBatch
import me.avinas.tempo.data.local.entities.LastFmImportMetadata
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ManualContentMark
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackAlias
import me.avinas.tempo.data.local.entities.TrackArtist
import me.avinas.tempo.data.local.entities.UserKnownArtist
import me.avinas.tempo.data.local.entities.UserLevel
import me.avinas.tempo.data.local.entities.UserPreferences

/**
 * Streaming JSON codec for [TempoExportData] (the `data.json` inside a backup ZIP).
 *
 * The two unbounded tables — listening events and the scrobble archive — are never
 * materialized as a whole list. On write they are pulled page by page through
 * suspending lambdas and emitted row by row; on read the caller receives the raw
 * [JsonReader] positioned at the array and consumes it row by row. Every other
 * table is bounded by library size and handled as a plain list.
 *
 * The wire format is field-for-field identical to the previous whole-object Moshi
 * serialization of [TempoExportData]: same property names, same per-entity JSON
 * (identical adapters from the same [Moshi] instance), nulls omitted.
 * Format 14 and earlier remain importable. Format 15 carries import provenance
 * so older readers can explicitly decline a backup they cannot preserve.
 */
internal class TempoExportJsonCodec(private val moshi: Moshi) {

    private val batchAdapter: JsonAdapter<ImportBatch> = moshi.adapter(ImportBatch::class.java)
    private val trackAdapter: JsonAdapter<Track> = moshi.adapter(Track::class.java)
    private val artistAdapter: JsonAdapter<Artist> = moshi.adapter(Artist::class.java)
    private val albumAdapter: JsonAdapter<Album> = moshi.adapter(Album::class.java)
    private val albumAliasAdapter: JsonAdapter<AlbumAlias> = moshi.adapter(AlbumAlias::class.java)
    private val trackArtistAdapter: JsonAdapter<TrackArtist> = moshi.adapter(
        TrackArtist::class.java
    )
    private val listeningEventAdapter: JsonAdapter<ListeningEvent> = moshi.adapter(
        ListeningEvent::class.java
    )
    private val observationAdapter: JsonAdapter<BackupListeningObservation> = moshi.adapter(
        BackupListeningObservation::class.java
    )
    private val enrichedMetadataAdapter: JsonAdapter<EnrichedMetadata> = moshi.adapter(
        EnrichedMetadata::class.java
    )
    private val userPreferencesAdapter: JsonAdapter<UserPreferences> = moshi.adapter(
        UserPreferences::class.java
    )
    private val userLevelAdapter: JsonAdapter<UserLevel> = moshi.adapter(UserLevel::class.java)
    private val badgeAdapter: JsonAdapter<Badge> = moshi.adapter(Badge::class.java)
    private val userKnownArtistAdapter: JsonAdapter<UserKnownArtist> = moshi.adapter(
        UserKnownArtist::class.java
    )
    private val dailyChallengeAdapter: JsonAdapter<DailyChallenge> = moshi.adapter(
        DailyChallenge::class.java
    )
    private val artistAliasAdapter: JsonAdapter<ArtistAlias> = moshi.adapter(
        ArtistAlias::class.java
    )
    private val trackAliasAdapter: JsonAdapter<TrackAlias> = moshi.adapter(TrackAlias::class.java)
    private val manualContentMarkAdapter: JsonAdapter<ManualContentMark> = moshi.adapter(
        ManualContentMark::class.java
    )
    private val appPreferenceAdapter: JsonAdapter<AppPreference> = moshi.adapter(
        AppPreference::class.java
    )
    private val scrobbleArchiveAdapter: JsonAdapter<ScrobbleArchive> = moshi.adapter(
        ScrobbleArchive::class.java
    )
    private val lastFmImportMetadataAdapter: JsonAdapter<LastFmImportMetadata> =
        moshi.adapter(LastFmImportMetadata::class.java)
    private val stringMapAdapter: JsonAdapter<Map<String, String>> = moshi.adapter(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    )

    /**
     * Handlers for the two streamed arrays during [read]. When a handler is null the
     * array is skipped entirely (used by the first import pass, which only needs the
     * bounded tables). Handlers receive one parsed row at a time; the array framing
     * is consumed by the codec.
     */
    data class StreamHandlers(
        val onListeningEvent: ((ListeningEvent) -> Unit)? = null,
        val onScrobbleArchiveRow: ((ScrobbleArchive) -> Unit)? = null,
        val onListeningEventWithEvidence: (
            (ListeningEvent, List<BackupListeningObservation>) -> Unit
        )? = null
    )

    /**
     * Write the full export document. [shell] carries every bounded table; its
     * `listeningEvents` and `scrobbleArchive` lists are ignored in favor of the
     * paged sources. Each lambda returns the next page of rows, or null/empty when
     * exhausted.
     */
    @Suppress("DEPRECATION")
    suspend fun write(
        writer: JsonWriter,
        shell: TempoExportData,
        eventPages: suspend () -> List<ListeningEvent>?,
        archivePages: suspend () -> List<ScrobbleArchive>?,
        observationPage: suspend (
            List<Long>
        ) -> Map<Long, List<BackupListeningObservation>> = { emptyMap() }
    ) {
        check(
            shell.version >= 11 || shell.albums.none {
                it.releaseYearManuallySet || it.releaseTypeManuallySet
            }
        ) { "Manual album release choices require the full backup format." }
        check(shell.version >= 13 || shell.albumAliases.isEmpty()) {
            "Album aliases require the full backup format."
        }
        check(
            shell.version >= 14 || (
                shell.tracks.none { it.durationManuallySet } &&
                    shell.artists.none {
                        it.genresManuallySet || it.countryManuallySet ||
                            it.artistTypeManuallySet
                    }
                )
        ) {
            "Manual track and artist choices require the full backup format."
        }
        check(
            shell.importBatches.isEmpty() ||
                shell.version >= TempoExportData.IMPORT_PROVENANCE_VERSION
        ) {
            "Import batch manifests require backup format 15"
        }
        val batchIds = validateImportBatches(shell.importBatches)
        writer.beginObject()

        writer.name("version").value(shell.version)
        writer.name("exportedAt").value(shell.exportedAt)
        writer.name("appVersion").value(shell.appVersion)
        writer.name("schemaVersion").value(shell.schemaVersion)
        shell.userName?.let { writer.name("userName").value(it) }
        shell.userProfileImagePath?.let { writer.name("userProfileImagePath").value(it) }
        shell.appearance?.let { writer.name("appearance").value(it) }

        if (shell.importBatches.isNotEmpty()) {
            writeArray(writer, "importBatches", batchAdapter, shell.importBatches)
        }
        writeArray(writer, "tracks", trackAdapter, shell.tracks)
        writeArray(writer, "artists", artistAdapter, shell.artists)
        writeArray(writer, "albums", albumAdapter, shell.albums)
        writeArray(writer, "trackArtists", trackArtistAdapter, shell.trackArtists)

        writer.name("listeningEvents")
        writer.beginArray()
        var evidenceCount = 0
        while (true) {
            val page = eventPages()
            if (page.isNullOrEmpty()) break
            val evidence = observationPage(page.map { it.id })
            check(
                evidence.keys.all { id ->
                    page.any { it.id == id }
                }
            ) { "Unmapped observation owner" }
            for (event in page) {
                check(
                    !event.hasImportProvenance() ||
                        shell.version >= TempoExportData.IMPORT_PROVENANCE_VERSION
                ) {
                    "Import provenance requires backup format 15"
                }
                check(event.importBatchId?.let { it in batchIds } != false) {
                    "Listening event references a missing import batch"
                }
                val observations = evidence[event.id].orEmpty()
                check(observations.isEmpty() || shell.version >= 12) {
                    "Listening observation evidence requires full backup format 12"
                }
                check(
                    observations.size <= BackupArchivePolicy.MAX_OBSERVATIONS_PER_EVENT &&
                        observations.size <=
                        BackupArchivePolicy.MAX_IMPORTED_OBSERVATIONS - evidenceCount
                ) {
                    "Backup observation limit exceeded"
                }
                evidenceCount += observations.size
                if (observations.isEmpty()) {
                    listeningEventAdapter.toJson(writer, event)
                } else {
                    // Keep the original event fields readable by earlier codecs.
                    // Evidence is a bounded optional property of the owning row.
                    val fields = listeningEventAdapter.toJsonValue(event) as Map<*, *>
                    writer.beginObject()
                    for ((name, value) in fields) {
                        writer.name(name as String)
                        writer.jsonValue(value)
                    }
                    writer.name("observations")
                    writer.beginArray()
                    observations.forEach { observationAdapter.toJson(writer, it) }
                    writer.endArray()
                    writer.endObject()
                }
            }
        }
        writer.endArray()

        writeArray(writer, "enrichedMetadata", enrichedMetadataAdapter, shell.enrichedMetadata)
        shell.userPreferences?.let {
            writer.name("userPreferences").also { _ -> userPreferencesAdapter.toJson(writer, it) }
        }
        shell.userLevel?.let {
            writer.name("userLevel").also { _ -> userLevelAdapter.toJson(writer, it) }
        }
        writeArray(writer, "badges", badgeAdapter, shell.badges)
        writeArray(writer, "userKnownArtists", userKnownArtistAdapter, shell.userKnownArtists)
        writeArray(writer, "dailyChallenges", dailyChallengeAdapter, shell.dailyChallenges)
        writeArray(writer, "artistAliases", artistAliasAdapter, shell.artistAliases)
        if (shell.version >=
            13
        ) {
            writeArray(writer, "albumAliases", albumAliasAdapter, shell.albumAliases)
        }
        writeArray(writer, "trackAliases", trackAliasAdapter, shell.trackAliases)
        writeArray(writer, "manualContentMarks", manualContentMarkAdapter, shell.manualContentMarks)
        writeArray(writer, "appPreferences", appPreferenceAdapter, shell.appPreferences)

        writer.name("scrobbleArchive")
        writer.beginArray()
        while (true) {
            val page = archivePages()
            if (page.isNullOrEmpty()) break
            page.forEach {
                check(shell.version >= 11 || !ArchiveTimestampCodec.isVersion2(it.timestampsBlob)) {
                    "This archive contains lossless timestamps unsupported by older Tempo versions. Use the full backup format."
                }
                scrobbleArchiveAdapter.toJson(writer, it)
            }
        }
        writer.endArray()

        writeArray(
            writer,
            "lastFmImportMetadata",
            lastFmImportMetadataAdapter,
            shell.lastFmImportMetadata
        )
        writer.name("localImageManifest").also { _ ->
            stringMapAdapter.toJson(writer, shell.localImageManifest)
        }
        // Per-element String adapter — passing a List<String> adapter here would
        // double-wrap the array ([["url"]]), producing backups the app itself
        // cannot restore (read side expects flat strings).
        writeArray(writer, "hotlinkedUrls", moshi.adapter(String::class.java), shell.hotlinkedUrls)
        writer.name("imageManifest").also { _ ->
            stringMapAdapter.toJson(writer, shell.imageManifest)
        }

        writer.endObject()
    }

    /**
     * Read the export document, streaming the two unbounded arrays through [handlers]
     * and collecting every bounded table into the returned [TempoExportData] (whose
     * `listeningEvents`/`scrobbleArchive` are always empty lists). Unknown fields are
     * skipped, so backups written by newer app versions degrade gracefully.
     */
    fun read(reader: JsonReader, handlers: StreamHandlers): TempoExportData {
        var version = TempoExportData.CURRENT_VERSION
        var batches: List<ImportBatch>? = null
        val referencedBatches = mutableSetOf<String>()
        var hasProvenance = false
        var evidenceCount = 0
        var exportedAt = 0L
        var appVersion = ""
        var schemaVersion = 0
        var userName: String? = null
        var userProfileImagePath: String? = null
        var appearance: String? = null
        var tracks = emptyList<Track>()
        var artists = emptyList<Artist>()
        var albums = emptyList<Album>()
        var trackArtists = emptyList<TrackArtist>()
        var enrichedMetadata = emptyList<EnrichedMetadata>()
        var userPreferences: UserPreferences? = null
        var userLevel: UserLevel? = null
        var badges = emptyList<Badge>()
        var userKnownArtists = emptyList<UserKnownArtist>()
        var dailyChallenges = emptyList<DailyChallenge>()
        var artistAliases = emptyList<ArtistAlias>()
        var albumAliases = emptyList<AlbumAlias>()
        var trackAliases = emptyList<TrackAlias>()
        var manualContentMarks = emptyList<ManualContentMark>()
        var appPreferences = emptyList<AppPreference>()
        var lastFmImportMetadata = emptyList<LastFmImportMetadata>()
        var localImageManifest = emptyMap<String, String>()
        var hotlinkedUrls = emptyList<String>()
        var imageManifest = emptyMap<String, String>()

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "version" -> version = nextIntOrDefault(reader, version)
                "exportedAt" -> exportedAt = nextLongOrDefault(reader, exportedAt)
                "appVersion" -> appVersion = nextStringOrDefault(reader, appVersion)
                "schemaVersion" -> schemaVersion = nextIntOrDefault(reader, schemaVersion)
                "userName" -> userName = nextNullableString(reader)
                "userProfileImagePath" -> userProfileImagePath = nextNullableString(reader)
                "appearance" -> if (reader.peek() == JsonReader.Token.STRING) {
                    appearance = reader.nextString()
                } else {
                    reader.skipValue()
                }
                "importBatches" -> {
                    check(batches == null) { "Duplicate import batch manifest" }
                    batches = buildList {
                        streamArray(reader, batchAdapter) { batch ->
                            check(size < BackupArchivePolicy.MAX_IMPORT_BATCHES) {
                                "Backup exceeds supported import batch count"
                            }
                            add(batch)
                        }
                    }
                }
                "tracks" -> tracks = readArray(reader, trackAdapter)
                "artists" -> artists = readArray(reader, artistAdapter)
                "albums" -> albums = readArray(reader, albumAdapter)
                "trackArtists" -> trackArtists = readArray(reader, trackArtistAdapter)
                "listeningEvents" -> {
                    val handler = handlers.onListeningEvent
                    val withEvidence = handlers.onListeningEventWithEvidence
                    if (handler == null && withEvidence == null) {
                        reader.skipValue()
                    } else {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            val observations = readEventEvidence(
                                reader,
                                BackupArchivePolicy.MAX_IMPORTED_OBSERVATIONS - evidenceCount
                            )
                            evidenceCount += observations.size
                            check(observations.isEmpty() || withEvidence != null) {
                                "Restore handler cannot preserve listening observations"
                            }
                            val event = requireNotNull(listeningEventAdapter.fromJson(reader))
                            hasProvenance = hasProvenance || event.hasImportProvenance()
                            event.importBatchId?.let { id ->
                                check(id.length in 1..128) { "Invalid backup import batch ID" }
                                referencedBatches.add(id)
                                check(
                                    referencedBatches.size <= BackupArchivePolicy.MAX_IMPORT_BATCHES
                                ) {
                                    "Backup exceeds supported import batch count"
                                }
                            }
                            if (withEvidence != null) {
                                withEvidence(event, observations)
                            } else {
                                handler?.invoke(event)
                            }
                        }
                        reader.endArray()
                    }
                }
                "enrichedMetadata" -> enrichedMetadata = readArray(reader, enrichedMetadataAdapter)
                "userPreferences" ->
                    userPreferences =
                        nextNullableObject(reader, userPreferencesAdapter)
                "userLevel" -> userLevel = nextNullableObject(reader, userLevelAdapter)
                "badges" -> badges = readArray(reader, badgeAdapter)
                "userKnownArtists" -> userKnownArtists = readArray(reader, userKnownArtistAdapter)
                "dailyChallenges" -> dailyChallenges = readArray(reader, dailyChallengeAdapter)
                "artistAliases" -> artistAliases = readArray(reader, artistAliasAdapter)
                "albumAliases" -> albumAliases = readArray(reader, albumAliasAdapter)
                "trackAliases" -> trackAliases = readArray(reader, trackAliasAdapter)
                "manualContentMarks" ->
                    manualContentMarks =
                        readArray(reader, manualContentMarkAdapter)
                "appPreferences" -> appPreferences = readArray(reader, appPreferenceAdapter)
                "scrobbleArchive" -> {
                    val handler = handlers.onScrobbleArchiveRow
                    if (handler != null) {
                        streamArray(reader, scrobbleArchiveAdapter, handler)
                    } else {
                        reader.skipValue()
                    }
                }
                "lastFmImportMetadata" ->
                    lastFmImportMetadata =
                        readArray(reader, lastFmImportMetadataAdapter)
                "localImageManifest" ->
                    localImageManifest =
                        nextMapOrDefault(reader, localImageManifest)
                "hotlinkedUrls" -> hotlinkedUrls = readHotlinkedUrls(reader)
                "imageManifest" -> imageManifest = nextMapOrDefault(reader, imageManifest)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val importedBatches = batches.orEmpty()
        check(
            (!hasProvenance && importedBatches.isEmpty()) ||
                version >= TempoExportData.IMPORT_PROVENANCE_VERSION
        ) { "Import provenance requires backup format 15" }
        val batchesById = validateImportBatches(importedBatches)
        check(referencedBatches.all { it in batchesById }) {
            "Listening event references a missing import batch"
        }
        check(evidenceCount == 0 || version >= 12) {
            "Observation evidence requires backup format 12"
        }
        check(albumAliases.isEmpty() || version >= 13) { "Album aliases require backup format 13" }
        check(
            version >= 14 || (
                tracks.none { it.durationManuallySet } &&
                    artists.none {
                        it.genresManuallySet || it.countryManuallySet || it.artistTypeManuallySet
                    }
                )
        ) {
            "Manual track and artist choices require backup format 14"
        }

        return TempoExportData(
            version = version,
            exportedAt = exportedAt,
            appVersion = appVersion,
            schemaVersion = schemaVersion,
            userName = userName,
            userProfileImagePath = userProfileImagePath,
            appearance = appearance,
            tracks = tracks,
            artists = artists,
            albums = albums,
            trackArtists = trackArtists,
            listeningEvents = emptyList(),
            enrichedMetadata = enrichedMetadata,
            userPreferences = userPreferences,
            userLevel = userLevel,
            badges = badges,
            userKnownArtists = userKnownArtists,
            dailyChallenges = dailyChallenges,
            artistAliases = artistAliases,
            albumAliases = albumAliases,
            trackAliases = trackAliases,
            manualContentMarks = manualContentMarks,
            appPreferences = appPreferences,
            scrobbleArchive = emptyList(),
            lastFmImportMetadata = lastFmImportMetadata,
            localImageManifest = localImageManifest,
            hotlinkedUrls = hotlinkedUrls,
            imageManifest = imageManifest,
            importBatches = importedBatches
        )
    }

    private fun validateImportBatches(batches: List<ImportBatch>): Set<String> {
        val ids = mutableSetOf<String>()
        check(batches.size <= BackupArchivePolicy.MAX_IMPORT_BATCHES)
        for (batch in batches) {
            check(batch.id.length in 1..128 && ids.add(batch.id)) {
                "Duplicate or invalid backup import batch ID"
            }
        }
        return ids
    }

    private fun ListeningEvent.hasImportProvenance(): Boolean =
        importBatchId != null || timestampBasis != null || durationBasis != null ||
            skipBasis != null || importFlags != null

    /**
     * Inspect only the current event object; the real reader then decodes its
     * original fields with the existing adapter. No whole-history buffering.
     */
    private fun readEventEvidence(
        reader: JsonReader,
        remaining: Int
    ): List<BackupListeningObservation> {
        val observations = ArrayList<BackupListeningObservation>()
        reader.peekJson().use { peek ->
            peek.beginObject()
            var found = false
            while (peek.hasNext()) {
                if (peek.nextName() != "observations") {
                    peek.skipValue()
                    continue
                }
                check(!found) { "Duplicate observation array" }
                found = true
                peek.beginArray()
                while (peek.hasNext()) {
                    check(
                        observations.size < BackupArchivePolicy.MAX_OBSERVATIONS_PER_EVENT &&
                            observations.size < remaining
                    ) { "Backup observation limit exceeded" }
                    val observation = requireNotNull(observationAdapter.fromJson(peek))
                    check(
                        observation.trackId > 0 && observation.source.isNotBlank() &&
                            observation.duration >= 0
                    ) { "Invalid listening observation" }
                    observations.add(observation)
                }
                peek.endArray()
            }
            peek.endObject()
        }
        return observations
    }

    private fun <T> writeArray(
        writer: JsonWriter,
        name: String,
        adapter: JsonAdapter<T>,
        items: List<T>
    ) {
        writer.name(name)
        writer.beginArray()
        items.forEach { adapter.toJson(writer, it) }
        writer.endArray()
    }

    private fun <T> readArray(reader: JsonReader, adapter: JsonAdapter<T>): List<T> {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return emptyList()
        }
        reader.beginArray()
        val out = ArrayList<T>()
        while (reader.hasNext()) {
            adapter.fromJson(reader)?.let { out.add(it) }
        }
        reader.endArray()
        return out
    }

    /**
     * Reads `hotlinkedUrls`, supporting both flat string arrays and the legacy
     * nested array format (`[["url1", "url2"]]`) from earlier exports. Non-string
     * tokens are skipped to prevent import failures.
     */
    private fun readHotlinkedUrls(reader: JsonReader): List<String> {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return emptyList()
        }
        val out = ArrayList<String>()
        reader.beginArray()
        while (reader.hasNext()) {
            when (reader.peek()) {
                JsonReader.Token.STRING -> out.add(reader.nextString())
                JsonReader.Token.BEGIN_ARRAY -> {
                    // Backward compatibility: handle nested string arrays from older exports.
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() == JsonReader.Token.STRING) {
                            out.add(reader.nextString())
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endArray()
                }
                else -> reader.skipValue()
            }
        }
        reader.endArray()
        return out
    }

    private fun <T> streamArray(reader: JsonReader, adapter: JsonAdapter<T>, onRow: (T) -> Unit) {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return
        }
        reader.beginArray()
        while (reader.hasNext()) {
            val row = adapter.fromJson(reader)
            if (row != null) onRow(row)
        }
        reader.endArray()
    }

    private fun nextNullableString(reader: JsonReader): String? {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return null
        }
        return reader.nextString()
    }

    private fun <T> nextNullableObject(reader: JsonReader, adapter: JsonAdapter<T>): T? {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return null
        }
        return adapter.fromJson(reader)
    }

    private fun nextIntOrDefault(reader: JsonReader, default: Int): Int {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return default
        }
        return reader.nextInt()
    }

    private fun nextLongOrDefault(reader: JsonReader, default: Long): Long {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return default
        }
        return reader.nextLong()
    }

    private fun nextStringOrDefault(reader: JsonReader, default: String): String {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return default
        }
        return reader.nextString()
    }

    private fun nextMapOrDefault(
        reader: JsonReader,
        default: Map<String, String>
    ): Map<String, String> {
        if (reader.peek() == JsonReader.Token.NULL) {
            reader.skipValue()
            return default
        }
        return stringMapAdapter.fromJson(reader) ?: default
    }
}
