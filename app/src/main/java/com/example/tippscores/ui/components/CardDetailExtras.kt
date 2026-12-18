package com.example.tippscores.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import com.example.tippscores.ui.theme.SportStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.data.repository.TippmixBook
import com.example.tippscores.data.repository.TippmixOdds
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private const val X12_MARKET = "Mérkőzés kimenetele (1X2)"

private fun fmt(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

// ============================================================
// Fejléc és fülek (kártyás stílus)
// ============================================================

/** A kártyás stílusú meccs-részletek fejléce: vissza, bajnokság + időpont, csapatok, állás / kezdés, kedvenc. */
@Composable
internal fun CardDetailHeader(
    match: Match?,
    finished: Boolean,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onColor: () -> Unit,
    skin: SkinLook? = null
) {
    val pal = CardHomeSettings.palette
    val upcoming = match != null && !match.isLive && !finished
    val sport = SportStyle.on
    Column(
        modifier = Modifier.fillMaxWidth().then(if (skin != null) Modifier.teamHeader(skin) else Modifier.background(pal.dark))
            .then(if (sport && skin == null) Modifier.drawBehind { drawRect(pal.accent, topLeft = Offset(0f, size.height - 3.dp.toPx()), size = Size(size.width, 3.dp.toPx())) } else Modifier)
            .padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "←",
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 12.dp).clickable(onClick = onBack)
            )
            Text(
                if (match == null) "Mérkőzés részletei" else buildString {
                    if (match.leagueCountry.isNotBlank()) append(match.leagueCountry).append(" · ")
                    append(match.leagueName)
                    if (upcoming) append(" · ").append(match.status)
                },
                modifier = Modifier.weight(1f),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (match != null) {
                Text(
                    if (match.isFavorite) "★" else "☆",
                    color = Color(0xFFFBBF24),
                    fontSize = 22.sp,
                    modifier = Modifier.padding(horizontal = 8.dp).clickable { onToggleFavorite(match.id) }
                )
            }
            Text("🎨", fontSize = 18.sp, modifier = Modifier.padding(horizontal = 6.dp).clickable(onClick = onColor))
        }
        if (match != null) {
            Text(
                SportStyle.caps(TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)),
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                fontStyle = SportStyle.fontStyle(),
                modifier = Modifier.padding(top = 6.dp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val h = match.homeScore
            val a = match.awayScore
            val sub = when {
                match.isLive && h != null && a != null -> "$h – $a · ${match.status}"
                finished && h != null && a != null -> "Végeredmény: $h – $a"
                else -> "Kezdés: ${match.status}"
            }
            if (sport && (match.isLive || finished) && h != null && a != null) {
                // sportos témánál óriás eredményjelző
                Text("$h : $a", color = if (skin != null) Color.White else pal.accent, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, modifier = Modifier.padding(top = 4.dp))
                Text(if (match.isLive) "● ${match.status}" else "Végeredmény", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            } else {
                Text(sub, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** Görgethető fül-pirulák a kártyás részletekben: (a fül sorszáma a részletek oldalon, felirat). */
@Composable
fun CardDetailTabs(selected: Int, tabs: List<Pair<Int, String>>, onSelect: (Int) -> Unit) {
    val pal = CardHomeSettings.palette
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tabs.forEach { (index, title) ->
            val on = index == selected
            Surface(
                modifier = Modifier.clickable { onSelect(index) },
                shape = SportStyle.shape(RoundedCornerShape(999.dp)),
                color = if (on) pal.selected else colors.cardBackground,
                shadowElevation = 1.dp
            ) {
                Text(
                    SportStyle.caps(title),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (on) pal.onSelected else colors.primaryText,
                    fontSize = 12.sp,
                    fontWeight = SportStyle.weight(FontWeight.SemiBold),
                    fontStyle = SportStyle.fontStyle(),
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================
// Csoportosított szorzók
// ============================================================

/**
 * Egy összecsukható szorzó-csoport kártya: fejléc (név + darabszám + ▾/▸), alatta a tartalom.
 * Ha [onHeaderClick] meg van adva, a fejléc nem nyit, hanem azt hívja (pl. kézi szorzó ablak).
 */
@Composable
private fun CardOddsGroup(
    title: String,
    countText: String,
    startOpen: Boolean,
    onHeaderClick: (() -> Unit)? = null,
    content: @Composable () -> Unit = {}
) {
    val pal = CardHomeSettings.palette
    val colors = LocalAppColors.current
    var open by remember { mutableStateOf(startOpen) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        shadowElevation = 1.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(pal.accent.copy(alpha = 0.14f))
                    .clickable { if (onHeaderClick != null) onHeaderClick() else open = !open }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, modifier = Modifier.weight(1f), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    if (onHeaderClick != null) "✍" else countText + if (open) " · ▾" else " · ▸",
                    color = pal.accent,
                    fontSize = 12.sp
                )
            }
            if (open && onHeaderClick == null) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp)) { content() }
            }
        }
    }
}

/** A kártyás meccs-részletek Szorzók füle: Népszerű 1X2 (piaci átlag + Tippmix + PRO), majd a piaccsoportok, végül a kézi szorzós szögletek / lapok. */
@Composable
fun CardGroupedOdds(match: Match, odds: OddsInfo?, loading: Boolean, onOpenSlip: (() -> Unit)?) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val slipStore = remember { SlipStore(context) }
    var slipVersion by remember { mutableStateOf(0) }
    val draft = remember(slipVersion) { slipStore.draft() }
    var manualOpen by remember { mutableStateOf(false) }

    if (manualOpen) {
        ManualOddsDialog(
            match = match,
            onDismiss = { manualOpen = false },
            onAdd = { market, outcome, odd ->
                manualOpen = false
                val added = addTippmixLeg(context, match, market, outcome, odd)
                Toast.makeText(
                    context,
                    if (added) "Szelvényre került (kézi szorzó): " + TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                    else "Nem fér a szelvényre",
                    Toast.LENGTH_SHORT
                ).show()
                slipVersion++
            }
        )
    }

    val extras = odds?.extraMarkets.orEmpty()
    val grouped = remember(odds) {
        // A pontos végeredménynek saját csoportja van
        (odds?.markets.orEmpty() + extras.filter { it.title != BetMarkets.CORRECT_MARKET }).groupBy { marketSection(it.title) }
            .mapValues { (_, list) -> MarketOrder.sort(list) { it.title } }
    }

    // Ahol van Tippmix szorzó, ott a StatPal piaci szorzók (átlag + piaccsoportok) csak zavarnának: elrejtjük őket.
    // Amíg a Tippmix még tölt, szintén rejtve marad, hogy ne villanjon fel és tűnjön el.
    val tmAvailable = remember { TippmixOddsService.available(context) }
    var tmState by remember(match.id) { mutableStateOf(TippmixOddsService.cached(match.id)) }
    LaunchedEffect(match.id) {
        if (tmAvailable && tmState == null) {
            tmState = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = false) }
        }
    }
    val hideStatpal = tmAvailable && (tmState == null || tmState?.hasAny == true)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardOddsGroup("Népszerű · 1X2", "3 sor", startOpen = true) {
            PopularBody(match, odds, showAverage = !hideStatpal) { slipVersion++ }
        }

        // A Tippmix / PRO részletes kártya (gólvonalak, G/G) rögtön a Népszerű alatt
        TippmixOddsCard(match = match, onAdded = { slipVersion++ })

        // Pontos végeredmény: a Tippmix szorzóival, ha ad ilyet; különben a StatPaléval
        val scoreBusy = loading || (tmAvailable && tmState == null)
        val scoreFrom = if (tmAvailable && tmState == null) null else remember(odds, tmState) { correctScoreSources(odds, tmState) }.firstOrNull()
        CardOddsGroup("Pontos végeredmény", scoreFrom?.name ?: if (scoreBusy) "töltés" else "nincs szorzó", startOpen = false) {
            if (tmAvailable && tmState == null) Text("Szorzók betöltése…", color = colors.secondaryText, fontSize = 13.sp)
            else CorrectScoreBody(match, odds, tmState, loading, slipVersion) { slipVersion++ }
        }

        // Fogadáskészítő: több kimenetel ugyanarról a meccsről egy szelvény-lábként; mindig az aktuális szorzókból
        // (Tippmix / PRO, ha van; különben StatPal)
        BetBuilderCard(
            match = match,
            markets = odds?.markets.orEmpty() + extras,
            slipStore = slipStore,
            onAdded = { slipVersion++ },
            onOpenSlip = onOpenSlip,
            tmOdds = tmState,
            collapsible = true
        )

        if (hideStatpal) {
            // StatPal piacok rejtve
        } else if (loading) {
            Text("Szorzók betöltése…", color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        } else if (odds == null || odds.markets.isEmpty()) {
            Text(
                "Ehhez a mérkőzéshez nincs elérhető piaci szorzó (a Tippmix és a kézi szorzó ettől még használható).",
                color = colors.secondaryText,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }

        MARKET_SECTIONS.forEach { section ->
            val list = if (hideStatpal) emptyList() else grouped[section].orEmpty()
            if (list.isEmpty()) return@forEach
            CardOddsGroup(
                title = section,
                countText = "${list.size} piac",
                startOpen = section == "Gólok"
            ) {
                list.forEachIndexed { index, market ->
                    if (index > 0) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = colors.divider.copy(alpha = 0.35f))
                        Spacer(Modifier.height(8.dp))
                    }
                    CompactMarket(
                        market = market,
                        match = match,
                        draft = draft,
                        onPick = { outcome, selected ->
                            pickPrematchOutcome(context, slipStore, match, market, outcome, selected)
                            slipVersion++
                        }
                    )
                }
            }
        }

        // Szöglet / büntetőlap: ha a szolgáltató nem ad piacot, kézi szorzóval
        if (hideStatpal || grouped["Szögletek"].isNullOrEmpty()) {
            CardOddsGroup("Szögletek · kézi szorzó", "✍", startOpen = false, onHeaderClick = { manualOpen = true })
        }
        if (hideStatpal || grouped["Büntetőlapok"].isNullOrEmpty()) {
            CardOddsGroup("Büntetőlapok · kézi szorzó", "✍", startOpen = false, onHeaderClick = { manualOpen = true })
        }
    }
}

