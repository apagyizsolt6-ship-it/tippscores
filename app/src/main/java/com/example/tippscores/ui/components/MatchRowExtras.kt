package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SavedListView
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.LegTone
import com.example.tippscores.domain.ListStatus
import com.example.tippscores.domain.LiveSort
import com.example.tippscores.domain.OddsMove
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.domain.LiveSummary
import com.example.tippscores.domain.RowMarks
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

private val RowGood = Color(0xFF16A34A)
private val RowBad = Color(0xFFDC2626)
private val RowWarn = Color(0xFFD97706)

/** Egy meccssor kiegészítő adatai a listában. */
data class RowExtras(
    val marks: RowMarks = RowMarks(),
    val odds: ListOdds? = null,
    /** A szorzók mozgása az első látott értékhez képest (▲ / ▼ jelzés). */
    val oddsMove: OddsMove? = null,
    /** Hány perc a kezdésig (csak a mai, még nem kezdődött meccsnél). */
    val minutesToStart: Int? = null,
    val compact: Boolean = false,
    /** Ha nem null, a sor fölött kis bajnokság-felirat látszik (bajnokság szerint nem csoportosított nézetben). */
    val leagueLabel: String? = null,
    /** Tippmix–piac eltérés: (kimenetel indexe, %), ha a Tippmix szorzója érdemben magasabb a piacinál. */
    val edge: Pair<Int, Int>? = null
)

/** A hosszú nyomás menü műveletei. */
data class RowActions(
    val onTogglePin: (Match) -> Unit = {},
    /** Meccs, kimenetel neve (Hazai / Döntetlen / Vendég), szorzó. */
    val onAddLeg: (Match, String, Double) -> Unit = { _, _, _ -> },
    /** Kézzel beírt szorzóval a szelvényre (ha a listán nincs szorzó): meccs, piac, kimenetel, szorzó. */
    val onAddManualLeg: (Match, String, String, Double) -> Unit = { _, _, _, _ -> }
)

// ============================================================
// Jelvények és szorzók a soron
// ============================================================

