package com.example.tippscores.data.repository

import android.content.Context
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.CalibrationLogStore
import com.example.tippscores.data.local.ManualOddsStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.BuilderPricer
import com.example.tippscores.domain.CountEngine
import com.example.tippscores.domain.DailyPicks
import com.example.tippscores.domain.MarketSignal
import com.example.tippscores.domain.ModelLab
import com.example.tippscores.domain.MoreMarkets
import com.example.tippscores.domain.PlayerEdge
import com.example.tippscores.domain.TeamStatPriors
import com.example.tippscores.domain.ValueTip
import java.util.Locale

/**
 * A tippmotor összerakója: a mai meccsekből jelölteket gyűjt (érték-tippek, darabszám-motor, fogadáskészítő-árazó),
 * a Modell-labor és a saját hozamod alapján rangsorol, tétet és kombót ad.
 */
object TipEngine {

    /** A beírt szorzók kulcsa a [ManualOddsStore]-ban (a meccs azonosítója mellett). */
    fun oddKey(market: String, outcome: String) = "motor|$market|$outcome"

    class Result(
        val day: DailyPicks.Day,
        val groups: List<ModelLab.Score>,
        val leagues: List<ModelLab.Score>,
        val calibration: List<ModelLab.Bucket>,
        val edge: List<PlayerEdge.Line>,
        val bands: List<PlayerEdge.Line>,
        val bankroll: Double,
        val matches: Map<String, Match>,
        /** Igaz, ha az érték-tippek keresése még nem futott (akkor csak darabszám és fogadáskészítő van). */
        val noScan: Boolean
    ) {
        val combo: DailyPicks.Combo? get() = DailyPicks.combo(day.picks)
        val top: DailyPicks.Combo? get() = DailyPicks.top(day.picks)
    }

    /** A lezárt jóslatok a laborhoz: a motor és a piac esélye a végeredmény, gólszám és mindkét csapat lő piacon. */
    fun labRows(context: Context): List<ModelLab.Row> {
        val out = ArrayList<ModelLab.Row>()
        val calib = try { CalibrationLogStore(context).all() } catch (_: Exception) { emptyList() }
        for (e in calib) {
            val h = e.finalHome ?: continue
            val a = e.finalAway ?: continue
            val league = e.league.ifBlank { "Egyéb" }
            if (e.pH >= 0 && e.qH >= 0) {
                out += ModelLab.Row("Végeredmény", league, e.pH, e.qH, h > a)
                if (e.pD >= 0 && e.qD >= 0) out += ModelLab.Row("Végeredmény", league, e.pD, e.qD, h == a)
                if (e.pA >= 0 && e.qA >= 0) out += ModelLab.Row("Végeredmény", league, e.pA, e.qA, h < a)
            }
            if (e.pOver >= 0 && e.qOver >= 0) out += ModelLab.Row("Gólszám", league, e.pOver, e.qOver, h + a > 2)
            if (e.pBtts >= 0 && e.qBtts >= 0) out += ModelLab.Row("Mindkét csapat lő", league, e.pBtts, e.qBtts, h > 0 && a > 0)
        }
        // A darabszámos és fogadáskészítős tippek a lezárt szelvényeidből, ahol a motor esélye is megvan
        val slips = try { SlipStore(context).slips() } catch (_: Exception) { emptyList() }
        for (s in slips) for (l in s.legs) {
            val won = l.won ?: continue
            if (l.voided || l.manual || l.marketProb <= 0.0 || l.modelProb <= 0.0) continue
            val g = PlayerEdge.group(l.market, l.outcome)
            if (g in setOf("Szöglet", "Lap", "Szabálytalanság", "Les", "Fogadáskészítő")) out += ModelLab.Row(g, l.leagueName.ifBlank { "Egyéb" }, l.modelProb, l.marketProb, won)
        }
        return out
    }

    /** A saját lezárt tippjeid, egyes tippként (a „Hol vagy erős” profilhoz). */
    fun edgeLegs(context: Context): List<PlayerEdge.Leg> = try {
        SlipStore(context).slips().flatMap { s -> s.legs.mapNotNull { l -> l.won?.takeIf { !l.voided && l.odd > 1.0 }?.let { PlayerEdge.Leg(PlayerEdge.group(l.market, l.outcome), l.odd, it) } } }
    } catch (_: Exception) {
        emptyList()
    }

