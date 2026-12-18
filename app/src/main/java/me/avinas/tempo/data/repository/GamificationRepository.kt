package me.avinas.tempo.data.repository

import android.util.Log
import me.avinas.tempo.BuildConfig
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.avinas.tempo.data.local.AppDatabase
import me.avinas.tempo.data.local.DeviceTimeZone
import me.avinas.tempo.data.local.GamificationFreshness
import me.avinas.tempo.data.local.dao.GamificationDao
import me.avinas.tempo.data.local.entities.Badge
import me.avinas.tempo.data.local.entities.UserLevel
import me.avinas.tempo.data.stats.GamificationEngine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for the gamification system.
 *
 * Manages XP computation, level tracking, and badge evaluation.
 * XP is always deterministic: recomputed from listening history, never incremental.
 */
@Singleton
class GamificationRepository
    @Inject
    constructor(
        private val gamificationDao: GamificationDao,
        private val appDatabase: AppDatabase,
    ) {
        companion object {
            private const val TAG = "GamificationRepo"
        }

        private val fullRefreshMutex = Mutex()
        private var freshnessInstalled = false

        // Level & XP

        fun observeUserLevel(): Flow<UserLevel?> = gamificationDao.observeUserLevel()

        suspend fun getUserLevel(): UserLevel = gamificationDao.getUserLevel() ?: UserLevel()

        /**
         * Timezone the streak is counted in: the zone of the most recent play, or null when the
         * device's own zone should be used (no history yet). One indexed single-row read.
         */
        suspend fun getStreakAnchorZone(): java.time.ZoneId? =
            DeviceTimeZone.zoneOffsetOf(gamificationDao.getLatestListeningOffsetMinutes())

        /**
         * Permanently delete challenges older than [cutoffDate] (YYYY-MM-DD) while preserving XP.
         *
         * recomputeXpAndLevel() derives total XP by summing xpReward across *all* completed
         * challenge rows, so a naive DELETE would silently subtract that XP on the next recompute.
         * To keep total XP invariant, the XP of the completed rows being pruned is first added to
         * user_level.banked_challenge_xp, which recomputeXpAndLevel adds back every time. The
         * bank + recompute + delete run inside one transaction so XP can never be lost.
         */
        suspend fun pruneChallengesPreservingXp(cutoffDate: String): Int =
            try {
                var deleted = 0
                appDatabase.withTransaction {
                    val banked = gamificationDao.sumCompletedXpBefore(cutoffDate)
                    if (banked > 0) {
                        // Restored challenge rows can exist before a level row does.
                        // Never delete completed challenges before their XP has a bank.
                        if (gamificationDao.getUserLevel() == null) {
                            gamificationDao.upsertUserLevel(UserLevel())
                        }
                        gamificationDao.addBankedChallengeXp(banked)
                    }
                    deleted = gamificationDao.deleteChallengesOlderThan(cutoffDate)
                    if (deleted > 0) recomputeXpAndLevel()
                }
                if (deleted > 0) Log.i(TAG, "Pruned $deleted challenges older than $cutoffDate (XP banked & preserved)")
                deleted
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w(TAG, "pruneChallengesPreservingXp failed", e)
                0
            }

        /**
         * Recompute XP and level from listening history and update the database.
         * Returns the previous level for level-up detection.
         */
        suspend fun recomputeXpAndLevel(): LevelUpResult = appDatabase.withTransaction {
            val previous = gamificationDao.getUserLevel()
            val bonus = gamificationDao.getAllBadges().sumOf {
                GamificationEngine.getBadgeXpContribution(it.badgeId, it.stars)
            }
            val level = calculateLevel(previous, gamificationDao.getUniqueArtistCount(), bonus)
            persistLevel(previous, level)
        }

        private suspend fun calculateLevel(previousLevel: UserLevel?, uniqueArtists: Int, badgeBonusXp: Long): UserLevel {
            // Calculate XP deterministically from listening events.
            val (fullPlays, partialPlays) = gamificationDao.getXpPlayCounts()
            var totalXp = GamificationEngine.calculateXp(fullPlays, partialPlays, uniqueArtists)

            // Add bonus XP from completed challenges
            // Sum in SQLite rather than allocating every completed challenge.
            val challengeBonusXp = gamificationDao.sumCompletedChallengeXp()
            totalXp += challengeBonusXp

            // Add XP banked from pruned challenges. Pruning deletes old challenge rows, so their
            // XP would otherwise vanish on this recompute; the bank keeps total XP invariant.
            val bankedChallengeXp = previousLevel?.bankedChallengeXp ?: 0L
            totalXp += bankedChallengeXp

            totalXp += badgeBonusXp

            // Compute level from XP
            val levelState = GamificationEngine.computeLevelState(totalXp)

            // Compute streak. Every day is bucketed in the zone that play was recorded in, so
            // "today" must be the current date in the most recent play's zone too -- the phone's
            // own date would drop the newest day after flying west, or skip one after flying east.
            val dates = gamificationDao.getDistinctListeningDates()
            val streakInfo =
                GamificationEngine.calculateStreak(
                    dates,
                    DeviceTimeZone.todayIn(gamificationDao.getLatestListeningOffsetMinutes()),
                )

            return UserLevel(
                    id = 1,
                    totalXp = totalXp,
                    currentLevel = levelState.level,
                    xpForCurrentLevel = levelState.xpForCurrentLevel,
                    xpForNextLevel = levelState.xpForNextLevel,
                    lastXpAwardedAt = previousLevel?.lastXpAwardedAt ?: 0,
                    currentStreak = streakInfo.currentStreak,
                    longestStreak = maxOf(streakInfo.longestStreak, previousLevel?.longestStreak ?: 0),
                    lastStreakDate = dates.firstOrNull() ?: "",
                    bankedChallengeXp = bankedChallengeXp,
                )

        }

        private suspend fun persistLevel(previousLevel: UserLevel?, updatedLevel: UserLevel): LevelUpResult {
            if (updatedLevel != previousLevel) {
                val timestamp = if (previousLevel?.totalXp != updatedLevel.totalXp) {
                    System.currentTimeMillis()
                } else {
                    updatedLevel.lastXpAwardedAt
                }
                gamificationDao.upsertUserLevel(updatedLevel.copy(lastXpAwardedAt = timestamp))
            }
            val previousLevelNum = previousLevel?.currentLevel ?: 0
            return LevelUpResult(
                previousLevel = previousLevelNum,
                newLevel = updatedLevel.currentLevel,
                totalXp = updatedLevel.totalXp,
                didLevelUp = updatedLevel.currentLevel > previousLevelNum,
            )
        }

        // Badges

        fun observeAllBadges(): Flow<List<Badge>> = gamificationDao.observeAllBadges()

        fun observeEarnedBadges(): Flow<List<Badge>> = gamificationDao.observeEarnedBadges()

        fun observeRecentBadges(limit: Int = 3): Flow<List<Badge>> = gamificationDao.observeRecentBadges(limit)

        suspend fun getEarnedBadgeCount(): Int = gamificationDao.getEarnedBadgeCount()

        /** One-shot snapshot of all badges — used by InsightCardGenerator (not a Flow). */
        suspend fun getAllBadgesSnapshot(): List<Badge> = gamificationDao.getAllBadges()

        suspend fun getUniqueArtistCount(): Int = gamificationDao.getUniqueArtistCount()

        fun observeUnacknowledgedBadges(): Flow<List<Badge>> = gamificationDao.observeUnacknowledgedBadges()

        suspend fun markBadgesAsAcknowledged(badgeIds: List<String>) = gamificationDao.markBadgesAsAcknowledged(badgeIds)

        suspend fun getNextEarnableBadge(): Badge? {
            val allBadges = gamificationDao.getAllBadges()
            return allBadges
                .filter { !it.isMaxed } // Include locked badges and earned badges not yet at 5 stars
                .maxByOrNull { it.progressFraction }
        }

        /**
         * Evaluates badge completion criteria across all star tiers (★1 to ★5).
         * Returns newly earned badge IDs.
         */
        suspend fun evaluateAllBadges(): List<String> = appDatabase.withTransaction {
            evaluateBadges(
                gamificationDao.getUserLevel() ?: UserLevel(),
                gamificationDao.getUniqueArtistCount(),
                gamificationDao.getAllBadges().associateBy { it.badgeId },
                reconcileXp = false,
            ).newlyEarned
        }

        private data class BadgeEvaluation(val level: UserLevel, val newlyEarned: List<String>)

        private suspend fun evaluateBadges(
            userLevel: UserLevel,
            uniqueArtists: Int,
            existingBadgesMap: Map<String, Badge>,
            reconcileXp: Boolean,
        ): BadgeEvaluation {
            val totals = gamificationDao.getBadgeListeningTotals()
            val totalPlays = totals.totalPlays
            val totalTimeHours = (totals.totalTimeMs / 3_600_000).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            val uniqueGenres = gamificationDao.getUniqueGenreCount()
            val nightPlays = totals.nightPlays
            val morningPlays = totals.morningPlays
            val marathonSessions = gamificationDao.getMarathonSessionCount()

            val definitions = GamificationEngine.ALL_BADGE_DEFINITIONS
            fun progress(def: GamificationEngine.BadgeDefinition, level: Int): Int =
                when {
                    def.category == "MILESTONE" -> totalPlays
                    def.category == "TIME" -> totalTimeHours
                    def.category == "STREAK" -> userLevel.longestStreak
                    def.badgeId.startsWith("artists_") -> uniqueArtists
                    def.badgeId.startsWith("genres_") -> uniqueGenres
                    def.badgeId == "night_owl" -> nightPlays
                    def.badgeId == "early_bird" -> morningPlays
                    def.badgeId == "marathon" -> marathonSessions
                    def.category == "LEVEL" -> level
                    else -> 0
                }

            val resolvedLevel = if (reconcileXp) {
                // Start from history/challenge XP, not stale level badges.
                // Level badges can unlock further levels, so settle their
                // finite monotonic contribution without repeating DAO scans.
                val nonLevelBonus = definitions.filter { it.category != "LEVEL" }.sumOf { def ->
                    GamificationEngine.getBadgeXpContribution(
                        def.badgeId,
                        GamificationEngine.computeStars(progress(def, 0), def),
                    )
                }
                val state = GamificationEngine.resolveLevelBadgeXp(userLevel.totalXp + nonLevelBonus)
                userLevel.copy(
                    totalXp = state.totalXp,
                    currentLevel = state.level,
                    xpForCurrentLevel = state.xpForCurrentLevel,
                    xpForNextLevel = state.xpForNextLevel,
                )
            } else {
                userLevel
            }

            val updatedBadges = ArrayList<Badge>(definitions.size)
            val newlyEarned = mutableListOf<String>()
            for (def in definitions) {
                val existing = existingBadgesMap[def.badgeId]
                val rawProgress = progress(def, resolvedLevel.currentLevel)

                // Compute star tier
                // Beginner badges cap at 1 star (labeled "Unlocked" in UI);
                // computeStars() enforces that cap internally.
                val currentStars = GamificationEngine.computeStars(rawProgress, def)
                val previousStars = existing?.stars ?: 0
                val isNowEarned = currentStars >= 1
                val wasAlreadyEarned = existing?.isEarned == true

                // Progress toward next star (or show maxed state)
                val nextStarThreshold = GamificationEngine.getNextStarThreshold(def, currentStars)

                // For the progress bar: show progress within current tier toward next star
                val displayProgress: Int
                val displayMaxProgress: Int
                if (currentStars >= GamificationEngine.MAX_STARS) {
                    // Maxed out — show full bar
                    displayProgress = nextStarThreshold
                    displayMaxProgress = nextStarThreshold
                } else {
                    // Show progress toward next star
                    displayProgress = rawProgress.coerceAtMost(nextStarThreshold)
                    displayMaxProgress = nextStarThreshold
                }

                val badge =
                    Badge(
                        id = existing?.id ?: 0,
                        badgeId = def.badgeId,
                        name = def.name,
                        description = def.description,
                        iconName = def.iconName,
                        category = def.category,
                        earnedAt =
                            when {
                                isNowEarned && wasAlreadyEarned -> existing!!.earnedAt
                                isNowEarned -> System.currentTimeMillis()
                                else -> 0
                            },
                        progress = displayProgress,
                        maxProgress = displayMaxProgress,
                        isEarned = isNowEarned,
                        stars = currentStars,
                        isAcknowledged =
                            if ((isNowEarned && !wasAlreadyEarned) ||
                                (currentStars > previousStars)
                            ) {
                                false
                            } else {
                                existing?.isAcknowledged ?: false
                            },
                    )

                if (badge != existing) updatedBadges.add(badge)

                if (isNowEarned && !wasAlreadyEarned) {
                    newlyEarned.add(def.badgeId)
                    Log.i(TAG, "🏆 Badge earned: ${def.name} (★$currentStars)")
                } else if (currentStars > previousStars && wasAlreadyEarned) {
                    Log.i(TAG, "⭐ Badge upgraded: ${def.name} → ★$currentStars")
                }
            }

            if (updatedBadges.isNotEmpty()) {
                gamificationDao.upsertBadges(updatedBadges)
            }

            Log.d(TAG, "Badge evaluation complete: ${newlyEarned.size} new badges earned")
            return BadgeEvaluation(resolvedLevel, newlyEarned)
        }

        /**
         * Full refresh: recompute XP + evaluate all badges.
         */
        suspend fun fullRefresh(): GamificationRefreshResult =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                fullRefreshMutex.withLock {
                    val db = appDatabase.openHelper.writableDatabase
                    val freshness = try {
                        if (!freshnessInstalled) {
                            appDatabase.withTransaction { GamificationFreshness.install(db) }
                            freshnessInstalled = true
                        }
                        GamificationFreshness.read(db)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: android.database.sqlite.SQLiteException) {
                        Log.w(TAG, "Gamification freshness unavailable", e)
                        null
                    }
                    appDatabase.withTransaction {
                        val refreshKey = gamificationRefreshKey()
                        val previous = gamificationDao.getUserLevel()
                        if (freshness?.refreshedFor == refreshKey &&
                            previous != null && GamificationFreshness.read(db) == freshness
                        ) {
                            return@withTransaction GamificationRefreshResult(
                                LevelUpResult(previous.currentLevel, previous.currentLevel, previous.totalXp, false),
                                emptyList(),
                            )
                        }
                        val existing = gamificationDao.getAllBadges().associateBy { it.badgeId }
                        val knownIds = GamificationEngine.ALL_BADGE_DEFINITIONS.map { it.badgeId }.toSet()
                        // Preserve contributions from legacy/unknown badge IDs.
                        val legacyBonus = existing.values.filter { it.badgeId !in knownIds }.sumOf {
                            GamificationEngine.getBadgeXpContribution(it.badgeId, it.stars)
                        }
                        val uniqueArtists = gamificationDao.getUniqueArtistCount()
                        val base = calculateLevel(previous, uniqueArtists, legacyBonus)
                        val evaluated = evaluateBadges(base, uniqueArtists, existing, reconcileXp = true)
                        val result = persistLevel(previous, evaluated.level)
                        if (freshness != null && refreshKey == gamificationRefreshKey()) {
                            try {
                                // All reads and derived writes share this writer
                                // transaction. Record the post-write revision.
                                GamificationFreshness.markFresh(db, GamificationFreshness.read(db).revision, refreshKey)
                            } catch (e: android.database.sqlite.SQLiteException) {
                                Log.w(TAG, "Unable to record gamification freshness", e)
                            }
                        }
                        GamificationRefreshResult(result, evaluated.newlyEarned)
                    }
                }
            }

        private suspend fun gamificationRefreshKey(): String {
            val zone = java.time.ZoneId.systemDefault()
            val date = DeviceTimeZone.todayIn(gamificationDao.getLatestListeningOffsetMinutes())
            val offset = zone.rules.getOffset(java.time.Instant.now())
            return "${BuildConfig.VERSION_CODE}:${AppDatabase.VERSION}:$zone:$offset:$date"
        }
    }

data class LevelUpResult(
    val previousLevel: Int,
    val newLevel: Int,
    val totalXp: Long,
    val didLevelUp: Boolean,
)

data class GamificationRefreshResult(
    val levelUpResult: LevelUpResult,
    val newlyEarnedBadgeIds: List<String>,
)
