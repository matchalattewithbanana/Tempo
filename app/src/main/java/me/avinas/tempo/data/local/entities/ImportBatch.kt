package me.avinas.tempo.data.local.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

/** A manifest for an import run. The source files themselves stay outside the database. */
@Entity(tableName = "import_batches")
@JsonClass(generateAdapter = true)
data class ImportBatch(
    @PrimaryKey val id: String,
    val provider: String,
    @ColumnInfo(name = "parser_version") val parserVersion: Int,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    val status: String,
    @ColumnInfo(name = "first_play_at") val firstPlayAt: Long?,
    @ColumnInfo(name = "last_play_at") val lastPlayAt: Long?,
    @ColumnInfo(name = "rows_read", defaultValue = "0") val rowsRead: Long = 0,
    @ColumnInfo(name = "rows_inserted", defaultValue = "0") val rowsInserted: Long = 0,
    @ColumnInfo(name = "rows_reconciled", defaultValue = "0") val rowsReconciled: Long = 0,
    @ColumnInfo(name = "rows_skipped", defaultValue = "0") val rowsSkipped: Long = 0
)
