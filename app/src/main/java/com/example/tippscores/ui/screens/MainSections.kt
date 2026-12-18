package com.example.tippscores.ui.screens

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.BankrollStore
import com.example.tippscores.data.local.DashCardPref
import com.example.tippscores.data.local.DashboardPrefs
import com.example.tippscores.data.local.QuickStake
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.ValueScan
import com.example.tippscores.domain.toSlipLeg
import com.example.tippscores.ui.components.ReportTab
import com.example.tippscores.ui.components.SlipTab
import com.example.tippscores.ui.components.ValueTipsTab
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlin.math.roundToInt

/** Az alsó sáv fülei (a Meccslista és az Élő a MatchListScreen saját tartalma). */
object MainSection {
    const val SLIP = "slip"
    const val FIB = "fib"
    const val TIPS = "tips"
    const val DASH = "dash"
    const val STATS = "stats"
    const val LIST = "list"
    const val LIVE = "live"
}

/**
 * Az alsó sáv új fülei egy helyen: Szelvény, Tippek és Egyenleg (benne az Áttekintő és a Statisztika).
 * [navigate] egy másik fülre ugrik (MainSection kulcsokkal), [openMatch] megnyitja a meccs részleteit.
 */
@Composable
fun MainSectionHost(
    section: String,
    matches: List<Match>,
    tipStore: TipStore,
    navigate: (String) -> Unit,
    openMatch: (String) -> Unit,
    /** A főoldalon kiválasztott nap (0 = ma); a [matches] ennek a meccseit tartalmazza. */
    baseOffset: Int = 0,
    /** Másik nap meccseinek betöltése (offset, kényszerített frissítés); null: nincs napválasztó. */
    dayLoader: (suspend (Int, Boolean) -> List<Match>)? = null,
    /** A főlista automatikus frissítésének állapota (a Szelvény fül sávjához); null = nincs. */
    listRefresh: com.example.tippscores.ui.components.ListRefreshInfo? = null
) {
    var slipVersion by remember { mutableIntStateOf(0) }
    val day = com.example.tippscores.ui.components.rememberDayScope(matches, baseOffset, dayLoader)

    when (section) {
        MainSection.SLIP -> {
            com.example.tippscores.ui.components.DayScoped(day) { dayMatches, dayOffset ->
                SlipTab(
                    matches = dayMatches,
                    slipVersion = slipVersion,
                    onSlipChanged = { slipVersion++ },
                    dayOffset = dayOffset,
                    // Az automatikus frissítés csak a főlistán kiválasztott napra fut
                    listRefresh = if (dayOffset == baseOffset) listRefresh else null
                )
            }
        }

        MainSection.FIB -> {
            com.example.tippscores.ui.components.DayScoped(day) { dayMatches, dayOffset ->
                SlipTab(
                    matches = dayMatches,
                    slipVersion = slipVersion,
                    onSlipChanged = { slipVersion++ },
                    dayOffset = dayOffset,
                    listRefresh = if (dayOffset == baseOffset) listRefresh else null,
                    fibMode = true
                )
            }
        }

        MainSection.TIPS -> {
            TipsSection(
                day = day,
                tipStore = tipStore,
                slipVersion = slipVersion,
                onSlipChanged = { slipVersion++ }
            )
        }

        MainSection.DASH, MainSection.STATS -> {
            com.example.tippscores.ui.components.BalanceHost(
                start = if (section == MainSection.STATS) 2 else 0,
                version = slipVersion,
                dashboard = { DashboardSection(matches = matches, tipStore = tipStore, navigate = navigate, openMatch = openMatch) },
                report = { ReportTab(slipVersion = slipVersion) }
            )
        }

        else -> {
            Box(modifier = Modifier.fillMaxSize())
        }
    }
}

// ============================================================
// TIPPEK: értékes tippek + saját tippjáték
// ============================================================

