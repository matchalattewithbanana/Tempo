package me.avinas.tempo.data.repository

import kotlinx.coroutines.flow.Flow
import me.avinas.tempo.data.local.entities.Artist

interface ArtistRepository {
    fun getById(id: Long): Flow<Artist?>
    fun search(query: String): Flow<List<Artist>>
    suspend fun insert(artist: Artist): Long
    suspend fun update(artist: Artist)
}
