package me.avinas.tempo.data.local

import android.content.Context
import android.util.Log

/**
 * Pre-migration safety net, originally added for the schema-52 reconciliation release (v4.8.3)
 * and now guarding the squashed schema 55 -> 58 upgrade.
 *
 * Context: two divergent schema-51 lineages exist in the wild (public 4.8.2 and
 * internal builds). MIGRATION_51_52 reconciles them, but the app manifest sets
 * android:allowBackup="false", so for most users the on-device database is the
 * ONLY copy of their listening history.
 *
 * This net takes a one-time raw file snapshot of the database BEFORE Room ever
 * opens/migrates it on this install. If the migration were to fail on some
 * unforeseen third schema shape, the untouched pre-migration files remain on
 * disk in a tempo-pre* directory for manual recovery (restore as tempo.db — the previous version can
 * open it again).
 *
 * Design constraints:
 * - Never opens the database through SQLite/Room (no WAL recovery side effects,
 *   no locks): it only copies files.
 * - Runs at most once per target schema version per install (flagged in
 *   SharedPreferences), apart from the lightweight file/marker check.
 * - Failures are logged and swallowed, preserving the existing best-effort
 *   migration policy. A fully published backup survives marker-write failure.
 */
object MigrationSafetyNet {

    private const val TAG = "MigrationSafetyNet"
    private const val PREFS_NAME = "migration_safety_net"
    private const val KEY_SNAPSHOT_DONE_FOR_VERSION = "snapshot_done_for_version"

    // The marker identifies the target, not the oldest source schema. A marker
    // from a previous migration must not suppress protection for a newer target.
    private const val GUARDED_VERSION = AppDatabase.VERSION

    @Synchronized
    fun snapshotBeforeMigrationIfNeeded(context: Context) {
        try {
            val dbFile = context.getDatabasePath("tempo.db")
            if (!dbFile.exists()) {
                // Fresh install — nothing to protect.
                return
            }

            // On a checkpointed database, the header is enough to avoid copying
            // a current-schema library. With a nonempty WAL/journal the header
            // alone is not authoritative, so preserve the conservative snapshot.
            if (MigrationSnapshotFiles.currentCheckpointedVersion(dbFile)?.let {
                    it >=
                        GUARDED_VERSION
                } ==
                true
            ) {
                return
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getInt(KEY_SNAPSHOT_DONE_FOR_VERSION, 0) >= GUARDED_VERSION) {
                // Already snapshotted for this schema step.
                return
            }

            val snapshot = MigrationSnapshotFiles.publish(dbFile, GUARDED_VERSION)
            // Publishing precedes the marker. If the preference write fails, retain the
            // complete backup instead of discarding the only known recovery copy.
            check(prefs.edit().putInt(KEY_SNAPSHOT_DONE_FOR_VERSION, GUARDED_VERSION).commit()) {
                "Unable to record complete migration snapshot"
            }
            Log.i(TAG, "Pre-migration snapshot complete (${snapshot.listFiles()?.size ?: 0} files)")
        } catch (e: Exception) {
            // Absolutely never block startup because of the safety net itself.
            Log.w(TAG, "Safety snapshot skipped due to error", e)
        }
    }
}
