package me.avinas.tempo.data.repository

import android.util.Log
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.avinas.tempo.data.local.dao.StatsDao
import me.avinas.tempo.data.stats.MoodAggregates
import me.avinas.tempo.data.stats.TagBasedMoodAnalyzer

private const val TAG = "MoodAggregation"
private const val MOOD_PAGE_SIZE = 512

/**
 * Reduces eligible listening events in bounded pages without retaining the history.
 * Query ordering and cursor ownership stay here, outside the repository facade.
 */
internal suspend fun calculateMoodAggregates(statsDao: StatsDao, startTime: Long, endTime: Long): MoodAggregates? {
    
    var totalValence = 0.0
    var totalEnergy = 0.0
    var totalDanceability = 0.0
    var totalTempo = 0.0
    var totalAcousticness = 0.0
    var realCount = 0
    var estimatedCount = 0
    var tempoRealCount = 0 // Only count tempo from verified sources
    var failureCount = 0
    
    var processed = 0L
    var afterTimestamp = startTime
    var afterId = Long.MIN_VALUE
    while (true) {
        currentCoroutineContext().ensureActive()
        val page = statsDao.getMoodRawPage(afterTimestamp, afterId, endTime, MOOD_PAGE_SIZE)
        for (item in page) {
            currentCoroutineContext().ensureActive()
            processed++
            var hasData = false
            var isRealData = false
        
            // Try reading from JSON (Spotify/ReccoBeats features - REAL DATA)
            if (!item.json.isNullOrBlank()) {
                try {
                    val obj = org.json.JSONObject(item.json)
                    // Require energy and valence metrics for mood scoring
                    if (obj.has("energy") && obj.has("valence")) {
                        totalValence += obj.optDouble("valence", 0.0)
                        totalEnergy += obj.optDouble("energy", 0.0)
                        totalDanceability += obj.optDouble("danceability", 0.0)
                        totalTempo += obj.optDouble("tempo", 0.0)
                        totalAcousticness += obj.optDouble("acousticness", 0.0)
                        hasData = true
                        isRealData = true
                        if (obj.has("tempo") && obj.optDouble("tempo", 0.0) > 0) {
                            tempoRealCount++
                        }
                    }
                } catch (e: Exception) {
                    // Log warning but allow fallback to proceed
                    Log.w(TAG, "Failed to parse audio features JSON, attempting fallback", e)
                }
            }
        
            // Fallback estimation if no real data found (ESTIMATED DATA)
            if (!hasData) {
                try {
                    val tags = item.tags?.split("|||")?.filter { it.isNotBlank() } ?: emptyList()
                    val genres = item.genres?.split("|||")?.filter { it.isNotBlank() } ?: emptyList()
                
                    if (tags.isNotEmpty() || genres.isNotEmpty()) {
                        totalValence += TagBasedMoodAnalyzer.analyzeValence(tags, genres).toDouble()
                        val energy = TagBasedMoodAnalyzer.analyzeEnergy(tags, genres).value
                    totalEnergy += energy.toDouble()
                        totalDanceability += TagBasedMoodAnalyzer.analyzeDanceability(tags, genres).toDouble()
                        totalAcousticness += TagBasedMoodAnalyzer.analyzeAcousticness(tags, genres).toDouble()
                        // NOTE: DO NOT estimate Tempo - it cannot be reliably inferred from genre
                        hasData = true
                        // isRealData remains false - this is estimated
                    
                        // Log sporadic debug info for fallback validation
                        if (estimatedCount < 3) {
                             Log.d(TAG, "Estimated mood for track: energy=$energy (tags: ${tags.take(3)})")
                        }
                    }
                } catch (e: Exception) {
                    // Catch unexpected errors during tag analysis to prevent crashing the whole batch
                    Log.e(TAG, "Error during mood estimation fallback", e)
                    failureCount++
                }
            }
        
            if (hasData) {
                if (isRealData) realCount++ else estimatedCount++
            }
        }
        if (page.size < MOOD_PAGE_SIZE) break
        afterTimestamp = page.last().eventTimestamp
        afterId = page.last().eventId
    }
    
    if (failureCount > 0) {
        Log.w(TAG, "Mood aggregation completed with $failureCount failures out of $processed items")
    }
    
    val totalCount = realCount + estimatedCount
    if (totalCount == 0) return null
    
    Log.d(TAG, "Mood stats: $realCount real + $estimatedCount estimated = $totalCount total")
    
    return me.avinas.tempo.data.stats.MoodAggregates(
        avg_valence = (totalValence / totalCount).toFloat(),
        avg_energy = (totalEnergy / totalCount).toFloat(),
        avg_danceability = (totalDanceability / totalCount).toFloat(),
        // Only average Tempo if we have real data; null otherwise
        avg_tempo = if (tempoRealCount > 0) (totalTempo / tempoRealCount).toFloat() else null,
        avg_acousticness = (totalAcousticness / totalCount).toFloat(),
        sample_size = totalCount,
        real_sample_size = realCount,
        estimated_sample_size = estimatedCount
    )
}
