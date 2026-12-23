package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.LineupImpactStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TeamStatsStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CashOutVerdict
import com.example.tippscores.domain.CountEngine
import com.example.tippscores.domain.CountTracks
import com.example.tippscores.domain.LegParts
import com.example.tippscores.domain.LineupImpact
import com.example.tippscores.domain.LiveChance
import com.example.tippscores.domain.LiveCountsCache
import com.example.tippscores.domain.MoreMarkets
import com.example.tippscores.domain.RefereeFactor
import com.example.tippscores.domain.TeamStatPriors
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Good = Color(0xFF1E9A63)
private val Bad = Color(0xFFB8242C)
private fun pct(p: Double) = "${Math.round(p * 100)}%"
private fun one(v: Double) = String.format(Locale.US, "%.1f", v).replace('.', ',')
private fun two(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun ft(v: Double) = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

@Composable
private fun ExtraCard(title: String, sub: String, content: @Composable () -> Unit) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = colors.primaryText, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            if (sub.isNotEmpty()) Text(sub, color = colors.secondaryText, fontSize = 14.sp)
            content()
        }
    }
}

@Composable
private fun Line(a: String, b: String, c: Color? = null, sub: String? = null) {
    val colors = LocalAppColors.current
    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(a, color = colors.primaryText, fontSize = 15.sp)
            sub?.let { Text(it, color = colors.secondaryText, fontSize = 13.sp) }
        }
        Text(b, color = c ?: colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun Note(text: String, bg: Color) {
    Text(text, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(8.dp)).background(bg).padding(10.dp), color = Color(0xFF0B1A14), fontSize = 14.sp, fontWeight = FontWeight.Bold)
}

