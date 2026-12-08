package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BuilderComboStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.OddsMarket
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Egy választható rész a felületen. [part] a szelvénybe kerülő kód, [label] a megjelenített felirat. */
private class BuilderOption(val part: String, val label: String, val hint: String)

private class BuilderMarket(
    val title: String,
    val options: List<BuilderOption>,
    /** A "Több" és a "Kevesebb" oldalból is választható egy-egy. */
    val split: Boolean,
    val modelOnly: Boolean
) {
    fun groupOf(part: String): String =
        if (split) title + (if (part.contains("Több mint")) "↑" else "↓") else title
}

private class BuilderData(
    val lambdas: BuilderLambdas,
    val counts: BetMarkets.Counts?,
    val grid: Array<DoubleArray>,
    val extraMarkets: List<BuilderMarket>,
    val suggestions: List<BetMarkets.Suggestion>
)

/** Tippmix-szerű csoportosítás: Végkimenetel, Gólok, Szögletek, Büntetőlapok. */
private fun sectionOf(title: String): String = when {
    title.contains("1X2") || title.contains("Kétesélyes") || title.contains("Nyerési különbség") -> "Végkimenetel"
    title.startsWith("Szögletek") || title.contains("szögletei") -> "Szögletek"
    title.startsWith("Büntetőlapok") || title.contains("büntetőlapjai") -> "Büntetőlapok"
    else -> "Gólok"
}

private val SECTION_ORDER = listOf("Végkimenetel", "Gólok", "Szögletek", "Büntetőlapok")

private fun pct(p: Double): String = String.format(Locale.US, "%.0f", p * 100) + "%"

/**
 * Fogadáskészítő: több kimenetel ugyanarról a meccsről egyetlen szelvény-lábként.
 * A közös esélyt a gólok eloszlásából számoljuk (nem a szorzók szorzata, mert a kimenetelek összefüggnek),
 * a szorzót pedig a fogadóiroda valós ajánlata szerint kell megadni (a becslés csak kiindulás).
 * A szöglet- és lapszám a gólokkal függetlennek vett közelítés, a letöltött bajnoki statisztikából.
 */
