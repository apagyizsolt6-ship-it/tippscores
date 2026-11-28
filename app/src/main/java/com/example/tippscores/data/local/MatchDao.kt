package com.example.tippscores.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class MatchDao {

    @Query("SELECT * FROM matches")
    abstract fun getAllMatches(): Flow<List<MatchEntity>>

    // Egyszeri (nem Flow) lekérdezés - ez kell ahhoz, hogy egy új
    // frissítés előtt megnézhessük a RÉGI állást (pl. gólesemény
    // felismeréséhez: nőtt-e valamelyik csapat gólszáma az előző
    // frissítés óta).
    @Query("SELECT * FROM matches")
    abstract suspend fun getAllMatchesSnapshot(): List<MatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertMatches(matches: List<MatchEntity>)

    @Query("DELETE FROM matches")
    abstract suspend fun clearMatches()

    @Query("DELETE FROM matches WHERE id IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<String>)

    /**
     * Atomi csere: egyetlen tranzakcióban frissíti a listát, ezért a Flow
     * csak egyszer, a kész állapottal emittál (nincs "üres lista" köztes
     * állapot, tehát nincs villogás).
     */
    @Transaction
    open suspend fun replaceAll(matches: List<MatchEntity>) {
        if (matches.isEmpty()) {
            clearMatches()
            return
        }
        insertMatches(matches)
        // SQLite változó-limit miatt kötegekben töröljük a már nem szereplőket.
        val keep = matches.map { it.id }.toHashSet()
        val stale = getAllMatchesSnapshot().map { it.id }.filter { it !in keep }
        stale.chunked(500).forEach { deleteByIds(it) }
    }
}