/** Apró jelvények: szelvényen van (élőben színezve az állás szerint), értékes tipp, kitűzött. */
@Composable
fun RowBadges(marks: RowMarks, onSlipClick: (() -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (marks.onSlip) {
            val tint = when (marks.legTone) {
                LegTone.GOOD -> RowGood
                LegTone.BAD -> RowBad
                LegTone.MIXED -> RowWarn
                LegTone.NONE -> null
            }
            Text(
                "🎟",
                modifier = Modifier
                    .background(tint?.copy(alpha = 0.22f) ?: Color.Transparent, RoundedCornerShape(4.dp))
                    .then(if (onSlipClick != null) Modifier.clickable { onSlipClick() } else Modifier)
                    .padding(horizontal = 2.dp),
                fontSize = 10.sp
            )
        }
        if (marks.valueTip) Text("💎", fontSize = 10.sp)
        if (marks.pinned) Text("📌", fontSize = 10.sp)
        marks.clv?.let { clv ->
            Text(
                "CLV " + (if (clv >= 0) "+" else "") + String.format(Locale.US, "%.1f", clv * 100.0) + "%",
                color = if (clv >= 0) RowGood else RowBad,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun oddText(v: Double): String =
    if (v >= 10.0) String.format(Locale.US, "%.1f", v) else String.format(Locale.US, "%.2f", v)

/** Az 1 / X / 2 szorzók három kis cellában, a favorit kiemelve. */
/**
 * Az 1 / X / 2 szorzók a soron. [onClick]: koppintás (a Szorzók fül megnyitása);
 * [onLongClick]: hosszú nyomás egy szorzón (0 = hazai, 1 = döntetlen, 2 = vendég) – egyből a szelvényre.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RowOddsCells(
    odds: ListOdds,
    colors: AppColorScheme,
    move: OddsMove? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: ((Int) -> Unit)? = null,
    edge: Pair<Int, Int>? = null
) {
    val values = listOf("1" to odds.home, "X" to odds.draw, "2" to odds.away)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        // Forrásjelzés: T = Tippmix, P = TippmixPRO (üres: a StatPal szorzója)
        if (odds.src.isNotEmpty()) {
            Text(
                odds.src,
                modifier = Modifier.width(9.dp),
                color = ThemeSettings.accent,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
        values.forEachIndexed { index, (label, value) ->
            val fav = index == odds.favourite
            Column(
                modifier = Modifier
                    .width(32.dp)
                    .then(
                        if (onClick != null || onLongClick != null) {
                            Modifier.combinedClickable(
                                onClick = { onClick?.invoke() },
                                onLongClick = { onLongClick?.invoke(index) }
                            )
                        } else Modifier
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val dir = move?.at(index) ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, color = colors.tertiaryText, fontSize = 8.sp)
                    if (edge != null && edge.first == index) {
                        Text("+" + edge.second + "%", color = RowGood, fontSize = 7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    } else if (dir != 0) {
                        Text(
                            if (dir > 0) "▲" else "▼",
                            color = if (dir > 0) RowGood else RowBad,
                            fontSize = 7.sp
                        )
                    }
                }
                Text(
                    oddText(value),
                    color = if (fav) ThemeSettings.accent else colors.primaryText,
                    fontSize = 10.sp,
                    fontWeight = if (fav) FontWeight.ExtraBold else FontWeight.Medium,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Visszaszámláló a kezdésig, 3 órán belül; egy órán belül kiemelve. */
@Composable
fun RowCountdown(minutes: Int, colors: AppColorScheme) {
    if (minutes in 0..180) {
        Text(
            when {
                minutes <= 0 -> "most"
                minutes < 60 -> "$minutes p"
                minutes % 60 == 0 -> "${minutes / 60} ó"
                else -> "${minutes / 60} ó ${minutes % 60} p"
            },
            color = if (minutes <= 60) RowWarn else colors.tertiaryText,
            fontSize = 8.sp,
            fontWeight = if (minutes <= 60) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

// ============================================================
// Hosszú nyomás menü
// ============================================================

@Composable
fun MatchQuickMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    match: Match,
    extras: RowExtras,
    actions: RowActions,
    onOpen: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val manualOpen = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (manualOpen.value) {
        ManualOddsDialog(
            match = match,
            onDismiss = { manualOpen.value = false },
            onAdd = { market, outcome, odd ->
                manualOpen.value = false
                actions.onAddManualLeg(match, market, outcome, odd)
            }
        )
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Meccs megnyitása") }, onClick = { onDismiss(); onOpen() })
        DropdownMenuItem(
            text = { Text(if (match.isFavorite) "★ Levétel a kedvencekből" else "☆ Kedvencnek jelölés") },
            onClick = { onDismiss(); onToggleFavorite() }
        )
        DropdownMenuItem(
            text = { Text(if (extras.marks.pinned) "📌 Kitűzés megszüntetése" else "📌 Kitűzés az értesítési sávba") },
            onClick = { onDismiss(); actions.onTogglePin(match) }
        )
        val odds = extras.odds
        if (odds != null && !match.isLive) {
            listOf(
                Triple("Hazai", odds.home, "1"),
                Triple("Döntetlen", odds.draw, "X"),
                Triple("Vendég", odds.away, "2")
            ).forEach { (outcome, odd, label) ->
                DropdownMenuItem(
                    text = { Text("＋ Szelvényhez: $label @" + oddText(odd)) },
                    onClick = { onDismiss(); actions.onAddLeg(match, outcome, odd) }
                )
            }
        }
        if (!match.isLive && match.status.uppercase() != "FT" && match.status.uppercase() != "AET") {
            DropdownMenuItem(
                text = { Text("✍️ Szelvényhez kézi szorzóval") },
                onClick = { onDismiss(); manualOpen.value = true }
            )
        }
    }
}

/**
 * Egy kézi piac: címke a választón, a szelvény piacneve és a kimenetelek (címke, kimenetel-kód).
 * Ha a piacnak több vonala van (pl. szögletszám), a [lines] külön választósorban jelenik meg,
 * és a piacnév / kimenetelek a kiválasztott vonalból épülnek.
 */
private class ManualMarket(
    val label: String,
    val lines: List<String> = emptyList(),
    val defaultLine: Int = 0,
    val marketFn: (String) -> String,
    val outcomesFn: (String) -> List<Pair<String, String>>
)

private fun fixedMarket(label: String, market: String, outcomes: List<Pair<String, String>>) =
    ManualMarket(label, marketFn = { market }, outcomesFn = { outcomes })

private fun overUnder(line: String, what: String) = listOf(
    "$what $line felett" to "Több mint $line",
    "$what $line alatt" to "Kevesebb mint $line"
)

private val MANUAL_MARKETS = listOf(
    fixedMarket(
        "1X2", "Mérkőzés kimenetele (1X2)",
        listOf("1 – Hazai" to "Hazai", "X – Döntetlen" to "Döntetlen", "2 – Vendég" to "Vendég")
    ),
    fixedMarket(
        "G/G", "Mindkét csapat szerez gólt",
        listOf("Igen (G/G)" to "Igen", "Nem" to "Nem")
    ),
    fixedMarket(
        "G/G 2,5", com.example.tippscores.domain.BetMarkets.BUILDER,
        listOf(
            "G/G igen + 2,5 felett" to "Igen + Több mint 2,5",
            "G/G igen + 2,5 alatt" to "Igen + Kevesebb mint 2,5",
            "G/G nem + 2,5 felett" to "Nem + Több mint 2,5",
            "G/G nem + 2,5 alatt" to "Nem + Kevesebb mint 2,5"
        )
    ),
    fixedMarket(
        "G/G 3,5", com.example.tippscores.domain.BetMarkets.BUILDER,
        listOf(
            "G/G igen + 3,5 felett" to "Igen + Több mint 3,5",
            "G/G igen + 3,5 alatt" to "Igen + Kevesebb mint 3,5",
            "G/G nem + 3,5 felett" to "Nem + Több mint 3,5",
            "G/G nem + 3,5 alatt" to "Nem + Kevesebb mint 3,5"
        )
    ),
    fixedMarket(
        "2,5 gólos", "Gólok száma (2,5)",
        listOf("2,5 felett" to "Több mint 2,5", "2,5 alatt" to "Kevesebb mint 2,5")
    ),
    fixedMarket(
        "3,5 gólos", "Gólszám 3,5",
        listOf("3,5 felett" to "Több mint 3,5", "3,5 alatt" to "Kevesebb mint 3,5")
    ),
    // Több gólvonal: 6,5-ig és fölé (a kiértékelés a Gólszám vonalpiaccal automatikus)
    ManualMarket(
        "Gólszám (több vonal)",
        lines = listOf("0,5", "1,5", "4,5", "5,5", "6,5", "7,5"), defaultLine = 3,
        marketFn = { line -> com.example.tippscores.domain.BetMarkets.LINE_PREFIX + line },
        outcomesFn = { line -> overUnder(line, "Gól") }
    ),
    fixedMarket(
        "Gólsáv", com.example.tippscores.domain.BetMarkets.PART_SINGLE,
        com.example.tippscores.domain.BetMarkets.RANGES.map { it.removePrefix("Gólszám: ") to it }
    ),
    ManualMarket(
        "Szögletek",
        lines = listOf("6,5", "7,5", "8,5", "9,5", "10,5", "11,5", "12,5", "13,5"), defaultLine = 3,
        marketFn = { com.example.tippscores.domain.BetMarkets.CORNER_MARKET },
        outcomesFn = { line -> overUnder(line, "Szöglet") }
    ),
    ManualMarket(
        "Büntetőlapok",
        lines = listOf("1,5", "2,5", "3,5", "4,5", "5,5", "6,5"), defaultLine = 2,
        marketFn = { com.example.tippscores.domain.BetMarkets.CARD_MARKET },
        outcomesFn = { line -> overUnder(line, "Lap") }
    )
)

/** Kézi szorzó: ha a listán nincs szorzó, a választott piac egyik kimeneteléhez beírod az iroda szorzóját. */
@Composable
internal fun ManualOddsDialog(
    match: Match,
    onDismiss: () -> Unit,
    onAdd: (String, String, Double) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val colors = com.example.tippscores.ui.theme.LocalAppColors.current
    val selected = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0) }
    val mk = MANUAL_MARKETS[selected.value]
    val lineIdx = androidx.compose.runtime.remember(selected.value) {
        androidx.compose.runtime.mutableStateOf(mk.defaultLine)
    }
    val lineText = mk.lines.getOrNull(lineIdx.value) ?: ""
    val marketName = mk.marketFn(lineText)
    val outcomeList = mk.outcomesFn(lineText)
    val texts = androidx.compose.runtime.remember(selected.value, lineIdx.value) {
        List(4) { androidx.compose.runtime.mutableStateOf("") }
    }
    // Tippmix / TippmixPRO szorzók a családi szerverről (ha be van állítva): koppintással a mezőbe kerülnek
    val tm = androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<com.example.tippscores.data.repository.TippmixOdds?>(
            com.example.tippscores.data.repository.TippmixOddsService.cached(match.id)
        )
    }
    val tmAvailable = com.example.tippscores.data.repository.TippmixOddsService.available(context)
    androidx.compose.runtime.LaunchedEffect(match.id) {
        if (tmAvailable) {
            tm.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.tippscores.data.repository.TippmixOddsService.get(context, match)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kézi szorzó", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    TeamNames.display(match.homeTeam) + " – " + TeamNames.display(match.awayTeam),
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MANUAL_MARKETS.forEachIndexed { i, m ->
                        RowChip(m.label, i == selected.value, colors) { selected.value = i }
                    }
                }
                if (mk.lines.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        mk.lines.forEachIndexed { i, l ->
                            RowChip(l, i == lineIdx.value, colors) { lineIdx.value = i }
                        }
                    }
                }
                Text("Írd be az iroda szorzóját, és nyomd meg a ＋ gombot a választott kimenetelnél.", fontSize = 11.sp)
                if (tmAvailable) {
                    val st = tm.value
                    val note = when {
                        st == null -> "Tippmix szorzók töltése…"
                        st.status == "notfound" -> "Ehhez a meccshez nincs Tippmix adat."
                        st.status == "error" -> "Tippmix lekérés sikertelen: " + st.message
                        st.status == "pending" || st.status == "budget" -> "A Tippmix szorzók most nem elérhetők."
                        !st.hasAny -> "A Tippmix nem adott szorzót ehhez a meccshez."
                        else -> null
                    }
                    if (note != null) Text(note, fontSize = 10.sp, color = Color.Gray)
                }
                outcomeList.forEachIndexed { i, (label, code) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedTextField(
                            value = texts[i].value,
                            onValueChange = { texts[i].value = it.take(7) },
                            modifier = Modifier.weight(1f),
                            label = { Text(label, maxLines = 1, fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                            )
                        )
                        TextButton(onClick = {
                            val odd = texts[i].value.trim().replace(',', '.').toDoubleOrNull()
                            if (odd == null || odd < 1.01 || odd > 1000.0) {
                                android.widget.Toast.makeText(
                                    context, "Adj meg érvényes szorzót (1,01 – 1000)", android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                com.example.tippscores.data.local.RecentOdds.add(context, odd)
                                onAdd(marketName, code, odd)
                            }
                        }) { Text("＋", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
                    }
                    val st = tm.value
                    val tmVals = listOf("PRO" to st?.pro, "Tippmix" to st?.tippmix).mapNotNull { (n, b) ->
                        b?.valueFor(marketName, code)?.let { v -> n to v }
                    }
                    if (tmVals.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            tmVals.forEach { (n, v) ->
                                Surface(
                                    modifier = Modifier.clickable { texts[i].value = String.format(Locale.US, "%.2f", v) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = ThemeSettings.accent.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        n + " " + oddText(v),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        color = ThemeSettings.accent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Bezár") } }
    )
}

// ============================================================
// Szűrő- és rendezősor, élő összefoglaló
// ============================================================

@Composable
private fun RowChip(text: String, selected: Boolean, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) ThemeSettings.accent else colors.cardBackground
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (selected) Color.White else colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

/** Állapot-szűrő chipek (számlálóval) és a „Következő” ugrás gomb. */
@Composable
fun ListStatusChips(
    selected: ListStatus,
    counts: Map<ListStatus, Int>,
    colors: AppColorScheme,
    onSelect: (ListStatus) -> Unit,
    onJump: (() -> Unit)?,
    showOdds: Boolean,
    compact: Boolean,
    onToggleOdds: () -> Unit,
    onToggleCompact: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListStatus.values().forEach { s ->
            val n = counts[s] ?: 0
            RowChip(
                text = if (s == ListStatus.ALL) s.label else "${s.label} $n",
                selected = selected == s,
                colors = colors,
                onClick = { onSelect(s) }
            )
        }
        if (onJump != null) {
            RowChip(text = "⏭ Következő", selected = false, colors = colors, onClick = onJump)
        }
        RowChip(text = "📊 Szorzók", selected = showOdds, colors = colors, onClick = onToggleOdds)
        RowChip(text = "☰ Kompakt", selected = compact, colors = colors, onClick = onToggleCompact)
    }
}

/** Az Élő fül rendezése. */
@Composable
fun LiveSortChips(selected: LiveSort, colors: AppColorScheme, onSelect: (LiveSort) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Rendezés:", color = colors.tertiaryText, fontSize = 11.sp)
        LiveSort.values().forEach { s ->
            RowChip(text = s.label, selected = selected == s, colors = colors, onClick = { onSelect(s) })
        }
    }
}

/** Az Élő fül összefoglalója: élő meccsek, mai gólok és a szelvényeid állása. */
@Composable
fun LiveSummaryBar(summary: LiveSummary, open: OpenSummary?, colors: AppColorScheme) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SummaryCell("🔴 Élő meccs", "${summary.live}", colors.primaryText, colors, Modifier.weight(1f))
            SummaryCell("⚽ Mai gól", "${summary.goals}", colors.primaryText, colors, Modifier.weight(1f))
            if (open != null && open.stake > 0.0) {
                SummaryCell("🎟 Játékban", signedlessFt(open.stake), colors.primaryText, colors, Modifier.weight(1.3f))
                if (open.started) {
                    val tone = when {
                        open.current >= open.stake - 0.5 -> RowGood
                        open.current > 0.0 -> RowWarn
                        else -> RowBad
                    }
                    SummaryCell("Most állás", signedlessFt(open.current), tone, colors, Modifier.weight(1.3f))
                }
            }
        }
    }
}

private fun signedlessFt(v: Double): String =
    String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"

@Composable
private fun SummaryCell(label: String, value: String, valueColor: Color, colors: AppColorScheme, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, color = colors.tertiaryText, fontSize = 10.sp, maxLines = 1)
        Text(
            value,
            modifier = Modifier.padding(top = 2.dp),
            color = valueColor,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp,
            maxLines = 1
        )
    }
}

/** A meccs szelvény-lábai és azok élő állása (a 🎟 jelvényre koppintva). */
@Composable
fun RowSlipDialog(match: Match, marks: RowMarks, colors: AppColorScheme, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("🎟 ${TeamNames.display(match.homeTeam)} – ${TeamNames.display(match.awayTeam)}", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        },
        text = {
            Column {
                val h = match.homeScore
                val a = match.awayScore
                if (match.isLive && h != null && a != null) {
                    Text("Állás: $h–$a", color = colors.secondaryText, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                }
                marks.legs.forEach { leg ->
                    val state = if (match.isLive && h != null && a != null) {
                        SlipLive.state(leg.market, leg.outcome, h, a, false)
                    } else {
                        null
                    }
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(
                            leg.outcome + " @" + oddText(leg.odd),
                            color = colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(leg.market, color = colors.tertiaryText, fontSize = 10.sp)
                        Text(
                            state?.label ?: "A meccs még nem kezdődött el, vagy nincs élő állás.",
                            color = when (state) {
                                LegLive.WON, LegLive.WINNING -> RowGood
                                LegLive.LOST, LegLive.LOSING -> RowBad
                                null -> colors.secondaryText
                            },
                            fontSize = 11.sp
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Bezár") } }
    )
}

/** Mentett nézetek: egy koppintással előhívható állapotszűrő + bajnokság; a 💾 az aktuálisat menti. */
@Composable
fun SavedListViewsRow(
    views: List<SavedListView>,
    colors: AppColorScheme,
    canSave: Boolean,
    onSaveCurrent: () -> Unit,
    onApply: (SavedListView) -> Unit,
    onDelete: (SavedListView) -> Unit
) {
    if (views.isNotEmpty() || canSave) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (canSave) RowChip(text = "💾 Nézet mentése", selected = false, colors = colors, onClick = onSaveCurrent)
            views.forEach { view ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RowChip(text = view.name, selected = false, colors = colors, onClick = { onApply(view) })
                    Text(
                        "✕",
                        modifier = Modifier
                            .clickable { onDelete(view) }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}
