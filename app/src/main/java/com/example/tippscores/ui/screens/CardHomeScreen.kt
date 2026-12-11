package com.example.tippscores.ui.screens

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SavedSlipStore
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.ListOdds
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.OddsMove
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.ui.components.MatchQuickMenu
import com.example.tippscores.ui.components.RowActions
import com.example.tippscores.ui.components.RowExtras
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LightAppColors
import com.example.tippscores.ui.theme.LocalAppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val TIME_RE = Regex("^\\d{1,2}:\\d{2}$")

/** Egy saját tipp a meccsen: a láb + honnan való (nyitott szelvény / készülő vagy mentett szelvény). */
private class MyLeg(val leg: SlipLeg, val placed: Boolean)

/** Az éppen megjelenített sor: a meccs + melyik naphoz tartozik (0 = ma, -1 = tegnap …). */
private class CardItem(val match: Match, val dayOffset: Int)

/**
 * A kezdési idők emlékezete: a meccs kezdése a sorban csak a kezdés előtt látszik („18:30”),
 * ezért az utoljára látott időpontot elmentjük, és az Élő / Befejezett sorokban ezt írjuk ki.
 */
private object KickoffMemo {
    private const val PREFS = "tippscores_kickoff_memo"
    private val map = HashMap<String, String>()
    private var loaded = false

    private fun load(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val limit = System.currentTimeMillis() - 6L * 24 * 3600 * 1000
        val stale = ArrayList<String>()
        p.all.forEach { (k, v) ->
            val parts = (v as? String)?.split("|") ?: return@forEach
            val at = parts.getOrNull(0)?.toLongOrNull()
            val time = parts.getOrNull(1)
            if (at == null || time == null || at < limit) stale.add(k) else map[k] = time
        }
        if (stale.isNotEmpty()) {
            val e = p.edit()
            stale.forEach { e.remove(it) }
            e.apply()
        }
        loaded = true
    }

    /** Rögzíti a még el nem kezdődött meccsek időpontját; igaz, ha valami új került be. */
    fun record(context: Context, matches: List<Match>): Boolean {
        load(context)
        var e: android.content.SharedPreferences.Editor? = null
        var changed = false
        val now = System.currentTimeMillis()
        matches.forEach { m ->
            val t = m.status.trim()
            if (!m.isLive && TIME_RE.matches(t) && map[m.id] != t) {
                map[m.id] = t
                if (e == null) e = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                e!!.putString(m.id, "$now|$t")
                changed = true
            }
        }
        e?.apply()
        return changed
    }

    fun get(context: Context, id: String): String? {
        load(context)
        return map[id]
    }
}

private fun minutesOf(t: String?): Int? {
    if (t == null || !TIME_RE.matches(t)) return null
    val p = t.split(":")
    return p[0].toInt() * 60 + p[1].toInt()
}

