package me.avinas.tempo.data.local

import java.util.TreeMap
import me.avinas.tempo.data.local.entities.ListeningEvent

/**
 * Pure in-memory policy for temporal listening-event reconciliation.
 *
 * Room owns fetching and committing rows. This object owns search windows,
 * candidate ordering and replacement decisions.
 */
internal object ListeningEventReconciliation {
    data class Slot(
        val play: ListeningImportPolicy.Play,
        val existingId: Long? = null,
        val trackId: Long,
        val trackingConfidence: String? = null,
        val durationBasis: String? = null
    )

    class Candidates(private val equivalentByTrackId: Map<Long, List<Long>>) {
        private val byTimestamp = TreeMap<Long, MutableList<Slot>>()

        fun add(slot: Slot) {
            byTimestamp.getOrPut(slot.play.timestamp) { mutableListOf() }.add(slot)
        }

        fun remove(slot: Slot) {
            val slots = byTimestamp[slot.play.timestamp] ?: return
            slots.remove(slot)
            if (slots.isEmpty()) byTimestamp.remove(slot.play.timestamp)
        }

        fun closest(trackId: Long, play: ListeningImportPolicy.Play): Slot? {
            val range = searchRange(play)
            val compatibleIds = equivalentByTrackId[trackId].orEmpty()
            var closest: Slot? = null
            var shortest = Long.MAX_VALUE
            var bestIdentity = -1
            var ambiguous = false
            for (slots in byTimestamp.subMap(range.first, true, range.last, true).values) {
                for (slot in slots) {
                    // A partition is not proof of transitive identity.
                    if (slot.trackId != trackId && slot.trackId !in compatibleIds) continue
                    val distance = ListeningImportPolicy.matchDistance(slot.play, play) ?: continue
                    // Exact same-source evidence takes precedence over a fuzzy temporal match.
                    val identity = if (slot.play == play) {
                        if (slot.trackId == trackId) 2 else 1
                    } else {
                        0
                    }
                    val previous = closest
                    if (previous == null || identity > bestIdentity ||
                        (identity == bestIdentity && distance < shortest)
                    ) {
                        closest = slot
                        shortest = distance
                        bestIdentity = identity
                        ambiguous = false
                    } else if (identity == bestIdentity && distance == shortest) {
                        // Multiple distinct physical candidates: do not guess by authority or row ID.
                        // Identical same-track rows are interchangeable for this decision.
                        if (slot.trackId != previous.trackId || slot.play != previous.play) {
                            ambiguous = true
                        } else if ((slot.existingId ?: Long.MAX_VALUE) <
                            (previous.existingId ?: Long.MAX_VALUE)
                        ) {
                            closest = slot
                        }
                    }
                }
            }
            return closest.takeUnless { ambiguous }
        }
    }

    fun shouldReplace(
        conflict: Slot,
        incoming: ListeningImportPolicy.Play,
        replaceExistingOnMatch: Boolean,
        incomingConfidence: String? = null,
        incomingDurationBasis: String? = null
    ): Boolean {
        if (conflict.existingId == null) return false
        val sameSource = incoming.source == conflict.play.source
        if (!sameSource && (
                incoming.profile == SourceProfile.UNATTRIBUTED ||
                    conflict.play.profile == SourceProfile.UNATTRIBUTED
                )
        ) {
            return false
        }
        // Resolve only an already matched pair. Provenance never widens the search window.
        if (isInferredAndroid(conflict.play, conflict.trackingConfidence) &&
            isMeasuredExport(incoming, incomingDurationBasis)
        ) {
            return true
        }
        if (isMeasuredExport(conflict.play, conflict.durationBasis) &&
            isInferredAndroid(incoming, incomingConfidence)
        ) {
            return false
        }
        return incoming.authority > conflict.play.authority ||
            replaceExistingOnMatch && sameSource && incoming.authority == conflict.play.authority
    }

    private fun isMeasuredExport(play: ListeningImportPolicy.Play, basis: String?): Boolean =
        play.profile == SourceProfile.FIRST_PARTY_EXPORT && basis == "measured" && play.duration > 0

    private fun isInferredAndroid(play: ListeningImportPolicy.Play, confidence: String?): Boolean =
        play.profile == SourceProfile.OBSERVED_ANDROID &&
            (confidence == "inferred" || confidence == "estimated")