@Composable
private fun PopularBody(match: Match, odds: OddsInfo?, showAverage: Boolean = true, onAdded: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val pal = CardHomeSettings.palette
    var state by remember { mutableStateOf<TippmixOdds?>(TippmixOddsService.cached(match.id)) }
    var loading by remember { mutableStateOf(false) }

    val avg: List<Double>? = remember(odds) {
        val m = odds?.markets?.firstOrNull { it.title.contains("1X2") }
            ?: odds?.markets?.firstOrNull { it.outcomes.size == 3 }
        m?.outcomes?.takeIf { it.size == 3 }?.map { it.average }
    }

    LaunchedEffect(match.id) {
        if (TippmixOddsService.available(context)) {
            loading = true
            state = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match, force = false) }
            loading = false
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.width(78.dp))
        listOf("1", "X", "2").forEach {
            Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, color = colors.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
    Spacer(Modifier.height(4.dp))
    if (showAverage) PopularRow("Piaci átlag", avg, colors.primaryText, null)
    val moveCtx = LocalContext.current
    val moves: List<Pair<Double, Double>?> = remember(match.id) {
        val pts = com.example.tippscores.data.local.OddsHistoryStore.points(moveCtx, match.id)
        listOf("Hazai", "Döntetlen", "Vendég").map { o ->
            fun v(p: com.example.tippscores.data.local.OddsPoint): Double? =
                p.odds.entries.firstOrNull { it.key.contains("1X2") && it.key.endsWith("|$o") }?.value
            val a = pts.firstNotNullOfOrNull { v(it) }
            val b = pts.asReversed().firstNotNullOfOrNull { v(it) }
            if (a != null && b != null && pts.size >= 2 && kotlin.math.abs(a - b) >= 0.005) a to b else null
        }
    }
    if (moves.any { it != null }) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Mozgás", modifier = Modifier.width(78.dp), color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
            moves.forEach { mv ->
                Text(
                    if (mv == null) "–" else fmt(mv.first) + (if (mv.second > mv.first) " ▲ " else " ▼ ") + fmt(mv.second),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    color = when {
                        mv == null -> colors.secondaryText
                        mv.second > mv.first -> Color(0xFF16A34A)
                        else -> Color(0xFFDC2626)
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
    val s = state
    val tm: TippmixBook? = s?.tippmix?.takeIf { it.x12 != null }
    val pro: TippmixBook? = s?.pro?.takeIf { it.x12 != null }
    val pick: (String, String, Double) -> Unit = { name, code, v ->
        val added = addTippmixLeg(context, match, X12_MARKET, code, v)
        Toast.makeText(
            context,
            if (added) "Szelvényre került ($name ${fmt(v)}): " + TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
            else "Nem fér a szelvényre",
            Toast.LENGTH_SHORT
        ).show()
        if (added) onAdded()
    }
    val codes = listOf("Hazai", "Döntetlen", "Vendég")
    if (pro != null) PopularRow("TippmixPRO", pro.x12, pal.accent) { i, v -> pick("PRO", codes[i], v) }
    if (tm != null) PopularRow("Tippmix", tm.x12, pal.accent) { i, v -> pick("Tippmix", codes[i], v) }
    if (tm == null && pro == null) {
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                !TippmixOddsService.available(context) -> "A Tippmix-szorzókhoz állítsd be a családi szervert."
                loading || s == null -> "Tippmix szorzók töltése…"
                s.status == "notfound" -> "Ehhez a meccshez nincs Tippmix adat."
                else -> "A Tippmix most nem adott 1X2 szorzót."
            },
            color = colors.secondaryText,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun PopularRow(name: String, values: List<Double>?, nameColor: Color, onPick: ((Int, Double) -> Unit)?) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(name, modifier = Modifier.width(78.dp), color = nameColor, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
        for (i in 0..2) {
            val v = values?.getOrNull(i)
            Surface(
                modifier = Modifier.weight(1f).then(if (v != null && onPick != null) Modifier.clickable { onPick(i, v) } else Modifier),
                shape = RoundedCornerShape(10.dp),
                color = colors.chipBackground
            ) {
                Text(
                    if (v != null) fmt(v) else "–",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    textAlign = TextAlign.Center,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

// ============================================================
// Alsó sáv
// ============================================================

/** A kártyás stílusú meccs-részletek alsó sávja: kézi szorzó és a szelvény (a készülő szelvény tippjeinek számával). */
@Composable
fun CardDetailBottomBar(match: Match, onOpenSlip: (() -> Unit)?) {
    val context = LocalContext.current
    val pal = CardHomeSettings.palette
    var manualOpen by remember { mutableStateOf(false) }
    var count by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            count = withContext(Dispatchers.Default) {
                try { SlipStore(context).draft().size } catch (_: Exception) { 0 }
            }
            delay(1000)
        }
    }

    if (manualOpen) {
        ManualOddsDialog(
            match = match,
            onDismiss = { manualOpen = false },
            onAdd = { market, outcome, odd ->
                manualOpen = false
                val added = addTippmixLeg(context, match, market, outcome, odd)
                Toast.makeText(
                    context,
                    if (added) "Szelvényre került (kézi szorzó): " + TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam)
                    else "Nem fér a szelvényre",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }

    Surface(color = pal.page, shadowElevation = 8.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f).clickable { manualOpen = true },
                shape = RoundedCornerShape(14.dp),
                color = pal.card,
                border = BorderStroke(1.dp, pal.accent)
            ) {
                Text(
                    "✍ Kézi szorzó",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    color = pal.accent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
            Surface(
                modifier = Modifier.weight(1f).then(if (onOpenSlip != null) Modifier.clickable { onOpenSlip() } else Modifier),
                shape = RoundedCornerShape(14.dp),
                color = pal.selected
            ) {
                Text(
                    "🎟 Szelvény ($count)",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    textAlign = TextAlign.Center,
                    color = pal.onSelected,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

/**
 * Egy piac kompakt chipekkel (a vázlat szerint): címke + szorzó, a kiválasztott kitöltve, a legvalószínűbb kimenetel szorzója színezve.
 * A kimenetelre koppintva a tipp a szelvényre kerül (vagy le onnan).
 */
@Composable
private fun CompactMarket(
    market: OddsMarket,
    match: Match,
    draft: List<SlipLeg>,
    onPick: (com.example.tippscores.data.model.OddsOutcome, Boolean) -> Unit
) {
    val colors = LocalAppColors.current
    val pal = CardHomeSettings.palette
    Text(market.title, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Spacer(Modifier.height(5.dp))
    val top = market.outcomes.maxByOrNull { it.probability }
    val sorted = MarketOrder.sortOutcomes(market.outcomes) { it.label }
    val perRow = if (sorted.size == 2) 2 else 3
    sorted.chunked(perRow).forEachIndexed { rowIndex, rowItems ->
        if (rowIndex > 0) Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            rowItems.forEach { outcome ->
                val legMarket = if (market.partMarket) BetMarkets.PART_SINGLE else market.title
                val pickable = market.partMarket ||
                    com.example.tippscores.data.local.SlipStore.evaluate(market.title, outcome.label, 1, 0) != null
                val selected = pickable && draft.any {
                    it.matchId == match.id && it.market == legMarket && it.outcome == outcome.label
                }
                val label = if (market.partMarket) outcome.label.substringAfter(": ", outcome.label) else outcome.label
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .background(if (selected) pal.selected else pal.tint, RoundedCornerShape(9.dp))
                        .then(if (pickable) Modifier.clickable { onPick(outcome, selected) } else Modifier)
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        label,
                        color = if (selected) pal.onSelected else pal.sub,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        fmt(outcome.best),
                        color = if (selected) pal.onSelected else if (outcome === top) pal.accent else pal.text,
                        fontSize = 13.sp,
                        fontWeight = if (selected || outcome === top) FontWeight.ExtraBold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
            repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
