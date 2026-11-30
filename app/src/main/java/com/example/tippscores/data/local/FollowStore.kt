package com.example.tippscores.data.local

import android.content.Context
import org.json.JSONObject

/** Egy követett (kedvenc) játékos. */
data class FollowedPlayer(
    val id: String,
    val name: String,
    val team: String?
)

/**
 * Követett játékosok helyi tárolása (csillag a játékosprofilon).
 * Az azonosító mellett a nevet és a csapatot is megjegyezzük, hogy lista
 * készülhessen belőlük, és az értesítések névvel jelenhessenek meg.
 */
class FollowStore(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("tippscores_follow", Context.MODE_PRIVATE)

    private fun ids(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty()

    fun isFollowing(playerId: String?): Boolean =
        !playerId.isNullOrBlank() && ids().contains(playerId)

    /** Visszaadja az új állapotot (true = most már követi). */
    fun toggle(playerId: String, name: String? = null, team: String? = null): Boolean {
        val current = ids().toMutableSet()
        val nowFollowing = if (current.contains(playerId)) {
            current.remove(playerId)
            false
        } else {
            current.add(playerId)
            true
        }
        prefs.edit().putStringSet(KEY, current).apply()

        if (nowFollowing) {
            updateInfo(playerId, name, team)
        } else {
            val info = readInfo()
            info.remove(playerId)
            writeInfo(info)
        }
        return nowFollowing
    }

    /** A követett játékos nevének / csapatának frissítése (pl. a profil betöltése után). */
    fun updateInfo(playerId: String, name: String?, team: String?) {
        if (!isFollowing(playerId)) return
        if (name.isNullOrBlank() && team.isNullOrBlank()) return

        val info = readInfo()
        val old = info.optJSONObject(playerId)
        val entry = JSONObject()
        entry.put("n", name?.takeIf { it.isNotBlank() } ?: old?.optString("n").orEmpty())
        entry.put("t", team?.takeIf { it.isNotBlank() } ?: old?.optString("t").orEmpty())
        info.put(playerId, entry)
        writeInfo(info)
    }

    /** Az összes követett játékos, név szerint rendezve. */
    fun all(): List<FollowedPlayer> {
        val info = readInfo()
        return ids().map { id ->
            val entry = info.optJSONObject(id)
            FollowedPlayer(
                id = id,
                name = entry?.optString("n")?.takeIf { it.isNotBlank() } ?: "Játékos #$id",
                team = entry?.optString("t")?.takeIf { it.isNotBlank() }
            )
        }.sortedBy { it.name.lowercase() }
    }

    private fun readInfo(): JSONObject =
        try {
            JSONObject(prefs.getString(KEY_INFO, null) ?: "{}")
        } catch (_: Exception) {
            JSONObject()
        }

    private fun writeInfo(info: JSONObject) {
        prefs.edit().putString(KEY_INFO, info.toString()).apply()
    }

    private companion object {
        const val KEY = "followed_players"
        const val KEY_INFO = "followed_player_info"
    }
}
