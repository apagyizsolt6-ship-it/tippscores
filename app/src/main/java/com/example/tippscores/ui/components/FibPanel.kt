package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.repository.ListOddsService
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.FibStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.FibConfig
import com.example.tippscores.domain.FibAnalysis
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.ui.theme.AppColorScheme

private val FibGood = Color(0xFF2E9E5B)
private val FibBad = Color(0xFFD64545)
private val FibWarn = Color(0xFFE08A00)

/**
 * Fibonacci-sorozatok kezelése: minden sorozatot egy szelvény-címke azonosít (pl. 1GG35).
 * Az állapot a címkézett szelvényekből számolódik (nyer → 1. szint, veszít → +1).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FibPanel(
    slips: List<Slip>,
    colors: AppColorScheme,
    store: FibStore,
    matches: List<Match>,
    bankroll: Double?,
    onChanged: () -> Unit,
    onStartNext: (String) -> Unit,
    onAdded: () -> Unit
) {
    val context = LocalContext.current
    val list = store.all()
    var detail by rememberSaveable { mutableStateOf("") }
    // Melyik sorozat kártyája van nyitva (alapból mind zárt: csak a fejléc látszik)
    var toolsRaw by rememberSaveable { mutableStateOf("") }
    var calcOdd by rememberSaveable { mutableStateOf("") }
    val active = store.active()
    var newLabel by rememberSaveable { mutableStateOf("") }
    var newUnit by rememberSaveable { mutableStateOf("1000") }
    var editUnit by remember { mutableStateOf<FibConfig?>(null) }
    var editLevel by remember { mutableStateOf<FibConfig?>(null) }
    var removeTarget by remember { mutableStateOf<FibConfig?>(null) }
    var editMode by remember { mutableStateOf<FibConfig?>(null) }
    var modeSel by remember { mutableStateOf(0) }
    val customTexts = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val extraTexts = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    var targetText by remember { mutableStateOf("") }
    var modeError by remember { mutableStateOf("") }
    var fieldText by remember { mutableStateOf("") }

    var cap by remember { mutableStateOf(store.brake()) }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        // Elrejtve is érvényes marad a beállított fék, csak a kártya nem látszik
        val secBrake: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (list.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_BRAKE)) {
            FibBrakeCard(cap, remember(slips, list, cap) { com.example.tippscores.domain.FibBrake.runs(slips, list, cap) }) { store.setBrake(it); cap = it; onChanged() }
        }
        }
        val secInfo: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_INFO)) {
        Text(
            "Klasszikus mód: 1, 2, 3, 5, 8, 13 … egység (a második „1” kimarad). Van Fibo 5.5, Fibo 7.5 és egyéni táblázat is " +
                "(kártya megnyitva → Mód). Nyer → vissza az 1. szintre, veszít → eggyel feljebb. A tábla végén sem indul újra: " +
                "a Mód alatt tetszőleges szintet adhatsz hozzá, vagy a következő tétet a visszahozó számítás adja. A sorozatot a szelvény címkéje azonosítja.",
            color = colors.secondaryText, fontSize = 12.sp
        )
        Spacer(Modifier.height(8.dp))
        }
        }

        val secRisk: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (list.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_RISK)) {
            val rk = FibSeries.risk(slips, list)
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.chipBackground
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("⚖ Együttes kockázat", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Most kint: ${FibSeries.money(rk.openStake)} (${rk.openCount} nyitott szelvény)",
                        color = colors.secondaryText, fontSize = 12.sp
                    )
                    Text(
                        "Ha mind veszít, a következő tétek összesen: ${FibSeries.money(rk.nextIfLose)}",
                        color = colors.secondaryText, fontSize = 12.sp
                    )
                    Text(
                        "A sorozatokban elvesztett + kint lévő összeg: ${FibSeries.money(rk.totalLoss)}",
                        color = colors.secondaryText, fontSize = 12.sp
                    )
                    if (bankroll != null && bankroll > 0.0) {
                        val pct = rk.nextIfLose / bankroll * 100.0
                        Text(
                            "A következő körös tétek a keret ${String.format(java.util.Locale.US, "%.0f", pct)}%-a (${FibSeries.money(bankroll)})",
                            color = if (pct >= 25.0) FibBad else colors.secondaryText,
                            fontSize = 12.sp, fontWeight = if (pct >= 25.0) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        }

        val secLimits: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (list.isNotEmpty() && com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_LIMITS)) {
            val lvCap = store.maxLevel()
            val exCap = store.maxExposurePct()
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.chipBackground
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text("🛑 Korlátok (rögzítés előtt figyelmeztet)", color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Text(
                            "Max. szint: " + (if (lvCap == 0) "ki" else lvCap.toString()) + " ▸",
                            color = if (lvCap == 0) colors.secondaryText else FibWarn,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { store.cycleMaxLevel(); onChanged() }
                        )
                        Text(
                            "Max. tét a keretből: " + (if (exCap == 0) "ki" else "$exCap%") + " ▸",
                            color = if (exCap == 0) colors.secondaryText else FibWarn,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { store.cycleMaxExposure(); onChanged() }
                        )
                    }
                    Text(
                        "Ha egy új szelvény túllépné, a rögzítésnél piros figyelmeztetés jön, és a gomb „Mégis rögzítem” lesz. A keretkorláthoz Bankroll-beállítás kell.",
                        color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
        }

        val secSeries: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (list.isEmpty()) {
            Text("Még nincs sorozat. Adj hozzá egyet lent (pl. 1GG35).", color = colors.tertiaryText, fontSize = 12.sp)
        }

        list.forEach { cfg ->
            val st = FibSeries.replay(slips, cfg)
            val adv = FibSeries.advice(st, cfg, null)
            val isActive = cfg.label.equals(active, true)
            val braked = st.pending == null && com.example.tippscores.domain.FibBrake.over(adv.stake.toLong(), cap)
            val toolsOpen = cfg.label in toolsRaw.split("|")
            // Kártyastílus (Szelvények nézet "Kártya:" választója): 0 = Klasszikus, 1 = Chip, 2 = Jegy, 3 = Színes fejléc, 4–9 = új stílusok
            val sty = com.example.tippscores.data.local.SlipCardStyle.style
            val pendLive = st.pending?.legs?.any { lg -> com.example.tippscores.domain.LegMatch.find(lg, matches)?.isLive == true } == true
            val serColor = when {
                st.pending != null && pendLive -> Color(0xFFF0A04B)
                st.pending != null -> Color(0xFF0D9488)
                else -> Color(0xFF64748B)
            }
            val hdrText = if (sty == 3) Color.White else colors.primaryText
            val hdrSub = if (sty == 3) Color.White.copy(alpha = 0.9f) else colors.secondaryText
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                shape = RoundedCornerShape(if (sty == 0) 12.dp else 16.dp),
                color = if (sty == 0) colors.chipBackground else colors.cardBackground,
                shadowElevation = when (sty) { 0 -> 0.dp; 1 -> 2.dp; else -> 3.dp }
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = if (sty == 3) Modifier.fillMaxWidth().background(serColor, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp) else Modifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (sty == 1) {
                            Box(modifier = Modifier.padding(end = 8.dp).size(10.dp).background(serColor, androidx.compose.foundation.shape.CircleShape))
                        } else if (sty == 2) {
                            Surface(shape = RoundedCornerShape(8.dp), color = serColor, modifier = Modifier.padding(end = 8.dp)) {
                                Text(
                                    "${st.level}. SZINT",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                                )
                            }
                        } else if (sty >= 4) {
                            SlipSkinLevelTag(sty, st.level, serColor, Modifier.padding(end = 8.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "#${cfg.label}", color = hdrText,
                                    fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
                                )
                                val live = seriesLive(st.pending, matches)
                                if (live != null) {
                                    Spacer(Modifier.width(8.dp))
                                    SeriesLiveBadge(live, Modifier.weight(1f, fill = false))
                                }
                            }
                            Text(
                                if (st.pending != null) "${st.level}. szint · függő: ${FibSeries.money(st.pending.stake.toDouble())}"
                                else if (braked) "${st.level}. szint · megállt a féknél"
                                else "${st.level}. szint · tét: " + (if (adv.recovery) "≥ " else "") + FibSeries.money(adv.stake.toDouble()),
                                color = hdrSub, fontSize = 12.sp, maxLines = 1
                            )
                        }
                        Surface(
                            modifier = Modifier.padding(end = 6.dp).clickable {
                                val set = toolsRaw.split("|").filter { it.isNotEmpty() }.toMutableList()
                                if (cfg.label in set) set.remove(cfg.label) else set.add(cfg.label)
                                toolsRaw = set.joinToString("|")
                            },
                            shape = skinShape(RoundedCornerShape(10.dp)),
                            color = if (toolsOpen) FibGood else colors.cardBackground
                        ) {
                            Text(
                                if (toolsOpen) "▾ Zár" else "▸ Nyit",
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                color = if (toolsOpen) Color.White else colors.primaryText,
                                fontSize = 12.sp, fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            if (isActive) "● Aktív" else "○ Aktívvá tesz",
                            color = if (sty == 3) Color.White else if (isActive) FibGood else colors.secondaryText,
                            fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                store.setActive(if (isActive) null else cfg.label); onChanged()
                            }.padding(4.dp)
                        )
                    }
                    if (toolsOpen) {
                        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_STAIRS)) FibStairs(level = st.level, colors = colors, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp), stakes = FibSeries.extended(cfg, st.level + 2))
                        val pendSt = st.pending
                        val winStake = FibSeries.stakeAt(cfg, 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        val lossStake = pendSt?.let {
                            val nl = FibSeries.nextLevel(cfg, st.level)
                            FibSeries.stakeForCfg(cfg, nl, if (nl == 1) 0.0 else st.cumLoss + it.stake, st.lastOdd.takeIf { o -> o > 1.0 })
                        }
                        if (pendSt != null && lossStake != null) {
                            Text(
                                "⏳ ${st.level}. szinten függő szelvény: ${FibSeries.money(pendSt.stake.toDouble())}",
                                color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                            )
                            FibOutcomeRow(
                                pending = pendSt.stake.toDouble(),
                                onWin = winStake.toDouble(),
                                onLose = lossStake.toDouble(),
                                colors = colors,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            pendSt.legs.forEach { lg ->
                                FibLegLive(lg, com.example.tippscores.domain.LegMatch.find(lg, matches), colors)
                            }
                        } else Text(
                            "${st.level}. szint · következő tét: " +
                                (if (adv.recovery) "≥ " else "") + FibSeries.money(adv.stake.toDouble()) +
                                (if (adv.recovery) " (visszahozó)" else if (FibSeries.table(cfg) != null) " (${FibSeries.modeName(cfg)} tábla)" else " (${FibSeries.units(st.level)} egység × ${cfg.unit} Ft)"),
                            color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
                        )
                            Text(
                                "Eddig elvesztett (a legutóbbi nyerés óta): ${FibSeries.money(st.cumLoss)} · " +
                                    "${st.wins} nyert, ${st.losses} vesztett",
                                color = colors.secondaryText, fontSize = 12.sp
                            )
                        if (st.level >= FibSeries.WARN_LEVEL) {
                            Text(
                                adv.warning ?: "⚠ Magas szint!",
                                color = FibBad, fontSize = 12.sp, fontWeight = FontWeight.Bold
                            )
                        }
                            if (st.lastOdd > 1.0) {
                                val net = (pendSt?.stake ?: adv.stake) * (st.lastOdd - 1.0) - st.cumLoss
                                Text(
                                    (if (pendSt != null) "Ha a függő szelvény nyer" else "Ha a következő nyer") + " (szorzó ${FibSeries.fmt(st.lastOdd)}): " +
                                        (if (net >= 0) "+" else "−") + FibSeries.money(Math.abs(net)),
                                    color = if (net >= 0) FibGood else FibBad, fontSize = 12.sp
                                )
                            }
                            if (cfg.overrideLevel >= 1) {
                                Text("✎ Kézi szint: ${cfg.overrideLevel} (az ezt követő szelvényeket számoljuk)", color = colors.tertiaryText, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_SETTINGS)) {
                            Text(
                                "Mód: ${FibSeries.modeName(cfg)}" +
                                    (FibSeries.table(cfg)?.let { " · ${it.size} szint" } ?: "") +
                                    (FibSeries.targetOdd(cfg).takeIf { it > 1.0 }?.let { " · célszorzó ${FibSeries.fmt(it)}" } ?: ""),
                                color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Piac: ${FibSeries.marketLabel(cfg.market)} · ${if (cfg.maxLegs == 1) "csak egy meccses" else "bármennyi tipp"} · " +
                                    "emlékeztető: ${if (cfg.remind) "be" else "ki"}",
                                color = colors.tertiaryText, fontSize = 12.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)) {
                                Text("Piac ▸", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { store.cycleMarket(cfg.label); onChanged() })
                                Text("Egy meccs ▸", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { store.toggleSingle(cfg.label); onChanged() })
                                Text("Emlékeztető ▸", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { store.toggleRemind(cfg.label); onChanged() })
                            }
                            }
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !braked) { onStartNext(cfg.label) },
                            shape = skinShape(RoundedCornerShape(10.dp)),
                            color = if (pendSt != null) FibWarn else if (braked) FibBad else FibGood
                        ) {
                            Text(
                                if (pendSt != null && lossStake != null) {
                                    "⏳ Eredményre vár · nyer: ${FibSeries.money(winStake.toDouble())} · veszít: ${FibSeries.money(lossStake.toDouble())}"
                                } else if (braked) "Megállt a fék: ${FibSeries.money(adv.stake.toDouble())} már a plafon fölött van"
                                else "➜ Következő szelvény (${FibSeries.money(adv.stake.toDouble())})",
                                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                                fontFamily = slipSkinFont(),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_TOOLS)) {
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            ) {
                                listOf("analysis" to "📊 Elemzés", "chart" to "📈 Grafikon", "calc" to "🧮 Kalkulátor", "rounds" to "🗂 Körök").forEach { (k, label) ->
                                    val key = cfg.label + "|" + k
                                    Text(
                                        label,
                                        color = if (detail == key) skinAccent(FibGood, colors) else colors.primaryText,
                                        fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                        modifier = Modifier.clickable { detail = if (detail == key) "" else key }
                                    )
                                }
                                Text(
                                    "📤 Export",
                                    color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                    modifier = Modifier.clickable {
                                        val csv = com.example.tippscores.domain.FibAnalysis.csv(slips, cfg)
                                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(android.content.Intent.EXTRA_SUBJECT, "Fibonacci #${cfg.label}")
                                            putExtra(android.content.Intent.EXTRA_TEXT, csv)
                                        }
                                        try {
                                            context.startActivity(
                                                android.content.Intent.createChooser(send, "Export (CSV)")
                                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (_: Exception) {
                                        }
                                    }
                                )
                            }
                            if (detail.startsWith(cfg.label + "|")) {
                                val rep = remember(slips, cfg) { FibSeries.report(slips, cfg) }
                                when (detail.substringAfter("|")) {
                                    "analysis" -> FibAnalysisView(slips, cfg, st.lastOdd, colors)
                                    "chart" -> FibChart(rep.points, colors)
                                    "rounds" -> FibRounds(rep.rounds, colors)
                                    "calc" -> {
                                        val odd = calcOdd.replace(',', '.').toDoubleOrNull()
                                            ?: FibSeries.targetOdd(cfg).takeIf { it > 1.0 }
                                            ?: st.lastOdd.takeIf { it > 1.0 } ?: 2.9
                                        OutlinedTextField(
                                            value = calcOdd, onValueChange = { calcOdd = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6) },
                                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                                            shape = slipSkinFieldShape(), colors = slipSkinFieldColors(colors),
                label = { Text("Szorzó (üresen: ${FibSeries.fmt(odd)})", fontSize = 12.sp) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                                        )
                                        if (odd <= 1.0) {
                                            Text("A szorzónak 1,00-nál nagyobbnak kell lennie.", color = FibBad, fontSize = 12.sp)
                                        } else {
                                            FibSeries.levelTable(st, cfg, odd).forEach { r ->
                                                Text(
                                                    "${r.level}. szint: tét ${FibSeries.money(r.stake.toDouble())} · előtte elvesztett ${FibSeries.money(r.lossBefore)} · " +
                                                        "nyerve: " + (if (r.netIfWin >= 0) "+" else "−") + FibSeries.money(Math.abs(r.netIfWin)),
                                                    color = if (r.netIfWin >= 0) FibGood else FibBad,
                                                    fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            }
                            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_SETTINGS)) {
                            Spacer(Modifier.height(6.dp))
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                if (FibSeries.marketOutcome(cfg.market) != null) {
                                    Text("Mai jelöltek", color = skinAccent(FibGood, colors), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                        modifier = Modifier.clickable { TipEngineRequest.open(TipEngineRequest.known, TipEngineRequest.TAB_FIB) })
                                }
                                Text("Mód", color = skinAccent(FibGood, colors), fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                    modifier = Modifier.clickable {
                                        modeSel = cfg.mode.coerceIn(0, 3)
                                        customTexts.clear()
                                        val base = FibSeries.table(cfg) ?: FibSeries.PRESET_55.map { it * cfg.unit }
                                        base.forEach { customTexts.add(it.toString()) }
                                        extraTexts.clear()
                                        cfg.extra.orEmpty().forEach { extraTexts.add(it.toString()) }
                                        targetText = FibSeries.targetOdd(cfg).takeIf { it > 1.0 }?.let { FibSeries.fmt(it) } ?: ""
                                        modeError = ""
                                        editMode = cfg
                                    })
                                Text("Egység", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                    modifier = Modifier.clickable { fieldText = cfg.unit.toString(); editUnit = cfg })
                                Text("Szint", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                    modifier = Modifier.clickable { fieldText = st.level.toString(); editLevel = cfg })
                                if (cfg.overrideLevel >= 1) {
                                    Text("Újraszámolás", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                        modifier = Modifier.clickable { store.clearOverride(cfg.label); onChanged() })
                                }
                                Text("Törlés", color = FibBad, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = slipSkinFont(),
                                    modifier = Modifier.clickable { removeTarget = cfg })
                            }
                            }
                    }
                }
            }
        }
        }

        val secNew: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_NEW)) {
        Text("Új sorozat", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newLabel, onValueChange = { newLabel = it.take(20) },
                modifier = Modifier.weight(1f), singleLine = true,
                shape = slipSkinFieldShape(), colors = slipSkinFieldColors(colors),
                label = { Text("Címke (pl. 1GG35)", fontSize = 12.sp) }
            )
            Spacer(Modifier.width(6.dp))
            OutlinedTextField(
                value = newUnit, onValueChange = { newUnit = it.filter { c -> c.isDigit() }.take(5) },
                modifier = Modifier.width(96.dp), singleLine = true,
                shape = slipSkinFieldShape(), colors = slipSkinFieldColors(colors),
                label = { Text("Egység Ft", fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        Text(
            "Hozzáadás",
            modifier = Modifier.padding(top = 6.dp).clickable {
                val u = (newUnit.toIntOrNull() ?: 1000).coerceIn(FibSeries.MIN_UNIT, FibSeries.MAX_UNIT)
                if (store.add(newLabel, u)) { newLabel = ""; onChanged() }
            },
            color = FibGood, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold
        )
        Text(
            "Egység: ${FibSeries.MIN_UNIT}–${FibSeries.MAX_UNIT} Ft. Az Aktív sorozat tétjét és címkéjét a gyors szelvény automatikusan átveszi.",
            color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
        )
        }
        }

        val secPick: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
        // ---- Meccsajánló az aktív sorozat piacához ----
        val actCfg = store.activeConfig()
        val pickerOn = com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.FIB_PICKER)
        if (pickerOn && actCfg != null && actCfg.market.isEmpty()) {
            Text(
                "🎯 Meccsajánló: a(z) #${actCfg.label} sorozat piaca „Bármi”, ezért nincs mihez ajánlani. " +
                    "Nyisd ki a kártyát, és a Piac ▸ gombbal állítsd G/G + 3,5 vagy G/G + 2,5 igenre.",
                color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp)
            )
        }
        if (pickerOn && actCfg != null && actCfg.market.isNotEmpty()) {
            val actState = FibSeries.replay(slips, actCfg)
            val line = if (actCfg.market == "gg25") "2.5" else "3.5"
            val outcome = FibSeries.marketOutcome(actCfg.market) ?: "Igen + Több mint 3,5"
            var pickOpen by rememberSaveable { mutableStateOf(false) }
            Spacer(Modifier.height(10.dp))
            Text(
                (if (pickOpen) "▾" else "▸") + " 🎯 Meccsajánló: G/G + $line igen (#${actCfg.label})",
                color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.clickable { pickOpen = !pickOpen }
            )
            if (pickOpen) {
                class Pick(val m: Match, val odd: Double, val chance: Double?)
                val leagueStats = remember(slips, actCfg) { FibAnalysis.byLeague(slips, actCfg).associateBy { it.label } }
                val picks = remember(matches, line) {
                    val lineNum = line.toDouble()
                    matches.filter { !it.isLive && !TipStore.isFinishedStatus(it.status) }
                        .mapNotNull { m ->
                            val book = ListOddsService.book(m.id)
                            val odd = book?.yesOver?.get(line) ?: return@mapNotNull null
                            val tot = book.totals[line] ?: book.totals["2.5"]
                            val lo = ListOddsService.get(m.id)?.fairProbabilities()
                            val chance = FibAnalysis.ggOverEstimate(
                                tot?.getOrNull(0), tot?.getOrNull(1), lo?.first, lo?.third, lineNum
                            )
                            Pick(m, odd, chance)
                        }
                        .sortedByDescending { it.chance?.let { c -> c * it.odd } ?: 0.0 }
                        .take(8)
                }
                val stakeNow = FibSeries.advice(actState, actCfg, null).stake
                if (picks.isEmpty()) {
                    Text(
                        "Nincs betöltött G/G + $line szorzó a mai meccsekhez. Nyisd meg a Meccslistát (G/G + $line chip), hogy betöltődjenek.",
                        color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
                    )
                }
                picks.forEach { pk ->
                    val m = pk.m
                    val odd = pk.odd
                    val net = stakeNow * (odd - 1.0) - actState.cumLoss
                    val value = pk.chance?.let { it * odd - 1.0 }
                    val lg = leagueStats[m.leagueName.ifBlank { "?" }]
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable {
                            if (com.example.tippscores.ui.components.addFibLeg(context, m, outcome, odd)) onAdded()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = colors.chipBackground
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${com.example.tippscores.data.localization.TeamNames.display(m.homeTeam)} – ${com.example.tippscores.data.localization.TeamNames.display(m.awayTeam)}", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                Text(
                                    "${m.leagueName} · ${m.status} · nyerve: " + (if (net >= 0) "+" else "−") + FibSeries.money(Math.abs(net)),
                                    color = colors.secondaryText, fontSize = 12.sp, maxLines = 1
                                )
                                if (pk.chance != null && value != null) {
                                    Text(
                                        "becsült esély ~" + String.format(java.util.Locale.US, "%.0f", pk.chance * 100) + "% (töréspont " +
                                            String.format(java.util.Locale.US, "%.0f", 100.0 / odd) + "%) · érték " +
                                            (if (value >= 0) "+" else "") + String.format(java.util.Locale.US, "%.0f", value * 100) + "%",
                                        color = if (value >= 0) FibGood else FibBad, fontSize = 12.sp, maxLines = 1
                                    )
                                }
                                if (lg != null && lg.n >= 3) {
                                    Text(
                                        (if (lg.bad) "⚠ " else "") + "ligád mérlege: ${lg.wins}/${lg.n} (" +
                                            String.format(java.util.Locale.US, "%.0f", lg.rate * 100) + "%)",
                                        color = if (lg.bad) FibBad else colors.tertiaryText, fontSize = 12.sp, maxLines = 1
                                    )
                                }
                            }
                            Text(FibSeries.fmt(odd), color = FibGood, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                if (picks.isNotEmpty()) {
                    Text("Érték szerint rendezve. A becslés a piac gólvonalából és az 1X2 szorzókból jön (nem pontos modell). Koppintásra a meccs a szelvényre kerül.", color = colors.tertiaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        }

        val fibSecs = mapOf(
            com.example.tippscores.data.local.UiLayout.FIB_BRAKE to secBrake,
            com.example.tippscores.data.local.UiLayout.FIB_INFO to secInfo, com.example.tippscores.data.local.UiLayout.FIB_RISK to secRisk, com.example.tippscores.data.local.UiLayout.FIB_LIMITS to secLimits,
            com.example.tippscores.data.local.UiLayout.FIB_SERIES to secSeries, com.example.tippscores.data.local.UiLayout.FIB_NEW to secNew, com.example.tippscores.data.local.UiLayout.FIB_PICKER to secPick
        )
        com.example.tippscores.data.local.UiLayout.ordered("fib").forEach { secKey ->
            androidx.compose.runtime.key(secKey) { fibSecs[secKey]?.invoke(this@Column) }
        }
    }

    editMode?.let { cfg ->
        AlertDialog(
            onDismissRequest = { editMode = null },
            title = { Text("#${cfg.label}: számítási mód") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    FibSeries.MODE_NAMES.forEachIndexed { i, name ->
                        val sub = when (i) {
                            0 -> "1, 2, 3, 5, 8, 13 … egység"
                            1 -> "10 szint + amennyit hozzáadsz · célszorzó 5,50"
                            2 -> "10 szint + amennyit hozzáadsz · célszorzó 7,50"
                            else -> "saját tábla, legfeljebb ${FibSeries.MAX_CUSTOM_LEVELS} szint"
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable { modeSel = i; modeError = "" }.padding(vertical = 6.dp)
                        ) {
                            Text(
                                (if (modeSel == i) "● " else "○ ") + name,
                                fontWeight = FontWeight.Bold, fontSize = 14.sp
                            )
                            Text(sub, fontSize = 12.sp, color = colors.secondaryText)
                        }
                    }
                    if (modeSel == 1 || modeSel == 2) {
                        val units = if (modeSel == 1) FibSeries.PRESET_55 else FibSeries.PRESET_75
                        Text(
                            units.mapIndexed { i, u -> "${i + 1}. " + FibSeries.money((u * cfg.unit).toDouble()) }.joinToString(" · "),
                            fontSize = 12.sp, color = colors.secondaryText, modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            "A tábla az egység (${cfg.unit} Ft) többszöröse, az Egység átállításával együtt skálázódik.",
                            fontSize = 12.sp, color = colors.tertiaryText, modifier = Modifier.padding(top = 2.dp)
                        )
                        Text("Saját szintek a 10. után (Ft)", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        extraTexts.indices.toList().chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { i ->
                                    OutlinedTextField(
                                        value = extraTexts[i],
                                        onValueChange = { v -> extraTexts[i] = v.filter { c -> c.isDigit() }.take(8); modeError = "" },
                                        modifier = Modifier.weight(1f), singleLine = true,
                                        label = { Text("${i + 11}. szint", fontSize = 12.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                            if (extraTexts.size < FibSeries.MAX_CUSTOM_LEVELS - 10) {
                                Text("+ Szint", color = FibGood, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                    modifier = Modifier.clickable {
                                        val all = units.map { it * cfg.unit } + extraTexts.mapNotNull { it.toLongOrNull()?.takeIf { v -> v > 0L } }
                                        extraTexts.add(FibSeries.suggestNext(all, if (modeSel == 1) 5.5 else 7.5).toString()); modeError = ""
                                    })
                            }
                            if (extraTexts.isNotEmpty()) {
                                Text("− Szint", color = FibBad, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                    modifier = Modifier.clickable { extraTexts.removeAt(extraTexts.size - 1); modeError = "" })
                            }
                        }
                        Text(
                            "Az új szint javasolt tétje annyi, hogy egy nyerés a célszorzón visszahozza az addigi veszteséget. Átírhatod. " +
                                "Ha a sorozat túlmegy az utolsó szinten is, a következő tétet ugyanígy számolja, nem indul újra.",
                            fontSize = 12.sp, color = colors.tertiaryText, modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    if (modeSel == 3) {
                        Text("Tét szintenként (Ft)", fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                        customTexts.indices.toList().chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { i ->
                                    OutlinedTextField(
                                        value = customTexts[i],
                                        onValueChange = { v -> customTexts[i] = v.filter { c -> c.isDigit() }.take(7); modeError = "" },
                                        modifier = Modifier.weight(1f), singleLine = true,
                                        label = { Text("${i + 1}. szint", fontSize = 12.sp) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp)) {
                            if (customTexts.size < FibSeries.MAX_CUSTOM_LEVELS) {
                                Text("+ Szint", color = FibGood, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                    modifier = Modifier.clickable {
                                        val nums = customTexts.mapNotNull { it.toLongOrNull()?.takeIf { v -> v > 0L } }
                                        customTexts.add(FibSeries.suggestNext(nums, targetText.replace(',', '.').toDoubleOrNull() ?: 0.0).toString()); modeError = ""
                                    })
                            }
                            if (customTexts.size > 1) {
                                Text("− Szint", color = FibBad, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp,
                                    modifier = Modifier.clickable { customTexts.removeAt(customTexts.size - 1); modeError = "" })
                            }
                        }
                        OutlinedTextField(
                            value = targetText,
                            onValueChange = { v -> targetText = v.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6) },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true,
                            label = { Text("Össz szorzó (opcionális)", fontSize = 12.sp) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                        )
                        val nums = customTexts.map { it.toLongOrNull() ?: 0L }
                        if (nums.zipWithNext().any { (a, b) -> b < a }) {
                            Text("Figyelem: valahol csökken a tét a következő szinten.", color = FibWarn, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        if (nums.all { it > 0L }) {
                            Text("Összes kitett tét az utolsó szintig: " + FibSeries.money(nums.sum().toDouble()),
                                fontSize = 12.sp, color = colors.secondaryText, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                    if (modeError.isNotEmpty()) {
                        Text(modeError, color = FibBad, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    Text(
                        "Mód váltásakor a kézi szint törlődik, a sorozat a szelvények alapján újraszámolódik.",
                        fontSize = 12.sp, color = colors.tertiaryText, modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (modeSel == 3) {
                        val nums = customTexts.map { it.toLongOrNull() ?: 0L }
                        if (nums.isEmpty() || nums.any { it <= 0L }) {
                            modeError = "Minden szinthez adj meg pozitív tétet."
                        } else {
                            val o = targetText.replace(',', '.').toDoubleOrNull() ?: 0.0
                            store.setCustom(cfg.label, nums, o)
                            editMode = null; onChanged()
                        }
                    } else if ((modeSel == 1 || modeSel == 2) && extraTexts.any { (it.toLongOrNull() ?: 0L) <= 0L }) {
                        modeError = "Minden hozzáadott szinthez adj meg pozitív tétet."
                    } else {
                        store.setMode(cfg.label, modeSel, extraTexts.mapNotNull { it.toLongOrNull() })
                        editMode = null; onChanged()
                    }
                }) { Text("Mentés") }
            },
            dismissButton = { TextButton(onClick = { editMode = null }) { Text("Mégse") } }
        )
    }
    editUnit?.let { cfg ->
        AlertDialog(
            onDismissRequest = { editUnit = null },
            title = { Text("#${cfg.label}: egység (Ft)") },
            text = {
                OutlinedTextField(
                    value = fieldText, onValueChange = { fieldText = it.filter { c -> c.isDigit() }.take(5) },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    supportingText = { Text("${FibSeries.MIN_UNIT}–${FibSeries.MAX_UNIT} Ft") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    fieldText.toIntOrNull()?.let { store.setUnit(cfg.label, it) }
                    editUnit = null; onChanged()
                }) { Text("Mentés") }
            },
            dismissButton = { TextButton(onClick = { editUnit = null }) { Text("Mégse") } }
        )
    }
    editLevel?.let { cfg ->
        AlertDialog(
            onDismissRequest = { editLevel = null },
            title = { Text("#${cfg.label}: szint kézi beállítása") },
            text = {
                Column {
                    Text(
                        "Ha a korábbi szelvényekben tévedés volt, itt megadhatod, hányadik szinten tartasz. " +
                            "Innentől csak az új szelvényeket számoljuk; az addig elvesztett összeg a szint előtti tételekből adódik.",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = fieldText, onValueChange = { fieldText = it.filter { c -> c.isDigit() }.take(2) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Szint (1–60)") }
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    fieldText.toIntOrNull()?.let { store.setLevel(cfg.label, it) }
                    editLevel = null; onChanged()
                }) { Text("Beállít") }
            },
            dismissButton = { TextButton(onClick = { editLevel = null }) { Text("Mégse") } }
        )
    }
    removeTarget?.let { cfg ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("Sorozat törlése?") },
            text = { Text("#${cfg.label} sorozat beállítása törlődik. A szelvények és címkéik megmaradnak.") },
            confirmButton = {
                TextButton(onClick = { store.remove(cfg.label); removeTarget = null; onChanged() }) { Text("Törlés") }
            },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text("Mégse") } }
        )
    }
}


/** A szelvényre teszi a meccset a Fogadáskészítő piacon (a TippmixOddsCard közös függvényével). */
internal fun addFibLeg(context: android.content.Context, m: Match, outcome: String, odd: Double): Boolean =
    addTippmixLeg(context, m, com.example.tippscores.domain.BetMarkets.BUILDER, outcome, odd)

