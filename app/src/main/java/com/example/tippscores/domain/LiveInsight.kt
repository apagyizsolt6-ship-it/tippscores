package com.example.tippscores.domain

import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Az élő kép melletti elemzés: esélyek, a következő percek, kommentár (tiszta logika, Android nélkül tesztelhető). */
object LiveInsight {

    data class Chances(val home: Float, val draw: Float, val away: Float)

    /** [home], [away]: ha csapatokra is bontható. */
    data class Next(val label: String, val chance: Float, val home: Float? = null, val away: Float? = null)

    /**
     * Várható gólok egy teljes meccsre, csapatonként, csak a meccs képéből: általános átlag, amelyet a veszélyes
     * támadások aránya és a kiállítások módosítanak.
     */
    private fun playRates(frame: PitchFrame): Pair<Double, Double> {
        val minute = frame.minute ?: 0
        val prior = 1.5 / 2.7
        val w = if (frame.homeShare != null) min(minute, 60) / 60.0 * 0.5 else 0.0
        val share = ((1 - w) * prior + w * (frame.homeShare ?: 0.5f)).coerceIn(0.15, 0.85)
        val redHome = frame.record?.homeRed ?: 0
        val redAway = frame.record?.awayRed ?: 0
        fun red(own: Int, other: Int) = Math.pow(0.7, min(own, 3).toDouble()) * Math.pow(1.2, min(other, 3).toDouble())
        return 2.7 * share * red(redHome, redAway) to 2.7 * (1 - share) * red(redAway, redHome)
    }

    private fun odds(frame: PitchFrame, home: Double, away: Double): List<Float> {
        val (x, y, z) = LiveModel.outcomeProbabilities(frame.homeGoals, frame.awayGoals, home, away)
        return listOf(x.toFloat(), y.toFloat(), z.toFloat())
    }

    /**
     * A hátralévő időre várható gólok. Ha van élő szorzó, abból visszaszámoljuk, mekkora erőkülönbséget lát a piac
     * (a csapatok erejét az app önmagában nem ismeri), és ez 70%-kal számít.
     */
    fun remaining(frame: PitchFrame): Pair<Double, Double> {
        val minute = (frame.minute ?: 0).coerceIn(0, 95)
        val (h, a) = playRates(frame)
        val ownHome = LiveModel.remainingLambda(h, minute)
        val ownAway = LiveModel.remainingLambda(a, minute)
        val market = frame.market?.takeIf { it.size == 3 } ?: return ownHome to ownAway
        var bestHome = ownHome
        var bestAway = ownAway
        var best = Double.MAX_VALUE
        // Egyre finomabb rács a piac esélyeihez legközelebbi gólátlagok körül
        var span = 1.6
        repeat(5) {
            val midHome = bestHome
            val midAway = bestAway
            for (i in -4..4) for (k in -4..4) {
                val x = (midHome + span * i / 4).coerceIn(0.005, 5.0)
                val y = (midAway + span * k / 4).coerceIn(0.005, 5.0)
                val p = odds(frame, x, y)
                var miss = 0.0
                for (s in 0..2) miss += (p[s] - market[s]).toDouble() * (p[s] - market[s])
                // Azonos illeszkedésnél a meccs képéhez közelebbi megoldás nyer
                miss += 0.0004 * ((x - ownHome) * (x - ownHome) + (y - ownAway) * (y - ownAway))
                if (miss < best) { best = miss; bestHome = x; bestAway = y }
            }
            span /= 3
        }
        return 0.7 * bestHome + 0.3 * ownHome to 0.7 * bestAway + 0.3 * ownAway
    }

    private fun playable(frame: PitchFrame): Int? = frame.minute?.takeIf { !frame.finished && it in 0..95 }

    /** Ki nyer a rendes játékidőben; null a végén és hosszabbításban. */
    fun chances(frame: PitchFrame): Chances? {
        playable(frame) ?: return null
        val (h, a) = remaining(frame)
        val p = odds(frame, h, a)
        return Chances(p[0], p[1], p[2])
    }