@Composable
fun BetBuilderCard(
    match: Match,
    markets: List<OddsMarket>,
    slipStore: SlipStore,
    onAdded: () -> Unit,
    onOpenSlip: (() -> Unit)? = null
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val accent = ThemeSettings.accent

    // A szorzóval rendelkező (fogadóirodai) piacok
    val feedMarkets = remember(markets) {
        // A félidős piacok csak egyes tippként tehetők fel (a fogadáskészítő a teljes meccs eredményéből számol)
        markets.filter { m -> m.outcomes.none { BetMarkets.isHalfPart(it.label) } }.map { m ->
            BuilderMarket(
                title = m.title,
                options = m.outcomes.map { o ->
                    BuilderOption(o.label, o.label.substringAfter(": ", o.label), String.format(Locale.US, "%.2f", o.average))
                },
                split = false,
                modelOnly = false
            )
        }
    }

    // Stabil kulcs: a piaclista tartalma (nem a példány), hogy ne induljon újra minden újrarajzoláskor
    val marketsKey = remember(markets) { markets.joinToString("|") { it.title + ":" + it.outcomes.size } }
    val data by produceState<BuilderData?>(null, match.id, marketsKey) {
        // 1. lépés (gyors): a közös esélyhez szükséges alapok; hiba esetén is van érték (általános átlagok)
        val quick = withContext(Dispatchers.Default) {
            try {
                val lam = BuilderModel.lambdas(context, match, markets)
                val counts = BuilderModel.counts(context, match)
                BuilderData(lam, counts, BetMarkets.scoreGrid(lam.home, lam.away), emptyList(), emptyList())
            } catch (_: Exception) {
                val lam = BuilderLambdas(1.45, 1.15, false)
                BuilderData(lam, BetMarkets.Counts.DEFAULT, BetMarkets.scoreGrid(lam.home, lam.away), emptyList(), emptyList())
            }
        }
        value = quick
        // 2. lépés: a modell-piacok és a javaslatok (ha ez hibázik vagy lassú, a szelvény akkor is összerakható)
        value = withContext(Dispatchers.Default) {
            try {
                val lam = quick.lambdas
                val counts = quick.counts
                val extra = BetMarkets.modelMarkets(lam.home, lam.away, counts).map { mm ->
                    BuilderMarket(
                        title = mm.title,
                        options = mm.options.map { o ->
                            BuilderOption(o.part, o.part.substringAfter(": ", o.part), pct(o.probability))
                        },
                        split = mm.splitByDirection,
                        modelOnly = true
                    )
                }
                // Javaslatok: a fogadóirodai és a modell-részekből (szöglet/lap is)
                val sugg = ArrayList<BetMarkets.SuggestOption>()
                markets.filter { !it.partMarket }.forEach { m -> m.outcomes.forEach { o -> sugg += BetMarkets.SuggestOption(m.title, o.label) } }
                BetMarkets.modelMarkets(lam.home, lam.away, null).forEach { mm ->
                    val bm = BuilderMarket(mm.title, emptyList(), mm.splitByDirection, true)
                    mm.options.forEach { o -> sugg += BetMarkets.SuggestOption(bm.groupOf(o.part), o.part) }
                }
                if (counts != null) {
                    BetMarkets.modelMarkets(lam.home, lam.away, counts)
                        .filter { sectionOf(it.title).let { sec -> sec == "Szögletek" || sec == "Büntetőlapok" } }
                        .forEach { mm ->
                            val bm = BuilderMarket(mm.title, emptyList(), mm.splitByDirection, true)
                            mm.options.drop(2).take(6).forEach { o -> sugg += BetMarkets.SuggestOption(bm.groupOf(o.part), o.part) }
                        }
                }
                BuilderData(lam, counts, quick.grid, extra, BetMarkets.suggestions(sugg.take(120), lam.home, lam.away, counts))
            } catch (_: Exception) {
                quick
            }
        }
    }

    // A modell-részek közül kiesnek azok, amelyekre a szolgáltatótól valódi szorzó van
    val feedParts = remember(feedMarkets) { feedMarkets.flatMap { m -> m.options.map { it.part } }.toSet() }
    val modelExtras = remember(data, feedParts) {
        (data?.extraMarkets ?: emptyList()).mapNotNull { m ->
            val opts = m.options.filter { it.part !in feedParts }
            if (opts.isEmpty()) null else BuilderMarket(m.title, opts, m.split, m.modelOnly)
        }
    }
    val allMarkets = feedMarkets + modelExtras

    // (csoport, rész) párok; csoportonként egy kimenetel választható
    val picked = remember(match.id) { mutableStateListOf<Pair<String, String>>() }
    var customOdd by remember(match.id) { mutableStateOf<String?>(null) }
    var added by remember(match.id) { mutableStateOf(false) }
    var showModel by remember(match.id) { mutableStateOf(false) }
    // A szakaszok nyitása/zárása (alapból zárt; ahol van kiválasztott rész, az nyitva marad)
    val sectionOpen = remember(match.id) { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    var notice by remember(match.id) { mutableStateOf<String?>(null) }
    val comboStore = remember { BuilderComboStore(context) }
    var comboVersion by remember { mutableStateOf(0) }
    val savedCombos = remember(comboVersion) { comboStore.all() }
    // Tippmix-szabály: egy szelvényen legfeljebb 4 fogadáskészítős meccs lehet
    val otherBuilders = slipStore.builderLegsExcept(match.id)
    val slotsFull = otherBuilders >= BetMarkets.MAX_BUILDER_LEGS

    val parts = picked.map { it.second }
    val feasible = parts.size < BetMarkets.MIN_PARTS || BetMarkets.feasible(parts)
    val d = data
    val probability = if (d != null && parts.isNotEmpty() && feasible) {
        BetMarkets.jointProbability(parts, d.grid, d.counts)
    } else null
    val estimate = if (parts.size >= BetMarkets.MIN_PARTS) probability?.let { BetMarkets.estimatedOdd(it) } else null
    val oddText = customOdd ?: estimate?.let { String.format(Locale.US, "%.2f", it) } ?: ""
    val odd = oddText.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.01..1000.0 }
    val canAdd = parts.size >= BetMarkets.MIN_PARTS && feasible && odd != null && probability != null &&
        probability > 0.0 && !slotsFull

    fun toggle(group: String, part: String) {
        added = false
        customOdd = null
        // Azonos fajtájú (szöglet/lap), de eltérő egységű (összes/hazai/vendég) rész nem keverhető:
        // ezek összefüggenek, a közös esély pontatlan lenne
        BetMarkets.countKindUnit(part)?.let { (kind, unit) ->
            picked.removeAll { (g, p) ->
                g != group && BetMarkets.countKindUnit(p)?.let { it.first == kind && it.second != unit } == true
            }
        }
        val i = picked.indexOfFirst { it.first == group }
        if (i >= 0) {
            val wasSame = picked[i].second == part
            picked.removeAt(i)
            if (!wasSame && picked.size < BetMarkets.MAX_PARTS) picked.add(group to part)
        } else if (picked.size < BetMarkets.MAX_PARTS) {
            picked.add(group to part)
        }
    }

    @Composable
    fun Chip(selected: Boolean, text: String, onClick: () -> Unit) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (selected) accent else colors.cardBackground,
            border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.6f)),
            modifier = Modifier.clickable { onClick() }
        ) {
            Text(
                text,
                color = if (selected) Color.White else colors.primaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🧩 Fogadáskészítő", color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(
                "Válassz ki ${BetMarkets.MIN_PARTS}–${BetMarkets.MAX_PARTS} kimenetelt ebből a meccsből (mint a Tippmixnél). " +
                    "Egyetlen lábként kerül a szelvényre, a közös esély a gólok eloszlásából számolódik.",
                color = colors.tertiaryText, fontSize = 10.sp
            )

            // Mentett kombók: erre a meccsre egy koppintással
            if (savedCombos.isNotEmpty() && picked.isEmpty()) {
                Text("🧩 Mentett kombóim", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                savedCombos.forEach { combo ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            combo.parts.joinToString(" + "),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    // A szöglet/lap a statisztikától függetlenül is játszható (általános átlaggal számol)
                                    notice = null
                                    added = false
                                    customOdd = null
                                    picked.clear()
                                    combo.parts.forEach { part ->
                                        val mk = allMarkets.firstOrNull { m -> m.options.any { it.part == part } }
                                        picked.add((mk?.groupOf(part) ?: part) to part)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            color = colors.primaryText, fontSize = 12.sp
                        )
                        Text(
                            "🗑",
                            modifier = Modifier.clickable {
                                comboStore.delete(combo.id)
                                comboVersion++
                            }.padding(6.dp),
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // Javasolt kombók
            val suggestions = d?.suggestions.orEmpty()
            if (suggestions.isNotEmpty() && picked.isEmpty()) {
                Text("💡 Javasolt kombók (modell szerint)", color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                suggestions.forEach { sg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.chipBackground.copy(alpha = 0.7f))
                            .clickable {
                                added = false
                                customOdd = null
                                picked.clear()
                                sg.parts.forEach { part ->
                                    val mk = allMarkets.firstOrNull { m -> m.options.any { it.part == part } }
                                    picked.add((mk?.groupOf(part) ?: part) to part)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            sg.parts.joinToString(" + "),
                            modifier = Modifier.weight(1f),
                            color = colors.primaryText, fontSize = 12.sp
                        )
                        Text(
                            pct(sg.probability) + " · ~" + String.format(Locale.US, "%.2f", BetMarkets.estimatedOdd(sg.probability)),
                            color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Piacok Tippmix-szerű csoportokban; a modell-only részek a kapcsoló mögött
            val extras = modelExtras
            val visible = feedMarkets + (if (showModel) extras else emptyList())
            SECTION_ORDER.forEach { section ->
                val inSection = MarketOrder.sort(visible.filter { sectionOf(it.title) == section }) { it.title }
                if (inSection.isNotEmpty()) {
                    val hasPicked = inSection.any { m -> m.options.any { o -> picked.any { it.second == o.part } } }
                    val open = sectionOpen[section] ?: hasPicked
                    MarketSectionHeader(
                        title = section,
                        count = inSection.size,
                        open = open,
                        colors = colors,
                        onToggle = { sectionOpen[section] = !open }
                    )
                    if (open) inSection.forEachIndexed { marketIndex, market ->
                        if (marketIndex > 0) {
                            androidx.compose.material3.HorizontalDivider(color = colors.divider.copy(alpha = 0.35f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                modifier = Modifier.width(4.dp).height(16.dp),
                                shape = RoundedCornerShape(2.dp),
                                color = accent
                            ) {}
                            Spacer(Modifier.width(8.dp))
                            Text(market.title, color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                        val sortedOptions = MarketOrder.sortOutcomes(market.options) { it.label }
                        val perRow = if (sortedOptions.size == 2 || sortedOptions.size == 4) 2 else 3
                        sortedOptions.chunked(perRow).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowItems.forEach { o ->
                                    val g = market.groupOf(o.part)
                                    ChipCard(
                                        modifier = Modifier.weight(1f),
                                        label = o.label,
                                        mainText = o.hint,
                                        subText = null,
                                        bestText = null,
                                        isTop = false,
                                        selected = picked.any { it.first == g && it.second == o.part },
                                        pickable = true,
                                        colors = colors,
                                        onClick = { toggle(g, o.part) }
                                    )
                                }
                                repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            if (extras.isNotEmpty()) {
                Text(
                    if (showModel) "▾ Több rész (modell): csapatgólok, páros/páratlan, pontos gólszám, csapat-szöglet/büntetőlap"
                    else "▸ Több rész (modell): csapatgólok, páros/páratlan, pontos gólszám, csapat-szöglet/büntetőlap",
                    color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clickable { showModel = !showModel }.padding(vertical = 4.dp)
                )
                if (showModel) {
                    Text(
                        "Ezekhez nincs fogadóirodai szorzó az adatforrásban: a % a modell becslése, a szorzót te adod meg.",
                        color = colors.tertiaryText, fontSize = 10.sp
                    )
                    if (d != null && d.counts?.fallback == true) {
                        Text(
                            "Szöglet és lap: ehhez a bajnoksághoz nincs letöltött statisztika, ezért általános átlaggal számol (szöglet ~10, büntetőpont ~4 meccsenként). A szorzót te adod meg.",
                            color = colors.tertiaryText, fontSize = 10.sp
                        )
                    }
                }
            }

            if (picked.isNotEmpty()) {
                Text(
                    "Választott: " + parts.joinToString(" + "),
                    color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                )
                if (parts.any { BetMarkets.isCountPart(it) }) {
                    Text(
                        "A szöglet és a lap a gólokkal és egymással függetlennek vett közelítés; a büntetőlap Tippmix-szerint: sárga 1, piros 2, sárga majd piros 3 pont. " +
                            "A szelvény a letöltött meccsstatisztikából értékelődik ki, vagy kézzel megadhatod.",
                        color = colors.tertiaryText, fontSize = 10.sp
                    )
                }
            }

            if (parts.size >= BetMarkets.MIN_PARTS) {
                if (!feasible) {
                    Text(
                        "Ez a kombináció nem teljesülhet egyszerre (kizárják egymást).",
                        color = Color(0xFFE53935), fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                } else if (probability != null) {
                    Text(
                        "Közös esély: " + String.format(Locale.US, "%.1f", probability * 100) + "%" +
                            if (d?.lambdas?.fromModel == true) " (modell)" else " (a piac árazásából illesztve)",
                        color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Becsült szorzó: " + String.format(Locale.US, "%.2f", estimate ?: 0.0) +
                            ". Írd át a fogadóirodád valós fogadáskészítő-szorzójára!",
                        color = colors.tertiaryText, fontSize = 10.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Szorzó", color = colors.tertiaryText, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = oddText,
                        onValueChange = { customOdd = it.replace(',', '.') },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(110.dp)
                    )
                }
                OddQuickRow(onPick = { customOdd = it }, version = comboVersion)
                if (probability != null && odd != null && probability > 0.0) {
                    val value = probability * odd - 1.0
                    Text(
                        "Fair szorzó: " + String.format(Locale.US, "%.2f", 1.0 / probability) +
                            " · érték: " + (if (value >= 0) "+" else "") + String.format(Locale.US, "%.1f", value * 100) + "%",
                        color = if (value >= 0.0) Color(0xFF16A34A) else colors.tertiaryText,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (slotsFull) {
                Text(
                    "Már ${BetMarkets.MAX_BUILDER_LEGS} fogadáskészítős meccs van a szelvényen (Tippmix-szabály). " +
                        "Vegyél le egyet, ha erre a meccsre is fogadáskészítőt szeretnél.",
                    color = Color(0xFFE53935), fontSize = 11.sp
                )
            }
            notice?.let { Text(it, color = Color(0xFFE53935), fontSize = 11.sp) }

            if (parts.size >= BetMarkets.MIN_PARTS && feasible) {
                Text(
                    "💾 Mentés kombóként",
                    color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        val saved = comboStore.save(parts)
                        comboVersion++
                        notice = if (saved != null) null else "A kombót nem sikerült elmenteni."
                    }.padding(vertical = 4.dp)
                )
            }

            Button(
                enabled = canAdd,
                onClick = {
                    val p = probability ?: return@Button
                    val o = odd ?: return@Button
                    com.example.tippscores.data.local.RecentOdds.add(context, o)
                    val lam = d?.lambdas
                    val ok = slipStore.addToDraft(
                        SlipLeg(
                            matchId = match.id,
                            homeTeam = match.homeTeam,
                            awayTeam = match.awayTeam,
                            leagueName = match.leagueName,
                            market = BetMarkets.BUILDER,
                            outcome = parts.joinToString(BetMarkets.PART_SEP),
                            odd = o,
                            modelProb = p,
                            marketProb = (1.0 / o).coerceIn(0.0, 1.0),
                            // A várható gólok (λ) az élő esély számításához
                            allOdds = lam?.let {
                                "λh=" + String.format(Locale.US, "%.3f", it.home) + ";λa=" + String.format(Locale.US, "%.3f", it.away)
                            },
                            manual = lam?.fromModel != true
                        )
                    )
                    if (ok) {
                        added = true
                        notice = null
                        onAdded()
                    } else {
                        notice = "Nem fér több fogadáskészítős meccs a szelvényre."
                    }
                }
            ) { Text(if (added) "✓ Szelvényen" else "🎟 Szelvényre (${parts.size} tipp)") }
            if (added && onOpenSlip != null) {
                Spacer(Modifier.height(6.dp))
                SlipJumpChip("🎟 Szelvényem megnyitása  ➜", onOpenSlip, fill = true)
            }
            Spacer(Modifier.height(2.dp))
        }
    }
}
