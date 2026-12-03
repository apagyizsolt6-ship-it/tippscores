package com.example.tippscores.ui.components

import com.example.tippscores.ui.theme.ThemeSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.SlipAssistant
import com.example.tippscores.domain.toSlipLeg
import com.example.tippscores.domain.RiskGuard
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.SlipTemplateStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.util.CardRow
import com.example.tippscores.data.util.ShareCard
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.SlipAnalyzer
import com.example.tippscores.domain.SlipChecker
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.domain.SystemBets
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.LocalAppColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val Accent: Color get() = ThemeSettings.accent
private val Good = Color(0xFF16A34A)
private val Bad = Color(0xFFDC2626)
private val Pending = Color(0xFF6B7280)

/**
 * Szelvény-építő: a kiválasztott tippekből kombinált szelvény (kombinált szorzó, esély,
 * várható hozam). A leadott szelvények a meccsek végén automatikusan kiértékelődnek.
 */
@Composable
fun SlipTab(
    matches: List<Match>,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val store = remember { SlipStore(context) }
    val bankrollStore = remember { BankrollStore(context) }
    var bankrollVersion by remember { mutableStateOf(0) }

    var localVersion by remember { mutableStateOf(0) }
    // rememberSaveable: fülváltáskor megmarad a tét, a megerősítő ablak és a kiválasztott rendszer
    var stakeText by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(com.example.tippscores.data.local.QuickStake.last(context).toString())
    }
    var confirmPlace by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var selectedSystem by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var historyFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    var expandedRaw by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var toolsOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var tagFilter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var deletedSlip by remember { mutableStateOf<Slip?>(null) }
    var celebrateSlip by remember { mutableStateOf<Slip?>(null) }
    var editingSlip by remember { mutableStateOf<Slip?>(null) }

    // Az Áttekintőn előválasztott tét (egyszer) átvétele
    LaunchedEffect(Unit) {
        com.example.tippscores.data.local.QuickStake.takePending(context)?.let { stakeText = it.toString() }
    }

    // Megnyitáskor a már lezárult meccsek kiértékelése
    LaunchedEffect(matches) {
        if (store.settleFrom(matches)) localVersion++
    }

    val draft = remember(slipVersion, localVersion) { store.draft() }
    val slips = remember(slipVersion, localVersion) { store.slips() }
    val stats = remember(slipVersion, localVersion) { store.stats() }

    fun changed() {
        localVersion++
        onSlipChanged()
    }

    // Sablonok és szelvény-másolás
    val templateStore = remember { SlipTemplateStore(context) }
    var templateVersion by remember { mutableStateOf(0) }
    var infoMessage by remember { mutableStateOf<String?>(null) }
    val templates = remember(templateVersion) { templateStore.all() }

    /** A lábak közül csak a még nem kezdődött, a mai listában szereplő meccsek kerülnek a piszkozatra. */
    fun loadLegs(legs: List<SlipLeg>) {
        var added = 0
        legs.forEach { leg ->
            val m = matches.firstOrNull { it.id == leg.matchId }
            val playable = m != null && !m.isLive &&
                !com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status)
            if (playable) {
                store.addToDraft(leg.copy(won = null))
                added++
            }
        }
        infoMessage = when {
            added == 0 -> "Egyik meccs sem játszható már (elkezdődött, lejátszották, vagy nincs a mai listában)."
            added < legs.size -> "$added láb a piszkozatra került, ${legs.size - added} már nem játszható. " +
                "A szorzók az eredeti időpontiak: frissítsd őket az Értékes tippek fülön."
            else -> "$added láb a piszkozatra került. A szorzók az eredeti időpontiak: ellenőrizd őket."
        }
        changed()
    }

    val stake = stakeText.filter { it.isDigit() }.toIntOrNull() ?: 0

    // A kiválasztott rendszerszelvény (ha a tippszámhoz még érvényes) és a számítása
    val activeSystem = SystemBets.available(draft.size).firstOrNull { it.name == selectedSystem }
    val sysCalc = activeSystem?.let { SystemBets.calc(draft, it.sizes, stake.toDouble()) }

    // A készülő szelvény fő számai (a hero kártya, a javasolt tét és a rendszerek is ezt használják)
    val combinedOdd = draft.fold(1.0) { acc, leg -> acc * leg.odd }
    val modelJoint = draft.fold(1.0) { acc, leg -> acc * leg.modelProb }
    val marketJoint = draft.fold(1.0) { acc, leg -> acc * leg.marketProb }
    val blendedJoint = draft.fold(1.0) { acc, leg -> acc * leg.blendedProb }
    val expected = blendedJoint * combinedOdd - 1.0
    val check = SlipChecker.check(draft)
    val analysis = SlipAnalyzer.analyze(draft)

    // Okos asszisztens: észrevételek, ajánlott kiegészítések (a már lefutott keresés eredményéből), rendszerjavaslat
    val scanTips = remember(matches, slipVersion, localVersion) {
        ValueScanService.cached(matches)?.tips.orEmpty()
    }
    val assistantAdvice = remember(draft) { SlipAssistant.advise(draft, check, analysis) }
    val assistantAdditions = remember(draft, scanTips) { SlipAssistant.suggestAdditions(draft, scanTips) }
    val assistantSystemHint = remember(draft) {
        if (draft.size >= SystemBets.MIN_LEGS) SlipAssistant.systemHint(draft) else null
    }

    // Címkék, nyitott és lezárt szelvények (a címke-szűrő mindkettőre vonatkozik)
    val allTags = remember(slips) { slips.flatMap { it.tags }.distinct().sorted() }
    val tagged = slips.filter { tagFilter.isEmpty() || tagFilter in it.tags }

    // A nyitott szelvények sorrendje: előbb az élők, utána a leghamarabb kezdődők
    val openSlips = remember(slips, matches, tagFilter) {
        tagged.filter { it.status == SlipStatus.OPEN }
            .map { it to nextEvent(it, matches) }
            .sortedWith(
                compareBy({ if (it.second.liveCount > 0) 0 else 1 }, { it.second.nextMinutes ?: Int.MAX_VALUE })
            )
            .map { it.first }
    }
    val settledAll = tagged.filter { it.status != SlipStatus.OPEN }
    val settledShown = when (historyFilter) {
        1 -> settledAll.filter { it.status == SlipStatus.WON }
        2 -> settledAll.filter { it.status == SlipStatus.LOST }
        else -> settledAll
    }

    val expandedIds = remember(expandedRaw) { expandedRaw.split(",").filter { it.isNotEmpty() }.toSet() }
    fun toggleExpanded(id: String) {
        expandedRaw = (if (id in expandedIds) expandedIds - id else expandedIds + id).joinToString(",")
    }

    // Törlés visszavonása: 6 másodpercig látszik a sáv
    LaunchedEffect(deletedSlip) {
        if (deletedSlip != null) {
            kotlinx.coroutines.delay(6000)
            deletedSlip = null
        }
    }

    // Győztes pillanat: ha egy szelvény újonnan nyert, egyszer megünnepeljük
    LaunchedEffect(slips) {
        val prefs = context.getSharedPreferences("tippscores_slip_ui", android.content.Context.MODE_PRIVATE)
        val wonIds = slips.filter { it.status == SlipStatus.WON }.map { it.id }
        val seen = prefs.getStringSet("celebrated", null)
        if (seen == null) {
            // Első indulás: a már korábban nyert szelvényeket nem ünnepeljük újra
            prefs.edit().putStringSet("celebrated", wonIds.toSet()).apply()
        } else {
            val fresh = slips.firstOrNull { it.status == SlipStatus.WON && it.id !in seen }
            if (fresh != null) {
                celebrateSlip = fresh
                prefs.edit().putStringSet("celebrated", seen + wonIds).apply()
            }
        }
    }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            BankrollCard(
                store = bankrollStore,
                slips = slips,
                version = bankrollVersion,
                onChanged = { bankrollVersion++ }
            )
        }

        // ---- Hero kártya: a készülő szelvény fő számai ----
        if (draft.isNotEmpty()) {
            item {
                SlipHeroCard(
                    combinedOdd = combinedOdd,
                    blendedChance = blendedJoint,
                    modelChance = modelJoint,
                    marketChance = marketJoint,
                    cautiousChance = check.cautiousChance,
                    expected = expected,
                    legCount = draft.size,
                    stake = stake
                )
            }
        }

        // ---- Készülő szelvény ----
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = TicketEdgeShape(),
                color = colors.cardBackground
            ) {
                Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 20.dp)) {
                    TicketTitle(
                        title = "SZELVÉNY",
                        right = if (draft.isEmpty()) "üres" else "${draft.size} tipp • piszkozat",
                        colors = colors
                    )

                    if (draft.isEmpty()) {
                        Text(
                            "Még üres. Az „Értékes tippek” fülön a „+ Szelvényhez” gombbal adhatsz hozzá tippeket.",
                            modifier = Modifier.padding(top = 4.dp),
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))

                        draft.forEachIndexed { index, leg ->
                            TicketLegRow(index = index + 1, leg = leg, matches = matches, colors = colors, onRemove = {
                                store.removeFromDraft(leg.matchId)
                                changed()
                            })
                        }

                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = colors.divider)
                        Spacer(Modifier.height(8.dp))

                        // Lábankénti esély-sávok és az okos asszisztens (a fő számok a fenti hero kártyán vannak)
                        LegChanceStrip(draft, colors)

                        Spacer(Modifier.height(10.dp))

                        SlipAssistantPanel(
                            advice = assistantAdvice,
                            additions = assistantAdditions,
                            systemHint = assistantSystemHint,
                            colors = colors,
                            onRemoveLeg = { matchId ->
                                store.removeFromDraft(matchId)
                                changed()
                            },
                            onAddTip = { add ->
                                store.addToDraft(add.tip.toSlipLeg())
                                changed()
                            },
                            onTrySystem = { name -> selectedSystem = name }
                        )

                        Spacer(Modifier.height(10.dp))

                        val bankroll = remember(bankrollVersion, slipVersion, localVersion) {
                            BankrollStore.current(bankrollStore.initialBankroll, store.slips())
                        }
                        if (bankrollStore.configured) {
                            val suggested = BankrollStore.suggestedStake(
                                bankroll, combinedOdd, blendedJoint, bankrollStore.kellyFraction
                            )
                            Text(
                                if (suggested > 0) {
                                    "💡 Javasolt tét (${if (bankrollStore.kellyFraction >= 0.5f) "fél" else "negyed"} Kelly, " +
                                        "keret ${money(bankroll)}): ${money(suggested.toDouble())}"
                                } else {
                                    "💡 A modell szerint nincs pozitív várható érték: a javasolt tét 0 Ft."
                                },
                                color = if (suggested > 0) Good else Bad,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (suggested > 0) {
                                Text(
                                    "Használd a javasoltat",
                                    modifier = Modifier
                                        .padding(top = 2.dp, bottom = 6.dp)
                                        .clickable { stakeText = suggested.toString() },
                                    color = Accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (draft.size >= SystemBets.MIN_LEGS) {
                            SystemBetsCard(
                                legs = draft,
                                totalStake = stake,
                                selected = activeSystem?.name,
                                colors = colors,
                                onSelect = { selectedSystem = it }
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        // Gyors tét: egy koppintással beállítható összegek
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(500, 1000, 2000, 5000, 10000).forEach { amount ->
                                val selectedAmount = stake == amount
                                Surface(
                                    modifier = Modifier.weight(1f).clickable { stakeText = amount.toString() },
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedAmount) Accent else colors.statusChipBackground
                                ) {
                                    Text(
                                        if (amount >= 1000) "${amount / 1000}e" else "$amount",
                                        modifier = Modifier.padding(vertical = 7.dp),
                                        color = if (selectedAmount) Color.White else colors.primaryText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = stakeText,
                            onValueChange = { stakeText = it.filter { c -> c.isDigit() }.take(7) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Tét (Ft)", fontSize = 11.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )

                        if (stake > 0) {
                            Text(
                                "Lehetséges nyeremény: ${money(stake * combinedOdd)}",
                                modifier = Modifier.padding(top = 4.dp),
                                color = colors.secondaryText,
                                fontSize = 11.sp
                            )
                        }

                        val allSlips = remember(slipVersion, localVersion) { store.slips() }
                        val dayStaked = BankrollStore.staked(allSlips, 1)
                        val weekStaked = BankrollStore.staked(allSlips, 7)
                        val dayOver = bankrollStore.dailyLimit > 0 && dayStaked + stake > bankrollStore.dailyLimit
                        val weekOver = bankrollStore.weeklyLimit > 0 && weekStaked + stake > bankrollStore.weeklyLimit
                        val overLimit = stake > 0 && (dayOver || weekOver)
                        var overrideLimit by remember(stake) { mutableStateOf(false) }

                        if (overLimit) {
                            Text(
                                "⚠ Átlépnéd a keretet: " +
                                    (if (dayOver) "napi ${money((dayStaked + stake).toDouble())} / ${money(bankrollStore.dailyLimit.toDouble())}. " else "") +
                                    (if (weekOver) "heti ${money((weekStaked + stake).toDouble())} / ${money(bankrollStore.weeklyLimit.toDouble())}." else ""),
                                modifier = Modifier.padding(top = 6.dp),
                                color = Bad,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // Kockázatkezelő: figyelmeztet (nem tilt), ha a tét vagy a kitettség túl nagy
                        val riskWarnings = RiskGuard.checkDraft(
                            legs = draft,
                            stake = stake,
                            bankroll = if (bankrollStore.configured) bankroll else 0.0,
                            allSlips = allSlips
                        )
                        riskWarnings.forEach { warning ->
                            Text(
                                (if (warning.severity >= 2) "⚠ " else "ℹ️ ") + warning.text,
                                modifier = Modifier.padding(top = 4.dp),
                                color = if (warning.severity >= 2) Bad else colors.secondaryText,
                                fontSize = 11.sp,
                                fontWeight = if (warning.severity >= 2) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }

                        // Hűtőidő: súlyos kockázat vagy vesztes széria esetén a leadáshoz külön megerősítés kell
                        val coolDown = !overLimit && stake > 0 && (
                            riskWarnings.any { it.severity >= 2 } ||
                                RiskGuard.losingStreak(allSlips) >= RiskGuard.STREAK_WARN
                            )
                        val needConfirm = overLimit || coolDown

                        Text(
                            "💾 Mentés sablonként",
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .clickable {
                                    templateStore.save(
                                        "Sablon " + SimpleDateFormat("MM.dd. HH:mm", Locale.getDefault()).format(Date()) +
                                            " (${draft.size} tipp)",
                                        draft
                                    )
                                    templateVersion++
                                    infoMessage = "Sablon elmentve."
                                },
                            color = Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(8.dp))

                        if (confirmPlace) {
                            AlertDialog(
                                onDismissRequest = { confirmPlace = false },
                                title = { Text("Szelvény leadása", fontWeight = FontWeight.ExtraBold) },
                                text = {
                                    Column {
                                        draft.forEachIndexed { index, leg ->
                                            Text(
                                                "${index + 1}. ${leg.homeTeam} – ${leg.awayTeam}",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                leg.label + " @" + fmt(leg.odd),
                                                color = colors.secondaryText,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(bottom = 4.dp)
                                            )
                                        }
                                        HorizontalDivider(color = colors.divider)
                                        TicketTotals(
                                            combinedOdd = if (sysCalc != null && stake > 0) sysCalc.maxReturn / stake else combinedOdd,
                                            stake = stake,
                                            colors = colors,
                                            legCount = draft.size,
                                            possibleValue = money(sysCalc?.maxReturn ?: (stake * combinedOdd)),
                                            bindingLabel = activeSystem?.let { "${it.name} (${it.betCount} fogadás)" }
                                        )
                                        Text(
                                            "Ez csak a saját nyilvántartásod: az app nem köt valódi fogadást.",
                                            modifier = Modifier.padding(top = 8.dp),
                                            color = colors.tertiaryText,
                                            fontSize = 10.sp
                                        )
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        confirmPlace = false
                                        val placed = store.place(stake, activeSystem?.name, activeSystem?.sizes.orEmpty())
                                        com.example.tippscores.notifications.OddsAlertChecker.ensureScheduled(context)
                                        if (placed != null && ApiPreferences(context).slipTrackerOn) {
                                            try {
                                                com.example.tippscores.notifications.LiveScoreService.start(context)
                                            } catch (_: Exception) {
                                            }
                                        }
                                        selectedSystem = null
                                        if (placed != null) {
                                            infoMessage = "Szelvény rögzítve (#" + placed.id.takeLast(5).uppercase() +
                                                "), lehetséges nyeremény: " + money(placed.stake * placed.combinedOdd)
                                        }
                                        changed()
                                    }) { Text("Rögzítem", fontWeight = FontWeight.Bold) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmPlace = false }) { Text("Mégse") }
                                }
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp)
                                    .clickable {
                                        store.clearDraft()
                                        changed()
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = colors.chipBackground
                            ) {
                                Text(
                                    "Törlés",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    color = colors.secondaryText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(2f)
                                    .clickable(enabled = stake > 0) {
                                        if (needConfirm && !overrideLimit) {
                                            overrideLimit = true
                                        } else {
                                            confirmPlace = true
                                        }
                                    },
                                shape = RoundedCornerShape(10.dp),
                                color = if (stake > 0) Accent else colors.chipBackground
                            ) {
                                Text(
                                    if (overLimit) {
                                        if (overrideLimit) "Átlépi a keretet – rögzítés mégis" else "Szelvény rögzítése (keretet átlépi)"
                                    } else if (coolDown) {
                                        if (overrideLimit) "Biztosan leadom – rögzítés" else "Szelvény rögzítése (előbb gondold át)"
                                    } else {
                                        "Szelvény rögzítése"
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    color = if (stake > 0) Color.White else colors.tertiaryText,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { shareSlip(context, draft, stake, null) },
                            shape = RoundedCornerShape(10.dp),
                            color = colors.chipBackground
                        ) {
                            Text(
                                "📤 Megosztás képként",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                color = Accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        Text(
                            "Ez csak követés: az app nem fogad, a szelvényt a meccsek végén kiértékeli.",
                            modifier = Modifier.padding(top = 6.dp),
                            color = colors.tertiaryText,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }

        // ---- Üzenet ----
        if (infoMessage != null) {
            item {
                Text(infoMessage.orEmpty(), color = colors.secondaryText, fontSize = 11.sp)
            }
        }

        // ---- Nyitott szelvények (legfelül, kompakt kártyákkal) ----
        if (openSlips.isNotEmpty()) {
            item {
                Text(
                    "🟢 Nyitott szelvények (${openSlips.size})",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
            items(openSlips, key = { "open-" + it.id }) { slip ->
                PlacedSlipCard(
                    slip = slip,
                    matches = matches,
                    colors = colors,
                    expanded = slip.id in expandedIds,
                    onToggle = { toggleExpanded(slip.id) },
                    onEdit = { editingSlip = slip },
                    onDelete = {
                        deletedSlip = slip
                        store.delete(slip.id)
                        changed()
                    },
                    onCopy = { loadLegs(slip.legs) }
                )
            }
        }

        // ---- Eszközök (összecsukható) ----
        item {
            CollapsibleTools(
                expanded = toolsOpen,
                onToggle = { toolsOpen = !toolsOpen },
                colors = colors
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SlipTrackerCard(
                        openCount = slips.count { it.status == SlipStatus.OPEN },
                        colors = colors
                    )
                    SlipCompareCard(
                        slips = slips,
                        draft = if (draft.isNotEmpty()) {
                            Slip(
                                id = com.example.tippscores.domain.SlipComparer.DRAFT_ID,
                                createdAt = System.currentTimeMillis(),
                                stake = stake,
                                legs = draft,
                                system = activeSystem?.name,
                                systemSizes = activeSystem?.sizes.orEmpty()
                            )
                        } else null,
                        colors = colors
                    )
                }
            }
        }

        // ---- Összesítés ----
        if (stats.settled > 0) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.cardBackground
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            (if (stats.profit >= 0) "+" else "") + money(stats.profit),
                            color = if (stats.profit >= 0) Good else Bad,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp
                        )
                        Text(
                            "${stats.settled} lezárt szelvény (${stats.wins} nyert) • " +
                                "${stats.placed - stats.settled} nyitott",
                            color = colors.secondaryText,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        SummaryLine("Összes tét (lezárt)", money(stats.staked), colors)
                        SummaryLine("Visszakapott", money(stats.returned), colors)
                        SummaryLine(
                            "Megtérülés (ROI)",
                            (if (stats.roiPercent >= 0) "+" else "") + "${stats.roiPercent.roundToInt()}%",
                            colors,
                            valueColor = if (stats.roiPercent >= 0) Good else Bad
                        )
                        Spacer(Modifier.height(10.dp))
                        SlipResultDots(slips, colors)
                    }
                }
            }
        }

        // ---- Sablonok ----
        if (templates.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.cardBackground
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("📌 Mentett sablonok", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        templates.forEach { template ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(template.name, color = colors.secondaryText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                Text(
                                    "Betöltés",
                                    modifier = Modifier.clickable { loadLegs(template.legs) },
                                    color = Accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    "Törlés",
                                    modifier = Modifier.clickable {
                                        templateStore.delete(template.id)
                                        templateVersion++
                                    },
                                    color = Bad,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }


        // ---- Előzmények (lezárt szelvények) ----
        if (settledAll.isNotEmpty() || allTags.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "📜 Előzmények",
                        color = colors.primaryText,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    SlipTagFilterRow(
                        tags = allTags,
                        selected = tagFilter,
                        colors = colors,
                        onSelect = { tagFilter = it }
                    )
                    if (settledAll.isNotEmpty()) {
                        SlipHistoryFilterRow(
                            selected = historyFilter,
                            counts = listOf(
                                settledAll.size,
                                settledAll.count { it.status == SlipStatus.WON },
                                settledAll.count { it.status == SlipStatus.LOST }
                            ),
                            colors = colors,
                            onSelect = { historyFilter = it }
                        )
                    }
                }
            }
        }
        items(settledShown, key = { "done-" + it.id }) { slip ->
            PlacedSlipCard(
                slip = slip,
                matches = matches,
                colors = colors,
                expanded = slip.id in expandedIds,
                onToggle = { toggleExpanded(slip.id) },
                onEdit = { editingSlip = slip },
                onDelete = {
                    deletedSlip = slip
                    store.delete(slip.id)
                    changed()
                },
                onCopy = { loadLegs(slip.legs) }
            )
        }
    }

    // Visszavonás sáv a lista alján
    deletedSlip?.let { gone ->
        UndoBar(
            message = "Szelvény törölve",
            onUndo = {
                store.restore(gone)
                deletedSlip = null
                changed()
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Név és címkék szerkesztése
    editingSlip?.let { target ->
        SlipMetaDialog(
            slip = target,
            knownTags = allTags,
            colors = colors,
            onSave = { newName, newTags ->
                store.setMeta(target.id, newName, newTags)
                editingSlip = null
                changed()
            },
            onDismiss = { editingSlip = null }
        )
    }

    // Győztes pillanat
    celebrateSlip?.let { won ->
        CelebrationDialog(
            slip = won,
            onShare = {
                shareSlip(context, won.legs, won.stake, "Nyertes szelvény: +" + money(won.profit ?: 0.0))
            },
            onDismiss = { celebrateSlip = null }
        )
    }
    }
}

@Composable
private fun LegRow(leg: SlipLeg, colors: AppColorScheme, onRemove: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(colors.statusChipBackground, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val mark = when (leg.won) {
            true -> "✓"
            false -> "✗"
            null -> "•"
        }
        Text(
            mark,
            modifier = Modifier.width(18.dp),
            color = when (leg.won) {
                true -> Good
                false -> Bad
                null -> Pending
            },
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                leg.label,
                color = colors.primaryText,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
            Text(
                "${leg.homeTeam} – ${leg.awayTeam}" + (leg.score?.let { "  ($it)" } ?: ""),
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
        }
        Text(
            fmt(leg.odd),
            color = colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        if (onRemove != null) {
            Text(
                "✕",
                modifier = Modifier
                    .clickable(onClick = onRemove)
                    .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                color = colors.secondaryText,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun PlacedSlipCard(
    slip: Slip,
    matches: List<Match>,
    colors: AppColorScheme,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit
) {
    val status = slip.status
    val states = remember(slip, matches) { legNowStates(slip, matches) }
    val now = remember(slip, states) { com.example.tippscores.domain.SlipNow.evaluate(slip, states) }
    val next = remember(slip, matches) { nextEvent(slip, matches) }
    val accent = moodColor(now.mood)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = TicketEdgeShape(),
        color = colors.cardBackground
    ) {
        Column {
            // Színes jegyfej: a szelvény hangulata (jó állás / vegyes / veszélyben / vár / nyert / vesztes)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(accent)
                    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        slip.name ?: ("SZELVÉNY #" + slip.id.takeLast(5).uppercase()),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        letterSpacing = if (slip.name == null) 1.5.sp else 0.sp,
                        maxLines = 1
                    )
                    Text(
                        SimpleDateFormat("yyyy.MM.dd. HH:mm", Locale.getDefault()).format(Date(slip.createdAt)) +
                            (if (slip.name != null) "  •  #" + slip.id.takeLast(5).uppercase() else "") +
                            slip.tags.joinToString("") { "  #$it" },
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
                Text(
                    now.mood.label,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }

            Column(modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 20.dp)) {
                SlipSummaryBlock(slip = slip, matches = matches, now = now, next = next, colors = colors)

                if (expanded) {
                    Spacer(Modifier.height(6.dp))
                    slip.legs.forEachIndexed { index, leg ->
                        TicketLegRow(index = index + 1, leg = leg, matches = matches, colors = colors, onRemove = null)
                        if (leg.won == null) {
                            val m = matches.firstOrNull { it.id == leg.matchId }
                            val h = m?.homeScore
                            val a = m?.awayScore
                            if (m != null && h != null && a != null && (m.isLive || com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status))) {
                                val st = SlipLive.state(
                                    leg.market, leg.outcome, h, a,
                                    com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status)
                                )
                                Text(
                                    "⚡ $h–$a (${m.status})" + (st?.let { " • ${it.label}" } ?: ""),
                                    modifier = Modifier.padding(start = 24.dp, top = 2.dp, bottom = 2.dp),
                                    color = when (st) {
                                        LegLive.WON, LegLive.WINNING -> Good
                                        LegLive.LOST, LegLive.LOSING -> Bad
                                        else -> colors.secondaryText
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    TicketTotals(
                        combinedOdd = slip.combinedOdd,
                        stake = slip.stake,
                        legCount = slip.legs.size,
                        bindingLabel = if (slip.isSystem) "${slip.system} (${slip.betCount} fogadás × ${money(slip.unitStake)})" else null,
                        colors = colors,
                        possibleLabel = when (status) {
                            SlipStatus.OPEN -> "Lehetséges nyeremény"
                            SlipStatus.WON -> "Nyeremény"
                            SlipStatus.LOST -> "Veszteség"
                        },
                        possibleValue = when (status) {
                            SlipStatus.OPEN -> money(slip.stake * slip.combinedOdd)
                            SlipStatus.WON -> "+" + money(slip.profit ?: 0.0)
                            SlipStatus.LOST -> "−" + money(slip.stake.toDouble())
                        }
                    )
                }

                Spacer(Modifier.height(10.dp))
                val context = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (expanded) "▴ Kevesebb" else "▾ Részletek",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onToggle).padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "✎ Név",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onEdit).padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "📤",
                        fontSize = 12.sp,
                        modifier = Modifier
                            .clickable {
                                shareSlip(
                                    context,
                                    slip.legs,
                                    slip.stake,
                                    when (status) {
                                        SlipStatus.OPEN -> "Nyitott szelvény"
                                        SlipStatus.WON -> "Nyertes szelvény: +" + money(slip.profit ?: 0.0)
                                        SlipStatus.LOST -> "Vesztes szelvény"
                                    }
                                )
                            }
                            .padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(
                        "🔁 Újra",
                        color = Accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable(onClick = onCopy).padding(vertical = 4.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Törlés",
                        color = Bad,
                        fontSize = 11.sp,
                        modifier = Modifier.clickable(onClick = onDelete).padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BankrollCard(
    store: BankrollStore,
    slips: List<Slip>,
    version: Int,
    onChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    var expanded by remember { mutableStateOf(false) }

    val bankroll = remember(version, slips) { BankrollStore.current(store.initialBankroll, slips) }
    val dayStaked = BankrollStore.staked(slips, 1)
    val weekStaked = BankrollStore.staked(slips, 7)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("💰 Bankroll", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        if (store.configured) {
                            "Keret: ${money(bankroll)} • 24 órában feltéve: ${money(dayStaked.toDouble())}" +
                                (if (store.dailyLimit > 0) " / ${money(store.dailyLimit.toDouble())}" else "") +
                                " • 7 napban: ${money(weekStaked.toDouble())}" +
                                (if (store.weeklyLimit > 0) " / ${money(store.weeklyLimit.toDouble())}" else "")
                        } else {
                            "Állíts be keretet és limiteket a tétjavaslathoz."
                        },
                        color = colors.secondaryText,
                        fontSize = 10.sp
                    )
                }
                Text(if (expanded) "▲" else "▼", color = colors.tertiaryText, fontSize = 11.sp)
            }

            if (expanded) {
                var initial by remember(version) { mutableStateOf(store.initialBankroll.takeIf { it > 0 }?.toString().orEmpty()) }
                var daily by remember(version) { mutableStateOf(store.dailyLimit.takeIf { it > 0 }?.toString().orEmpty()) }
                var weekly by remember(version) { mutableStateOf(store.weeklyLimit.takeIf { it > 0 }?.toString().orEmpty()) }

                Spacer(Modifier.height(8.dp))
                LimitField("Induló keret (Ft)", initial) {
                    initial = it
                    store.initialBankroll = it.toIntOrNull() ?: 0
                    onChanged()
                }
                Spacer(Modifier.height(6.dp))
                LimitField("Napi tétlimit (Ft, üres = nincs)", daily) {
                    daily = it
                    store.dailyLimit = it.toIntOrNull() ?: 0
                    onChanged()
                }
                Spacer(Modifier.height(6.dp))
                LimitField("Heti tétlimit (Ft, üres = nincs)", weekly) {
                    weekly = it
                    store.weeklyLimit = it.toIntOrNull() ?: 0
                    onChanged()
                }

                Spacer(Modifier.height(8.dp))
                Text("Tétjavaslat szorzója", color = colors.secondaryText, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.25f to "Negyed Kelly (óvatos)", 0.5f to "Fél Kelly").forEach { (v, label) ->
                        Surface(
                            modifier = Modifier.clickable {
                                store.kellyFraction = v
                                onChanged()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (store.kellyFraction == v) Accent else colors.chipBackground
                        ) {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                color = if (store.kellyFraction == v) Color.White else colors.secondaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                Text(
                    "A javasolt tét a modell és a piac átlagos esélyéből számolt, törtrésszel vett Kelly-tét, " +
                        "legfeljebb a keret 5%-a. Ez nem garancia, és nem pénzügyi tanács.",
                    modifier = Modifier.padding(top = 6.dp),
                    color = colors.tertiaryText,
                    fontSize = 9.sp
                )
            }
        }
    }
}

@Composable
private fun LimitField(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValue(it.filter { c -> c.isDigit() }.take(8)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label, fontSize = 11.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
    )
}

@Composable
private fun SummaryLine(
    label: String,
    value: String,
    colors: AppColorScheme,
    valueColor: Color? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 3.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

private fun fmt(value: Double): String = String.format(Locale.US, "%.2f", value)

private fun pct(value: Double): String =
    if (value < 0.01) "<1%" else "${(value * 100).roundToInt()}%"

private fun money(value: Double): String =
    String.format(Locale.US, "%,d", value.roundToInt()).replace(',', ' ') + " Ft"

/** A szelvényt képként megosztja (készülő és leadott szelvény is). */
private fun shareSlip(context: android.content.Context, legs: List<SlipLeg>, stake: Int, status: String?) {
    val odd = legs.fold(1.0) { acc, leg -> acc * leg.odd }

    val rows = mutableListOf<CardRow>()
    legs.forEach { leg ->
        rows += CardRow(
            label = leg.label,
            value = fmt(leg.odd),
            accent = when (leg.won) {
                true -> android.graphics.Color.parseColor("#4ADE80")
                false -> android.graphics.Color.parseColor("#F87171")
                null -> null
            },
            sub = "${leg.homeTeam} – ${leg.awayTeam}" + (leg.score?.let { "  ($it)" } ?: "")
        )
    }
    rows += CardRow("Kombinált szorzó", fmt(odd), strong = true)
    if (stake > 0) {
        rows += CardRow("Tét", money(stake.toDouble()))
        rows += CardRow("Lehetséges nyeremény", money(stake * odd), strong = true)
    }

    ShareCard.share(
        context = context,
        title = "🧾 Szelvényem",
        subtitle = status ?: "${legs.size} tipp",
        rows = rows
    )
}
