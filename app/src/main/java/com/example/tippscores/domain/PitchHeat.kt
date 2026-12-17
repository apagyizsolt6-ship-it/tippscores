package com.example.tippscores.domain

import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import kotlin.math.abs
import kotlin.math.ceil

/** Az élő pályák "okos" része: forróság, sorrend és a várható végső szám (tiszta logika, Android nélkül tesztelhető). */
object PitchHeat {

    /** Ennyi utolsó játékidőből számol a forróság. */
    private const val WINDOW_S = 600

    /** Ennél rövidebb megfigyelésnél még nem írunk ki "utolsó N perc" mondatot. */
    private const val MIN_WINDOW_MIN = 3

    /** Az összesített támadó számok a meccs [second]. másodpercében. */
    data class Sample(val second: Int, val dangerHome: Int, val dangerAway: Int, val shots: Int)

    /**
     * [level]: 1–5, 0 = áll a játék. [rate]: percenkénti támadóérték (a sorrendhez).
     * [minutes]: hány percet láttunk az utolsó tízből; [home] / [away]: veszélyes támadások ezalatt.
     */
    data class Heat(val level: Int, val rate: Float, val minutes: Int, val home: Int, val away: Int)

    /** A legutóbb követett meccsek mintái; a képernyő bezárása után is megmaradnak. */
    private val logs = LinkedHashMap<String, List<Sample>>()

    /** Elteszi a képkocka számait, és megadja a forróságot; null, ha a meccshez nincs ilyen adat. Csak a fő szálról hívható. */
    fun track(key: String, frame: PitchFrame): Heat? {
        val next = sample(frame, logs[key]?.lastOrNull()) ?: return null
        val list = add(logs[key].orEmpty(), next)
        logs.remove(key)
        logs[key] = list
        while (logs.size > 24) logs.remove(logs.keys.first())
        return heat(list, paused(frame))
    }

    fun paused(frame: PitchFrame): Boolean = frame.finished || LivePitch.isSummary(frame)

    fun sample(frame: PitchFrame, last: Sample?): Sample? {
        val danger = frame.stats.firstOrNull { it.label == "Veszélyes" } ?: return null
        val shots = frame.stats.firstOrNull { it.label == "Lövés" }
        val minute = frame.minute ?: return null
        val clock = frame.clockSeconds ?: (minute * 60)
        // Az első félidő ráadása és a második félidő eleje átfed: az idő nem mehet vissza
        val t = minOf(clock, minute * 60 + 59)
        return Sample(maxOf(t, last?.second ?: 0), danger.home, danger.away, shots?.let { it.home + it.away } ?: 0)
    }

    fun add(list: List<Sample>, s: Sample): List<Sample> {
        val last = list.lastOrNull()
        val base = if (last != null && last.second == s.second) list.dropLast(1) else list
        return (base + s).filter { it.second >= s.second - WINDOW_S - 120 }
    }

    fun heat(list: List<Sample>, paused: Boolean): Heat? {
        val now = list.lastOrNull() ?: return null
        val ref = list.first { it.second >= now.second - WINDOW_S - 60 }
        val span = (now.second - ref.second) / 60f
        val h = maxOf(0, now.dangerHome - ref.dangerHome)
        val a = maxOf(0, now.dangerAway - ref.dangerAway)
        val seen = h + a + 1.5f * maxOf(0, now.shots - ref.shots)
        val average = (now.dangerHome + now.dangerAway + 1.5f * now.shots) / maxOf(5f, now.second / 60f)
        // Amíg nincs meg a 10 perc, a hiányzó részt a meccs átlaga pótolja
        val missing = maxOf(0f, WINDOW_S / 60f - span)
        val rate = (seen + average * missing) / (span + missing)
        val level = when {
            paused -> 0
            rate < 0.7f -> 1
            rate < 1.15f -> 2
            rate < 1.65f -> 3
            rate < 2.3f -> 4
            else -> 5
        }
        return Heat(level, rate, Math.round(span), h, a)
    }

    /** Egy mondat arról, ki támad mostanában. */
    fun insight(heat: Heat?, frame: PitchFrame, home: String, away: String): String? {
        val total = frame.stats.firstOrNull { it.label == "Veszélyes" } ?: return null
        val recent = heat != null && heat.level > 0 && heat.minutes >= MIN_WINDOW_MIN
        // Ennyi ideig nulla inkább elakadt adat, mint eseménytelen meccs
        if (recent && heat!!.minutes >= 8 && heat.home + heat.away == 0) {
            return "Az utolsó ${heat.minutes} percben nem érkezett új támadási adat."
        }
        return if (recent) "Utolsó ${heat!!.minutes} perc: $home ${heat.home}, $away ${heat.away} veszélyes támadás."
        else "A meccsen eddig: $home ${total.home}, $away ${total.away} veszélyes támadás."
    }

    /**
     * A sorrend: elöl a legforróbb, hátul a szünetelő és az adat nélküli meccsek. Az első csak akkor cserélődik, ha a
     * kihívó legalább 20%-kal forróbb; a többi azonos fokozaton belül a helyén marad, hogy a lista ne ugráljon.
     */
    fun order(shown: List<String>, heats: Map<String, Heat>): List<String> {
        val (hot, rest) = shown.partition { (heats[it]?.level ?: 0) > 0 }
        val first = shown.firstOrNull()
        val top = hot.maxByOrNull { heats.getValue(it).rate * (if (it == first) 1.2f else 1f) }
        val others = hot.filter { it != top }.sortedByDescending { heats.getValue(it).level }
        val (paused, unknown) = rest.partition { it in heats }
        return listOfNotNull(top) + others + paused + unknown
    }

