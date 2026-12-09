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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.graphics.Brush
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
    var soloOpen by remember { mutableStateOf(false) }
    var soloIndex by remember { mutableStateOf(0) }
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
                    val soloList = remember(grouped) { MARKET_SECTIONS.flatMap { grouped[it].orEmpty() } }
                    if (canPick && soloList.isNotEmpty()) {
                        SlipJumpChip("🎯 Szorzó-szóló – piacok egymás után", { soloIndex = 0; soloOpen = true }, fill = true)
                        Spacer(Modifier.height(10.dp))
                    }
                    if (soloOpen && soloList.isNotEmpty()) {
                        val idx = soloIndex.coerceIn(0, soloList.size - 1)
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { soloOpen = false },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = { soloOpen = false }) { Text("Kész") }
                            },
                            dismissButton = {
                                if (onOpenSlip != null && draft.isNotEmpty()) {
                                    androidx.compose.material3.TextButton(onClick = { soloOpen = false; onOpenSlip() }) {
                                        Text("🎟 Szelvényem (${draft.size})")
                                    }
                                }
                            },
                            title = { Text("🎯 ${idx + 1} / ${soloList.size}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp) },
                            text = {
                                Column {
                                    PrematchMarket(
                                        market = soloList[idx],
                                        colors = colors,
                                        match = match,
                                        draft = draft,
                                        onOpenSlip = null,
                                        onPick = { outcome, selected -> pick(soloList[idx], outcome, selected) }
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        androidx.compose.material3.OutlinedButton(
                                            onClick = { soloIndex = if (idx > 0) idx - 1 else soloList.size - 1 },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("◀ Előző") }
                                        androidx.compose.material3.Button(
                                            onClick = { soloIndex = if (idx < soloList.size - 1) idx + 1 else 0 },
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Következő ▶") }
                                    }
                                }
                            }
                        )
                    }
                    MARKET_SECTIONS.forEach { section ->
                        val list = grouped[section].orEmpty()
                        if (list.isEmpty()) return@forEach
                        val open = sectionOpen[section] ?: false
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
                        TeamCountTrendCard(match = match, colors = colors)
                        Spacer(Modifier.height(12.dp))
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

/** Egy kimenetel "chip"-je: felirat, szorzó, esély; kiválasztva kitöltött, ✓ jellel. */
@Composable
private fun OddsChip(
    modifier: Modifier,
    label: String,
    average: Double,
    probability: Double,
    bestText: String?,
    isTop: Boolean,
    selected: Boolean,
    pickable: Boolean,
    colors: AppColorScheme,
    onClick: () -> Unit
) = ChipCard(
    modifier = modifier,
    label = label,
    mainText = String.format(Locale.US, "%.2f", average),
    subText = String.format(Locale.US, "%.0f", probability * 100) + "%",
    bestText = bestText,
    isTop = isTop,
    selected = selected,
    pickable = pickable,
    colors = colors,
    onClick = onClick
)

/** A szorzók és a fogadáskészítő közös chip-kártyája. */
@Composable
internal fun ChipCard(
    modifier: Modifier,
    label: String,
    mainText: String,
    subText: String?,
    bestText: String?,
    isTop: Boolean,
    selected: Boolean,
    pickable: Boolean,
    colors: AppColorScheme,
    onClick: () -> Unit
) {
    val accent = Accent
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        selected -> Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.78f)))
        isTop -> Brush.verticalGradient(listOf(accent.copy(alpha = 0.16f), accent.copy(alpha = 0.05f)))
        else -> Brush.verticalGradient(listOf(colors.chipBackground.copy(alpha = 0.9f), colors.chipBackground.copy(alpha = 0.5f)))
    }
    val textColor = if (selected) Color.White else colors.primaryText
    val subColor = if (selected) Color.White.copy(alpha = 0.85f) else colors.secondaryText
    Box(
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(
                width = if (selected || isTop) 1.2.dp else 0.8.dp,
                color = if (selected) accent else if (isTop) accent.copy(alpha = 0.6f) else colors.divider.copy(alpha = 0.6f),
                shape = shape
            )
            .then(if (pickable) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 8.dp, vertical = 9.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label,
                color = textColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(3.dp))
            Text(
                (if (selected) "✓ " else "") + mainText,
                color = textColor,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
            if (subText != null) {
                Text(subText, color = subColor, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            if (bestText != null) {
                Text(bestText, color = subColor, fontSize = 9.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }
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
    val sorted = MarketOrder.sortOutcomes(market.outcomes) { it.label }
    val perRow = if (sorted.size == 2 || sorted.size == 4) 2 else 3
    var anySelected = false

    sorted.chunked(perRow).forEachIndexed { rowIndex, rowItems ->
        if (rowIndex > 0) Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            rowItems.forEach { outcome ->
                val legMarket = if (market.partMarket) BetMarkets.PART_SINGLE else market.title
                val pickable = match != null &&
                    (market.partMarket ||
                        com.example.tippscores.data.local.SlipStore.evaluate(market.title, outcome.label, 1, 0) != null)
                val selected = pickable && draft.any {
                    it.matchId == match?.id && it.market == legMarket && it.outcome == outcome.label
                }
                if (selected) anySelected = true
                OddsChip(
                    modifier = Modifier.weight(1f),
                    label = if (market.partMarket) outcome.label.substringAfter(": ", outcome.label) else outcome.label,
                    average = outcome.average,
                    probability = outcome.probability,
                    bestText = if (outcome.best > outcome.average + 0.001)
                        "legjobb " + String.format(Locale.US, "%.2f", outcome.best) + (outcome.bestBookmaker?.let { " · $it" } ?: "")
                    else null,
                    isTop = outcome === top,
                    selected = selected,
                    pickable = pickable,
                    colors = colors,
                    onClick = { onPick(outcome, selected) }
                )
            }
            // A sor végét üres hellyel egészítjük ki, hogy a chipek egyforma szélesek maradjanak
            repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }

    if (anySelected && onOpenSlip != null) {
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "✓ Szelvényen – koppints a chipre a kivételhez",
                color = Color(0xFF16A34A),
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                modifier = Modifier.weight(1f)
            )
            SlipJumpChip("🎟 ➜", onOpenSlip, fill = false)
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

/** A piac-szakaszok ikonja (a fogadáskészítőben és a szorzók között is ugyanez). */
internal fun sectionIcon(title: String): String = when (title) {
    "Végkimenetel" -> "🏁"
    "Gólok" -> "⚽"
    "Csapatgólok" -> "🎯"
    "Pontos eredmény és gólszám" -> "🔢"
    "Félidő" -> "⏱"
    "Szögletek" -> "🚩"
    "Büntetőlapok" -> "🟨"
    else -> "📋"
}

/** Összecsukható szakaszfejléc: ikon, név, darabszám és ▲/▼ jelzés. */
@Composable
internal fun MarketSectionHeader(
    title: String,
    count: Int,
    open: Boolean,
    colors: AppColorScheme,
    onToggle: () -> Unit
) {
    val accent = Accent
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.06f))))
            .border(0.8.dp, accent.copy(alpha = 0.35f), shape)
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(sectionIcon(title), fontSize = 17.sp)
        Spacer(Modifier.width(8.dp))
        Text(
            title.uppercase(Locale.ROOT),
            modifier = Modifier.weight(1f),
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            letterSpacing = 0.6.sp
        )
        Text("$count piac", color = colors.secondaryText, fontSize = 11.sp)
        Spacer(Modifier.width(8.dp))
        Text(if (open) "▲" else "▼", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
    }
}
