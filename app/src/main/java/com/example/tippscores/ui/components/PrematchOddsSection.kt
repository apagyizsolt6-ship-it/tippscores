package com.example.tippscores.ui.components

import com.example.tippscores.domain.ValueTipFinder
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.PredictionInput
import com.example.tippscores.domain.MatchPredictor
import com.example.tippscores.data.local.StandingsDiskCache
import com.example.tippscores.data.model.OddsOutcome
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.SlipLeg
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.util.Locale

private val Accent: Color get() = ThemeSettings.accent

/**
 * Meccs előtti szorzók (a fogadóirodák átlaga és legjobb értéke, valószínűséggel).
 * A Szorzók fül ezt mutatja, amíg a meccs el nem kezdődik; utána az élő szorzók látszanak.
 */
@Composable
fun PrematchOddsSection(
    odds: OddsInfo?,
    loading: Boolean,
    finished: Boolean,
    /** Ha meg van adva, a kimenetelekre koppintva a meccs szelvényre tehető. */
    match: Match? = null,
    /** A szelvény fülre ugrik (a kiválasztott tippek mellett és a fejlécben jelenik meg). */
    onOpenSlip: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val slipStore = remember { SlipStore(context) }
    var slipVersion by remember { mutableStateOf(0) }
    val sectionOpen = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var showFeedNames by remember { mutableStateOf(false) }
    val canPick = match != null && !finished
    val draft = remember(slipVersion) { slipStore.draft() }

    Column {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(15.dp)) {
                Text(
                    "Meccs előtti szorzók",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        finished -> "A meccs véget ért – ezek a meccs előtti szorzók voltak."
                        else -> "A meccs kezdetéig ezek látszanak, kezdés után automatikusan az élő szorzók."
                    },
                    color = colors.tertiaryText,
                    fontSize = 10.sp
                )

                if (canPick && onOpenSlip != null && draft.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    SlipJumpChip("🎟 Szelvényem (${draft.size} tipp)  ➜", onOpenSlip, fill = true)
                }

                Spacer(Modifier.height(10.dp))

                if (loading) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(8.dp))
                        Text("Szorzók betöltése…", color = colors.secondaryText, fontSize = 12.sp)
                    }
                } else if (odds == null || odds.markets.isEmpty()) {
                    Text(
                        "Ehhez a mérkőzéshez nincs elérhető meccs előtti szorzó.",
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                } else {
                    if (odds.bookmakerCount > 0) {
                        Text(
                            "${odds.bookmakerCount} fogadóiroda átlaga",
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    if (canPick) {
                        Text(
                            "Koppints egy kimenetelre, és a szelvényre kerül. Több tippet ugyanarról a meccsről a lenti Fogadáskészítővel rakhatsz össze.",
                            color = colors.tertiaryText,
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    val pick: (OddsMarket, OddsOutcome, Boolean) -> Unit = pick@{ market, outcome, selected ->
                        val m = match ?: return@pick
                        if (selected) {
                            slipStore.removeFromDraft(m.id)
                        } else {
                            // A modell becslése a már letöltött (gyorsítótárazott) tabellából, új API-hívás nélkül
                            val modelEstimate = try {
                                m.leagueId?.let { id -> StandingsDiskCache.get(context, id) }?.let { rows ->
                                    val prediction = MatchPredictor.predict(
                                        PredictionInput(
                                            homeTeam = m.homeTeam,
                                            awayTeam = m.awayTeam,
                                            homeTeamId = m.homeTeamId,
                                            awayTeamId = m.awayTeamId,
                                            standings = rows
                                        )
                                    )
                                    if (prediction.usedStandings) {
                                        (if (market.partMarket) null else ValueTipFinder.modelProbability(market.title, outcome.label, prediction))
                                            ?: BetMarkets.modelProbability(
                                                if (market.partMarket) BetMarkets.PART_SINGLE else market.title,
                                                outcome.label,
                                                prediction.expectedHomeGoals,
                                                prediction.expectedAwayGoals
                                            )
                                    } else null
                                }
                            } catch (_: Exception) {
                                null
                            }
                            slipStore.addToDraft(
                                SlipLeg(
                                    matchId = m.id,
                                    homeTeam = m.homeTeam,
                                    awayTeam = m.awayTeam,
                                    leagueName = m.leagueName,
                                    market = if (market.partMarket) BetMarkets.PART_SINGLE else market.title,
                                    outcome = outcome.label,
                                    odd = outcome.best,
                                    // Ha nincs letöltött tabella, a piac valószínűségét használjuk (kézi tipp)
                                    modelProb = modelEstimate ?: outcome.probability,
                                    marketProb = outcome.probability,
                                    allOdds = market.outcomes.joinToString(";") {
                                        it.label + "=" + String.format(Locale.US, "%.2f", it.best)
                                    },
                                    manual = modelEstimate == null
                                )
                            )
                        }
                        slipVersion++
                    }

                    val extras = odds.extraMarkets.orEmpty()
                    val grouped = remember(odds) {
                        (odds.markets + extras).groupBy { marketSection(it.title) }
                            .mapValues { (_, list) -> MarketOrder.sort(list) { it.title } }
                    }
                    MARKET_SECTIONS.forEach { section ->
                        val list = grouped[section].orEmpty()
                        if (list.isEmpty()) return@forEach
                        val open = sectionOpen[section] ?: (section == "Végkimenetel" || section == "Gólok")
                        MarketSectionHeader(
                            title = section,
                            count = list.size,
                            open = open,
                            colors = colors,
                            onToggle = { sectionOpen[section] = !open }
                        )
                        if (open) {
                            list.forEachIndexed { index, market ->
                                if (index > 0) {
                                    Spacer(Modifier.height(10.dp))
                                    androidx.compose.material3.HorizontalDivider(color = colors.divider.copy(alpha = 0.35f))
                                    Spacer(Modifier.height(10.dp))
                                } else {
                                    Spacer(Modifier.height(6.dp))
                                }
                                PrematchMarket(
                                    market = market,
                                    colors = colors,
                                    match = if (canPick) match else null,
                                    draft = draft,
                                    onOpenSlip = onOpenSlip,
                                    onPick = { outcome, selected -> pick(market, outcome, selected) }
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    val feedNames = odds.feedMarkets.orEmpty()
                    if (feedNames.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (showFeedNames) "▾ A szolgáltató piacai (${feedNames.size}) – diagnosztika"
                            else "▸ A szolgáltató piacai (${feedNames.size}) – diagnosztika",
                            color = colors.tertiaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { showFeedNames = !showFeedNames }.padding(vertical = 4.dp)
                        )
                        if (showFeedNames) {
                            feedNames.forEach { n ->
                                Text("• $n", color = colors.tertiaryText, fontSize = 10.sp)
                            }
                        }
                    }

                    if (canPick && match != null) {
                        Spacer(Modifier.height(16.dp))
                        CountTipCard(
                            match = match,
                            slipStore = slipStore,
                            onAdded = { slipVersion++ },
                            onOpenSlip = onOpenSlip
                        )
                        Spacer(Modifier.height(12.dp))
                        ScoreTipCard(
                            match = match,
                            markets = odds.markets + extras,
                            slipStore = slipStore,
                            onAdded = { slipVersion++ },
                            onOpenSlip = onOpenSlip
                        )
                        Spacer(Modifier.height(12.dp))
                        BetBuilderCard(
                            match = match,
                            markets = odds.markets + extras,
                            slipStore = slipStore,
                            onAdded = { slipVersion++ },
                            onOpenSlip = onOpenSlip
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "A szorzók tájékoztató jellegűek. Fogadni csak felelősen, 18 éves kor felett!",
            color = colors.tertiaryText,
            fontSize = 9.sp
        )
    }
}

/** Gomb, ami egyből a Szelvény fülre visz. */
@Composable
internal fun SlipJumpChip(label: String, onClick: () -> Unit, fill: Boolean) {
    Surface(
        modifier = (if (fill) Modifier.fillMaxWidth() else Modifier).clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF16A34A)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (fill) 9.dp else 4.dp),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = if (fill) 12.sp else 11.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PrematchMarket(
    market: OddsMarket,
    colors: AppColorScheme,
    match: Match?,
    draft: List<SlipLeg>,
    onOpenSlip: (() -> Unit)? = null,
    onPick: (OddsOutcome, Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            modifier = Modifier.width(4.dp).height(16.dp),
            shape = RoundedCornerShape(2.dp),
            color = Accent
        ) {}
        Spacer(Modifier.width(8.dp))
        Text(
            market.title,
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp
        )
    }
    Spacer(Modifier.height(8.dp))

    val top = market.outcomes.maxByOrNull { it.probability }

    MarketOrder.sortOutcomes(market.outcomes) { it.label }.forEach { outcome ->
        val isTop = outcome === top
        val legMarket = if (market.partMarket) BetMarkets.PART_SINGLE else market.title
        val pickable = match != null &&
            (market.partMarket ||
                com.example.tippscores.data.local.SlipStore.evaluate(market.title, outcome.label, 1, 0) != null)
        val selected = pickable && draft.any {
            it.matchId == match?.id && it.market == legMarket && it.outcome == outcome.label
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (pickable) Modifier.clickable { onPick(outcome, selected) } else Modifier
                )
                .background(
                    if (selected) Accent.copy(alpha = 0.12f) else Color.Transparent,
                    RoundedCornerShape(8.dp)
                )
                .padding(vertical = 4.dp, horizontal = if (pickable) 6.dp else 0.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (market.partMarket) outcome.label.substringAfter(": ", outcome.label) else outcome.label,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = if (isTop) FontWeight.ExtraBold else FontWeight.Normal,
                    fontSize = 12.sp
                )
                Text(
                    "${(outcome.probability * 100).toInt()}%",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp,
                    modifier = Modifier.width(40.dp),
                    textAlign = TextAlign.End
                )
                Text(
                    String.format(Locale.US, "%.2f", outcome.average),
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    modifier = Modifier.width(46.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(Modifier.height(3.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.divider)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(outcome.probability.toFloat().coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isTop) Accent else Color(0xFF94A3B8))
                )
            }

            if (outcome.best > outcome.average + 0.001) {
                Text(
                    "legjobb: ${String.format(Locale.US, "%.2f", outcome.best)}" +
                        (outcome.bestBookmaker?.let { " ($it)" } ?: ""),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
            if (pickable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (selected) "✓ Szelvényen – koppints a kivételhez" else "+ Szelvényre",
                        color = if (selected) Color(0xFF16A34A) else Accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp
                    )
                    if (selected && onOpenSlip != null) {
                        Spacer(Modifier.weight(1f))
                        SlipJumpChip("🎟 ➜", onOpenSlip, fill = false)
                    }
                }
            }
        }
    }
}


private val MARKET_SECTIONS = listOf(
    "Végkimenetel", "Gólok", "Csapatgólok", "Pontos eredmény és gólszám", "Félidő", "Szögletek", "Büntetőlapok"
)

/** Tippmix-szerű csoportosítás a piac címe alapján. */
private fun marketSection(title: String): String = when {
    title.startsWith("1. félidő") || title.startsWith("2. félidő") || title.startsWith("Félidő/") -> "Félidő"
    title.startsWith("Szögletek") || title.contains("szögletei") -> "Szögletek"
    title.startsWith("Büntetőlapok") || title.contains("büntetőlapjai") -> "Büntetőlapok"
    title.startsWith("Pontos") || title.contains("csapat gólszáma") -> "Pontos eredmény és gólszám"
    title.contains("csapat gólja") || title.contains("szerez gólt") || title.contains("kapott gól nélkül") -> "Csapatgólok"
    title.contains("1X2") || title.contains("Kétesélyes") || title.contains("Nyerési különbség") -> "Végkimenetel"
    else -> "Gólok"
}

@Composable
private fun MarketSectionHeader(
    title: String,
    count: Int,
    open: Boolean,
    colors: AppColorScheme,
    onToggle: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clickable { onToggle() },
        shape = RoundedCornerShape(10.dp),
        color = Accent.copy(alpha = 0.14f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title.uppercase(Locale.ROOT),
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            Text("$count piac", color = colors.secondaryText, fontSize = 11.sp)
            Spacer(Modifier.width(8.dp))
            Text(if (open) "▾" else "▸", color = Accent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
        }
    }
}