/** Az összesített eredmény (vonal) és a szint (oszlopok) a lezárt szelvényekből. */
@Composable
private fun FibChart(points: List<FibSeries.Point>, colors: AppColorScheme) {
    if (points.size < 2) {
        Text("A grafikonhoz legalább 2 lezárt szelvény kell.", color = colors.tertiaryText, fontSize = 12.sp)
        return
    }
    val minB = minOf(0.0, points.minOf { it.balance })
    val maxB = maxOf(0.0, points.maxOf { it.balance })
    val span = (maxB - minB).takeIf { it > 1.0 } ?: 1.0
    val maxLevel = points.maxOf { it.level }.coerceAtLeast(1)
    val line = colors.primaryText
    val zero = colors.tertiaryText
    val barColor = FibWarn.copy(alpha = 0.35f)
    Canvas(modifier = Modifier.fillMaxWidth().height(110.dp).padding(vertical = 4.dp)) {
        val w = size.width
        val h = size.height
        val dx = w / (points.size - 1)
        // szintek: oszlopok
        points.forEachIndexed { i, p ->
            val bh = h * 0.35f * p.level / maxLevel
            drawLine(barColor, Offset(i * dx, h), Offset(i * dx, h - bh), strokeWidth = (dx * 0.5f).coerceIn(2f, 14f))
        }
        val yZero = (h * ((maxB - 0.0) / span)).toFloat()
        drawLine(zero, Offset(0f, yZero), Offset(w, yZero), strokeWidth = 1.5f)
        val path = Path()
        points.forEachIndexed { i, p ->
            val y = (h * ((maxB - p.balance) / span)).toFloat()
            if (i == 0) path.moveTo(0f, y) else path.lineTo(i * dx, y)
        }
        drawPath(path, line, style = Stroke(width = 4f))
    }
    val last = points.last()
    Text(
        "Összesített eredmény: " + (if (last.balance >= 0) "+" else "−") + FibSeries.money(Math.abs(last.balance)) +
            " · mélypont: " + FibSeries.money(points.minOf { it.balance }) + " · legmagasabb szint: ${points.maxOf { it.level }}",
        color = colors.secondaryText, fontSize = 12.sp
    )
    Text("Vonal: eredmény, oszlopok: a szelvény utáni szint, vízszintes vonal: 0 Ft.", color = colors.tertiaryText, fontSize = 12.sp)
}