    /** Mekkora az esélye, hogy a következő [window] percben gól, szöglet vagy lap jön. */
    fun next(frame: PitchFrame, record: MatchStatRecord?, window: Int = 10): List<Next> {
        val minute = playable(frame) ?: return emptyList()
        val left = min(window, max(93 - minute, 1))
        val (h, a) = remaining(frame)
        val part = left / max(90.0 - minute, left.toDouble())
        val goal = (1 - exp(-(h + a) * part)).toFloat()
        // A következő gól esélye a két csapat között megosztva, így az összeg pontosan az egész
        val home = if (h + a > 0) (goal * h / (h + a)).toFloat() else 0f
        val out = arrayListOf(Next("gól", goal, home, goal - home))
        fun count(label: String, kind: String, value: Int?) {
            val c = LivePitch.countOf(kind, 'T') ?: return
            if (value == null) return
            out += Next(label, CountModel.over(PitchHeat.fullMean(value, c, minute) * left / 90, 0.5, c.dispersion).toFloat())
        }
        count("szöglet", BetMarkets.CORNER, record?.corners)
        count("lap", BetMarkets.CARD, record?.cards)
        return out
    }

    /** Milyen ütem kell a tipphez, és milyen volt eddig. */
    fun pace(track: LivePitch.Track, minute: Int?): String? {
        val value = track.value ?: return null
        val target = track.target ?: return null
        if (minute == null || minute !in 1..89 || track.state != LivePitch.TrackState.OPEN) return null
        val left = 90 - minute
        val so = if (value == 0) "eddig egy sem jött" else "eddig ${max(1, Math.round(minute / value.toFloat()))} percenként jött egy"
        val need = target - value
        return when {
            !track.under -> "Elég, ha ${max(1, left / need)} percenként jön egy, $so."
            need <= 0 -> "Még $left perc van hátra, $so."
            else -> "Még $need belefér $left perc alatt, $so."
        }
    }

    /** Egy mondat a mostani helyzethez, kizárólag valódi számokból. */
    fun comment(frame: PitchFrame, heat: PitchHeat.Heat?, home: String, away: String): String? {
        val side = frame.homeSide
        fun stat(label: String) = frame.stats.firstOrNull { it.label == label }
            ?.let { if (side == true) it.home else it.away }
        val score = "${frame.homeGoals} : ${frame.awayGoals}"
        if (LivePitch.isSummary(frame)) {
            val share = frame.homeShare ?: return "Az állás $score."
            val p = Math.round(share * 100)
            return "Veszélyes támadások: $home $p%, $away ${100 - p}%."
        }
        if (side == null) return null
        return when (frame.phase) {
            PitchPhase.GOAL -> "Az állás $score."
            PitchPhase.SHOT, PitchPhase.PENALTY -> {
                val shots = stat("Lövés") ?: return null
                val on = frame.pressure.firstOrNull { it.label == "Kaput eltaláló lövések" }
                    ?.let { if (side) it.home else it.away }?.toIntOrNull()
                "Eddig $shots lövésük volt" + (if (on != null && on <= shots) ", ebből $on ment kapura." else ".")
            }
            PitchPhase.CORNER -> stat("Szöglet")?.let { "Eddig $it szögletük volt a meccsen." }
            PitchPhase.CARD -> frame.stats.firstOrNull { it.label == "Lappont" }?.let { "Lappontok: ${it.home} – ${it.away}." }
            PitchPhase.DANGER, PitchPhase.ATTACK, PitchPhase.FREE_KICK -> {
                val recent = heat?.let { if (side) it.home else it.away }
                if (heat != null && heat.minutes >= 4 && recent != null && recent > 1) {
                    "Az utolsó ${heat.minutes} percben $recent veszélyes támadásuk volt."
                } else stat("Veszélyes")?.let { "Eddig $it veszélyes támadásuk volt." }
            }
            else -> {
                val lead = (frame.homeGoals - frame.awayGoals) * if (side) 1 else -1
                when {
                    lead == 0 -> "Egy góllal átvehetnék a vezetést."
                    lead == -1 -> "Egy góllal egyenlíthetnének."
                    lead < -1 -> "${-lead} gólos hátrányban vannak."
                    else -> "$lead góllal vezetnek."
                }
            }
        }
    }

