package com.example.tippscores.data.local

import com.example.tippscores.data.util.JsonX
import com.google.gson.JsonElement
import java.util.concurrent.ConcurrentHashMap

/**
 * Az élő meccsek piros lapjainak száma (hazai, vendég) a live feed eseményeiből. Csak memóriában él:
 * a [update] a feed feldolgozásakor fut, a kártyás lista sora innen olvas.
 */
object LiveReds {
    private val map = ConcurrentHashMap<String, Pair<Int, Int>>()

    fun get(matchId: String): Pair<Int, Int> = map[matchId] ?: (0 to 0)

    /** A feed `events` mezőjéből számolja a piros (és második sárga) lapokat; hiányzó mezőnél nem ír felül. */
    fun update(matchId: String, events: JsonElement?) {
        if (events == null) return
        var home = 0
        var away = 0
        try {
            JsonX.objects(JsonX.obj(events)?.get("event")).forEach { e ->
                val type = JsonX.text(e, "type")?.lowercase().orEmpty()
                if (!type.contains("red")) return@forEach
                if (JsonX.text(e, "team")?.lowercase() == "home") home++ else away++
            }
        } catch (_: Exception) {
            return
        }
        map[matchId] = home to away
    }
}
