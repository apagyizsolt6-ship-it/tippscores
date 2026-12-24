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
     * A számok ugyanabból a listából, amit a meccs statisztika lapja mutat. Ha a nyers válaszból valamelyik kimaradt
     * ([facts]), innen pótolja, így ami ott látszik, az a szelvényen is megvan.
     */
    fun withCounts(facts: MatchFacts?, stats: List<MatchStatistic>): MatchFacts? {
        val out = LinkedHashMap(facts?.counts.orEmpty())
        val rows = listOf("Szögletek" to "Szöglet", "Szabálytalanságok" to "Szabálytalanság", "Lesek" to "Les", "Kaput eltaláló lövések" to "Kaput eltaláló lövés")
        rows.forEach { (label, key) ->
            val s = stats.firstOrNull { it.label.equals(label, ignoreCase = true) } ?: return@forEach
            // Ha csak az egyik csapatnál van szám, a másiké még nulla
            if (num(s.home) != null || num(s.away) != null) out.getOrPut(key) { "${num(s.home) ?: 0}-${num(s.away) ?: 0}" }
            if (num(s.homeFirstHalf) != null && num(s.awayFirstHalf) != null) out.getOrPut(key + "1") { "${num(s.homeFirstHalf)}-${num(s.awayFirstHalf)}" }
        }
        return if (out.isEmpty()) facts else (facts ?: MatchFacts()).copy(counts = out)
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
    fun summary(rec: MatchStatRecord?, corner: Boolean = true, card: Boolean = true): String? {
        if (rec == null) return null
        val parts = ArrayList<String>()
        if (corner && rec.corners != null) parts += "📐 szöglet ${rec.corners} (${rec.homeCorners}–${rec.awayCorners})"
        if (card && rec.cards != null) parts += "🟨 lap ${rec.cards} pont (${rec.homeCards}–${rec.awayCards})"
        return if (parts.isEmpty()) null else parts.joinToString(" · ")
    }
}

/** Az utoljára lekért élő számok (memóriában). A [version] Compose-állapot: a változás újrarajzolja a szelvényeket. */
object LiveCountsCache {
    private class Entry(val rec: MatchStatRecord, val at: Long)

    /** Mikor jött utoljára a teljes statisztika; az élő pálya csak szögletet és lapot ad, az nem számít ide. */
    private val full = ConcurrentHashMap<String, Long>()

    /** Egy mintavétel az élő számokból (az utolsó percek üteméhez). */
    class Sample(val at: Long, val rec: MatchStatRecord)

    private val map = ConcurrentHashMap<String, Entry>()
    private val history = ConcurrentHashMap<String, java.util.ArrayDeque<Sample>>()

    /** A meccs mintái időrendben (legfeljebb ~40 perc, másolat). */
    fun samples(matchId: String): List<Sample> {
        val d = history[matchId] ?: return emptyList()
        synchronized(d) { return d.toList() }
    }

    var version: Int by mutableStateOf(0)
        private set

    fun get(matchId: String): MatchStatRecord? = map[matchId]?.rec

    /** Hány ms telt el a legutóbbi sikeres lekérés óta; null, ha még nem volt. */
    fun ageMs(matchId: String): Long? = map[matchId]?.let { System.currentTimeMillis() - it.at }

    /** Hány ms telt el az utolsó teljes statisztika (les, szabálytalanság is) óta; null, ha még nem volt. */
    fun fullAgeMs(matchId: String): Long? = full[matchId]?.let { System.currentTimeMillis() - it }

    /** A fő szálról hívd (a Compose-állapot miatt). [whole]: a teljes statisztikából való, nem csak az élő pályáról. */
    fun put(matchId: String, rec: MatchStatRecord, whole: Boolean = false) {
        val now = System.currentTimeMillis()
        if (whole) full[matchId] = now
        map[matchId] = Entry(rec, now)
        if (history.size > 60) history.clear()
        val d = history.getOrPut(matchId) { java.util.ArrayDeque() }
        synchronized(d) {
            d.addLast(Sample(now, rec))
            while (d.isNotEmpty() && (now - d.first.at > 40 * 60_000L || d.size > 60)) d.removeFirst()
        }
        version++
    }
}


/**
 * Élő nyomásjelző: az utolsó ~10 perc szöglet- és lapüteme a mintavételekből.
 * Csak akkor ad szöveget, ha van legalább 8 perccel korábbi minta (és az sem régebbi 25 percnél).
 */
object LivePressure {

    private const val MIN_WINDOW_MS = 8 * 60_000L
    private const val MAX_WINDOW_MS = 25 * 60_000L

    fun describe(matchId: String, homeTeam: String, awayTeam: String): String? {
        val samples = LiveCountsCache.samples(matchId)
        if (samples.size < 2) return null
        val last = samples.last()
        val base = samples.lastOrNull { last.at - it.at >= MIN_WINDOW_MS } ?: return null
        if (last.at - base.at > MAX_WINDOW_MS) return null
        val minutes = Math.round((last.at - base.at) / 60_000.0).toInt()

        val lines = ArrayList<String>()
        val hc = delta(last.rec.homeCorners, base.rec.homeCorners)
        val ac = delta(last.rec.awayCorners, base.rec.awayCorners)
        if (hc != null && ac != null) {
            val total = hc + ac
            when {
                hc >= 3 && hc >= ac + 2 -> lines += "🔥 $homeTeam nyomása: $hc szöglet az utolsó ~$minutes percben (vendég: $ac)"
                ac >= 3 && ac >= hc + 2 -> lines += "🔥 $awayTeam nyomása: $ac szöglet az utolsó ~$minutes percben (hazai: $hc)"
                total >= 4 -> lines += "🔥 Pörgős szöglet-ütem: $total szöglet az utolsó ~$minutes percben"
                total == 0 && minutes >= 10 -> lines += "😴 Lassú tempó: nincs szöglet az utolsó ~$minutes percben"
            }
        }
        val cards = delta(last.rec.cards, base.rec.cards)
        if (cards != null && cards >= 2) {
            lines += "🟨 Durvul a meccs: +$cards lappont az utolsó ~$minutes percben"
        }
        return if (lines.isEmpty()) null else lines.joinToString("\n")
    }

    /**
     * A nyomás erőssége 0 és 1 között az utolsó ~5–25 perc szöglet- és lapüteméből (a veszély-izzáshoz).
     * 0, ha nincs elég minta (csak a követett meccseknél van).
     */
    fun level(matchId: String): Float {
        val samples = LiveCountsCache.samples(matchId)
        if (samples.size < 2) return 0f
        val last = samples.last()
        val base = samples.lastOrNull { last.at - it.at >= 5 * 60_000L } ?: return 0f
        if (last.at - base.at > MAX_WINDOW_MS) return 0f
        val corners = (delta(last.rec.homeCorners, base.rec.homeCorners) ?: 0) + (delta(last.rec.awayCorners, base.rec.awayCorners) ?: 0)
        val cards = delta(last.rec.cards, base.rec.cards) ?: 0
        val minutes = ((last.at - base.at) / 60_000f).coerceAtLeast(5f)
        return ((corners * 1.0f + cards * 0.4f) / minutes * 3.2f).coerceIn(0f, 1f)
    }

    private fun delta(now: Int?, before: Int?): Int? =
        if (now == null || before == null || now < before) null else now - before
}