    fun percent(p: Float): Int = Math.round(p * 100f).coerceIn(0, 100)

    /** Három esély egészre kerekítve úgy, hogy az összeg 100 legyen. */
    fun percents(c: Chances): List<Int> {
        val raw = listOf(c.home, c.draw, c.away)
        val out = raw.map { percent(it) }.toMutableList()
        val most = raw.indices.maxByOrNull { raw[it] } ?: 0
        out[most] += 100 - out.sum()
        return out
    }
}

/** Hol járt a labda: a StatPal valódi labdahelyei rácsba számolva (x: hazai kaputól, y: a távoli oldaltól). */
class BallMap private constructor(private val cells: IntArray, val count: Int, private val lastTs: Long) {

    constructor() : this(IntArray(COLS * ROWS), 0, -1L)

    fun add(frame: PitchFrame): BallMap {
        val x = frame.ballX
        val y = frame.ballY
        if (x == null || y == null || frame.updatedTs == lastTs || PitchHeat.paused(frame)) return this
        val next = cells.copyOf()
        next[index(min(COLS - 1, (x * COLS).toInt()), min(ROWS - 1, (y * ROWS).toInt()))]++
        return BallMap(next, count + 1, frame.updatedTs)
    }

    /** Elsimított sűrűség 0–1 között: egy labdahely a szomszédos mezőket is színezi. */
    fun heat(): FloatArray {
        val out = FloatArray(COLS * ROWS)
        for (c in 0 until COLS) for (r in 0 until ROWS) {
            val n = cells[index(c, r)]
            if (n > 0) for (dc in -3..3) for (dr in -3..3) {
                val cc = c + dc
                val rr = r + dr
                if (cc in 0 until COLS && rr in 0 until ROWS) out[index(cc, rr)] += n * exp(-(dc * dc + dr * dr) / 3.2f)
            }
        }
        val top = out.maxOrNull() ?: 0f
        if (top > 0f) for (i in out.indices) out[i] /= top
        return out
    }

    /** A labda az idő mekkora részében járt a pálya egyes harmadaiban: hazai kapu előtt, középen, vendég kapu előtt. */
    fun thirds(): List<Float> {
        val sum = IntArray(3)
        for (c in 0 until COLS) for (r in 0 until ROWS) sum[c * 3 / COLS] += cells[index(c, r)]
        return sum.map { if (count == 0) 0f else it / count.toFloat() }
    }

    /** A támadó harmadban: bal szél, közép, jobb szél aránya az adott csapat szemszögéből. */
    private fun wings(home: Boolean): List<Float>? {
        val sum = IntArray(3)
        for (c in 0 until COLS) if (c * 3 / COLS == (if (home) 2 else 0)) for (r in 0 until ROWS) {
            // Jobbra támadva a távoli oldal a bal szél
            val lane = r * 3 / ROWS
            sum[if (home) lane else 2 - lane] += cells[index(c, r)]
        }
        val all = sum.sum()
        return if (all < 6) null else sum.map { it / all.toFloat() }
    }

    fun headline(home: String, away: String): String {
        if (count < ENOUGH) return "Még gyűlik az adat"
        val t = thirds()
        return when {
            t[2] - t[0] > 0.12f -> "$home nyom, a labda többet jár az ellenfél kapuja előtt"
            t[0] - t[2] > 0.12f -> "$away nyom, a labda többet jár az ellenfél kapuja előtt"
            t[1] > 0.5f -> "Középpályás csata, egyik csapat sem tud tartósan nyomni"
            else -> "Oda-vissza játék, mindkét kapu előtt sokat jár a labda"
        }
    }