/**
 * Az új, „kártyás” főképernyő.
 * Fejléc + napsáv + Összes / Élő / Befejezett / Kedvencek fülek + egyetlen, folyamatos, időrendi lista.
 * Az Élő és a Befejezett fülön alapból csak a saját (szelvényen lévő, készülő / mentett szelvényen szereplő, kedvenc) meccsek
 * látszanak, a „Mind” gombbal az összes. A Befejezett fülön napválasztó: Ma + tegnap / Ma / Tegnap / a fejlécben kiválasztott nap.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardHomeScreen(
    matches: List<Match>,
    selectedOffset: Int,
    lastUpdated: String?,
    isLoading: Boolean,
    errorMessage: String?,
    onDateSelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onMatchClick: (String) -> Unit,
    extrasFor: (Match) -> RowExtras,
    actions: RowActions,
    onToggleFavorite: (String) -> Unit,
    dayLoader: (suspend (Int, Boolean) -> List<Match>)? = null
) {
    val context = LocalContext.current
    val pal = CardHomeSettings.palette
    var tab by rememberSaveable { mutableStateOf(0) }
    var doneMode by rememberSaveable { mutableStateOf(0) }       // 0 Ma+tegnap, 1 Ma, 2 Tegnap, 3 a fejlécben választott nap
    var resultFilter by rememberSaveable { mutableStateOf(0) }   // 0 mind, 1 nyert, 2 bukott
    val mineOnly = CardHomeSettings.mineOnly

    // kezdési idők emlékezete (a változás újraszámoltatja a rendezést)
    var koVersion by remember { mutableStateOf(0) }
    LaunchedEffect(matches) {
        val changed = withContext(Dispatchers.Default) { KickoffMemo.record(context, matches) }
        if (changed) koVersion++
    }

    // saját tippek meccsenként: nyitott és lezárt szelvények, készülő szelvény, mentett szelvények
    val myLegs by produceState(initialValue = emptyMap<String, List<MyLeg>>(), matches) {
        value = withContext(Dispatchers.Default) {
            try {
                val out = HashMap<String, MutableList<MyLeg>>()
                SlipStore(context).slips().forEach { s ->
                    s.legs.forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, true)) }
                }
                SlipStore(context).draft().forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, false)) }
                SavedSlipStore(context).all().forEach { sv ->
                    sv.legs.forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, false)) }
                }
                out as Map<String, List<MyLeg>>
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    fun isMine(m: Match): Boolean =
        myLegs.containsKey(m.id) || m.isFavorite || m.isHomeTeamFollowed || m.isAwayTeamFollowed

    // a Befejezett fülhöz más napok meccsei (a kiválasztott nap a friss `matches`)
    val cache = remember { mutableStateMapOf<Int, List<Match>>() }
    val neededDays = when (doneMode) {
        0 -> listOf(0, -1)
        1 -> listOf(0)
        2 -> listOf(-1)
        else -> listOf(selectedOffset)
    }
    val loadingDays = tab == 2 && dayLoader != null && neededDays.any { it != selectedOffset && cache[it] == null }
    LaunchedEffect(tab, doneMode, selectedOffset) {
        if (tab == 2 && dayLoader != null) {
            neededDays.filter { it != selectedOffset && cache[it] == null }.forEach { off ->
                try {
                    cache[off] = dayLoader(off, false)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }
    }
    fun listFor(off: Int): List<Match> = if (off == selectedOffset) matches else cache[off].orEmpty()

    fun kickoffMin(m: Match): Int? = minutesOf(m.status.trim()) ?: minutesOf(KickoffMemo.get(context, m.id))

    val liveAll = remember(matches) { matches.count { it.isLive } }
    val liveMine = remember(matches, myLegs) { matches.count { it.isLive && isMine(it) } }

    val rows: List<CardItem> = remember(matches, tab, doneMode, resultFilter, mineOnly, myLegs, koVersion, cache.size, selectedOffset) {
        when (tab) {
            1 -> matches.filter { it.isLive && (!mineOnly || isMine(it)) }
                .sortedBy { kickoffMin(it) ?: Int.MAX_VALUE }
                .map { CardItem(it, selectedOffset) }
            2 -> {
                val days = neededDays
                days.flatMap { off ->
                    listFor(off).filter { ListFilter.isFinished(it) && (!mineOnly || isMine(it)) }
                        .filter { m ->
                            when (resultFilter) {
                                0 -> true
                                else -> {
                                    val states = myLegs[m.id].orEmpty().filter { it.placed }
                                        .map { legResult(it.leg, m) }
                                    if (resultFilter == 1) states.any { it == true } else states.any { it == false }
                                }
                            }
                        }
                        .sortedByDescending { kickoffMin(it) ?: -1 }
                        .map { CardItem(it, off) }
                }
            }
            3 -> matches.filter { it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed }
                .sortedBy { kickoffMin(it) ?: if (it.isLive) -1 else Int.MAX_VALUE }
                .map { CardItem(it, selectedOffset) }
            // Összes: csak a még el nem kezdődött meccsek (az élők az Élő, a lejátszottak a Befejezett fülön vannak)
            else -> {
                // csak a még nem kezdődött meccsek; a mai napon az is kiesik, aminek a kezdési ideje már elmúlt
                val cal = Calendar.getInstance()
                val nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
                matches
                    .filter { !it.isLive && !ListFilter.isFinished(it) }
                    .filter { m ->
                        val k = minutesOf(m.status.trim())
                        when {
                            k == null -> false
                            selectedOffset < 0 -> false
                            selectedOffset == 0 -> k >= nowMin
                            else -> true
                        }
                    }
                    .sortedBy { kickoffMin(it) ?: Int.MAX_VALUE }
                    .map { CardItem(it, selectedOffset) }
            }
        }
    }

    CompositionLocalProvider(LocalAppColors provides LightAppColors) {
        Column(modifier = Modifier.fillMaxSize().background(pal.page)) {
            CardHeader(
                pal.dark, pal.accent, selectedOffset, lastUpdated,
                onDateSelected = { off ->
                    if (tab == 2) doneMode = 3
                    onDateSelected(off)
                },
                onRefresh = onRefresh,
                onOpenSettings = onOpenSettings
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val liveShown = if (mineOnly) liveMine else liveAll
                listOf("Összes", if (liveShown > 0) "Élő $liveShown" else "Élő", "Befejezett", "★ Kedvencek").forEachIndexed { i, label ->
                    val on = tab == i
                    Surface(
                        modifier = Modifier.weight(1f).clickable { tab = i },
                        shape = RoundedCornerShape(12.dp),
                        color = if (on) pal.selected else Color.White,
                        shadowElevation = 1.dp
                    ) {
                        Text(
                            label,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            textAlign = TextAlign.Center,
                            color = if (on) pal.onSelected else Color(0xFF222222),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            if (tab == 2) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Ma + tegnap", "Ma", "Tegnap", "📅 Kiválasztott nap").forEachIndexed { i, label ->
                        SmallChip(label, doneMode == i, pal.dark) { doneMode = i }
                    }
                }
            }

            if (tab == 1 || tab == 2) {
                val mineCount = if (tab == 1) liveMine else null
                val allCount = if (tab == 1) liveAll else null
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallChip("Nálam" + (mineCount?.let { " $it" } ?: ""), mineOnly, pal.selected) {
                        CardHomeSettings.updateMineOnly(context, true)
                    }
                    SmallChip("Mind" + (allCount?.let { " $it" } ?: ""), !mineOnly, pal.selected) {
                        CardHomeSettings.updateMineOnly(context, false)
                    }
                    if (tab == 2) {
                        SmallChip("Nyert", resultFilter == 1, pal.selected) { resultFilter = if (resultFilter == 1) 0 else 1 }
                        SmallChip("Bukott", resultFilter == 2, pal.selected) { resultFilter = if (resultFilter == 2) 0 else 2 }
                    }
                }
            }

            when {
                isLoading && matches.isEmpty() ->
                    CenterNote("Betöltés…")
                !errorMessage.isNullOrEmpty() && matches.isEmpty() ->
                    CenterNote(errorMessage)
                loadingDays && rows.isEmpty() ->
                    CenterNote("Meccsek betöltése…")
                rows.isEmpty() && (tab == 1 || tab == 2) && mineOnly ->
                    EmptyMine(
                        title = if (tab == 1) "Most nincs élő meccsed a szelvényeiden"
                        else "Nincs befejezett meccsed ebben az időszakban",
                        body = "Alapból csak a megrakott és a kedvenc meccseid látszanak.",
                        button = if (tab == 1) "Mind a $liveAll élő meccs megtekintése" else "Mind megtekintése",
                        pal = pal.selected,
                        onSeeAll = { CardHomeSettings.updateMineOnly(context, false) }
                    )
                rows.isEmpty() ->
                    CenterNote(
                        when (tab) {
                            1 -> "Most nincs élő meccs."
                            2 -> "Nincs befejezett meccs ebben az időszakban."
                            3 -> "Nincs kedvenc meccs ezen a napon."
                            else -> "Nincs kezdés előtti meccs ezen a napon."
                        }
                    )
                else -> {
                    Surface(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White,
                        shadowElevation = 1.dp
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(rows, key = { "${it.dayOffset}:${it.match.id}" }) { item ->
                                CardMatchRow(
                                    m = item.match,
                                    dayOffset = item.dayOffset,
                                    selectedOffset = selectedOffset,
                                    kickoff = KickoffMemo.get(context, item.match.id),
                                    legs = myLegs[item.match.id].orEmpty(),
                                    extras = extrasFor(item.match),
                                    actions = actions,
                                    onToggleFavorite = onToggleFavorite,
                                    onClick = { onMatchClick(item.match.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallChip(label: String, on: Boolean, activeColor: Color, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (on) activeColor else Color.White,
        shadowElevation = 1.dp
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (on) Color.White else Color(0xFF222222),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Color(0xFF475467), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyMine(title: String, body: String, button: String, pal: Color, onSeeAll: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color(0xFF111827), fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, color = Color(0xFF475467), fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.clickable(onClick = onSeeAll),
                shape = RoundedCornerShape(999.dp),
                color = pal
            ) {
                Text(
                    button,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun CardHeader(
    dark: Color,
    accent: Color,
    selectedOffset: Int,
    lastUpdated: String?,
    onDateSelected: (Int) -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val today = remember { Calendar.getInstance() }
    val dateText = remember { SimpleDateFormat("yyyy. MMMM d.", Locale("hu", "HU")).format(Date()) }
    val listState = rememberLazyListState()
    // induláskor a mai nap körül kezdünk (a -7 … +7 sávban a mai a 8. elem)
    LaunchedEffect(Unit) { listState.scrollToItem((selectedOffset + 7 - 3).coerceAtLeast(0)) }

    Column(modifier = Modifier.fillMaxWidth().background(dark).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Foci", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    dateText + if (!lastUpdated.isNullOrBlank()) " · $lastUpdated" else "",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Frissítés", tint = Color.White) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Beállítások", tint = Color.White) }
        }
        LazyRow(
            state = listState,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(end = 6.dp)
        ) {
            items((-7..7).toList()) { off ->
                val day = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, off) }
                val letter = when (day.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.MONDAY -> "H"
                    Calendar.TUESDAY -> "K"
                    Calendar.WEDNESDAY -> "Sz"
                    Calendar.THURSDAY -> "Cs"
                    Calendar.FRIDAY -> "P"
                    Calendar.SATURDAY -> "Sz"
                    else -> "V"
                }
                val on = off == selectedOffset
                Column(
                    modifier = Modifier
                        .width(50.dp)
                        .background(if (on) accent else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable { onDateSelected(off) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(letter, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                    Text(day.get(Calendar.DAY_OF_MONTH).toString(), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (off == 0) "MA" else off.toString(),
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

// ============================================================
// Szelvény-jelzés a soron
// ============================================================

private fun legLabel(leg: SlipLeg): String = when {
    leg.market.contains("1X2") -> when (leg.outcome) {
        "Hazai" -> "1"
        "Döntetlen" -> "X"
        "Vendég" -> "2"
        else -> leg.outcome
    }
    leg.market.contains("Mindkét") -> "G/G " + leg.outcome.lowercase(Locale.ROOT)
    else -> leg.outcome
}

private fun oddFmt(v: Double): String = String.format(Locale("hu", "HU"), "%.2f", v)

/** A lezárt vagy lejátszott meccs láb-eredménye: true nyert, false bukott, null ismeretlen. */
private fun legResult(leg: SlipLeg, m: Match): Boolean? {
    leg.won?.let { return it }
    val h = m.homeScore ?: return null
    val a = m.awayScore ?: return null
    return when (SlipLive.state(leg.market, leg.outcome, h, a, true)) {
        LegLive.WON -> true
        LegLive.LOST -> false
        else -> null
    }
}

