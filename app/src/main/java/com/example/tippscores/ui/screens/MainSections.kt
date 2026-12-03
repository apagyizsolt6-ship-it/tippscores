package com.example.tippscores.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ValueScanService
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
    const val TIPS = "tips"
    const val DASH = "dash"
    const val STATS = "stats"
    const val LIST = "list"
    const val LIVE = "live"
}

/**
 * Az alsó sáv új fülei egy helyen: Szelvény, Tippek, Áttekintő és Statisztika.
 * [navigate] egy másik fülre ugrik (MainSection kulcsokkal), [openMatch] megnyitja a meccs részleteit.
 */
@Composable
fun MainSectionHost(
    section: String,
    matches: List<Match>,
    tipStore: TipStore,
    navigate: (String) -> Unit,
    openMatch: (String) -> Unit
) {
    var slipVersion by remember { mutableIntStateOf(0) }

    when (section) {
        MainSection.SLIP -> {
            SlipTab(
                matches = matches,
                slipVersion = slipVersion,
                onSlipChanged = { slipVersion++ }
            )
        }

        MainSection.TIPS -> {
            TipsSection(
                matches = matches,
                tipStore = tipStore,
                slipVersion = slipVersion,
                onSlipChanged = { slipVersion++ }
            )
        }

        MainSection.DASH -> {
            DashboardSection(
                matches = matches,
                tipStore = tipStore,
                navigate = navigate,
                openMatch = openMatch
            )
        }

        MainSection.STATS -> {
            ReportTab(slipVersion = slipVersion)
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
    matches: List<Match>,
    tipStore: TipStore,
    slipVersion: Int,
    onSlipChanged: () -> Unit
) {
    val colors = LocalAppColors.current
    var mode by remember { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp)
        ) {
            listOf("💎 Értékes tippek", "🎯 Saját tippjáték").forEachIndexed { index, title ->
                val selected = mode == index
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = if (index == 0) 6.dp else 0.dp)
                        .clickable { mode = index },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) ThemeSettings.accent else colors.cardBackground
                ) {
                    Text(
                        title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp),
                        color = if (selected) Color.White else colors.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (mode == 0) {
                ValueTipsTab(
                    matches = matches,
                    slipVersion = slipVersion,
                    onSlipChanged = onSlipChanged
                )
            } else {
                OwnTipsTab(tipStore = tipStore)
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
        color = colors.cardBackground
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
        color = colors.cardBackground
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

    val slipStore = remember { SlipStore(context) }
    val bankrollStore = remember { BankrollStore(context) }

    val allSlips = remember(matches) { slipStore.slips() }
    val slipStats = remember(matches) { slipStore.stats() }
    val tipStats = remember(matches) { tipStore.stats() }
    val scan = remember(matches) { ValueScanService.cached(matches) }

    val openSlips = allSlips.filter { it.status == SlipStatus.OPEN }
    val liveMatches = matches.filter { it.isLive }
    val liveSorted = liveMatches.sortedByDescending { isFavoriteMatch(it) }
    val upcomingFavorites = matches
        .filter { isFavoriteMatch(it) && !it.isLive && TIME_REGEX.matches(it.status.trim()) }
        .sortedBy { it.status.trim().padStart(5, '0') }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // --- Számok egy pillantásra ---
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Tile("meccs ma", matches.size.toString(), Modifier.weight(1f))
                Tile(
                    "élő",
                    liveMatches.size.toString(),
                    Modifier.weight(1f),
                    if (liveMatches.isNotEmpty()) DashBad else null
                )
                Tile("nyitott szelvény", openSlips.size.toString(), Modifier.weight(1f))
            }
        }

        // --- Keret ---
        item {
            DashCard(title = "💰 Keret és eredmény", onClick = { navigate(MainSection.SLIP) }) {
                if (bankrollStore.configured) {
                    val current = BankrollStore.current(bankrollStore.initialBankroll, allSlips)
                    val diff = current - bankrollStore.initialBankroll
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
                    KeyValueRow(
                        "Lezárt szelvények",
                        "${slipStats.wins}/${slipStats.settled} nyert"
                    )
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

        // --- Nyitott szelvények ---
        item {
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

        // --- Élő meccsek ---
        item {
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
                                (if (isFavoriteMatch(m)) "★ " else "") + "${m.homeTeam} – ${m.awayTeam}",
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

        // --- Következő kedvenc meccsek ---
        if (upcomingFavorites.isNotEmpty()) {
            item {
                DashCard(title = "★ Következő kedvenc meccseid") {
                    upcomingFavorites.take(4).forEach { m ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openMatch(m.id) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${m.homeTeam} – ${m.awayTeam}",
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

        // --- A nap legjobb értékes tippjei ---
        item {
            DashCard(title = "💎 A nap legjobb értékes tippjei", onClick = { navigate(MainSection.TIPS) }) {
                val tips = scan?.tips.orEmpty()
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
                    tips.take(3).forEach { tip ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(
                                "${tip.homeTeam} – ${tip.awayTeam}",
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
                    }
                }
            }
        }

        // --- Saját tippjáték ---
        item {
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

        // --- Gyors elérés ---
        item {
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
    }
}
