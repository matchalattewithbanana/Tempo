package me.avinas.tempo.data.spotify

import com.squareup.moshi.JsonClass
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.JsonReader
import com.squareup.moshi.Moshi
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import me.avinas.tempo.data.imports.BudgetedImportZipStream
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import okio.source

internal class SpotifyJsonHistoryReader(
    private val moshi: Moshi,
    private val warn: (String) -> Unit = {}
) {
    private companion object {
        const val MAX_PARSED_ENTRIES_PER_FILE = 2_000_000
        const val MAX_JSON_RECORD_BYTES = 1024L * 1024L
        const val MAX_FORMAT_LOOKAHEAD_BYTES = 1024L * 1024L
        const val MAX_MS_PLAYED = 86_400_000L
        const val MAX_STRING_LENGTH = 500
        const val MAX_ARCHIVE_ENTRIES = 256
        const val MAX_ARCHIVE_EXPANDED_BYTES = 512L * 1024 * 1024

        val HISTORY_MEMBER = Regex(
            """(?:streaminghistory(?:_music)?_?\d+|""" +
                """streaming_history_(?:audio|video)_\d+|endsong_\d+)\.(?:json|jsonl|ndjson)""",
            RegexOption.IGNORE_CASE
        )

        val SKIP_REASONS = setOf("fwdbtn", "backbtn", "donebad")
    }

    @JsonClass(generateAdapter = true)
    data class ParsedEntry(
        val trackName: String,
        val artistName: String,
        val albumName: String?,
        val spotifyTrackId: String?,
        val endTimeMillis: Long,
        val msPlayed: Long,
        val wasSkipped: Boolean = false,
        val isPodcast: Boolean = false,
        val privateSession: Boolean = false,
        val offline: Boolean = false,
        val isAudiobook: Boolean = false,
        val skipBasis: String? = null
    )

    data class ParseResult(
        val entryCount: Int,
        val podcastCount: Int,
        val malformedCount: Int,
        val privateSessionCount: Int = 0,
        val audiobookCount: Int = 0
    )

    fun parse(
        inputStream: InputStream,
        fileName: String,
        sink: BufferedSink,
        includePrivateSessions: Boolean = false,
        checkActive: () -> Unit = {}
    ): ParseResult {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(4)
        val isZip = buffered.read() == 0x50 && buffered.read() == 0x4b &&
            buffered.read() == 0x03 && buffered.read() == 0x04
        buffered.reset()
        return if (isZip || fileName.endsWith(".zip", ignoreCase = true)) {
            parseArchive(buffered, sink, includePrivateSessions, checkActive)
        } else {
            parseFile(
                buffered.source().buffer(),
                fileName,
                sink,
                includePrivateSessions,
                MAX_PARSED_ENTRIES_PER_FILE
            )
        }
    }

    private fun parseArchive(
        input: InputStream,
        sink: BufferedSink,
        includePrivateSessions: Boolean,
        checkActive: () -> Unit
    ): ParseResult {
        var entries = 0
        var rows = 0
        var podcasts = 0
        var malformed = 0
        var privateSessions = 0
        var audiobooks = 0
        BudgetedImportZipStream(input, MAX_ARCHIVE_EXPANDED_BYTES, checkActive).use { zip ->
            while (true) {
                checkActive()
                val member = zip.nextEntry ?: break
                if (++entries > MAX_ARCHIVE_ENTRIES) {
                    throw IOException("Spotify archive contains too many files")
                }
                val name = member.name.substringAfterLast('/')
                if (!member.isDirectory && HISTORY_MEMBER.matches(name)) {
                    val remaining = MAX_PARSED_ENTRIES_PER_FILE - rows - malformed - privateSessions
                    val result = parseFile(
                        zip.source().buffer(),
                        name,
                        sink,
                        includePrivateSessions,
                        remaining
                    )
                    rows += result.entryCount
                    podcasts += result.podcastCount
                    malformed += result.malformedCount
                    privateSessions += result.privateSessionCount
                    audiobooks += result.audiobookCount
                }
                zip.closeEntry()
            }
        }
        return ParseResult(rows, podcasts, malformed, privateSessions, audiobooks)
    }

    private fun parseFile(
        source: BufferedSource,
        fileName: String,
        sink: BufferedSink,
        includePrivateSessions: Boolean,
        rowLimit: Int
    ): ParseResult {
        if (fileName.contains("endsong", ignoreCase = true)) {
            return parseEndsongStream(source, sink, includePrivateSessions, rowLimit)
        }

        // ponytail: Spotify extended data export ships as "Streaming_History_Audio_*.json"
        // / "Streaming_History_Video_*.json" (underscored) with the endsong field schema
        // (ts, ms_played, master_metadata_*) in a JSON array. Legacy "StreamingHistory*.json"
        // (no underscores) uses the old endTime/trackName schema handled below.
        if (fileName.contains("streaming_history", ignoreCase = true)) {
            return parseEndsongStream(source, sink, includePrivateSessions, rowLimit)
        }

        if (fileName.contains("StreamingHistory", ignoreCase = true)) {
            return parseStreamingHistoryStream(source, sink, rowLimit)
        }

        val firstChar = peekFirstNonWhitespace(source)

        return when {
            firstChar == '['.code.toLong() -> {
                // Detect schema by peeking at the first array element's keys so
                // generically-named files still route to the correct parser.
                // ponytail: key-presence check (ts/ms_played vs endTime), order-independent.
                if (isArrayEndsongSchema(source)) {
                    parseEndsongStream(source, sink, includePrivateSessions, rowLimit)
                } else {
                    parseStreamingHistoryStream(source, sink, rowLimit)
                }
            }
            firstChar == '{'.code.toLong() -> parseEndsongNdjsonStream(
                source,
                sink,
                includePrivateSessions,
                rowLimit
            )
            else -> {
                warn("Unknown format for $fileName, attempting StreamingHistory parse")
                parseStreamingHistoryStream(source, sink, rowLimit)
            }
        }
    }

    private fun isArrayEndsongSchema(source: BufferedSource): Boolean {
        return try {
            JsonReadWindow(source.peek(), MAX_FORMAT_LOOKAHEAD_BYTES).buffered.use { preview ->
                val reader = JsonReader.of(preview)
                reader.beginArray()
                if (!reader.hasNext()) return false
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() == "ts") return true
                    reader.skipValue()
                }
                false
            }
        } catch (e: JsonDataException) {
            false
        } catch (e: JsonEncodingException) {
            false
        } catch (e: EOFException) {
            false
        }
    }

    private fun peekFirstNonWhitespace(source: BufferedSource): Long {
        JsonReadWindow(source.peek(), MAX_FORMAT_LOOKAHEAD_BYTES).buffered.use { preview ->
            while (!preview.exhausted()) {
                val b = preview.readByte().toInt()
                if (!b.toChar().isWhitespace()) return b.toLong()
            }
            return -1
        }
    }

    // Limit bytes before Moshi searches for delimiters or decodes tokens, including skipped values.
    private class JsonReadWindow(source: BufferedSource, private val maxBytes: Long) :
        ForwardingSource(source) {
        private var remaining = maxBytes
        val buffered = buffer()

        fun startRecord() {
            // Bytes already fetched by Moshi still count toward the next record.
            remaining = maxBytes - buffered.buffer.size
        }

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (byteCount == 0L) return 0L
            if (remaining == 0L) {
                throw IOException("Spotify JSON record or format prefix exceeds the size limit")
            }
            return super.read(sink, minOf(byteCount, remaining)).also {
                if (it > 0L) remaining -= it
            }
        }
    }

    private fun parseStreamingHistoryStream(
        source: BufferedSource,
        sink: BufferedSink,
        rowLimit: Int
    ): ParseResult {
        val window = JsonReadWindow(source, MAX_JSON_RECORD_BYTES)
        val reader = JsonReader.of(window.buffered)
        var entries = 0
        var podcasts = 0
        var malformed = 0

        reader.beginArray()
        while (true) {
            window.startRecord()
            if (!reader.hasNext()) break
            checkRowLimit(entries + malformed, rowLimit)
            val entry = try {
                readStreamingHistoryEntry(reader)
            } catch (e: JsonDataException) {
                reader.skipValue()
                malformed++
                continue
            }
            if (entry != null) {
                writeParsedEntry(sink, entry)
                entries++
                if (entry.isPodcast) podcasts++
            } else {
                malformed++
            }
        }
        reader.endArray()
        return ParseResult(entries, podcasts, malformed)
    }

    private fun readStreamingHistoryEntry(reader: JsonReader): ParsedEntry? {
        var endTime: String? = null
        var artistName: String? = null
        var trackName: String? = null
        var albumName: String? = null
        var trackUri: String? = null
        var msPlayed: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "endTime" -> endTime = reader.nextString()
                "artistName" -> artistName = reader.nextStringOrNull()
                "trackName" -> trackName = reader.nextStringOrNull()
                "albumName" -> albumName = reader.nextStringOrNull()
                "trackUri" -> trackUri = reader.nextStringOrNull()
                "msPlayed" -> msPlayed = reader.nextLongOrNull()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (trackName.isNullOrBlank() || artistName.isNullOrBlank()) return null

        val spotifyTrackId = trackUri?.let {
            if (it.startsWith("spotify:track:")) it.removePrefix("spotify:track:") else null
        }

        return ParsedEntry(
            trackName = sanitizeString(trackName),
            artistName = sanitizeString(artistName),
            albumName = albumName?.let { sanitizeString(it) },
            spotifyTrackId = spotifyTrackId,
            endTimeMillis = parseSpotifyTimestamp(endTime),
            msPlayed = sanitizeMsPlayed(msPlayed)
        )
    }

    private fun parseEndsongStream(
        source: BufferedSource,
        sink: BufferedSink,
        includePrivateSessions: Boolean,
        rowLimit: Int
    ): ParseResult {
        if (peekFirstNonWhitespace(source) == '['.code.toLong()) {
            val window = JsonReadWindow(source, MAX_JSON_RECORD_BYTES)
            val reader = JsonReader.of(window.buffered)
            var entries = 0
            var podcasts = 0
            var malformed = 0
            var privateSessions = 0
            var audiobooks = 0
            reader.beginArray()
            while (true) {
                window.startRecord()
                if (!reader.hasNext()) break
                checkRowLimit(entries + malformed + privateSessions, rowLimit)
                val entry = try {
                    readEndsongEntry(reader)
                } catch (e: JsonDataException) {
                    reader.skipValue()
                    malformed++
                    continue
                }
                if (entry != null) {
                    if (entry.privateSession && !includePrivateSessions) {
                        privateSessions++
                        continue
                    }
                    writeParsedEntry(sink, entry)
                    entries++
                    if (entry.isPodcast) podcasts++
                    if (entry.isAudiobook) audiobooks++
                } else {
                    malformed++
                }
            }
            reader.endArray()
            return ParseResult(entries, podcasts, malformed, privateSessions, audiobooks)
        } else {
            return parseEndsongNdjsonStream(source, sink, includePrivateSessions, rowLimit)
        }
    }

    private fun parseEndsongNdjsonStream(
        source: BufferedSource,
        sink: BufferedSink,
        includePrivateSessions: Boolean,
        rowLimit: Int
    ): ParseResult {
        var entries = 0
        var podcasts = 0
        var malformed = 0
        var privateSessions = 0
        var audiobooks = 0
        val adapter = moshi.adapter(SpotifyEndsongEntry::class.java)

        while (!source.exhausted()) {
            val line = readBoundedNdjsonLine(source) ?: break
            if (line.isBlank()) continue
            checkRowLimit(entries + malformed + privateSessions, rowLimit)
            val parsed = try {
                val entry = adapter.fromJson(line)
                convertEndsongEntry(entry)
            } catch (e: Exception) {
                malformed++
                continue
            }
            if (parsed != null) {
                if (parsed.privateSession && !includePrivateSessions) {
                    privateSessions++
                    continue
                }
                writeParsedEntry(sink, parsed)
                entries++
                if (parsed.isPodcast) podcasts++
                if (parsed.isAudiobook) audiobooks++
            } else {
                malformed++
            }
        }
        if (malformed > 0) {
            warn("Skipped $malformed malformed NDJSON lines")
        }
        return ParseResult(entries, podcasts, malformed, privateSessions, audiobooks)
    }

    private fun checkRowLimit(rowsRead: Int, rowLimit: Int) {
        if (rowsRead >= rowLimit) {
            throw IOException("Spotify export exceeds the row limit")
        }
    }

    private fun writeParsedEntry(sink: BufferedSink, entry: ParsedEntry) {
        moshi.adapter(ParsedEntry::class.java).toJson(sink, entry)
        sink.writeUtf8("\n")
    }

    /** Reads an NDJSON record incrementally so one hostile line cannot allocate the whole file. */
    private fun readBoundedNdjsonLine(source: BufferedSource): String? {
        val line = Buffer()
        while (!source.exhausted()) {
            val next = source.readByte()
            if (next == '\n'.code.toByte()) return line.readUtf8().removeSuffix("\r")
            if (line.size >= MAX_JSON_RECORD_BYTES) {
                throw IOException("Spotify JSON line exceeds the size limit")
            }
            line.writeByte(next.toInt())
        }
        return if (line.size == 0L) null else line.readUtf8().removeSuffix("\r")
    }

    private fun readEndsongEntry(reader: JsonReader): ParsedEntry? {
        var timestamp: String? = null
        var msPlayed: Long? = null
        var trackName: String? = null
        var artistName: String? = null
        var albumName: String? = null
        var trackUri: String? = null
        var episodeName: String? = null
        var episodeShowName: String? = null
        var episodeUri: String? = null
        var reasonEnd: String? = null
        var skipped: Boolean? = null
        var privateSession: Boolean? = null
        var offline: Boolean? = null
        var audiobookUri: String? = null
        var audiobookChapterUri: String? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "ts" -> timestamp = reader.nextStringOrNull()
                "ms_played" -> msPlayed = reader.nextLongOrNull()
                "master_metadata_track_name" -> trackName = reader.nextStringOrNull()
                "master_metadata_album_artist_name" -> artistName = reader.nextStringOrNull()
                "master_metadata_album_album_name" -> albumName = reader.nextStringOrNull()
                "spotify_track_uri" -> trackUri = reader.nextStringOrNull()
                "episode_name" -> episodeName = reader.nextStringOrNull()
                "episode_show_name" -> episodeShowName = reader.nextStringOrNull()
                "spotify_episode_uri" -> episodeUri = reader.nextStringOrNull()
                "reason_end" -> reasonEnd = reader.nextStringOrNull()
                "skipped" -> skipped = reader.nextBooleanOrNull()
                "incognito_mode" -> privateSession = reader.nextBooleanOrNull()
                "offline" -> offline = reader.nextBooleanOrNull()
                "audiobook_uri" -> audiobookUri = reader.nextStringOrNull()
                "audiobook_chapter_uri" -> audiobookChapterUri = reader.nextStringOrNull()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (isAudiobook(audiobookUri, audiobookChapterUri, trackUri)) {
            return excludedAudiobook(privateSession == true, offline == true)
        }
        val isPodcast = episodeUri != null || episodeName != null
        if (isPodcast) {
            val name = episodeName ?: trackName ?: return null
            val artist = episodeShowName ?: artistName ?: return null
            return ParsedEntry(
                trackName = sanitizeString(name),
                artistName = sanitizeString(artist),
                albumName = null,
                spotifyTrackId = null,
                endTimeMillis = parseSpotifyTimestamp(timestamp),
                msPlayed = sanitizeMsPlayed(msPlayed),
                isPodcast = true,
                privateSession = privateSession == true,
                offline = offline == true
            )
        }

        if (trackName.isNullOrBlank() || artistName.isNullOrBlank()) return null

        val spotifyTrackId = trackUri?.let {
            if (it.startsWith("spotify:track:")) it.removePrefix("spotify:track:") else null
        }

        return ParsedEntry(
            trackName = sanitizeString(trackName),
            artistName = sanitizeString(artistName),
            albumName = albumName?.let { sanitizeString(it) },
            spotifyTrackId = spotifyTrackId,
            endTimeMillis = parseSpotifyTimestamp(timestamp),
            msPlayed = sanitizeMsPlayed(msPlayed),
            wasSkipped = skipped == true || reasonEnd in SKIP_REASONS,
            privateSession = privateSession == true,
            offline = offline == true,
            skipBasis = skipBasis(skipped, reasonEnd)
        )
    }

    private fun convertEndsongEntry(entry: SpotifyEndsongEntry?): ParsedEntry? {
        if (entry == null) return null

        if (isAudiobook(entry.audiobookUri, entry.audiobookChapterUri, entry.trackUri)) {
            return excludedAudiobook(entry.incognitoMode == true, entry.offline == true)
        }
        if (entry.isPodcast) {
            return ParsedEntry(
                trackName = sanitizeString(entry.episodeName ?: entry.trackName ?: return null),
                artistName = sanitizeString(
                    entry.episodeShowName ?: entry.artistName ?: return null
                ),
                albumName = null,
                spotifyTrackId = null,
                endTimeMillis = entry.timestampMillis,
                msPlayed = sanitizeMsPlayed(entry.msPlayed),
                isPodcast = true,
                privateSession = entry.incognitoMode == true,
                offline = entry.offline == true
            )
        }

        val trackName = entry.trackName ?: return null
        val artistName = entry.artistName ?: return null
        if (trackName.isBlank() || artistName.isBlank()) return null

        return ParsedEntry(
            trackName = sanitizeString(trackName),
            artistName = sanitizeString(artistName),
            albumName = entry.albumName?.let { sanitizeString(it) },
            spotifyTrackId = entry.spotifyTrackId,
            endTimeMillis = entry.timestampMillis,
            msPlayed = sanitizeMsPlayed(entry.msPlayed),
            wasSkipped = entry.skipped == true || entry.reasonEnd in SKIP_REASONS,
            privateSession = entry.incognitoMode == true,
            offline = entry.offline == true,
            skipBasis = skipBasis(entry.skipped, entry.reasonEnd)
        )
    }

    private fun isAudiobook(book: String?, chapter: String?, track: String?): Boolean =
        !book.isNullOrBlank() || !chapter.isNullOrBlank() ||
            track?.startsWith("spotify:audiobook:") == true ||
            track?.startsWith("spotify:chapter:") == true

    private fun excludedAudiobook(privateSession: Boolean, offline: Boolean): ParsedEntry =
        ParsedEntry(
            trackName = "",
            artistName = "",
            albumName = null,
            spotifyTrackId = null,
            endTimeMillis = 0L,
            msPlayed = 0L,
            privateSession = privateSession,
            offline = offline,
            isAudiobook = true
        )

    private fun skipBasis(skipped: Boolean?, reasonEnd: String?): String? = when {
        skipped != true && reasonEnd in SKIP_REASONS -> "derived"
        skipped != null -> "provided"
        else -> null
    }

    private fun sanitizeMsPlayed(msPlayed: Long?): Long {
        if (msPlayed == null || msPlayed < 0) return 0L
        return msPlayed.coerceAtMost(MAX_MS_PLAYED)
    }

    private fun sanitizeString(value: String): String = value.trim().take(MAX_STRING_LENGTH)
}

private fun JsonReader.nextStringOrNull(): String? = if (peek() == JsonReader.Token.NULL) {
    nextNull<Unit>()
    null
} else {
    nextString()
}

private fun JsonReader.nextLongOrNull(): Long? = if (peek() == JsonReader.Token.NULL) {
    nextNull<Unit>()
    null
} else {
    nextLong()
}

private fun JsonReader.nextBooleanOrNull(): Boolean? = if (peek() == JsonReader.Token.NULL) {
    nextNull<Unit>()
    null
} else {
    nextBoolean()
}