/** A befejezett körök (az első tételtől a nyerésig) és az összesítésük. */
@Composable
private fun FibRounds(rounds: List<FibSeries.Round>, colors: AppColorScheme) {
    if (rounds.isEmpty()) {
        Text("Még nincs lezárt szelvény ebben a sorozatban.", color = colors.tertiaryText, fontSize = 12.sp)
        return
    }
    val done = rounds.filter { it.finished }
    if (done.isNotEmpty()) {
        Text(
            "${done.size} befejezett kör · átlagos mélység ${String.format(java.util.Locale.US, "%.1f", done.map { it.levels }.average())} szint · " +
                "legmélyebb ${done.maxOf { it.levels }} szint · összes nyereség " +
                (if (done.sumOf { it.profit } >= 0) "+" else "−") + FibSeries.money(Math.abs(done.sumOf { it.profit })),
            color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
        )
    }
    val df = java.text.SimpleDateFormat("MM.dd.", java.util.Locale.getDefault())
    rounds.takeLast(10).reversed().forEach { r ->
        Text(
            df.format(java.util.Date(r.startedAt)) + " · ${r.levels} szelvény · tét összesen ${FibSeries.money(r.staked)} · " +
                (if (r.finished) (if (r.profit >= 0) "+" else "−") + FibSeries.money(Math.abs(r.profit)) else "folyamatban: " + FibSeries.money(r.profit)),
            color = when {
                !r.finished -> FibWarn
                r.profit >= 0 -> FibGood
                else -> FibBad
            },
            fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
        )
    }
}