    // ------------------------------------------------------------------
    // Várható végső szám
    // ------------------------------------------------------------------

    /** Ettől az eséllyel „jó úton” áll egy tipp. */
    const val GOOD = 0.6

    /** [low]–[high]: a végső szám valószínű sávja; [chance]: a tipp becsült esélye (null, ha nincs tipp). */
    data class Forecast(val low: Int, val high: Int, val chance: Double?) {
        val range: String get() = if (low == high) "$low" else "$low–$high"

        val verdict: String? get() = when {
            chance == null -> null
            chance >= GOOD -> "jó úton"
            chance >= 0.35 -> "szoros"
            else -> "nehéz"
        }
    }

    /** Várható darabszám egy teljes meccsre: az általános átlag és az eddigi tempó keveréke. */
    fun fullMean(value: Int, count: LivePitch.Count, minute: Int): Double {
        val min = minute.coerceIn(0, 90)
        val w = if (count.usesPace) minOf(min, 60) / 90.0 else 0.0
        val pace = if (min >= 10) value * 90.0 / min else count.prior
        return (1 - w) * count.prior + w * pace
    }

    /**
     * A végső szám becslése: az általános átlag ([Count.prior]) és az eddigi tempó keveréke a hátralévő időre
     * (ugyanaz a modell, mint a szelvény élő esélyénél). Gólnál a tempó nem számít. Null hosszabbításban és a végén.
     */
    fun forecast(value: Int, count: LivePitch.Count, minute: Int?, over: Int? = null, atMost: Int? = null): Forecast? {
        if (minute == null || minute < 1 || minute > 95) return null
        val min = minute.coerceAtMost(90)
        val mean = (fullMean(value, count, min) * maxOf(90 - min, 2) / 90.0).coerceAtLeast(0.05)
        fun more(n: Int) = if (n <= 0) 1.0 else CountModel.over(mean, n - 0.5, count.dispersion)
        // A legvalószínűbb sáv: alul és felül kb. 20-20% marad ki
        var low = 0
        while (low < 40 && 1 - more(low + 1) < 0.2) low++
        var high = low
        while (high < 40 && more(high + 1) > 0.2) high++
        val chance = when {
            over != null -> more(over - value)
            atMost != null -> if (value > atMost) 0.0 else 1 - more(atMost - value + 1)
            else -> null
        }
        return Forecast(value + low, value + high, chance)
    }

    fun forecast(track: LivePitch.Track, minute: Int?): Forecast? {
        val value = track.value ?: return null
        val target = track.target ?: return null
        val count = track.count ?: return null
        if (track.state != LivePitch.TrackState.OPEN) return null
        return if (track.under) forecast(value, count, minute, atMost = target) else forecast(value, count, minute, over = target)
    }

    /** A sáv hossza: a várható vég és a vonal is kényelmesen elférjen. */
    fun scale(high: Int, line: Float?): Float = ceil(maxOf(high.toFloat(), line ?: 0f) * 1.15f) + 1f

    // ------------------------------------------------------------------
    // Lelátó
    // ------------------------------------------------------------------

    /** Egy oszlop a lelátón (3 perc): [rows] megtelt sor, pozitív = hazai, negatív = vendég nyomás. */
    data class StandColumn(val rows: Int, val average: Boolean)

    /** A nyomásgrafikon oszlopai székekre váltva; a legkisebb fölény is legalább egy sor. */
    fun stand(bars: List<LivePitch.Bar>, rows: Int): List<StandColumn> = bars.map { b ->
        val n = if (abs(b.value) < 0.03f) 0 else ceil(abs(b.value) * rows).toInt().coerceIn(1, rows)
        StandColumn(if (b.value < 0f) -n else n, b.average)
    }

    // ------------------------------------------------------------------
    // Térhatású pálya
    // ------------------------------------------------------------------

    private const val DEPTH = 0.42f
    private const val FAR = 1f / (1f + DEPTH)

    /** A pálya pontja (0–1) a vásznon (szintén 0–1), és a méretarány: a túlsó oldal kisebb. */
    fun project(x: Float, y: Float): Triple<Float, Float, Float> {
        val s = 1f / (1f + DEPTH * (1f - y))
        return Triple(0.5f + (x - 0.5f) * 0.95f * s, 0.14f + 0.8f * (s - FAR) / (1f - FAR), s)
    }

    /** Mennyire világít a megtámadott tizenhatos. */
    fun danger(frame: PitchFrame): Float = if (!LivePitch.paints(frame)) 0f else when (frame.phase) {
        PitchPhase.ATTACK -> 0.25f
        PitchPhase.DANGER, PitchPhase.CORNER, PitchPhase.FREE_KICK -> 0.6f
        PitchPhase.SHOT, PitchPhase.PENALTY -> 0.75f
        PitchPhase.GOAL -> 0.95f
        else -> 0f
    }

    /** "Johor DT: bedobás"; csapat nélkül csak a helyzet. */
    fun caption(frame: PitchFrame, home: String, away: String): String {
        val t = frame.title
        val team = when (frame.homeSide) { true -> home; false -> away; null -> null }
        // A csupa nagybetűs rövidítés (VAR) marad
        val small = if (t.length > 1 && t[1].isUpperCase()) t else t.replaceFirstChar { it.lowercase() }
        return if (team == null) t else "$team: $small"
    }
}