/** „Kezdők hatása” kártya a kezdőcsapat fülön: kik hiányoznak, és hogyan változtak a tippek esélyei. */
@Composable
fun LineupImpactCard(match: Match, details: MatchDetails, stats: Map<String, LeaguePlayerStat>) {
    val context = LocalContext.current
    val r = remember(match.id, details.homeLineup, details.awayLineup, stats.size) {
        try {
            LineupImpactStore.compute(context, match.leagueId, match.homeTeam, match.awayTeam, match.homeTeamId, match.awayTeamId, details.homeLineup, details.awayLineup, stats.values.toList())
        } catch (_: Exception) { null }
    } ?: return
    val legs = remember(match.id) {
        try { SlipStore(context).slips().filter { it.status == SlipStatus.OPEN }.flatMap { s -> s.legs.filter { it.matchId == match.id && it.won == null } } } catch (_: Exception) { emptyList() }
    }
    ExtraCard("Kezdők hatása", "A megerősített kezdők alapján") {
        val all = r.home.missing.map { TeamNames.display(match.homeTeam) to it } + r.away.missing.map { TeamNames.display(match.awayTeam) to it }
        if (all.isEmpty()) Line("Mindkét csapat a legjobbjaival kezd", "0")
        all.forEach { (team, m) -> Line("${m.name} nem kezd", "${one(m.shift)} gól", Bad, "$team · a szezonban ${m.goals} gól, ${m.assists} gólpassz") }
        Line("${TeamNames.display(match.homeTeam)} várható gól", if (r.afterHome != r.beforeHome) "${two(r.beforeHome)} → ${two(r.afterHome)}" else two(r.beforeHome))
        Line("${TeamNames.display(match.awayTeam)} várható gól", if (r.afterAway != r.beforeAway) "${two(r.beforeAway)} → ${two(r.afterAway)}" else two(r.beforeAway))
        val tips = listOf("${TeamNames.display(match.homeTeam)} nyer" to listOf("Hazai"), "Döntetlen" to listOf("Döntetlen"), "${TeamNames.display(match.awayTeam)} nyer" to listOf("Vendég"),
            "Gól 2,5 felett" to listOf("Több mint 2,5"), "Mindkét csapat lő" to listOf("Igen"))
        Text("Esélyek most", modifier = Modifier.padding(top = 10.dp), color = LocalAppColors.current.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        tips.forEach { (label, parts) ->
            LineupImpact.change(label, parts, r)?.let { c -> Line(label, "${pct(c.before)} → ${pct(c.after)}", if (LineupImpact.notable(c)) (if (c.delta < 0) Bad else Good) else null) }
        }
        val mine = LineupImpactStore.legChanges(legs, r)
        if (mine.isNotEmpty()) {
            Text("A te tippjeid", modifier = Modifier.padding(top = 10.dp), color = LocalAppColors.current.primaryText, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            mine.forEach { (l, c) -> Line(l.outcome, "${pct(c.before)} → ${pct(c.after)}", if (LineupImpact.notable(c)) (if (c.delta < 0) Bad else Good) else null) }
        }
    }
}

/** „Játékvezető” kártya: a bíró szabálytalanság- és lapátlaga a bajnokság átlagához képest. */
@Composable
fun RefereeCard(match: Match, details: MatchDetails) {
    val name = details.referee ?: return
    val context = LocalContext.current
    val s = remember(match.id, name) {
        try {
            TeamStatsStore.ensureLoaded(context.applicationContext)
            TeamStatPriors.get(match.leagueId)?.league?.records?.let { RefereeFactor.of(name, it) }
        } catch (_: Exception) { null }
    }
    ExtraCard("Játékvezető", name) {
        if (s == null) {
            Line("Ebben a bajnokságban még nincs adata", "")
            return@ExtraCard
        }
        s.fouls?.let { Line("Szabálytalanság / meccs", one(it), if (s.foulFactor > 1.05) Good else null, s.leagueFouls?.let { l -> "a bajnokság átlaga ${one(l)}" }) }
        s.cards?.let { Line("Lap / meccs", one(it), if (s.cardFactor > 1.05) Good else null, s.leagueCards?.let { l -> "az átlag ${one(l)}" }) }
        s.reds?.let { Line("Piros lap / meccs", two(it)) }
        Line("Ennyi meccs adata", "${s.games}")
        when {
            s.games < RefereeFactor.MIN_GAMES -> Note("Kevés meccs: a motor még nem számol vele.", Color(0xFFEEF3F0))
            s.strict -> Note("Szigorú bíró: többet fúj és több lapot ad az átlagnál. A szabálytalanság- és laptippek esélye ×${two(s.foulFactor)} / ×${two(s.cardFactor)}.", Color(0xFFD5EFE1))
            s.lenient -> Note("Engedékeny bíró: kevesebb szabálytalanság és lap várható az átlagnál.", Color(0xFFFFEBC4))
            else -> Note("Átlagos bíró: a tippeken nem változtat érdemben.", Color(0xFFEEF3F0))
        }
    }
}

/** A szelvény élő lábai a kiszállás-számításhoz. */
fun liveLegs(context: android.content.Context, slip: Slip, matches: List<Match>): List<LiveChance.Leg> {
    val byId = matches.associateBy { it.id }
    return slip.legs.map { l ->
        if (l.voided) return@map LiveChance.Leg(true, null)
        val m = byId[l.matchId]
        val minute = m?.let { CountTracks.minuteOf(it.status) }
        val r = m?.let { try { ValueScanService.ratings(context, it) } catch (_: Exception) { null } }
        val count = LegParts.count(l.market, l.outcome)
        var line: Double? = null; var over = true; var now: Int? = null; var pre: Double? = null; var disp = 1.3
        if (count != null && m != null) {
            BetMarkets.countOverLine(count)?.let { (o, ln) -> over = o; line = ln }
            now = BetMarkets.countValue(count, LiveCountsCache.get(m.id))
            val kind = MoreMarkets.line(count)?.kind ?: if (count.startsWith(BetMarkets.CORNER)) MoreMarkets.Kind.CORNER else MoreMarkets.Kind.CARD
            val idx = TeamStatPriors.get(m.leagueId)
            pre = idx?.expect(kind, m.homeTeam, m.awayTeam, m.homeTeamId, m.awayTeamId)?.total
            if (idx != null) disp = CountEngine.dispersion(kind, CountEngine.totals(kind, idx.league.records))
        }
        LiveChance.Leg(
            decided = l.won, goalParts = LegParts.fullTime(l.market, l.outcome),
            countLine = line, countOver = over, countNow = now, countPre = pre, dispersion = disp,
            home = m?.homeScore ?: 0, away = m?.awayScore ?: 0, minute = minute,
            lambdaHome = r?.home ?: 1.45, lambdaAway = r?.away ?: 1.15,
            fallback = l.blendedProb
        )
    }
}

/** Kiszállás-tanácsadó: mennyit ér most a szelvény, és megéri-e a Tippmix ajánlata. */
@Composable
fun CashOutAdvisorCard(slip: Slip, matches: List<Match>) {
    if (slip.isSystem || slip.status != SlipStatus.OPEN || slip.stake <= 0) return
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val version = LiveCountsCache.version
    val v = remember(slip, matches, version) {
        try { LiveChance.slip(slip.stake.toDouble(), slip.combinedOdd, liveLegs(context, slip, matches)) } catch (_: Exception) { null }
    } ?: return
    if (v.chance <= 0.0) return
    var typed by remember(slip.id) { mutableStateOf("") }
    var open by remember(slip.id) { mutableStateOf(false) }
    ExtraCard("Kiszállás-tanácsadó", "Mennyit ér most a szelvényed") {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Esély most", color = colors.secondaryText, fontSize = 13.sp)
                Text(pct(v.chance), color = colors.primaryText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Valós érték", color = colors.secondaryText, fontSize = 13.sp)
                Text(ft(v.fair), color = colors.primaryText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        val offer = typed.toDoubleOrNull()
        if (!open) {
            Text(
                "Beírom a Tippmix ajánlatát", modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFF0B2119)).clickable { open = true }.padding(11.dp),
                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
        } else {
            Column(modifier = Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF3F0)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Tippmix kiszállási ajánlat (Ft)", color = Color(0xFF4A6157), fontSize = 13.sp)
                Text(typed.ifEmpty { "–" }, color = Color(0xFF0B1A14), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            }
            AmountPad { k ->
                typed = when (k) {
                    "⌫" -> typed.dropLast(1)
                    else -> (typed + k).trimStart('0').take(8)
                }
            }
            if (offer != null && offer > 0) {
                val a = LiveChance.advise(offer, v)
                val gain = offer - slip.stake
                val stay = v.payout - slip.stake
                when (a?.verdict) {
                    CashOutVerdict.TAKE -> Note("Kiszállj: az ajánlat ${Math.round(a.diffPercent)}%-kal több, mint amennyit a szelvény most ér.", Color(0xFFD5EFE1))
                    CashOutVerdict.HOLD -> Note("Maradj: az ajánlat ${Math.round(-a.diffPercent)}%-kal kevesebb, mint amennyit a szelvény most ér.", Color(0xFFFFEBC4))
                    else -> Note("Nagyjából korrekt ajánlat: a valós érték közelében van.", Color(0xFFEEF3F0))
                }
                Text(
                    "Ha kiszállsz: ${if (gain >= 0) "+" else "−"}${ft(kotlin.math.abs(gain))}. Ha maradsz: ${pct(v.chance)} eséllyel +${ft(stay)}, ${pct(1 - v.chance)} eséllyel −${ft(slip.stake.toDouble())}.",
                    modifier = Modifier.padding(top = 6.dp), color = colors.secondaryText, fontSize = 14.sp
                )
            }
        }
        Text("A valós érték a meccsek állásából és a tempóból számolt, az iroda levonása nélkül. Élőben percenként frissül.", modifier = Modifier.padding(top = 8.dp), color = colors.tertiaryText, fontSize = 12.sp)
    }
}

/** Számbillentyűk egész összeghez: 1–9, 00, 0, törlés. */
@Composable
internal fun AmountPad(onKey: (String) -> Unit) {
    Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("00", "0", "⌫")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { k ->
                    Text(
                        k, modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF3F0)).clickable { onKey(k) }.padding(vertical = 12.dp),
                        color = Color(0xFF0B1A14), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