@Composable
private fun TipsSection(
    day: com.example.tippscores.ui.components.DayScopeState,
    tipStore: TipStore,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    var modeRaw by rememberSaveable { mutableIntStateOf(0) }
    // A belső módok: 0 = értékes, 1 = saját tippjáték, 2 = esélyes, 3 = napi tippek (a kijelzett sorrend más)
    val allModes = listOf(
        Triple(0, "💎 Értékes", com.example.tippscores.data.local.UiLayout.TIPS_MODE_VALUE),
        Triple(3, "⭐ Napi", com.example.tippscores.data.local.UiLayout.TIPS_MODE_DAILY),
        Triple(2, "🎯 Esélyes", com.example.tippscores.data.local.UiLayout.TIPS_MODE_ADV),
        Triple(1, "📝 Saját", com.example.tippscores.data.local.UiLayout.TIPS_MODE_OWN)
    ).filter { com.example.tippscores.data.local.UiLayout.visible(it.third) }
    // Ha a kiválasztott mód el van rejtve, az első látható mód jelenik meg
    val mode = if (allModes.any { it.first == modeRaw }) modeRaw else allModes.firstOrNull()?.first ?: modeRaw

    Column(modifier = Modifier.fillMaxSize()) {
        if (allModes.size > 1) com.example.tippscores.ui.components.SlantTabs(
            names = allModes.map { com.example.tippscores.domain.SettingFind.title(it.second) },
            selected = allModes.indexOfFirst { it.first == mode }.coerceAtLeast(0),
            tone = com.example.tippscores.ui.components.PageTone.now(),
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)
        ) { modeRaw = allModes[it].first }

        Box(modifier = Modifier.weight(1f)) {
          androidx.compose.animation.Crossfade(
            targetState = mode,
            animationSpec = androidx.compose.animation.core.tween(180),
            label = "tipsMode"
          ) { m ->
            if (m == 0) {
                com.example.tippscores.ui.components.DayScoped(day) { dayMatches, dayOffset ->
                    ValueTipsTab(
                        matches = dayMatches,
                        slipVersion = slipVersion,
                        onSlipChanged = onSlipChanged
                    )
                }
            } else if (m == 3) {
                com.example.tippscores.ui.components.DayScoped(day) { dayMatches, dayOffset ->
                    com.example.tippscores.ui.components.DailyTipsTab(
                        matches = dayMatches,
                        dayOffset = dayOffset,
                        slipVersion = slipVersion,
                        onSlipChanged = onSlipChanged
                    )
                }
            } else if (m == 2) {
                com.example.tippscores.ui.components.DayScoped(day) { dayMatches, dayOffset ->
                    com.example.tippscores.ui.components.AdvisorTab(
                        matches = dayMatches,
                        slipVersion = slipVersion,
                        onSlipChanged = onSlipChanged
                    )
                }
            } else {
                OwnTipsTab(tipStore = tipStore)
            }
          }
        }
    }
}

// ============================================================
// ÁTTEKINTŐ (dashboard)
// ============================================================

private val DashGood = Color(0xFF16A34A)
private val DashBad = Color(0xFFDC2626)
private val DashWarn = Color(0xFFD97706)

private val TIME_REGEX = Regex("^\\d{1,2}:\\d{2}$")

private fun isFavoriteMatch(m: Match): Boolean =
    m.isFavorite || m.isHomeTeamFollowed || m.isAwayTeamFollowed

private fun money(value: Double): String =
    String.format(Locale("hu", "HU"), "%,.0f", value) + " Ft"

private fun signedMoney(value: Double): String =
    (if (value >= 0) "+" else "−") + money(kotlin.math.abs(value))

