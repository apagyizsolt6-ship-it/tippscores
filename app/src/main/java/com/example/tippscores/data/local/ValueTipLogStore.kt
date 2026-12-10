package com.example.tippscores.data.local

import android.content.Context
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.ValueTip
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.Locale

/** Egy kezdés előtt látott értékes tipp és (a meccs végén) a tényleges kimenetele. */
data class LoggedValueTip(
    val key: String,
    val matchId: String,
    val league: String,
    val homeTeam: String,
    val awayTeam: String,
    val market: String,
    val outcome: String,
    val odd: Double,
    /** A modell és a piac súlyozott valószínűsége a tipp idején. */
    val prob: Double,
    val createdAt: Long,
    val finalHome: Int? = null,
    val finalAway: Int? = null,
    /** A tipp megbízhatósági pontszáma a naplózáskor (0 = régi bejegyzés, nincs pontszám). */
    val conf: Int = 0,
    /** Az első látott szorzó (0 = régi bejegyzés): a szorzómozgás (CLV) méréséhez. */
    val firstOdd: Double = 0.0,
    /** Hányszor látta a keresés ezt a tippet. */
    val seen: Int = 1,
    /** Az utolsó látás ideje. */
    val updatedAt: Long = 0L,
    /** A legjobb szorzót adó fogadóiroda a naplózáskor (null = régi bejegyzés). */
    val bookmaker: String? = null,
    /** A bajnokság azonosítója (a szöglet-/lapadat utólagos lekéréséhez); null = régi bejegyzés. */
    val leagueId: String? = null,
    /** A tényleges szögletek csapatonként (csak szöglet-piacnál). */
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    /** A tényleges büntetőpontok csapatonként (csak lap-piacnál; sárga 1, piros 2). */
    val homeCards: Int? = null,
    val awayCards: Int? = null,
    /** A nyers modell- és a piaci (árrés nélküli) esély a naplózáskor (0 = régi bejegyzés): a szöglet-/laptanuláshoz. */
    val rawProb: Double = 0.0,
    val marketProb: Double = 0.0
) {
    /** Megvan-e a szöglet-/lapszám a kiértékeléshez (a nem darabszám-piacnál mindig igaz). */
    val hasCounts: Boolean
        get() = when {
            com.example.tippscores.domain.BetMarkets.isCardMarket(market) -> homeCards != null && awayCards != null
            com.example.tippscores.domain.BetMarkets.isCountMarket(market) -> homeCorners != null && awayCorners != null
            else -> true
        }

    val isCount: Boolean get() = com.example.tippscores.domain.BetMarkets.isCountMarket(market)

    private fun statRecord() =
        com.example.tippscores.domain.MatchStatRecord(
            matchId = matchId, homeId = "", homeName = "", awayId = "", awayName = "",
            homeCorners = homeCorners, awayCorners = awayCorners,
            // A büntetőpont a sárga mezőben (a piros 0): a képlet így pont a megadott pontot adja
            homeYellow = homeCards, awayYellow = awayCards
        )

    /**
     * A szorzó mozgása az első látás óta: firstOdd / legutóbbi szorzó − 1.
     * Pozitív = a szorzó esett, vagyis a piac egyetértett a tippel (jó "closing line value").
     * null, ha nincs elég idő vagy adat a méréshez.
     */
    val clv: Double?
        get() {
            if (firstOdd <= 0.0 || seen < 2 || odd <= 0.0) return null
            if (updatedAt - createdAt < 45 * 60 * 1000L) return null
            return firstOdd / odd - 1.0
        }

    /** A szöglet-/lappiac csak akkor értékelhető ki, ha a meccs szöglet-/lapszáma is megvan. */
    val isSettled: Boolean
        get() = finalHome != null && finalAway != null && hasCounts

    val won: Boolean?
        get() {
            val h = finalHome ?: return null
            val a = finalAway ?: return null
            return if (isCount) SlipStore.evaluateWithStats(market, outcome, h, a, statRecord())
            else SlipStore.evaluate(market, outcome, h, a)
        }

    val edge: Double get() = prob * odd - 1.0

    val marketGroup: String
        get() = when {
            market.contains("1X2") -> "1X2"
            market.contains("Gólok") -> "Gólok (2,5)"
            com.example.tippscores.domain.BetMarkets.isCountMarket(market) ->
                if (com.example.tippscores.domain.BetMarkets.isCardMarket(market)) "Büntetőlapok" else "Szögletek"
            com.example.tippscores.domain.BetMarkets.isExtra(market) -> "Dupla esély / gólvonalak"
            else -> "Mindkét csapat"
        }
}