private const val TONE_GOOD = 1
private const val TONE_BAD = 2
private const val TONE_WAIT = 0

/** A sor alatti címke szövege és színe. */
private fun slipTag(m: Match, legs: List<MyLeg>, finished: Boolean): Pair<String, Int>? {
    if (legs.isEmpty()) return null
    val placed = legs.filter { it.placed }
    val shown = (placed.ifEmpty { legs }).first()
    val leg = shown.leg
    val extra = legs.size - 1
    val head = (if (shown.placed) "Szelvényen: " else "Tervezett: ") + legLabel(leg) + " @" + oddFmt(leg.odd) +
        if (extra > 0) " (+$extra)" else ""
    val h = m.homeScore
    val a = m.awayScore
    return when {
        finished -> {
            when (if (shown.placed) legResult(leg, m) else null) {
                true -> "$head · nyert" to TONE_GOOD
                false -> "$head · bukott" to TONE_BAD
                null -> head to TONE_WAIT
            }
        }
        m.isLive && h != null && a != null && shown.placed -> {
            when (SlipLive.state(leg.market, leg.outcome, h, a, false)) {
                LegLive.WINNING -> "$head · nyerésre áll" to TONE_GOOD
                LegLive.WON -> "$head · bejött" to TONE_GOOD
                LegLive.LOSING -> "$head · bukásra áll" to TONE_BAD
                LegLive.LOST -> "$head · elbukott" to TONE_BAD
                null -> "$head · még nem teljesült" to TONE_WAIT
            }
        }
        else -> head to TONE_WAIT
    }
}