@Composable
private fun DashCard(
    title: String,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalAppColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                if (onClick != null) {
                    Text("›", color = colors.tertiaryText, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, valueColor: Color? = null) {
    val colors = LocalAppColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                color = valueColor ?: colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp
            )
            Text(label, color = colors.tertiaryText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun KeyValueRow(label: String, value: String, valueColor: Color? = null) {
    val colors = LocalAppColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun DashboardSection(
    matches: List<Match>,
    tipStore: TipStore,
    navigate: (String) -> Unit,
    openMatch: (String) -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current

    val dashPrefs = remember { DashboardPrefs(context) }
    var cards by remember { mutableStateOf(dashPrefs.load()) }
    var editing by rememberSaveable { mutableStateOf(false) }
    // A szelvény-piszkozat változásához (gyors szelvény gombok)
    var dataVersion by remember { mutableIntStateOf(0) }

    val slipStore = remember { SlipStore(context) }
    val allSlips = remember(matches, dataVersion) { slipStore.slips() }
    val slipStats = remember(matches, dataVersion) { slipStore.stats() }
    val tipStats = remember(matches) { tipStore.stats() }
    val scan = remember(matches) { ValueScanService.cached(matches) }

    fun updateCards(list: List<DashCardPref>) {
        cards = list
        dashPrefs.save(list)
    }

    var quickOpen by rememberSaveable { mutableStateOf(false) }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.DASH_EDIT)) item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    modifier = Modifier.clickable { editing = !editing },
                    shape = RoundedCornerShape(10.dp),
                    color = if (editing) ThemeSettings.accent else colors.cardBackground
                ) {
                    Text(
                        if (editing) "✓ Kész" else "✎ Testreszabás",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        color = if (editing) Color.White else colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }

        if (editing) {
            item {
                DashboardEditor(
                    cards = cards,
                    onChange = { updateCards(it) },
                    onReset = {
                        dashPrefs.reset()
                        cards = dashPrefs.load()
                    }
                )
            }
        }

        val visible = cards.filter { it.enabled && com.example.tippscores.data.local.UiLayout.visible("dash:${it.id}") }.map { it.id }

        if (visible.isEmpty()) {
            item {
                Text(
                    "Minden kártya el van rejtve. A „Testreszabás” gombbal kapcsolhatsz be újakat.",
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
            }
        }

        items(visible, key = { it }) { id ->
            when (id) {
                DashboardPrefs.COUNTS -> CountsCard(matches, allSlips)
                DashboardPrefs.BANKROLL -> BankrollCard(allSlips, slipStats, navigate)
                DashboardPrefs.MONTHLY_GOAL -> com.example.tippscores.ui.components.MonthlyGoalCard(allSlips, colors)
                DashboardPrefs.OPEN_SLIPS -> OpenSlipsCard(allSlips, navigate)
                DashboardPrefs.LIVE -> LiveCard(matches, navigate, openMatch)
                DashboardPrefs.UPCOMING -> UpcomingCard(matches, openMatch)
                DashboardPrefs.VALUE_TIPS -> ValueTipsCard(
                    scan = scan,
                    slipStore = slipStore,
                    dataVersion = dataVersion,
                    onChanged = { dataVersion++ },
                    navigate = navigate
                )
                DashboardPrefs.OWN_TIPS -> OwnTipsCard(tipStats, navigate)
                DashboardPrefs.SHORTCUTS -> ShortcutsCard(navigate)
            }
        }
    }

    // Lebegő „+ Szelvény” gomb: gyors szelvény-sablonok vagy az üres szelvény megnyitása
    if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.DASH_FAB)) Surface(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = 16.dp)
            .clickable { quickOpen = true },
        shape = RoundedCornerShape(28.dp),
        color = ThemeSettings.accent,
        shadowElevation = 6.dp
    ) {
        Text(
            "＋ Szelvény",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            color = Color.White,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 14.sp
        )
    }
    }

    if (quickOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { quickOpen = false },
            title = { Text("Gyors szelvény", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column {
                    Text(
                        "Válassz egy sablont a mai értékes tippekből, vagy nyisd meg az üres szelvényt.",
                        color = colors.secondaryText,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    com.example.tippscores.ui.components.PresetList(
                        tips = scan?.tips.orEmpty(),
                        colors = colors
                    ) { preview ->
                        preview.legs.forEach { slipStore.addToDraft(it) }
                        dataVersion++
                        quickOpen = false
                        navigate(MainSection.SLIP)
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    quickOpen = false
                    navigate(MainSection.SLIP)
                }) { Text("Üres szelvény", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { quickOpen = false }) { Text("Mégse") }
            }
        )
    }
}

// ------------------------------------------------------------
// Testreszabás
// ------------------------------------------------------------

@Composable
private fun DashboardEditor(
    cards: List<DashCardPref>,
    onChange: (List<DashCardPref>) -> Unit,
    onReset: () -> Unit
) {
    val colors = LocalAppColors.current

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in cards.indices) return
        val list = cards.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        onChange(list)
    }

    DashCard(title = "✎ Kártyák sorrendje és láthatósága") {
        cards.forEachIndexed { index, card ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(
                    checked = card.enabled,
                    onCheckedChange = { checked ->
                        onChange(cards.map { if (it.id == card.id) it.copy(enabled = checked) else it })
                    }
                )
                Text(
                    DashboardPrefs.title(card.id),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    color = if (card.enabled) colors.primaryText else colors.tertiaryText,
                    fontSize = 12.sp
                )
                Text(
                    "▲",
                    modifier = Modifier
                        .clickable(enabled = index > 0) { move(index, -1) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (index > 0) ThemeSettings.accent else colors.tertiaryText,
                    fontSize = 14.sp
                )
                Text(
                    "▼",
                    modifier = Modifier
                        .clickable(enabled = index < cards.lastIndex) { move(index, 1) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    color = if (index < cards.lastIndex) ThemeSettings.accent else colors.tertiaryText,
                    fontSize = 14.sp
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "↺ Alapértelmezett sorrend",
            modifier = Modifier
                .clickable(onClick = onReset)
                .padding(vertical = 6.dp),
            color = ThemeSettings.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}

// ------------------------------------------------------------
// Kártyák
// ------------------------------------------------------------

@Composable
private fun CountsCard(matches: List<Match>, allSlips: List<com.example.tippscores.data.local.Slip>) {
    val liveCount = matches.count { it.isLive }
    val openCount = allSlips.count { it.status == SlipStatus.OPEN }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Tile("meccs ma", matches.size.toString(), Modifier.weight(1f))
        Tile(
            "élő",
            liveCount.toString(),
            Modifier.weight(1f),
            if (liveCount > 0) DashBad else null
        )
        Tile("nyitott szelvény", openCount.toString(), Modifier.weight(1f))
    }
}

@Composable
private fun BankrollCard(
    allSlips: List<com.example.tippscores.data.local.Slip>,
    slipStats: com.example.tippscores.data.local.SlipStats,
    navigate: (String) -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val bankrollStore = remember { BankrollStore(context) }

    DashCard(title = "💰 Keret és eredmény", onClick = { navigate(MainSection.SLIP) }) {
        if (bankrollStore.configured) {
            val current = BankrollStore.current(bankrollStore.effectiveInitial, allSlips)
            val diff = current - bankrollStore.effectiveInitial
            KeyValueRow("Aktuális keret", money(current))
            KeyValueRow(
                "Induló kerethez képest",
                signedMoney(diff),
                if (diff >= 0) DashGood else DashBad
            )
            val dayStaked = BankrollStore.staked(allSlips, 1)
            val weekStaked = BankrollStore.staked(allSlips, 7)
            KeyValueRow(
                "Tét az elmúlt 24 órában",
                money(dayStaked.toDouble()) +
                    if (bankrollStore.dailyLimit > 0) " / ${money(bankrollStore.dailyLimit.toDouble())}" else "",
                if (bankrollStore.dailyLimit > 0 && dayStaked > bankrollStore.dailyLimit) DashBad else null
            )
            KeyValueRow(
                "Tét az elmúlt 7 napban",
                money(weekStaked.toDouble()) +
                    if (bankrollStore.weeklyLimit > 0) " / ${money(bankrollStore.weeklyLimit.toDouble())}" else "",
                if (bankrollStore.weeklyLimit > 0 && weekStaked > bankrollStore.weeklyLimit) DashBad else null
            )
        } else {
            Text(
                "A keret nincs beállítva. A Szelvény fülön megadhatod az induló keretet és a tétkorlátokat.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        }
        if (slipStats.settled > 0) {
            Spacer(Modifier.height(6.dp))
            KeyValueRow("Lezárt szelvények", "${slipStats.wins}/${slipStats.settled} nyert")
            KeyValueRow(
                "Eredmény (ROI)",
                signedMoney(slipStats.profit) + "  (" +
                    (if (slipStats.roiPercent >= 0) "+" else "") +
                    String.format(Locale.US, "%.1f", slipStats.roiPercent) + "%)",
                if (slipStats.profit >= 0) DashGood else DashBad
            )
        }
    }
}

@Composable
private fun OpenSlipsCard(
    allSlips: List<com.example.tippscores.data.local.Slip>,
    navigate: (String) -> Unit
) {
    val colors = LocalAppColors.current
    val openSlips = allSlips.filter { it.status == SlipStatus.OPEN }

    DashCard(title = "🎟 Nyitott szelvények", onClick = { navigate(MainSection.SLIP) }) {
        if (openSlips.isEmpty()) {
            Text(
                "Nincs nyitott szelvényed. Az Értékes tippekből vagy a meccsek Szorzók füléről összeállíthatsz egyet.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        } else {
            openSlips.take(4).forEach { slip ->
                val won = slip.legs.count { it.won == true }
                val lost = slip.legs.count { it.won == false }
                val waiting = slip.legs.count { it.won == null }
                val kind = slip.system ?: if (slip.legs.size == 1) "Egyes" else "${slip.legs.size} tipp"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "$kind • tét ${money(slip.stake.toDouble())}",
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "✅ $won  ❌ $lost  ⏳ $waiting",
                        color = if (lost > 0 && !slip.isSystem) DashBad else colors.secondaryText,
                        fontSize = 12.sp
                    )
                }
            }
            if (openSlips.size > 4) {
                Text(
                    "+${openSlips.size - 4} további nyitott szelvény",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun LiveCard(matches: List<Match>, navigate: (String) -> Unit, openMatch: (String) -> Unit) {
    val colors = LocalAppColors.current
    val liveSorted = matches.filter { it.isLive }.sortedByDescending { isFavoriteMatch(it) }

    DashCard(title = "🔴 Élő meccsek", onClick = { navigate(MainSection.LIVE) }) {
        if (liveSorted.isEmpty()) {
            Text("Most nincs élő meccs.", color = colors.secondaryText, fontSize = 12.sp)
        } else {
            liveSorted.take(6).forEach { m ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openMatch(m.id) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        (if (isFavoriteMatch(m)) "★ " else "") + "${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)}",
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(
                        "${m.homeScore ?: 0}–${m.awayScore ?: 0}  ${m.status}",
                        color = DashBad,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
            if (liveSorted.size > 6) {
                Text(
                    "+${liveSorted.size - 6} további élő meccs",
                    color = colors.tertiaryText,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun UpcomingCard(matches: List<Match>, openMatch: (String) -> Unit) {
    val colors = LocalAppColors.current
    val upcoming = matches
        .filter { isFavoriteMatch(it) && !it.isLive && TIME_REGEX.matches(it.status.trim()) }
        .sortedBy { it.status.trim().padStart(5, '0') }

    DashCard(title = "★ Következő kedvenc meccseid") {
        if (upcoming.isEmpty()) {
            Text(
                "Nincs még el nem kezdődött kedvenc meccsed ma. A csillaggal jelölhetsz meccset vagy csapatot.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        } else {
            upcoming.take(4).forEach { m ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openMatch(m.id) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)}",
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(
                        m.status,
                        color = colors.secondaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ValueTipsCard(
    scan: ValueScan?,
    slipStore: SlipStore,
    dataVersion: Int,
    onChanged: () -> Unit,
    navigate: (String) -> Unit
) {
    val colors = LocalAppColors.current
    val context = LocalContext.current
    val tips = scan?.tips.orEmpty().take(3)

    var stake by remember { mutableIntStateOf(QuickStake.last(context)) }
    val draftKeys = remember(dataVersion) {
        slipStore.draft().map { "${it.matchId}|${it.market}|${it.outcome}" }.toSet()
    }

    DashCard(title = "💎 A nap legjobb értékes tippjei", onClick = { navigate(MainSection.TIPS) }) {
        if (scan == null) {
            Text(
                "Még nem futott le a keresés ehhez a naphoz. Koppints ide, és a Tippek fülön elindíthatod.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        } else if (tips.isEmpty()) {
            Text(
                "Most nincs olyan meccs, ahol a modell megbízható értéket látna.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        } else {
            tips.forEach { tip ->
                val onSlip = "${tip.matchId}|${tip.market}|${tip.outcome}" in draftKeys
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${TeamNames.display(tip.homeTeam)} – ${TeamNames.display(tip.awayTeam)}",
                            color = colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                        Text(
                            "${tip.outcome} @ ${String.format(Locale.US, "%.2f", tip.odd)}" +
                                "  •  érték ${(tip.edge * 100).roundToInt()}%" +
                                "  •  megbízhatóság ${tip.confidence}",
                            color = DashGood,
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        modifier = Modifier.clickable {
                            if (onSlip) slipStore.removeFromDraft(tip.matchId)
                            else slipStore.addToDraft(tip.toSlipLeg())
                            onChanged()
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (onSlip) colors.statusChipBackground else ThemeSettings.accent
                    ) {
                        Text(
                            if (onSlip) "✓ Szelvényen" else "+ Szelvényre",
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            color = if (onSlip) colors.primaryText else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text("Tét a gyors szelvényhez", color = colors.tertiaryText, fontSize = 10.sp)
            Row(modifier = Modifier.fillMaxWidth()) {
                QuickStake.CHOICES.forEachIndexed { index, value ->
                    val chosen = stake == value
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (index < QuickStake.CHOICES.lastIndex) 6.dp else 0.dp, top = 4.dp)
                            .clickable { stake = value },
                        shape = RoundedCornerShape(8.dp),
                        color = if (chosen) ThemeSettings.accent else colors.chipBackground
                    ) {
                        Text(
                            money(value.toDouble()),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            color = if (chosen) Color.White else colors.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        tips.forEach { slipStore.addToDraft(it.toSlipLeg()) }
                        QuickStake.setPending(context, stake)
                        onChanged()
                        navigate(MainSection.SLIP)
                    },
                shape = RoundedCornerShape(10.dp),
                color = ThemeSettings.accent
            ) {
                Text(
                    "➕ Mind a ${tips.size} szelvényre, tét ${money(stake.toDouble())}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            Text(
                "A leadás előtt a Szelvény fülön még ellenőrizheted és megerősítheted.",
                modifier = Modifier.padding(top = 4.dp),
                color = colors.tertiaryText,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun OwnTipsCard(tipStats: com.example.tippscores.data.local.TipStats, navigate: (String) -> Unit) {
    val colors = LocalAppColors.current
    DashCard(title = "🎯 Saját tippjáték", onClick = { navigate(MainSection.TIPS) }) {
        if (tipStats.total == 0) {
            Text(
                "Még nincs tipped. Egy meccs megnyitása után a Tipp fülön leadhatod az elsőt.",
                color = colors.secondaryText,
                fontSize = 12.sp
            )
        } else {
            KeyValueRow("Pont", tipStats.points.toString())
            KeyValueRow("Találati arány", "${tipStats.hitRatePercent}%")
            KeyValueRow(
                "Nyerő széria",
                tipStats.currentStreak.toString(),
                if (tipStats.currentStreak >= 3) DashWarn else null
            )
        }
    }
}

@Composable
private fun ShortcutsCard(navigate: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            "📈 Statisztika" to MainSection.STATS,
            "📅 Meccslista" to MainSection.LIST
        ).forEach { (title, target) ->
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clickable { navigate(target) },
                shape = RoundedCornerShape(12.dp),
                color = ThemeSettings.accent
            ) {
                Text(
                    title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
