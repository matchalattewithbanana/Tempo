package me.avinas.tempo.data.local.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import com.squareup.moshi.JsonClass

/** An explicit historical album identity, scoped to its original artist. */
@Entity(
    tableName = "album_aliases",
    primaryKeys = ["artist_id", "original_title"],
    foreignKeys = [
        ForeignKey(
            entity = Artist::class,
            parentColumns = ["id"],
            childColumns = ["artist_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Album::class,
            parentColumns = ["id"],
            childColumns = ["target_album_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["target_album_id"])]
)
@JsonClass(generateAdapter = true)
data class AlbumAlias(
    @ColumnInfo(name = "artist_id") val artistId: Long,
    @ColumnInfo(name = "original_title") val originalTitle: String,
    @ColumnInfo(name = "target_album_id") val targetAlbumId: Long,
    @ColumnInfo(name = "original_release_id") val originalReleaseId: String? = null
)