/** Találati arány a töréspont mellett, ligák és szorzósávok szerint, valamint Monte Carlo szimuláció. */
@Composable
private fun FibAnalysisView(slips: List<Slip>, cfg: FibConfig, lastOdd: Double, colors: AppColorScheme) {
    val hit = remember(slips, cfg) { FibAnalysis.hit(slips, cfg) }
    var pText by rememberSaveable { mutableStateOf("") }
    var oddText by rememberSaveable { mutableStateOf("") }
    var sim by remember { mutableStateOf<FibAnalysis.SimResult?>(null) }

    if (hit.n == 0) {
        Text("Még nincs lezárt szelvény ebben a sorozatban: a találati arányt nem tudom kiszámolni. A szimulációhoz megadhatsz saját értéket.", color = colors.tertiaryText, fontSize = 12.sp)
    } else {
        val pct = { v: Double -> String.format(java.util.Locale.US, "%.1f", v * 100) + "%" }
        val ok = hit.rate >= hit.breakEven
        Text(
            "Találati arány: ${hit.wins}/${hit.n} = ${pct(hit.rate)} · átlagos szorzó ${FibSeries.fmt(hit.avgOdd)} · töréspont ${pct(hit.breakEven)}",
            color = if (ok) FibGood else FibBad, fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
        Text(
            if (hit.n < 20) "Kevés minta (${hit.n} szelvény): a találati arány még nem megbízható."
            else if (ok) "A találati arány a töréspont fölött van: ez eddig nyereséges."
            else "A találati arány a töréspont alatt van: ezzel a szorzóval hosszabb távon veszteség várható, a Fibonacci-lépcső ezt nem változtatja meg.",
            color = colors.secondaryText, fontSize = 12.sp
        )
        val lg = remember(slips, cfg) { FibAnalysis.byLeague(slips, cfg) }
        val bands = remember(slips, cfg) { FibAnalysis.byOddBand(slips, cfg) }
        if (bands.isNotEmpty()) {
            Text("Szorzósáv szerint", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            bands.forEach {
                Text(
                    "${it.label}: ${it.wins}/${it.n} (${pct(it.rate)}) · töréspont ${pct(it.breakEven)}",
                    color = if (it.bad) FibBad else colors.secondaryText, fontSize = 12.sp
                )
            }
        }
        if (lg.isNotEmpty()) {
            Text("Liga szerint", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            lg.take(8).forEach {
                Text(
                    (if (it.bad) "⚠ " else "") + "${it.label}: ${it.wins}/${it.n} (${pct(it.rate)})",
                    color = if (it.bad) FibBad else colors.secondaryText, fontSize = 12.sp
                )
            }
        }
    }

    Text("🎲 Szimuláció", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 8.dp))
    val defP = if (hit.n >= 5) hit.rate * 100 else if (hit.breakEven > 0) hit.breakEven * 100 else 30.0
    val defOdd = if (hit.avgOdd > 1.0) hit.avgOdd else if (lastOdd > 1.0) lastOdd else 2.9
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = pText, onValueChange = { pText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5) },
            modifier = Modifier.weight(1f), singleLine = true,
            label = { Text("Találati arány % (üresen: ${String.format(java.util.Locale.US, "%.1f", defP)})", fontSize = 12.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        OutlinedTextField(
            value = oddText, onValueChange = { oddText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(5) },
            modifier = Modifier.width(110.dp), singleLine = true,
            label = { Text("Szorzó (${FibSeries.fmt(defOdd)})", fontSize = 12.sp) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
    }
    Text(
        "Szimulálás (100 fogadás, 4000 próba)",
        color = FibGood, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.padding(top = 6.dp).clickable {
            val p = ((pText.replace(',', '.').toDoubleOrNull() ?: defP) / 100.0).coerceIn(0.01, 0.99)
            val o = (oddText.replace(',', '.').toDoubleOrNull() ?: defOdd).coerceAtLeast(1.05)
            sim = FibAnalysis.simulate(p, o, cfg.unit, table = FibSeries.extended(cfg, 40))
        }
    )
    sim?.let { r ->
        val pc = { v: Double -> String.format(java.util.Locale.US, "%.1f", v * 100) + "%" }
        Text("100 fogadás alatt az esély, hogy eléred a…", color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Text("8. szintet: ${pc(r.pReach8)} · 10.: ${pc(r.pReach10)} · 12.: ${pc(r.pReach12)} · 15.: ${pc(r.pReach15)}", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("Tipikus legmagasabb szint: ${r.medianMaxLevel} · legrosszabb 5%-ban a körben elvesztett összeg ≥ ${FibSeries.money(r.p95MaxLoss)}", color = colors.primaryText, fontSize = 12.sp)
        Text(
            "Eredmény 100 fogadás után: közép ${if (r.medianBalance >= 0) "+" else "−"}${FibSeries.money(Math.abs(r.medianBalance))} · veszteséggel zár: ${pc(r.pNegative)}",
            color = if (r.medianBalance >= 0) FibGood else FibBad, fontSize = 12.sp, fontWeight = FontWeight.Bold
        )
        Text("A szimuláció véletlen: a valóság eltérhet. Kis mintából számolt találati aránynál különösen bizonytalan.", color = colors.tertiaryText, fontSize = 12.sp)
    }
}


/** A függő Fibonacci-szelvény meccse élő állással, és hogy a piac most hol tart. */
/** A függő szelvény meccse és állása a sorozat-chipen. level: 0 = nem kezdődött, 1 = nyerésre áll, 2 = nyert, 3 = vesztésre áll, 4 = vesztett. */
private class SeriesLive(val text: String, val level: Int)

private fun seriesLive(slip: com.example.tippscores.data.local.Slip?, matches: List<Match>): SeriesLive? {
    if (slip == null || slip.legs.isEmpty()) return null
    val states = slip.legs.map { leg ->
        val m = com.example.tippscores.domain.LegMatch.find(leg, matches)
        val h = m?.homeScore
        val a = m?.awayScore
        val now = if (m != null && h != null && a != null)
            com.example.tippscores.data.local.SlipStore.evaluate(leg.market, leg.outcome, h, a) else null
        val finished = m != null && TipStore.isFinishedStatus(m.status)
        when {
            m == null -> 0
            finished && now == true -> 2
            finished && now == false -> 4
            finished -> 0
            m.isLive && now == true && (leg.outcome.contains("Több") || leg.outcome.contains("Igen")) -> 2
            m.isLive && now == true -> 1
            m.isLive && now == false -> 3
            else -> 0
        }
    }
    val level = when {
        states.any { it == 4 } -> 4
        states.all { it == 2 } -> 2
        states.any { it == 3 } -> 3
        states.any { it == 1 || it == 2 } -> 1
        else -> 0
    }
    // A megjelenített meccs: az első élő, különben az első láb
    val idx = states.indexOfFirst { it in 1..3 }.let { if (it >= 0) it else 0 }
    val leg = slip.legs[idx]
    val m = com.example.tippscores.domain.LegMatch.find(leg, matches)
    val name = com.example.tippscores.data.localization.TeamNames.display(leg.homeTeam) + " – " +
        com.example.tippscores.data.localization.TeamNames.display(leg.awayTeam)
    val h = m?.homeScore
    val a = m?.awayScore
    val tail = when {
        m == null -> ""
        h != null && a != null && (m.isLive || TipStore.isFinishedStatus(m.status)) -> "  $h–$a" + (if (m.isLive) " · ${m.status}" else "")
        m.status.isNotBlank() -> "  ${m.status}"
        else -> ""
    }
    val more = if (slip.legs.size > 1) "  +${slip.legs.size - 1}" else ""
    return SeriesLive(name + tail + more, level)
}

@Composable
private fun SeriesLiveBadge(live: SeriesLive, modifier: Modifier = Modifier) {
    val bg: Color
    val fg: Color
    when (live.level) {
        1 -> { bg = Color(0xFFDCFCE7); fg = Color(0xFF166534) }
        2 -> { bg = Color(0xFF15803D); fg = Color.White }
        3 -> { bg = Color(0xFFFEE2E2); fg = Color(0xFF991B1B) }
        4 -> { bg = Color(0xFFB91C1C); fg = Color.White }
        else -> { bg = Color(0xFFEEF2F7); fg = Color(0xFF475569) }
    }
    Surface(modifier = modifier, shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            live.text,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun FibLegLive(leg: com.example.tippscores.data.local.SlipLeg, m: Match?, colors: AppColorScheme) {
    val title = "⚽ ${leg.homeTeam} – ${leg.awayTeam}"
    val marketText = if (leg.market == com.example.tippscores.domain.BetMarkets.BUILDER) leg.outcome else leg.market + ": " + leg.outcome
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
        Text(title, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
        val h = m?.homeScore
        val a = m?.awayScore
        if (m == null) {
            Text("$marketText · @${FibSeries.fmt(leg.odd)} · nincs élő adat (a meccs nem a megjelenített napon van)", color = colors.tertiaryText, fontSize = 12.sp)
        } else {
        val finished = TipStore.isFinishedStatus(m.status)
        val score = if (h != null && a != null) "$h–$a" else "–"
        val now = if (h != null && a != null) com.example.tippscores.data.local.SlipStore.evaluate(leg.market, leg.outcome, h, a) else null
        val stateText: String
        val stateColor: Color
        when {
            finished && now == true -> { stateText = "✔ megnyerte"; stateColor = FibGood }
            finished && now == false -> { stateText = "✘ elvesztette"; stateColor = FibBad }
            finished -> { stateText = "lejárt, kiértékelés alatt"; stateColor = FibWarn }
            m.isLive && now == true && (leg.outcome.contains("Több") || leg.outcome.contains("Igen")) -> { stateText = "✔ már teljesült"; stateColor = FibGood }
            m.isLive && now == true -> { stateText = "most nyerő"; stateColor = FibGood }
            m.isLive && now == false -> { stateText = "most nem nyerő"; stateColor = FibBad }
            m.isLive -> { stateText = "folyamatban"; stateColor = FibWarn }
            else -> { stateText = "kezdés: ${m.status}"; stateColor = colors.secondaryText }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                score, color = if (m.isLive) FibBad else colors.primaryText,
                fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                (if (m.isLive) "● ${m.status} · " else if (finished) "Vége · " else "") + stateText,
                color = stateColor, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
        }
        Text("$marketText · @${FibSeries.fmt(leg.odd)} · ${m.leagueName}", color = colors.secondaryText, fontSize = 12.sp)
    }
    }
}