    fun run(context: Context, all: List<Match>, tips: List<ValueTip>?): Result {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val matches = all.filter { !it.isLive && it.homeScore == null && !TipStore.isFinishedStatus(it.status) && it.status != "Elhalasztva" && it.status != "Törölve" }
        val rows = labRows(app)
        val groups = ModelLab.byGroup(rows)
        fun trust(g: String) = ModelLab.trust(groups, g)
        val legs = edgeLegs(app)
        val edge = PlayerEdge.byGroup(legs)
        val typed = ManualOddsStore(app)
        val cands = ArrayList<DailyPicks.Pick>()
        val byId = matches.associateBy { it.id }

        // 1. Érték-tippek (végeredmény, gólszám, mindkét csapat lő, szöglet, lap) a keresésből
        for (t in tips.orEmpty()) {
            val m = byId[t.matchId] ?: continue
            val g = PlayerEdge.group(t.market, t.outcome)
            val tr = trust(g)
            var p = t.marketProb + tr * (t.blendedProb - t.marketProb)
            val move = t.marketMove?.let { MarketSignal.move(t.odd / (1 + it), t.odd, p) }
            if (move != null) p += move.probNudge
            val pros = ArrayList<Pair<String, String>>(); val cons = ArrayList<Pair<String, String>>()
            pros += "Motor és piac esélye" to "${pct(p)} / ${pct(t.marketProb)}"
            for (r in t.reasons) {
                if (r.startsWith("✓")) pros.add(r.removePrefix("✓").trim() to "")
                else if (r.startsWith("⚠")) cons.add(r.removePrefix("⚠").trim() to "")
            }
            if (move != null && move.kind != MarketSignal.Kind.NONE) {
                val line = "Szorzómozgás" to "${odd(move.first)} → ${odd(move.now)}"
                if (move.kind == MarketSignal.Kind.FOR) pros.add(line) else cons.add(line)
            }
            labLine(groups, g, pros, cons); edgeLine(edge, g, pros, cons)
            cands += DailyPicks.Pick(m.id, m.homeTeam, m.awayTeam, m.leagueName, kick(m), t.market, t.outcome, label(t.market, t.outcome, m),
                p.coerceIn(0.01, 0.99), t.odd, DailyPicks.Source.VALUE, g, if (t.enriched) 30 else 15, pros, cons, t.marketProb,
                "A motor szerint ${pct(p)} az esély, a szorzó ${pct(1 / t.odd)}-ot sugall.")
        }

        // 2. Darabszám-motor: szabálytalanság, les, szöglet, lap a bajnoki statisztikából
        try { TeamStatsStore.ensureLoaded(app) } catch (_: Exception) { }
        for (m in matches) {
            val idx = TeamStatPriors.get(m.leagueId) ?: continue
            val own = typed.of(m.id)
            for (kind in listOf(MoreMarkets.Kind.FOUL, MoreMarkets.Kind.OFFSIDE, MoreMarkets.Kind.CORNER, MoreMarkets.Kind.CARD)) {
                val e = idx.expect(kind, m.homeTeam, m.awayTeam, m.homeTeamId, m.awayTeamId) ?: continue
                if (e.sample < 4) continue
                val disp = CountEngine.dispersion(kind, CountEngine.totals(kind, idx.league.records))
                val lines = CountEngine.lines(e.total).map { CountEngine.line(kind, e, it, true, disp) }
                // A legmagasabb vonal, ahol még legalább 58% az esély
                val l = lines.filter { it.prob >= 0.58 }.maxByOrNull { it.line } ?: continue
                val (market, outcome) = countMarket(kind, l.line)
                val g = PlayerEdge.group(market, outcome)
                val o = own[oddKey(market, outcome)]
                val pros = arrayListOf(
                    "${m.homeTeam}: ${kind.team} / meccs" to one(e.home),
                    "${m.awayTeam}: ${kind.team} / meccs" to one(e.away),
                    "Várható összesen" to one(e.total),
                    "Az esély ${line(l.line)} felett" to pct(l.prob)
                )
                val cons = ArrayList<Pair<String, String>>()
                if (l.dispersion > 1.4) cons += "Nagy a szórás ezen a piacon" to "óvatosabb"
                if (e.sample < 8) cons += "Kevés meccs adata" to "${e.sample} meccs"
                labLine(groups, g, pros, cons); edgeLine(edge, g, pros, cons)
                cands += DailyPicks.Pick(m.id, m.homeTeam, m.awayTeam, m.leagueName, kick(m), market, outcome, "${kind.total} ${line(l.line)} felett",
                    l.prob, o, DailyPicks.Source.COUNT, g, e.sample, pros, cons, null,
                    "Várhatóan ${one(e.total)} ${kind.team.lowercase(Locale("hu"))}, ${line(l.line)} felett ${pct(l.prob)} az esély.")
            }
        }

        // 3. Fogadáskészítő-árazó: gólos kombók a csapaterőből, ahol a részek együtt mozognak
        for (m in matches) {
            val r = ValueScanService.ratings(app, m) ?: continue
            val mx = BuilderPricer.matrix(r.home, r.away)
            val own = typed.of(m.id)
            val options = listOf(listOf("Több mint 2,5", "Igen"), listOf("Hazai", "Több mint 1,5"), listOf("Vendég", "Több mint 1,5"), listOf("Hazai", "Igen"), listOf("Vendég", "Igen"))
            val best = options.map { BuilderPricer.price(it, mx) { null } }
                .filter { it.joint in 0.28..0.6 && it.joint > it.independent * 1.08 }
                .maxByOrNull { it.joint / it.independent } ?: continue
            val parts = best.parts.map { it.first }
            val outcome = parts.joinToString(BetMarkets.PART_SEP)
            val pros = arrayListOf(
                "Ha függetlenek lennének" to pct(best.independent),
                "Valódi együttes esély" to pct(best.joint),
                "Várható gólok" to "${one(r.home)} – ${one(r.away)}"
            ) + best.parts.map { (p, q) -> BetMarkets.describePart(p, m.homeTeam, m.awayTeam) to pct(q) }
            val cons = ArrayList<Pair<String, String>>()
            if (r.sample < 10) cons += "Kevés meccs adata" to "${r.sample} meccs"
            cands += DailyPicks.Pick(m.id, m.homeTeam, m.awayTeam, m.leagueName, kick(m), BetMarkets.BUILDER, outcome,
                "Fogadáskészítő: " + parts.joinToString(" + ") { BetMarkets.describePart(it, m.homeTeam, m.awayTeam) },
                best.joint, own[oddKey(BetMarkets.BUILDER, outcome)], DailyPicks.Source.BUILDER, "Fogadáskészítő", r.sample, pros, cons, null,
                "A részek együtt mozognak: a valódi esély ${pct(best.joint)}, nem ${pct(best.independent)}.")
        }

        val bank = try {
            val b = BankrollStore(app)
            if (b.configured) BankrollStore.current(b.effectiveInitial, SlipStore(app).slips()) else 0.0
        } catch (_: Exception) { 0.0 }
        val day = DailyPicks.rank(cands, ::trust, edge, bank, matches.size)
        return Result(day, groups, ModelLab.byLeague(rows, "Gólszám"), ModelLab.calibration(rows), edge, PlayerEdge.byBand(legs), bank, byId, tips == null)
    }