    // Process the winner first within an incoming batch, where new slots have no database ID.
    private fun batchPriority(event: ListeningEvent, play: ListeningImportPolicy.Play): Int = when {
        isMeasuredExport(play, event.durationBasis) ->
            SourceProfile.FIRST_PARTY_EXPORT.authority +
                2
        isInferredAndroid(play, event.trackingConfidence) ->
            SourceProfile.FIRST_PARTY_EXPORT.authority +
                1
        else -> play.authority
    }

    data class Plan(
        val toInsert: List<ListeningEvent>,
        val toDelete: Set<Long>,
        val skipped: Int,
        // Additional source evidence owned by surviving existing rows.
        val retainedObservations: Map<Long, Set<Observation>> = emptyMap(),
        // Positionally aligned with toInsert; Room assigns local IDs at commit.
        val insertedObservations: List<Set<Observation>> = emptyList()
    )

    /**
     * Build the in-memory mutation plan after Room has loaded the bounded candidate rows.
     * The DAO remains responsible only for fetching and committing; ordering, conflict
     * selection and replacement semantics stay in this pure policy.
     */
    fun plan(
        incomingEvents: List<ListeningEvent>,
        existingSlots: List<Slot>,
        equivalentByTrackId: Map<Long, List<Long>>,
        replaceExistingOnMatch: Boolean,
        persistedObservations: Map<Long, Set<Observation>> = emptyMap()
    ): Plan {
        val candidates = Candidates(equivalentByTrackId)
        existingSlots.forEach(candidates::add)

        // Corroborating evidence, not extra counted plays. The canonical observation is
        // implicit until replacement; keep all actual claims instead of only the first.
        val claims = HashMap<Slot, MutableSet<Observation>>()
        val owners = HashMap<Observation, MutableSet<Slot>>()
        fun claim(slot: Slot, observation: Observation) {
            if (claims.getOrPut(slot) { linkedSetOf() }.add(observation)) {
                owners.getOrPut(observation) { linkedSetOf() }.add(slot)
            }
        }
        fun removeClaims(slot: Slot): Set<Observation> {
            val removed = claims.remove(slot).orEmpty()
            for (observation in removed) {
                owners[observation]?.let {
                    it.remove(slot)
                    if (it.isEmpty()) owners.remove(observation)
                }
            }
            return removed
        }
        for (slot in existingSlots) {
            slot.existingId?.let { id ->
                persistedObservations[id].orEmpty().forEach { claim(slot, it) }
            }
        }
        val toInsert = ArrayList<ListeningEvent>(incomingEvents.size)
        val insertedSlots = ArrayList<Slot>(incomingEvents.size)
        val toDelete = linkedSetOf<Long>()
        var skipped = 0
        val incoming =
            incomingEvents
                .map { it to ListeningImportPolicy.Play(it) }
                .sortedWith(
                    compareByDescending<Pair<ListeningEvent, ListeningImportPolicy.Play>> {
                        batchPriority(it.first, it.second)
                    }.thenBy { it.second.timestamp }
                )

        for ((event, play) in incoming) {
            val stream = sourceStream(play.source)
            val observation = observationKey(event.track_id, play)
            // Exact recorded evidence outranks a nearby temporal candidate, even if the
            // canonical row now has different timing. The caller must load exact owners.
            val exact = owners[observation].orEmpty()
            val compatible = equivalentByTrackId[event.track_id].orEmpty()
            val closest = when {
                exact.size > 1 -> null // Conflicting ownership: retain, do not guess.
                exact.size == 1 -> exact.single().takeIf {
                    it.trackId == event.track_id || it.trackId in compatible
                }
                else -> candidates.closest(event.track_id, play)
            }
            val prior = closest?.let { claims[it] }.orEmpty().filter {
                sourceStream(it.play.source) ==
                    stream
            }
            // Do not fall back to a weaker match if the closest candidate already
            // represents a different observation from this source stream.
            val conflict = closest?.takeIf {
                prior.isEmpty() || observation in prior ||
                    it.play == play && it.trackId == event.track_id
            }
            var carried: Set<Observation> = emptySet()
            if (conflict != null) {
                val replace = shouldReplace(
                    conflict,
                    play,
                    replaceExistingOnMatch,
                    event.trackingConfidence,
                    event.durationBasis
                )
                if (!replace) {
                    claim(conflict, observation)
                    skipped++
                    continue
                }
                toDelete += requireNotNull(conflict.existingId)
                candidates.remove(conflict)
                carried = removeClaims(conflict)
            }

            toInsert += event
            val inserted = Slot(
                play = play,
                trackId = event.track_id,
                trackingConfidence = event.trackingConfidence,
                durationBasis = event.durationBasis
            )
            candidates.add(inserted)
            insertedSlots.add(inserted)
            if (conflict != null) {
                carried.forEach { claim(inserted, it) }
                claim(inserted, observationKey(conflict.trackId, conflict.play))
                claim(inserted, observation)
            }
        }

        return Plan(
            toInsert = toInsert,
            toDelete = toDelete,
            skipped = skipped,
            retainedObservations = claims.entries.mapNotNull { (slot, evidence) ->
                slot.existingId?.let { it to evidence.toSet() }
            }.toMap(),
            insertedObservations = insertedSlots.map { claims[it].orEmpty().toSet() }
        )
    }

