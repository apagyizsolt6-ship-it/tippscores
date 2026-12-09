package com.example.tippscores.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.tippscores.data.model.MatchStatistic
import java.util.concurrent.ConcurrentHashMap

/**
 * Az élő meccsek eddigi szöglet- és lapszáma (a meccs statisztikájából), hogy a szögletre / lapra szóló
 * tippek (fogadáskészítő része vagy önálló piac) élőben követhetők legyenek.
 */
object LiveCounts {

    private val DIGITS = Regex("\\d{1,3}")

    private fun num(s: String?): Int? = s?.let { DIGITS.find(it)?.value?.toIntOrNull() }

    /** A statisztika-listából rekord; null, ha sem szöglet, sem lap adat nincs benne. */
    fun fromStatistics(stats: List<MatchStatistic>, matchId: String): MatchStatRecord? {
        fun find(label: String) = stats.firstOrNull { it.label.equals(label, ignoreCase = true) }
        val corners = find("Szögletek")
        val yellow = find("Sárga lapok")
        val red = find("Piros lapok")

        val hc = num(corners?.home)
        val ac = num(corners?.away)
        val hy = num(yellow?.home)
        val ay = num(yellow?.away)
        if (hc == null && ac == null && hy == null && ay == null) return null

        return MatchStatRecord(
            matchId = matchId,
            homeId = "", homeName = "", awayId = "", awayName = "",
            homeCorners = if (hc != null && ac != null) hc else null,
            awayCorners = if (hc != null && ac != null) ac else null,
            homeYellow = if (hy != null && ay != null) hy else null,
            awayYellow = if (hy != null && ay != null) ay else null,
            // Ha a piros lap sora hiányzik, 0-nak vesszük (a sárgák megvannak)
            homeRed = if (hy != null && ay != null) (num(red?.home) ?: 0) else null,
            awayRed = if (hy != null && ay != null) (num(red?.away) ?: 0) else null
        )
    }

    /**
     * Tempó szerinti várható végszám: „📈 tempó: ~11 szöglet, ~5 lap a végére”. Csak 15. perc után, és csak
     * addig, amíg van még hátra a meccsből; null, ha nincs értelmezhető adat.
     */
    fun projection(rec: MatchStatRecord?, minute: Int?): String? {
        if (rec == null || minute == null || minute < 15 || minute >= 90) return null
        val parts = ArrayList<String>()
        rec.corners?.let { parts += "~" + Math.round(it * 90.0 / minute) + " szöglet" }
        rec.cards?.let { parts += "~" + Math.round(it * 90.0 / minute) + " lappont" }
        return if (parts.isEmpty()) null else "📈 tempó szerint " + parts.joinToString(", ") + " a végére"
    }

    /** Rövid, olvasható összegzés a szelvényre: „📐 szöglet 7 (4–3) · 🟨 lap 3 pont (1–2)”; null, ha nincs adat. */
    fun summary(rec: MatchStatRecord?): String? {
        if (rec == null) return null
        val parts = ArrayList<String>()
        if (rec.corners != null) parts += "📐 szöglet ${rec.corners} (${rec.homeCorners}–${rec.awayCorners})"
        if (rec.cards != null) parts += "🟨 lap ${rec.cards} pont (${rec.homeCards}–${rec.awayCards})"
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }
}

/** Az utoljára lekért élő számok (memóriában). A [version] Compose-állapot: a változás újrarajzolja a szelvényeket. */
object LiveCountsCache {
    private class Entry(val rec: MatchStatRecord, val at: Long)

    private val map = ConcurrentHashMap<String, Entry>()

    var version: Int by mutableStateOf(0)
        private set

    fun get(matchId: String): MatchStatRecord? = map[matchId]?.rec

    /** Hány ms telt el a legutóbbi sikeres lekérés óta; null, ha még nem volt. */
    fun ageMs(matchId: String): Long? = map[matchId]?.let { System.currentTimeMillis() - it.at }

    /** A fő szálról hívd (a Compose-állapot miatt). */
    fun put(matchId: String, rec: MatchStatRecord) {
        map[matchId] = Entry(rec, System.currentTimeMillis())
        version++
    }
}
