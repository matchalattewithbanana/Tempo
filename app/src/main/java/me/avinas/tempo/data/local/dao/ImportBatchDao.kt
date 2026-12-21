package me.avinas.tempo.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import me.avinas.tempo.data.local.entities.ImportBatch

@Dao
interface ImportBatchDao {
    @Query("SELECT * FROM import_batches ORDER BY id LIMIT :limit")
    suspend fun manifest(limit: Int): List<ImportBatch>

    @Query("SELECT * FROM import_batches WHERE id = :id")
    suspend fun get(id: String): ImportBatch?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(batch: ImportBatch)
}
