package me.avinas.tempo.data.repository

import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.dao.StatsDao
import me.avinas.tempo.data.stats.MoodAggregates
import me.avinas.tempo.data.stats.TagBasedMoodAnalyzer
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "MoodAggregation"
private const val MOOD_PAGE_SIZE = 512

internal data class MoodPayload(val json: String?, val tags: String?, val genres: String?)

internal data class MoodSample(
    val valence: Double,
    val energy: Double,
    val danceability: Double,
    val acousticness: Double,
    val tempo: Double = 0.0,
    val real: Boolean = false
)

/** Query-local LRU: repeated plays reuse parsing, not the listening sample count. */
internal class MoodSampleMemo(
    private val decode: (MoodPayload) -> MoodSample? = ::decodeMoodSample,
    private val capacity: Int = 256
) {
    init {
        require(capacity > 0)
    }

    private val samples = LinkedHashMap<MoodPayload, MoodSample?>(16, 0.75f, true)

    fun sample(payload: MoodPayload): MoodSample? {
        // Avoid retaining exceptional payload sizes between pages.
        val size = (payload.json?.length ?: 0).toLong() +
            (payload.tags?.length ?: 0) + (payload.genres?.length ?: 0)
        if (size > 8192) return decode(payload)

        if (samples.containsKey(payload)) return samples[payload]
        val result = decode(payload)
        samples[payload] = result
        if (samples.size > capacity) samples.remove(samples.keys.first())
        return result
    }
}

private fun decodeMoodSample(payload: MoodPayload): MoodSample? {
    if (!payload.json.isNullOrBlank()) {
        try {
            val obj = JSONObject(payload.json)
            if (obj.has("energy") && obj.has("valence")) {
                return MoodSample(
                    valence = obj.optDouble("valence", 0.0),
                    energy = obj.optDouble("energy", 0.0),
                    danceability = obj.optDouble("danceability", 0.0),
                    acousticness = obj.optDouble("acousticness", 0.0),
                    tempo = obj.optDouble("tempo", 0.0),
                    real = true
                )
            }
        } catch (_: JSONException) {
            // Malformed provider JSON can still have usable tags.
            Log.w(TAG, "Malformed audio features; using tag fallback")
        }
    }

    val tags = payload.tags?.split("|||")?.filter { it.isNotBlank() }.orEmpty()
    val genres = payload.genres?.split("|||")?.filter { it.isNotBlank() }.orEmpty()
    if (tags.isEmpty() && genres.isEmpty()) return null
    return MoodSample(
        valence = TagBasedMoodAnalyzer.analyzeValence(tags, genres).toDouble(),
        energy = TagBasedMoodAnalyzer.analyzeEnergy(tags, genres).value.toDouble(),
        danceability = TagBasedMoodAnalyzer.analyzeDanceability(tags, genres).toDouble(),
        acousticness = TagBasedMoodAnalyzer.analyzeAcousticness(tags, genres).toDouble()
    )
}

internal class MoodAccumulator {
    private var valence = 0.0
    private var energy = 0.0
    private var danceability = 0.0
    private var acousticness = 0.0
    private var tempo = 0.0
    private var realCount = 0
    private var estimatedCount = 0
    private var tempoCount = 0

    fun add(sample: MoodSample?) {
        if (sample == null) return
        // Keep additions in event order (rather than multiplying grouped floats)
        // to preserve existing rounding and play-weighted averages.
        valence += sample.valence
        energy += sample.energy
        danceability += sample.danceability
        acousticness += sample.acousticness
        if (sample.real) {
            realCount++
            tempo += sample.tempo
            if (sample.tempo > 0) tempoCount++
        } else {
            estimatedCount++
        }
    }

    fun result(): MoodAggregates? {
        val count = realCount + estimatedCount
        if (count == 0) return null
        return MoodAggregates(
            avg_valence = (valence / count).toFloat(),
            avg_energy = (energy / count).toFloat(),
            avg_danceability = (danceability / count).toFloat(),
            avg_tempo = if (tempoCount > 0) (tempo / tempoCount).toFloat() else null,
            avg_acousticness = (acousticness / count).toFloat(),
            sample_size = count,
            real_sample_size = realCount,
            estimated_sample_size = estimatedCount
        )
    }
}

/** Bounded pages and query-local metadata memo; no retained history or global cache. */
internal suspend fun calculateMoodAggregates(
    statsDao: StatsDao,
    startTime: Long,
    endTime: Long
): MoodAggregates? {
    val memo = MoodSampleMemo()
    val accumulator = MoodAccumulator()
    var afterTimestamp = startTime
    var afterId = Long.MIN_VALUE
    while (true) {
        currentCoroutineContext().ensureActive()
        val page = statsDao.getMoodRawPage(afterTimestamp, afterId, endTime, MOOD_PAGE_SIZE)
        for (item in page) {
            currentCoroutineContext().ensureActive()
            accumulator.add(memo.sample(MoodPayload(item.json, item.tags, item.genres)))
        }
        if (page.size < MOOD_PAGE_SIZE) break
        afterTimestamp = page.last().eventTimestamp
        afterId = page.last().eventId
    }
    currentCoroutineContext().ensureActive()
    return accumulator.result()
}