// ============================================================
// Egy meccssor
// ============================================================

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardMatchRow(
    m: Match,
    dayOffset: Int,
    selectedOffset: Int,
    kickoff: String?,
    legs: List<MyLeg>,
    extras: RowExtras,
    actions: RowActions,
    onToggleFavorite: (String) -> Unit,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val finished = ListFilter.isFinished(m)
    val hasScore = m.homeScore != null && m.awayScore != null
    var menu by remember { mutableStateOf(false) }
    val odds = extras.odds
    val tag = slipTag(m, legs, finished)
    val koText = when {
        m.isLive || finished -> kickoff?.let { if (dayOffset == -1 && selectedOffset != -1) "tegnap $it" else it }
        else -> null
    }

    Box {
        Column(modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menu = true })) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (finished) "Vége" else m.status,
                        color = if (m.isLive) Color(0xFFB42318) else Color(0xFF222222),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (m.isLive) {
                        Text(
                            "ÉLŐ",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.background(Color(0xFFB42318), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                    if (koText != null) {
                        Text(koText, color = Color(0xFF667085), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        if (m.leagueCountry.isNotBlank()) "${m.leagueName} · ${m.leagueCountry}" else m.leagueName,
                        color = Color(0xFF667085),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(m.homeTeam, color = Color(0xFF111827), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(m.awayTeam, color = Color(0xFF111827), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (hasScore && (m.isLive || finished)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(28.dp)) {
                        Text("${m.homeScore}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF111111))
                        Text("${m.awayScore}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF111111))
                    }
                } else if (odds != null) {
                    CardOddsChips(
                        odds = odds,
                        move = extras.oddsMove,
                        edge = extras.edge,
                        onLongClick = { idx ->
                            val (name, v) = when (idx) {
                                0 -> "Hazai" to odds.home
                                1 -> "Döntetlen" to odds.draw
                                else -> "Vendég" to odds.away
                            }
                            actions.onAddLeg(m, name, v)
                        },
                        onClick = onClick
                    )
                }
            }
            if (tag != null) {
                val (txt, tone) = tag
                val bg = when (tone) { TONE_GOOD -> Color(0xFFE3F4EA); TONE_BAD -> Color(0xFFFDE7E4); else -> Color(0xFFEEF1F6) }
                val fg = when (tone) { TONE_GOOD -> Color(0xFF116631); TONE_BAD -> Color(0xFFA1281D); else -> Color(0xFF444444) }
                Text(
                    txt,
                    modifier = Modifier
                        .padding(start = 62.dp, end = 10.dp, bottom = 8.dp)
                        .background(bg, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    color = fg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
            }
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0x0F000000)))
        }
        MatchQuickMenu(
            expanded = menu,
            onDismiss = { menu = false },
            match = m,
            extras = extras,
            actions = actions,
            onOpen = onClick,
            onToggleFavorite = { onToggleFavorite(m.id) }
        )
    }
}

/** Az 1 / X / 2 szorzók a vázlat szerinti „chip”-ekben: forrásjelzés (T/P), címke + eltérés / mozgás, szorzó; a favorit kiemelve. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardOddsChips(
    odds: ListOdds,
    move: OddsMove?,
    edge: Pair<Int, Int>?,
    onLongClick: (Int) -> Unit,
    onClick: () -> Unit
) {
    val pal = CardHomeSettings.palette
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (odds.src.isNotEmpty()) {
            Text(
                odds.src,
                modifier = Modifier.width(10.dp),
                color = pal.accent,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
        val values = listOf("1" to odds.home, "X" to odds.draw, "2" to odds.away)
        values.forEachIndexed { index, (label, value) ->
            val fav = index == odds.favourite
            val dir = move?.at(index) ?: 0
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .height(44.dp)
                    .background(pal.tint, RoundedCornerShape(10.dp))
                    .combinedClickable(onClick = onClick, onLongClick = { onLongClick(index) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(label, color = Color(0xFF555555), fontSize = 9.sp, lineHeight = 11.sp)
                    if (edge != null && edge.first == index) {
                        Text("+" + edge.second + "%", color = Color(0xFF157A3A), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    } else if (dir != 0) {
                        Text(
                            if (dir > 0) "▲" else "▼",
                            color = if (dir > 0) Color(0xFF157A3A) else Color(0xFFB42318),
                            fontSize = 8.sp
                        )
                    }
                }
                Text(
                    if (value >= 10.0) String.format(Locale.US, "%.1f", value) else String.format(Locale.US, "%.2f", value),
                    color = if (fav) pal.accent else Color(0xFF222222),
                    fontSize = 14.sp,
                    fontWeight = if (fav) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}