    fun detail(home: String, away: String): String {
        if (count < ENOUGH) {
            return "Eddig $count labdahely érkezett. A hőtérkép a megnyitástól gyűlik, és pár perc múlva lesz beszédes."
        }
        val t = thirds().map { LiveInsight.percent(it) }
        val strong = t[2] >= t[0]
        val w = wings(strong)
        val where = when {
            w == null -> ""
            w[0] >= 0.5f -> " ${if (strong) home else away} főleg a bal szélen támad."
            w[2] >= 0.5f -> " ${if (strong) home else away} főleg a jobb szélen támad."
            w[1] >= 0.5f -> " ${if (strong) home else away} főleg középen támad."
            else -> ""
        }
        return "Az idő ${t[2]}%-ában $away, ${t[0]}%-ában $home kapuja előtt járt a labda.$where"
    }

    companion object {
        const val COLS = 21
        const val ROWS = 13
        const val ENOUGH = 12
        fun index(c: Int, r: Int) = r * COLS + c

        private val logs = LinkedHashMap<String, BallMap>()

        /** Elteszi a képkocka labdahelyét; a képernyő bezárása után is megmarad, amíg az app fut. Csak a fő szálról. */
        fun track(key: String, frame: PitchFrame): BallMap {
            val next = (logs.remove(key) ?: BallMap()).add(frame)
            logs[key] = next
            while (logs.size > 24) logs.remove(logs.keys.first())
            return next
        }
    }
}

/**
 * Önellenőrzés: hányszor jött be, amikor egy szelvényen lévő tippre „jó úton” állt. Minden tipp egyszer számít, az
 * első ilyen jelzésnél; az eredményt a szelvény elszámolása adja, így a vesztesek sem maradhatnak ki.
 */
object SignalCheck {
    const val PENDING = -1

    private fun key(slip: Slip, leg: SlipLeg) = listOf(slip.id, leg.matchId, leg.market, leg.outcome).joinToString("|")

    /** Az új „jó úton” jelzések kulcsai ezen a meccsen. */
    fun signals(slips: List<Slip>, matchId: String, h: Int, a: Int, rec: MatchStatRecord?, minute: Int?): List<String> =
        slips.filter { it.status == SlipStatus.OPEN }.flatMap { slip ->
            slip.legs.filter { it.matchId == matchId && !it.voided && it.won == null }.filter { leg ->
                val tracks = LivePitch.tracks(listOf(slip.copy(legs = listOf(leg))), matchId, h, a, rec)
                // Az összetett tippet a szelvény egyben számolja el, ezért csak az egyrészes mérhető
                tracks.size == 1 && (PitchHeat.forecast(tracks[0], minute)?.chance ?: 0.0) >= PitchHeat.GOOD
            }.map { key(slip, it) }
        }

    /** A függő jelzések eredménye a szelvényekből; az érvénytelen tippek kimaradnak. */
    fun settle(log: Map<String, Int>, slips: List<Slip>): Map<String, Int> {
        if (log.values.none { it == PENDING }) return log
        val legs = HashMap<String, SlipLeg>()
        slips.forEach { s -> s.legs.forEach { legs[key(s, it)] = it } }
        val out = LinkedHashMap<String, Int>()
        log.forEach { (k, v) ->
            val leg = legs[k]
            when {
                v != PENDING -> out[k] = v
                // Törölt szelvény vagy érvénytelen meccs: nem mérhető
                leg == null || leg.voided -> Unit
                leg.won != null -> out[k] = if (leg.won == true) 1 else 0
                else -> out[k] = v
            }
        }
        return out
    }

    /** (bejött, összes lezárt) */
    fun score(log: Map<String, Int>): Pair<Int, Int> = log.values.count { it == 1 } to log.values.count { it != PENDING }

    fun text(log: Map<String, Int>): String {
        val (won, all) = score(log)
        return when {
            all == 0 -> "Önellenőrzés: a szelvényeid „jó úton” jelzéseit mostantól számolom, és itt látod majd, hány jött be."
            all < 10 -> "Önellenőrzés: eddig $all „jó úton” jelzésből $won jött be. Ennyiből még nem lehet messzemenő következtetést levonni."
            else -> "Önellenőrzés: eddig $all „jó úton” jelzésből $won jött be (${won * 100 / all}%)."
        }
    }
}