    /** Egy tipp a készülő szelvényre, a motor esélyével (a labor ebből tanul). */
    fun add(context: Context, m: Match, p: DailyPicks.Pick, odd: Double): Boolean =
        SlipStore(context).addToDraft(
            SlipLeg(
                matchId = m.id, homeTeam = m.homeTeam, awayTeam = m.awayTeam, leagueName = m.leagueName, market = p.market, outcome = p.outcome, odd = odd,
                modelProb = p.prob, marketProb = p.marketProb ?: (1.0 / odd).coerceIn(0.001, 0.999),
                allOdds = if (p.market == BetMarkets.BUILDER) null else p.outcome + "=" + String.format(Locale.US, "%.2f", odd)
            )
        )

    private fun labLine(groups: List<ModelLab.Score>, g: String, pros: MutableList<Pair<String, String>>, cons: MutableList<Pair<String, String>>) {
        val s = groups.firstOrNull { it.name == g }
        if (s == null || !s.enough) cons.add("Modell-labor: még kevés a lezárt meccs" to (s?.n?.toString() ?: "0"))
        else if (s.beats) pros.add("Modell-labor ezen a piacon: veri ✓" to "${s.n} meccs")
    }

    private fun edgeLine(edge: List<PlayerEdge.Line>, g: String, pros: MutableList<Pair<String, String>>, cons: MutableList<Pair<String, String>>) {
        val l = edge.firstOrNull { it.name == g } ?: return
        if (l.strong) pros.add("A te hozamod ezen a piacon" to "${signed(l.roi)} (${l.n} tipp)")
        else if (l.weak) cons.add("A te hozamod ezen a piacon" to "${signed(l.roi)} (${l.n} tipp)")
    }

    private fun countMarket(kind: MoreMarkets.Kind, l: Double): Pair<String, String> = when (kind) {
        MoreMarkets.Kind.CORNER -> BetMarkets.CORNER_MARKET to "Több mint ${line(l)}"
        MoreMarkets.Kind.CARD -> BetMarkets.CARD_MARKET to "Több mint ${line(l)}"
        else -> BetMarkets.PART_SINGLE to "${kind.total}: Több mint ${line(l)}"
    }

    private fun label(market: String, outcome: String, m: Match): String = when {
        market.contains("1X2") || outcome == "Hazai" || outcome == "Vendég" || outcome == "Döntetlen" ->
            when (outcome) { "Hazai" -> "${m.homeTeam} nyer"; "Vendég" -> "${m.awayTeam} nyer"; else -> "Döntetlen" }
        outcome == "Igen" -> "Mindkét csapat lő"
        outcome == "Nem" -> "Nem lő mindkét csapat"
        BetMarkets.isLineMarket(market) -> "Gól " + outcome.lowercase(Locale("hu")).replace("több mint ", "").replace("kevesebb mint ", "") + if (outcome.startsWith("Több")) " felett" else " alatt"
        market == BetMarkets.CORNER_MARKET || BetMarkets.isCardMarket(market) ->
            (if (market == BetMarkets.CORNER_MARKET) "Szöglet " else "Lap ") + outcome.substringAfter("mint ") + if (outcome.startsWith("Több")) " felett" else " alatt"
        else -> outcome
    }

    private fun kick(m: Match): String = m.status
    fun pct(p: Double): String = "${Math.round(p * 100)}%"
    fun odd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
    fun one(v: Double): String = String.format(Locale.US, "%.1f", v).replace('.', ',')
    fun line(v: Double): String = one(v)
    fun signed(v: Double): String = (if (v >= 0) "+" else "−") + Math.round(kotlin.math.abs(v) * 100) + "%"
}