    data class Observation(val trackId: Long, val play: ListeningImportPolicy.Play)

    fun observationKey(trackId: Long, play: ListeningImportPolicy.Play): Observation {
        // Promotion and normal import are representations of the same Last.fm anchor.
        val identity = if (sourceStream(play.source) == "fm.last.import") {
            play.copy(source = "fm.last.import", duration = 0L, endTimestamp = null)
        } else {
            play
        }
        return Observation(trackId, identity)
    }

    private fun sourceStream(source: String): String =
        if (source == "fm.last.import.promoted") "fm.last.import" else source

    /**
     * Partition by overlapping candidate sets, not by minimum equivalent ID.
     * Two anchors can share an anonymous candidate without sharing their minimum ID.
     * Keep such anchors in one mutation plan so an existing row cannot be replaced
     * twice. This is only a scheduling partition; closest() still checks direct
     * compatibility and never treats the connected component as a track identity.
     */
    fun partition(
        events: List<ListeningEvent>,
        equivalentByTrackId: Map<Long, List<Long>>
    ): List<List<ListeningEvent>> {
        val tracks = events.map { it.track_id }.distinct()
        val parent = IntArray(tracks.size) { it }
        val size = IntArray(tracks.size) { 1 }
        fun root(value: Int): Int {
            var i = value
            while (parent[i] != i) {
                parent[i] = parent[parent[i]]
                i = parent[i]
            }
            return i
        }
        fun union(a: Int, b: Int) {
            var x = root(a)
            var y = root(b)
            if (x == y) return
            if (size[x] < size[y]) {
                val swap = x
                x = y
                y = swap
            }
            parent[y] = x
            size[x] += size[y]
        }
        val owner = HashMap<Long, Int>()
        for ((index, track) in tracks.withIndex()) {
            val candidates = equivalentByTrackId[track].orEmpty()
            // Always include the anchor, even when supplied alias data is empty.
            owner.putIfAbsent(track, index)?.let { union(index, it) }
            for (candidate in candidates) {
                owner.putIfAbsent(candidate, index)?.let { union(index, it) }
            }
        }
        val indexByTrack = tracks.withIndex().associate { it.value to it.index }
        return events.groupBy { root(indexByTrack.getValue(it.track_id)) }.values.toList()
    }

    fun windows(events: List<ListeningEvent>): List<LongRange> {
        val windows = ArrayList<LongRange>()
        for (range in events.map {
            searchRange(ListeningImportPolicy.Play(it))
        }.sortedBy { it.first }) {
            val previous = windows.lastOrNull()
            if (
                previous != null &&
                range.first <= previous.last
                    .coerceAtMost(Long.MAX_VALUE - QUERY_JOIN_GAP_MS) + QUERY_JOIN_GAP_MS
            ) {
                windows[windows.lastIndex] = previous.first..maxOf(previous.last, range.last)
            } else {
                windows.add(range)
            }
        }
        return windows
    }

    private fun searchRange(play: ListeningImportPolicy.Play): LongRange {
        val padding = ListeningImportPolicy.searchPadding(play)
        val timestamp = play.timestamp
        return (
            timestamp.coerceAtLeast(
                Long.MIN_VALUE + padding
            ) - padding
            )..(timestamp.coerceAtMost(Long.MAX_VALUE - padding) + padding)
    }

    private const val QUERY_JOIN_GAP_MS = 1_000L
}