/** Egy csoport (piac / várható érték sáv / bajnokság) eredménye 1 egységes tétekkel. */
data class BacktestGroup(
    val label: String,
    val count: Int,
    val wins: Int,
    /** Nyereség 1 egységes tétekkel. */
    val profit: Double
) {
    val roiPercent: Double get() = if (count == 0) 0.0 else profit / count * 100.0
    val hitPercent: Double get() = if (count == 0) 0.0 else wins * 100.0 / count
}

data class BacktestReport(
    val settled: Int,
    val pending: Int,
    val total: BacktestGroup,
    val averageOdd: Double,
    /** A modell szerinti átlagos nyerési esély (%) – a tényleges találati aránnyal vetjük össze. */
    val expectedHitPercent: Double,
    val byMarket: List<BacktestGroup>,
    val byEdge: List<BacktestGroup>,
    val byLeague: List<BacktestGroup>,
    /** Megbízhatósági szint szerint (csak a pontszámmal naplózott tippekből). */
    val byConfidence: List<BacktestGroup> = emptyList(),
    /** Hány tippre mérhető a szorzómozgás (eredmény nélkül is). */
    val clvSamples: Int = 0,
    /** Átlagos szorzómozgás százalékban (pozitív = a piac egyetértett velünk). */
    val clvAveragePercent: Double = 0.0,
    /** A tippek hány százalékánál mozdult a szorzó a mi irányunkba. */
    val clvPositivePercent: Double = 0.0
)

/**
 * Az értékes tippek naplója a visszaméréshez: "mit hozott volna, ha minden megjelent tippre
 * 1 egységet teszünk". Csak a naplózás kezdete óta látott tippeket tartalmazza.
 */
class ValueTipLogStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun all(): List<LoggedValueTip> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return try {
            JsonMemo.get("valuelog", raw) {
                val type = object : TypeToken<List<LoggedValueTip>>() {}.type
                val list: List<LoggedValueTip>? = gson.fromJson(raw, type)
                list.orEmpty()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Új tippek mentése; a már ismert (le nem zárt) tippnél a legfrissebb szorzó marad. */
    fun log(tips: List<ValueTip>) {
        if (tips.isEmpty()) return
        val map = LinkedHashMap<String, LoggedValueTip>()
        all().forEach { map[it.key] = it }

        val now = System.currentTimeMillis()
        tips.forEach { tip ->
            val key = "${tip.matchId}|${tip.market}|${tip.outcome}"
            val old = map[key]
            if (old != null && old.isSettled) return@forEach
            map[key] = LoggedValueTip(
                key = key,
                matchId = tip.matchId,
                league = tip.leagueName,
                homeTeam = tip.homeTeam,
                awayTeam = tip.awayTeam,
                market = tip.market,
                outcome = tip.outcome,
                odd = tip.odd,
                prob = tip.blendedProb,
                createdAt = old?.createdAt ?: now,
                conf = tip.confidence,
                firstOdd = old?.firstOdd?.takeIf { it > 0.0 } ?: old?.odd ?: tip.odd,
                seen = (old?.seen ?: 0) + 1,
                updatedAt = now,
                bookmaker = tip.bookmaker ?: old?.bookmaker,
                leagueId = tip.leagueId ?: old?.leagueId,
                rawProb = tip.rawModelProb,
                marketProb = tip.marketProb,
                finalHome = old?.finalHome,
                finalAway = old?.finalAway,
                homeCorners = old?.homeCorners,
                awayCorners = old?.awayCorners,
                homeCards = old?.homeCards,
                awayCards = old?.awayCards
            )
        }

        var list = map.values.toList()
        if (list.size > MAX_ENTRIES) {
            // A legrégebbi lezártakat dobjuk el először
            val drop = list.size - MAX_ENTRIES
            val staleCount = list.filter { it.isCount && !it.isSettled && now - it.createdAt > 7 * 86_400_000L }
            val oldSettled = (staleCount + list.filter { it.isSettled }).sortedBy { it.createdAt }.take(drop).map { it.key }.toSet()
            list = list.filter { it.key !in oldSettled }
        }
        write(list)
    }

    fun settleFrom(matches: List<Match>): Boolean {
        // A kalibrációs napló lezárása ugyanitt történik (ugyanazok a hívási helyek).
        try {
            CalibrationLogStore(appContext).settleFrom(matches)
        } catch (_: Exception) {
        }

        val current = all()
        if (current.none { !it.isSettled }) return false

        var changed = false
        val updated = current.map { entry ->
            if (entry.isSettled || entry.finalHome != null) return@map entry
            val m = matches.firstOrNull { it.id == entry.matchId } ?: return@map entry
            val h = m.homeScore
            val a = m.awayScore
            if (!TipStore.isFinishedStatus(m.status) || h == null || a == null) return@map entry
            changed = true
            entry.copy(finalHome = h, finalAway = a, leagueId = entry.leagueId ?: m.leagueId)
        }
        if (changed) write(updated)
        return changed
    }

    /** Lezárult meccsű, de szöglet-/lapszám nélküli tippek (legfeljebb [maxAgeMs] korúak). */
    fun pendingCounts(maxAgeMs: Long = 3 * 86_400_000L): List<LoggedValueTip> {
        val now = System.currentTimeMillis()
        return all().filter { it.isCount && it.finalHome != null && !it.hasCounts && now - it.createdAt <= maxAgeMs }
    }

    /** Beírja egy meccs tényleges szöglet-/lapszámát a hozzá tartozó tippekbe. Igaz, ha változott valami. */
    fun applyCounts(matchId: String, rec: com.example.tippscores.domain.MatchStatRecord): Boolean {
        var changed = false
        val updated = all().map { e ->
            if (e.matchId != matchId || !e.isCount || e.hasCounts) return@map e
            val isCard = com.example.tippscores.domain.BetMarkets.isCardMarket(e.market)
            val ok = if (isCard) rec.homeCards != null && rec.awayCards != null
            else rec.homeCorners != null && rec.awayCorners != null
            if (!ok) return@map e
            changed = true
            if (isCard) e.copy(homeCards = rec.homeCards, awayCards = rec.awayCards)
            else e.copy(homeCorners = rec.homeCorners, awayCorners = rec.awayCorners)
        }
        if (changed) write(updated)
        return changed
    }

    fun report(): BacktestReport {
        val entries = all()
        val settled = entries.filter { it.isSettled && it.won != null }

        fun group(label: String, items: List<LoggedValueTip>): BacktestGroup {
            val wins = items.count { it.won == true }
            val profit = items.sumOf { if (it.won == true) it.odd - 1.0 else -1.0 }
            return BacktestGroup(label, items.size, wins, profit)
        }

        val byMarket = settled.groupBy { it.marketGroup }
            .map { (k, v) -> group(k, v) }
            .sortedByDescending { it.count }

        val bands = listOf(
            "4–6% érték" to { e: Double -> e < 0.06 },
            "6–10% érték" to { e: Double -> e >= 0.06 && e < 0.10 },
            "10%+ érték" to { e: Double -> e >= 0.10 }
        )
        val byEdge = bands.map { (label, test) -> group(label, settled.filter { test(it.edge) }) }
            .filter { it.count > 0 }

        val scored = settled.filter { it.conf > 0 }
        val byConfidence = listOf(
            "Erős (${ValueTip.STRONG_MIN}+)" to { c: Int -> c >= ValueTip.STRONG_MIN },
            "Közepes (${ValueTip.MEDIUM_MIN}–${ValueTip.STRONG_MIN - 1})" to
                { c: Int -> c >= ValueTip.MEDIUM_MIN && c < ValueTip.STRONG_MIN }
        ).map { (label, test) -> group(label, scored.filter { test(it.conf) }) }
            .filter { it.count > 0 }

        val clvValues = entries.mapNotNull { it.clv }

        val byLeague = settled.groupBy { it.league }
            .map { (k, v) -> group(k, v) }
            .filter { it.count >= 3 }
            .sortedByDescending { it.count }
            .take(5)

        return BacktestReport(
            settled = settled.size,
            pending = entries.count { !it.isSettled },
            total = group("Összes", settled),
            averageOdd = if (settled.isEmpty()) 0.0 else settled.sumOf { it.odd } / settled.size,
            expectedHitPercent = if (settled.isEmpty()) 0.0 else settled.sumOf { it.prob } / settled.size * 100.0,
            byMarket = byMarket,
            byEdge = byEdge,
            byLeague = byLeague,
            byConfidence = byConfidence,
            clvSamples = clvValues.size,
            clvAveragePercent = if (clvValues.isEmpty()) 0.0 else clvValues.average() * 100.0,
            clvPositivePercent = if (clvValues.isEmpty()) 0.0 else clvValues.count { it > 0.0 } * 100.0 / clvValues.size
        )
    }

    private fun write(list: List<LoggedValueTip>) {
        prefs.edit().putString(KEY, gson.toJson(list)).apply()
    }

    companion object {
        const val PREFS = "tippscores_value_log"
        private const val KEY = "entries"
        private const val MAX_ENTRIES = 800

        fun format(value: Double, decimals: Int = 1): String =
            String.format(Locale.US, "%.${decimals}f", value)
    }
}
