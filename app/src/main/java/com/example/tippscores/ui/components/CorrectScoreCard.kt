package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.CorrectScore
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun oddText(v: Double): String =
    if (v >= 10.0) String.format(Locale("hu", "HU"), "%.0f", v) else String.format(Locale("hu", "HU"), "%.2f", v)

private fun rows(book: TippmixBook?): List<Triple<String, String, Double>> =
    book?.other.orEmpty().flatMap { (name, list) -> list.flatMap { r -> r.outs.map { (label, odd) -> Triple(name, label, odd) } } }

/** Melyik irodától van pontos végeredmény szorzó ehhez a meccshez. */
internal fun correctScoreSources(odds: OddsInfo?, tm: TippmixOdds?): List<CorrectScore.Source> {
    val market = odds?.extraMarkets.orEmpty().firstOrNull { it.title == BetMarkets.CORRECT_MARKET }
    val statpal = market?.outcomes.orEmpty().mapNotNull { o -> CorrectScore.ofPart(o.label)?.let { it to o.best } }.toMap()
    return CorrectScore.sources(CorrectScore.pick(rows(tm?.pro)), CorrectScore.pick(rows(tm?.tippmix)), statpal)
}

/** A „Pontos végeredmény” csoportosítva: döntetlen, kapott gól nélküli győzelem, győzelem mindkét csapat góljával. */
@Composable
internal fun CorrectScoreBody(match: Match, odds: OddsInfo?, tm: TippmixOdds?, loading: Boolean, slipVersion: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val pal = CardHomeSettings.palette
    val sources = remember(odds, tm) { correctScoreSources(odds, tm) }
    var chosen by remember(match.id) { mutableStateOf<String?>(null) }
    val source = sources.firstOrNull { it.name == chosen } ?: sources.firstOrNull()
    val store = remember { SlipStore(context) }
    val picked = remember(slipVersion, match.id) {
        store.draft().filter { it.matchId == match.id && it.market == BetMarkets.PART_SINGLE }.map { it.outcome }.toSet()
    }
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)

    fun tap(score: Pair<Int, Int>, odd: Double, from: CorrectScore.Source) {
        val part = BetMarkets.scorePart(score.first, score.second)
        val on = part in picked
        val market = odds?.extraMarkets.orEmpty().firstOrNull { it.title == BetMarkets.CORRECT_MARKET }
        val outcome = market?.outcomes?.firstOrNull { it.label == part }
        val done = when {
            on -> { store.removeFromDraft(match.id); true }
            from.statpal && market != null && outcome != null -> { pickPrematchOutcome(context, store, match, market, outcome, false); true }
            else -> addTippmixLeg(context, match, BetMarkets.PART_SINGLE, part, odd)
        }
        Toast.makeText(
            context,
            if (!done) "Nem fér a szelvényre" else if (on) "Levéve a szelvényről" else "Szelvényre került: ${score.first}-${score.second}, ${oddText(odd)}",
            Toast.LENGTH_SHORT
        ).show()
        onChanged()
    }

    // Kézzel beírt szorzók (ahol az iroda nem ad): „+” jelre koppintva írhatók be
    val typedVersion = TypedOdds.version
    val typed = remember(match.id, typedVersion) { TypedOdds.of(context, match.id) }
    var asking by remember(match.id) { mutableStateOf<Pair<Int, Int>?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (source == null) {
            Text(
                if (loading) "Szorzók betöltése…" else "Ehhez a meccshez egyik iroda sem ad pontos végeredmény szorzót. Koppints egy „+” jelre, és írd be, amit az irodádnál látsz.",
                color = colors.secondaryText, fontSize = 13.sp
            )
        } else {
            if (sources.size > 1) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sources.forEach { s ->
                        val on = s === source
                        Text(
                            s.name,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) pal.selected else colors.chipBackground)
                                .clickable { chosen = s.name }.padding(vertical = 10.dp),
                            color = if (on) pal.onSelected else colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center, maxLines = 1
                        )
                    }
                }
            } else {
                Text(
                    if (source.statpal) "A StatPal irodáinak legjobb szorzója, mert a Tippmix most nem adja ezt a piacot. A Tippmixen eltérhet."
                    else source.name + " szorzói",
                    color = colors.secondaryText, fontSize = 12.sp
                )
            }
        }
        if (source != null || !loading) {
            // A legkisebb szorzó a legesélyesebb eredmény
            val best = source?.odds?.minByOrNull { it.value }?.key
            CorrectScore.GROUPS.forEach { g ->
                Text(
                    g.title, modifier = Modifier.padding(top = 14.dp), color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
                )
                g.rows.forEach { row ->
                    if (row.home != null) {
                        Text(
                            (if (row.home == true) home else away) + " nyer", modifier = Modifier.padding(top = 6.dp), color = colors.secondaryText,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    val wide = if (row.home == null) 4 else 5
                    row.scores.chunked(wide).forEach { line ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            line.forEach { score ->
                                val part = BetMarkets.scorePart(score.first, score.second)
                                val feedOdd = source?.odds?.get(score)
                                val hand = if (feedOdd == null) typed["${BetMarkets.PART_SINGLE}|$part"] else null
                                val odd = feedOdd ?: hand
                                val on = part in picked
                                val ink = if (on) pal.onSelected else if (score == best) pal.accent else if (odd == null) colors.secondaryText else colors.primaryText
                                Column(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) pal.selected else colors.chipBackground)
                                        .clickable {
                                            when {
                                                on -> {
                                                    store.removeFromDraft(match.id)
                                                    Toast.makeText(context, "Levéve a szelvényről", Toast.LENGTH_SHORT).show()
                                                    onChanged()
                                                }
                                                feedOdd != null && source != null -> tap(score, feedOdd, source)
                                                // Iroda nélkül: beírás (a már beírt érték javítható is)
                                                else -> asking = score
                                            }
                                        }
                                        .padding(vertical = 6.dp)
                                        .semantics(mergeDescendants = true) { contentDescription = "${score.first}-${score.second}, szorzó ${odd?.let { oddText(it) } ?: "nincs"}" },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        "${score.first}-${score.second}", color = if (on) pal.onSelected else colors.secondaryText,
                                        fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                                    )
                                    Text(odd?.let { oddText(it) + if (hand != null) "✎" else "" } ?: "+", color = ink, fontSize = if (odd == null) 17.sp else 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                }
                            }
                            repeat(wide - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    asking?.let { sc ->
        val part = BetMarkets.scorePart(sc.first, sc.second)
        TypeOddDialog(match, BetMarkets.PART_SINGLE, part, "Pontos végeredmény: ${sc.first}-${sc.second}", onDismiss = { asking = null }) { v ->
            val done = addTippmixLeg(context, match, BetMarkets.PART_SINGLE, part, v)
            Toast.makeText(context, if (done) "Szelvényre került: ${sc.first}-${sc.second}, ${oddText(v)}" else "Nem fér a szelvényre", Toast.LENGTH_SHORT).show()
            onChanged()
        }
    }
}

/** A klasszikus nézet önálló, nyitható kártyája. */
@Composable
internal fun CorrectScoreCard(match: Match, odds: OddsInfo?, loading: Boolean) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    // Alapból nyitva, hogy a táblázat (és a „+” mezők) azonnal látsszanak
    var open by remember(match.id) { mutableStateOf(true) }
    var version by remember { mutableStateOf(0) }
    var tm by remember(match.id) { mutableStateOf(TippmixOddsService.cached(match.id)) }
    var asking by remember(match.id) { mutableStateOf(false) }
    LaunchedEffect(match.id, open) {
        if (open && tm == null && TippmixOddsService.available(context)) {
            asking = true
            tm = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = false) }
            asking = false
        }
    }
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Text("Pontos végeredmény", modifier = Modifier.weight(1f), color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(if (open) "▾" else "▸", color = colors.secondaryText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            if (open) {
                Spacer(Modifier.height(8.dp))
                // Amíg a Tippmix tölt, ne villanjon fel a tartalék
                if (asking) Text("Szorzók betöltése…", color = colors.secondaryText, fontSize = 13.sp)
                else CorrectScoreBody(match, odds, tm, loading, version) { version++ }
            }
        }
    }
}
