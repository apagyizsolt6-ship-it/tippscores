package com.example.tippscores.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import com.example.tippscores.ui.components.goalPulseFrame
import com.example.tippscores.ui.components.GOAL_PULSE_MS
import com.example.tippscores.ui.components.GoalPulseMemory
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import com.example.tippscores.ui.components.addTippmixLeg
import com.example.tippscores.ui.components.TeamBadge
import com.example.tippscores.ui.theme.LogoHue
import com.example.tippscores.data.remote.StatpalLogoCache
import com.example.tippscores.data.local.OddsAlertStore
import com.example.tippscores.data.local.OddsAlert
import kotlin.math.roundToInt
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import kotlinx.coroutines.delay
import com.example.tippscores.data.repository.ListOddsService
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.QuickStake
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.size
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
import com.example.tippscores.ui.theme.sportStripe
import com.example.tippscores.ui.theme.glassGlint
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

/** Saját adatok: a tippek meccsenként (nyitott / lezárt szelvény, készülő és mentett szelvény) és a leadott szelvények. */
private class MyData(val legs: Map<String, List<MyLeg>>, val slips: List<Slip>)

private class LiveSum(val matches: Int, val win: Int, val lose: Int, val wait: Int)

private class DoneSum(val legsWon: Int, val legsLost: Int, val slipsWon: Int, val slipsLost: Int, val profit: Double)

private const val X12 = "Mérkőzés kimenetele (1X2)"

/** A listában választható szorzópiacok: név a gombon, piac a szelvényen, vonal (totals kulcs), kimenetelek (címke, szelvénynév). */
private class ListMarketDef(
    val label: String,
    val market: String,
    val line: String?,
    val labels: List<String>,
    val outcomes: List<String>
)

private val LIST_MARKETS: List<ListMarketDef> = listOf(
    ListMarketDef("1X2", X12, null, listOf("1", "X", "2"), listOf("Hazai", "Döntetlen", "Vendég")),
    ListMarketDef("G/G", "Mindkét csapat szerez gólt", "btts", listOf("Igen", "Nem"), listOf("Igen", "Nem")),
    ListMarketDef("Gólok 1,5", "Gólszám 1,5", "1.5", listOf("Több", "Kev."), listOf("Több mint 1,5", "Kevesebb mint 1,5")),
    ListMarketDef("Gólok 2,5", "Gólok száma (2,5)", "2.5", listOf("Több", "Kev."), listOf("Több mint 2,5", "Kevesebb mint 2,5")),
    ListMarketDef("Gólok 3,5", "Gólszám 3,5", "3.5", listOf("Több", "Kev."), listOf("Több mint 3,5", "Kevesebb mint 3,5")),
    ListMarketDef("G/G + 2,5 igen", "Fogadáskészítő", "yo2.5", listOf("G/G+2,5"), listOf("Igen + Több mint 2,5")),
    ListMarketDef("G/G + 3,5 igen", "Fogadáskészítő", "yo3.5", listOf("G/G+3,5"), listOf("Igen + Több mint 3,5")),
    // A sorszám a mentett választás, ezért új piac csak a végére kerülhet
    ListMarketDef("Gólok 4,5", "Gólszám 4,5", "4.5", listOf("Több", "Kev."), listOf("Több mint 4,5", "Kevesebb mint 4,5")),
    ListMarketDef("Gólok 5,5", "Gólszám 5,5", "5.5", listOf("Több", "Kev."), listOf("Több mint 5,5", "Kevesebb mint 5,5"))
)

private fun leagueKeyOf(m: Match): String = m.leagueCountry + "|" + m.leagueName

private fun normText(t: String): String =
    java.text.Normalizer.normalize(t.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")

private fun searchWords(q: String): List<String> =
    normText(q).split(" ", "-", ".").map { it.trim() }.filter { it.isNotEmpty() }

private fun matchesSearch(m: Match, words: List<String>): Boolean {
    if (words.isEmpty()) return true
    val hay = normText(m.homeTeam + " " + m.awayTeam + " " + m.leagueName + " " + m.leagueCountry)
    return words.all { hay.contains(it) }
}

private fun money(v: Double): String = String.format(Locale("hu", "HU"), "%,.0f", v) + " Ft"

/**
 * Az új, „kártyás” főképernyő.
 * Fejléc + napsáv + Következő / Élő / Befejezett / Kedvencek fülek + egyetlen, folyamatos, időrendi lista.
 * A Következő fülön szűrők (Nálam, Csak szorzóval, Bajnokságok); a szorzó-chipre koppintva a tipp a szelvényre kerül,
 * és alul lebegő szelvénysáv jelenik meg. Az Élő és a Befejezett fülön alapból csak a saját meccsek látszanak
 * („Nálam” / „Mind”), összefoglaló sorral (élő állás a szelvényeken, illetve a lejátszott tippek és szelvények eredménye).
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
    onOpenSlip: () -> Unit = {},
    dayLoader: (suspend (Int, Boolean) -> List<Match>)? = null,
    /** false, ha egy másik képernyő takarja: ilyenkor a Stúdió élő képe áll. */
    active: Boolean = true
) {
    val context = LocalContext.current
    val pal = CardHomeSettings.palette
    var tab by rememberSaveable { mutableStateOf(0) }
    var doneMode by rememberSaveable { mutableStateOf(0) }       // 0 Ma+tegnap, 1 Ma, 2 Tegnap, 3 a fejlécben választott nap
    var resultFilter by rememberSaveable { mutableStateOf(0) }   // 0 mind, 1 nyert, 2 bukott
    var mineFilter by rememberSaveable { mutableStateOf(false) } // Következő fül: csak a saját meccsek
    var onlyOdds by rememberSaveable { mutableStateOf(false) }   // Következő fül: csak szorzóval
    var goalsOnly by rememberSaveable { mutableStateOf(false) }  // Élő fül: csak ahol esett gól
    var leagueSel by rememberSaveable { mutableStateOf("") }
    var leagueDialog by remember { mutableStateOf(false) }
    val leagueSet: Set<String> = remember(leagueSel) { if (leagueSel.isEmpty()) emptySet() else leagueSel.split("\u0001").toSet() }
    var alertVersion by remember { mutableStateOf(0) }
    var alertFor by remember { mutableStateOf<Pair<Match, Int>?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var showCardEdit by remember { mutableStateOf(false) }
    if (showCardEdit) com.example.tippscores.ui.components.TabEditDialog(tab = "CARD", onDismiss = { showCardEdit = false })
    var query by rememberSaveable { mutableStateOf("") }
    val mineOnly = CardHomeSettings.mineOnly
    val searching = query.isNotBlank()
    val oddsVer = ListOddsService.version

    // szorzóriasztások meccsenként (a chipen 🔔 jelzi)
    val alertMap by produceState(initialValue = emptyMap<String, Set<String>>(), alertVersion) {
        value = withContext(Dispatchers.Default) {
            try {
                OddsAlertStore(context).all().groupBy { it.matchId }.mapValues { e -> e.value.map { it.outcomeLabel }.toSet() }
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    // Auto szín: a kedvenc csapat logójának domináns árnyalata
    val colorIdx = CardHomeSettings.colorIndex
    LaunchedEffect(matches, colorIdx) {
        if (colorIdx != CardHomeSettings.AUTO_INDEX) return@LaunchedEffect
        val fav = matches.firstOrNull { it.isHomeTeamFollowed || it.isAwayTeamFollowed } ?: return@LaunchedEffect
        val home = fav.isHomeTeamFollowed
        val name = if (home) fav.homeTeam else fav.awayTeam
        val teamId = if (home) fav.homeTeamId else fav.awayTeamId
        if (name == CardHomeSettings.autoTeamName()) return@LaunchedEffect
        val hue = withContext(Dispatchers.IO) {
            val file = StatpalLogoCache.cachedFile(context, teamId) ?: StatpalLogoCache.fetch(context, teamId)
            if (file != null) LogoHue.of(file) else null
        }
        if (hue != null) CardHomeSettings.updateAutoHue(context, hue, name)
    }

    // kezdési idők emlékezete (a változás újraszámoltatja a rendezést)
    var koVersion by remember { mutableStateOf(0) }
    LaunchedEffect(matches) {
        val changed = withContext(Dispatchers.Default) { KickoffMemo.record(context, matches) }
        if (changed) koVersion++
    }

    // a készülő szelvény (másodpercenként újraolvasva, hogy más képernyőn végzett változás is látsszon)
    var draft by remember { mutableStateOf<List<SlipLeg>>(emptyList()) }
    LaunchedEffect(Unit) {
        while (true) {
            draft = withContext(Dispatchers.Default) {
                try { SlipStore(context).draft() } catch (_: Exception) { emptyList() }
            }
            delay(1000)
        }
    }
    val draftByMatch = remember(draft) { draft.associateBy { it.matchId } }

    // saját tippek meccsenként: nyitott és lezárt szelvények, készülő szelvény, mentett szelvények
    val myData by produceState(initialValue = MyData(emptyMap(), emptyList()), matches, draft) {
        value = withContext(Dispatchers.Default) {
            try {
                val out = HashMap<String, MutableList<MyLeg>>()
                val slips = SlipStore(context).slips()
                val byId = matches.associateBy { it.id }
                // hibás azonosítójú láb (a csapatnevek nem egyeznek a meccsével) nem kerülhet másik meccs sorára
                fun ok(l: SlipLeg): Boolean { val mm = byId[l.matchId]; return mm == null || com.example.tippscores.domain.LegMatch.compatible(l, mm) }
                slips.forEach { s ->
                    s.legs.filter { ok(it) }.forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, true)) }
                }
                draft.filter { ok(it) }.forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, false)) }
                SavedSlipStore(context).all().forEach { sv ->
                    sv.legs.filter { ok(it) }.forEach { out.getOrPut(it.matchId) { ArrayList() }.add(MyLeg(it, false)) }
                }
                MyData(out as Map<String, List<MyLeg>>, slips)
            } catch (_: Exception) {
                MyData(emptyMap(), emptyList())
            }
        }
    }
    val myLegs = myData.legs

    fun isMine(m: Match): Boolean =
        myLegs.containsKey(m.id) || m.isFavorite || m.isHomeTeamFollowed || m.isAwayTeamFollowed

    // gyors tipp a listáról: a chipre koppintva a meccs 1X2 tippje a készülő szelvényre kerül (újra koppintva le)
    fun quickPick(m: Match, odds: ListOdds, idx: Int) {
        val store = SlipStore(context)
        val name = when (idx) { 0 -> "Hazai"; 1 -> "Döntetlen"; else -> "Vendég" }
        val cur = draftByMatch[m.id]
        if (cur != null && cur.market == X12 && cur.outcome == name) {
            store.removeFromDraft(m.id)
        } else {
            val fair = odds.fairProbabilities()
            val p = when (idx) { 0 -> fair.first; 1 -> fair.second; else -> fair.third }
            val v = when (idx) { 0 -> odds.home; 1 -> odds.draw; else -> odds.away }
            store.addToDraft(
                SlipLeg(
                    matchId = m.id,
                    homeTeam = m.homeTeam,
                    awayTeam = m.awayTeam,
                    leagueName = m.leagueName,
                    market = X12,
                    outcome = name,
                    odd = v,
                    modelProb = p,
                    marketProb = p,
                    allOdds = "Hazai=" + odds.home + ";Döntetlen=" + odds.draw + ";Vendég=" + odds.away,
                    manual = true
                )
            )
        }
        draft = store.draft()
    }

    // gyors tipp a nem 1X2 piacokból (G/G, gólvonal): ugyanúgy a készülő szelvényre kerül, újra koppintva lekerül
    fun marketPick(m: Match, def: ListMarketDef, idx: Int, value: Double) {
        val store = SlipStore(context)
        val name = def.outcomes[idx]
        val cur = draftByMatch[m.id]
        if (cur != null && cur.market == def.market && cur.outcome == name) {
            store.removeFromDraft(m.id)
        } else {
            addTippmixLeg(context, m, def.market, name, value)
        }
        draft = store.draft()
    }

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

    val rows: List<CardItem> = remember(
        matches, tab, doneMode, resultFilter, mineOnly, myLegs, koVersion, cache.size, selectedOffset,
        mineFilter, onlyOdds, goalsOnly, leagueSel, oddsVer, query
    ) {
        val words = searchWords(query)
        // keresés közben a „Nálam” szűrők nem rejtik el a találatokat
        val mineOnly = mineOnly && words.isEmpty()
        val mineFilter = mineFilter && words.isEmpty()
        val inLeague: (Match) -> Boolean = { m -> (leagueSet.isEmpty() || leagueKeyOf(m) in leagueSet) && matchesSearch(m, words) }
        when (tab) {
            1 -> matches.filter { it.isLive && (!mineOnly || isMine(it)) && inLeague(it) }
                .filter { !goalsOnly || ((it.homeScore ?: 0) + (it.awayScore ?: 0)) > 0 }
                .sortedBy { kickoffMin(it) ?: Int.MAX_VALUE }
                .map { CardItem(it, selectedOffset) }
            2 -> {
                val days = neededDays
                days.flatMap { off ->
                    listFor(off).filter { ListFilter.isFinished(it) && (!mineOnly || isMine(it)) && inLeague(it) }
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
            3 -> matches.filter { (it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed) && inLeague(it) }
                .sortedBy { kickoffMin(it) ?: if (it.isLive) -1 else Int.MAX_VALUE }
                .map { CardItem(it, selectedOffset) }
            // Következő: csak a még nem kezdődött meccsek; a mai napon az is kiesik, aminek a kezdési ideje már elmúlt
            else -> {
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
                    .filter { inLeague(it) && (!mineFilter || isMine(it)) && (!onlyOdds || ListOddsService.get(it.id) != null) }
                    .sortedBy { kickoffMin(it) ?: Int.MAX_VALUE }
                    .map { CardItem(it, selectedOffset) }
            }
        }
    }

    // Élő összefoglaló: a szelvényeid élő állása
    val liveSum = remember(matches, myLegs) {
        var n = 0; var win = 0; var lose = 0; var wait = 0
        matches.filter { it.isLive }.forEach { m ->
            val placed = myLegs[m.id].orEmpty().filter { it.placed }
            if (placed.isNotEmpty()) {
                n++
                val h = m.homeScore
                val a = m.awayScore
                placed.forEach { l ->
                    val st = if (h != null && a != null) SlipLive.state(l.leg.market, l.leg.outcome, h, a, false) else null
                    when (st) {
                        LegLive.WINNING, LegLive.WON -> win++
                        LegLive.LOSING, LegLive.LOST -> lose++
                        null -> wait++
                    }
                }
            }
        }
        LiveSum(n, win, lose, wait)
    }
    val myGoalsSum = remember(matches, myLegs) {
        matches.filter { it.isLive && myLegs.containsKey(it.id) }.sumOf { (it.homeScore ?: 0) + (it.awayScore ?: 0) }
    }
    var flash by remember { mutableStateOf(false) }
    var lastGoals by remember { mutableStateOf(-1) }
    LaunchedEffect(myGoalsSum) {
        if (lastGoals >= 0 && myGoalsSum > lastGoals) {
            flash = true
            delay(1800)
            flash = false
        }
        lastGoals = myGoalsSum
    }

    // Befejezett összefoglaló: a lejátszott tippek és a teljesen lezárt szelvények eredménye
    val doneSum = remember(rows, myData) {
        var lw = 0; var ll = 0
        val ids = HashSet<String>()
        rows.forEach { item ->
            ids.add(item.match.id)
            myData.legs[item.match.id].orEmpty().filter { it.placed }.forEach { ml ->
                when (legResult(ml.leg, item.match)) {
                    true -> lw++
                    false -> ll++
                    null -> {}
                }
            }
        }
        var sw = 0; var sl = 0; var profit = 0.0
        myData.slips.filter { s -> s.status != SlipStatus.OPEN && s.legs.isNotEmpty() && s.legs.all { it.matchId in ids } }
            .forEach { s ->
                if (s.status == SlipStatus.WON) sw++ else sl++
                profit += s.profit ?: 0.0
            }
        DoneSum(lw, ll, sw, sl, profit)
    }

    alertFor?.let { (am, idx) ->
        val ao = extrasFor(am).odds
        if (ao != null) {
            OddsAlertDialog(
                match = am,
                idx = idx,
                odds = ao,
                onDismiss = { alertFor = null },
                onChanged = { alertVersion++ }
            )
        }
    }

    // bajnokság-választó ablak: keresés, többes választás, meccsszám / élő / „nálam” jelzés
    if (leagueDialog) {
        val pickerSource = if (tab == 2) neededDays.flatMap { listFor(it) }.distinctBy { it.id } else matches
        val pickerRows = remember(pickerSource, tab, myLegs) {
            pickerSource
                .filter {
                    when (tab) {
                        1 -> it.isLive
                        2 -> ListFilter.isFinished(it)
                        3 -> it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed
                        else -> !it.isLive && !ListFilter.isFinished(it)
                    }
                }
                .groupBy { leagueKeyOf(it) }
                .map { (k, v) ->
                    LeagueRow(k, v.first().leagueName, v.first().leagueCountry, v.size, v.count { it.isLive }, v.any { isMine(it) })
                }
        }
        LeaguePickerDialog(
            rows = pickerRows,
            selected = leagueSet,
            onChange = { set -> leagueSel = set.joinToString("\u0001") },
            onDismiss = { leagueDialog = false }
        )
    }

    val leagueLabel = when (leagueSet.size) {
        0 -> "Bajnokságok"
        1 -> leagueSet.first().substringAfter("|")
        else -> "${leagueSet.size} bajnokság"
    }

    run {
        Box(modifier = Modifier.fillMaxSize().background(pal.page)) {
        Column(modifier = Modifier.fillMaxSize()) {
            CardHeader(
                pal.dark, pal.accent, selectedOffset, lastUpdated,
                onDateSelected = { off ->
                    if (tab == 2) doneMode = 3
                    onDateSelected(off)
                },
                onRefresh = onRefresh,
                onOpenSettings = onOpenSettings,
                searchActive = searchOpen || searching,
                onSearch = { searchOpen = !searchOpen; if (!searchOpen) query = "" },
                onEdit = { showCardEdit = true }
            )

            if (searchOpen) {
                SearchField(query, onChange = { query = it }, onClose = { searchOpen = false; query = "" })
            }

            com.example.tippscores.data.local.UiLayout.ordered("card").forEach { cardKey ->
                androidx.compose.runtime.key(cardKey) {
                    when (cardKey) {
                        com.example.tippscores.data.local.UiLayout.CARD_TABS -> {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val liveShown = if (mineOnly) liveMine else liveAll
                listOf("Következő", if (liveShown > 0) "Élő $liveShown" else "Élő", "Befejezett", "★ Kedvencek").forEachIndexed { i, label ->
                    val on = tab == i
                    Surface(
                        modifier = Modifier.weight(1f).clickable { tab = i },
                        shape = com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(12.dp)),
                        color = if (on) pal.selected else pal.card,
                        shadowElevation = 1.dp
                    ) {
                        Text(
                            com.example.tippscores.ui.theme.SportStyle.caps(label),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            textAlign = TextAlign.Center,
                            color = if (on) pal.onSelected else pal.text,
                            fontSize = 12.sp,
                            fontWeight = com.example.tippscores.ui.theme.SportStyle.weight(FontWeight.SemiBold),
                            fontStyle = com.example.tippscores.ui.theme.SportStyle.fontStyle(),
                            maxLines = 1
                        )
                    }
                }
            }

            if (tab == 2) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Ma + tegnap", "Ma", "Tegnap", "📅 Kiválasztott nap").forEachIndexed { i, label ->
                        SmallChip(label, doneMode == i, pal.dark) { doneMode = i }
                    }
                }
            }
                        }
                        com.example.tippscores.data.local.UiLayout.CARD_FILTERS -> {
            // szűrősor
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // gyors kapcsolók: kompakt sorok és sportos téma (Ki → Pálya → Eredményjelző → Stúdió → Ki)
                SmallChip("▤", CardHomeSettings.compact, pal.selected) { CardHomeSettings.updateCompact(context, !CardHomeSettings.compact) }
                SmallChip(
                    when (CardHomeSettings.sport) {
                        CardHomeSettings.SPORT_PITCH -> "⚽ Pálya"
                        CardHomeSettings.SPORT_SCOREBOARD -> "⚽ Jelző"
                        CardHomeSettings.SPORT_STUDIO -> "⚽ Stúdió"
                        else -> "⚽ Téma"
                    },
                    CardHomeSettings.sport != CardHomeSettings.SPORT_OFF,
                    pal.selected
                ) {
                    CardHomeSettings.updateSport(context, (CardHomeSettings.sport + 1) % 4)
                }
                when (tab) {
                    0 -> {
                        SmallChip("Nálam", mineFilter, pal.selected) { mineFilter = !mineFilter }
                        SmallChip("Csak szorzóval", onlyOdds, pal.selected) { onlyOdds = !onlyOdds }
                    }
                    1, 2 -> {
                        SmallChip("Nálam" + if (tab == 1) " $liveMine" else "", mineOnly, pal.selected) {
                            CardHomeSettings.updateMineOnly(context, true)
                        }
                        SmallChip("Mind" + if (tab == 1) " $liveAll" else "", !mineOnly, pal.selected) {
                            CardHomeSettings.updateMineOnly(context, false)
                        }
                        if (tab == 1) {
                            SmallChip("Gólok", goalsOnly, pal.selected) { goalsOnly = !goalsOnly }
                        } else {
                            SmallChip("Nyert", resultFilter == 1, pal.selected) { resultFilter = if (resultFilter == 1) 0 else 1 }
                            SmallChip("Bukott", resultFilter == 2, pal.selected) { resultFilter = if (resultFilter == 2) 0 else 2 }
                        }
                    }
                    else -> {}
                }
                if (tab == 0 || tab == 3) {
                    Box {
                        var mOpen by remember { mutableStateOf(false) }
                        val cur = LIST_MARKETS.getOrElse(CardHomeSettings.listMarket) { LIST_MARKETS[0] }
                        SmallChip("📊 " + cur.label + " ▾", CardHomeSettings.listMarket != 0, pal.selected) { mOpen = true }
                        androidx.compose.material3.DropdownMenu(expanded = mOpen, onDismissRequest = { mOpen = false }) {
                            LIST_MARKETS.forEachIndexed { i, def ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text((if (i == CardHomeSettings.listMarket) "✓ " else "") + def.label) },
                                    onClick = {
                                        CardHomeSettings.updateListMarket(context, i)
                                        mOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
                SmallChip(leagueLabel + " ▾", leagueSet.isNotEmpty(), pal.selected) { leagueDialog = true }
                if (leagueSet.isNotEmpty()) {
                    SmallChip("✕", false, pal.selected) { leagueSel = "" }
                }
            }
                        }
                        else -> {}
                    }
                    Unit
                }
            }

            // Meccsest: Rendező mód, Esti műsor, összefoglaló, bajnokság, album
            if (!searchOpen && !searching) {
                com.example.tippscores.ui.components.MatchdayStrip(tab, anyLive = matches.any { it.isLive })
            }
            if (tab == 1) LivePitchesButton(matches, all = !mineOnly)

            // összefoglaló sorok
            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CARD_SUMMARY) && tab == 1 && liveSum.matches > 0) {
                val bg by animateColorAsState(if (flash) (if (CardHomeSettings.dark) Color(0xFF5A4A10) else Color(0xFFFFE9A8)) else pal.tint, label = "liveSumBg")
                SummaryBar(
                    "Szelvényeid: ${liveSum.matches} élő meccs · ${liveSum.win} nyerésre áll · ${liveSum.lose} bukásra áll · ${liveSum.wait} vár",
                    bg
                )
            }
            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CARD_SUMMARY) && tab == 2 && (doneSum.legsWon + doneSum.legsLost > 0)) {
                val slipsPart = if (doneSum.slipsWon + doneSum.slipsLost > 0)
                    " · Szelvények: ${doneSum.slipsWon} nyert, ${doneSum.slipsLost} bukott · " +
                        (if (doneSum.profit > 0) "+" else "") + money(doneSum.profit)
                else ""
                SummaryBar("Tippek: ${doneSum.legsWon} nyert, ${doneSum.legsLost} bukott$slipsPart", pal.tint)
            }

            // Stúdió: élőben futó meccs a lista első elemeként (a listával együtt görgethető)
            val heroOn = CardHomeSettings.studioOn && (tab == 0 || tab == 1) && !searching && matches.any { it.isLive }
            if (heroOn && rows.isEmpty()) {
                com.example.tippscores.ui.components.StudioHero(matches, myData.slips, active, onMatchClick)
            }

            when {
                isLoading && matches.isEmpty() ->
                    CenterNote("Betöltés…")
                !errorMessage.isNullOrEmpty() && matches.isEmpty() ->
                    CenterNote(errorMessage)
                loadingDays && rows.isEmpty() ->
                    CenterNote("Meccsek betöltése…")
                rows.isEmpty() && searching ->
                    CenterNote("Nincs találat: „${query.trim()}” ezen a fülön.")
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
                            else -> if (selectedOffset < 0) "Múltbeli napon nincs következő meccs, nézd a Befejezett fület." else "Nincs a szűrőknek megfelelő, még el nem kezdődött meccs."
                        }
                    )
                else -> {
                    Surface(
                        modifier = Modifier.fillMaxSize().padding(12.dp).glassGlint(16.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = pal.card,
                        shadowElevation = if (CardHomeSettings.glassOn) 0.dp else 1.dp,
                        border = glassBorder()
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = if (draft.isNotEmpty()) 72.dp else 0.dp)
                        ) {
                            if (heroOn) item(key = "studio-hero") {
                                com.example.tippscores.ui.components.StudioHero(matches, myData.slips, active, onMatchClick)
                            }
                            items(rows, key = { "${it.dayOffset}:${it.match.id}" }) { item ->
                                CardMatchRow(
                                    m = item.match,
                                    dayOffset = item.dayOffset,
                                    selectedOffset = selectedOffset,
                                    kickoff = KickoffMemo.get(context, item.match.id),
                                    legs = myLegs[item.match.id].orEmpty(),
                                    draftLeg = draftByMatch[item.match.id],
                                    extras = extrasFor(item.match),
                                    actions = actions,
                                    onToggleFavorite = onToggleFavorite,
                                    alerts = alertMap[item.match.id].orEmpty(),
                                    onAlert = { idx -> alertFor = item.match to idx },
                                    onQuickPick = { odds, idx -> quickPick(item.match, odds, idx) },
                                    onMarketPick = { def, idx, v -> marketPick(item.match, def, idx, v) },
                                    onClick = { onMatchClick(item.match.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (draft.isNotEmpty()) {
            val fibStore = remember { com.example.tippscores.data.local.FibStore(context) }
            var fibTick by remember { mutableStateOf(0) }
            val fibInfo = remember(draft, fibTick) {
                fibStore.activeConfig()?.let { cfg ->
                    val st = com.example.tippscores.domain.FibSeries.replay(SlipStore(context).slips(), cfg)
                    val odd = draft.fold(1.0) { acc, l -> acc * l.odd }
                    cfg to (st to com.example.tippscores.domain.FibSeries.advice(st, cfg, odd))
                }
            }
            // Fibonacci-fék: a plafon fölött itt sem ajánl tétet
            val fibBraked = fibInfo != null && com.example.tippscores.domain.FibBrake.over(fibInfo.second.second.stake.toLong(), fibStore.brake())
            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CARD_QUICK)) QuickSlipBar(
                draft = draft,
                stake = if (fibBraked) 0 else fibInfo?.second?.second?.stake ?: QuickStake.last(context),
                fibLabel = fibInfo?.let { "#${it.first.label} · " + if (fibBraked) "megállt a fék" else "${it.second.first.level}. szint" },
                onFibCycle = { fibStore.cycleActive(); fibTick++ },
                modifier = Modifier.align(Alignment.BottomCenter),
                onOpen = onOpenSlip,
                onClear = {
                    SlipStore(context).clearDraft()
                    draft = emptyList()
                }
            )
        }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val pal = CardHomeSettings.palette
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { focus.requestFocus() } catch (_: Exception) {} }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp).glassGlint(12.dp),
        shape = RoundedCornerShape(12.dp),
        color = pal.card,
        shadowElevation = if (CardHomeSettings.glassOn) 0.dp else 1.dp,
        border = glassBorder()
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = pal.sub)
            Box(modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp)) {
                if (query.isEmpty()) {
                    Text("Keresés: csapat, bajnokság, ország…", color = pal.sub, fontSize = 14.sp, maxLines = 1)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = pal.text, fontSize = 14.sp),
                    cursorBrush = SolidColor(pal.accent),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Bezár", tint = pal.sub) }
        }
    }
}

@Composable
private fun SummaryBar(text: String, bg: Color) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = bg
    ) {
        Text(
            text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            color = CardHomeSettings.palette.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** Lebegő szelvénysáv a listán: a készülő szelvény tippjei, eredő szorzó és a lehetséges nyeremény az utolsó tétből. */
@Composable
private fun QuickSlipBar(
    draft: List<SlipLeg>,
    stake: Int,
    fibLabel: String?,
    onFibCycle: () -> Unit,
    modifier: Modifier,
    onOpen: () -> Unit,
    onClear: () -> Unit
) {
    val pal = CardHomeSettings.palette
    val odd = draft.fold(1.0) { acc, l -> acc * l.odd }
    Surface(
        modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp).clickable(onClick = onOpen),
        shape = RoundedCornerShape(16.dp),
        color = pal.selected,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "🎟 Szelvény (${draft.size}) · " + String.format(Locale.US, "%.2f", odd),
                    color = pal.onSelected,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    money(stake.toDouble()) + " → " + money(stake * odd),
                    color = pal.onSelected.copy(alpha = 0.85f),
                    fontSize = 11.sp
                )
            }
            Text(
                fibLabel?.let { "🔢 $it" } ?: "🔢 Fib",
                color = pal.onSelected.copy(alpha = if (fibLabel != null) 1f else 0.6f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onFibCycle).padding(horizontal = 8.dp, vertical = 8.dp)
            )
            Text("Tovább ➜", color = pal.onSelected, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(
                "✕",
                color = pal.onSelected,
                fontSize = 16.sp,
                modifier = Modifier.clickable(onClick = onClear).padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SmallChip(label: String, on: Boolean, activeColor: Color, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(999.dp)),
        color = if (on) activeColor else CardHomeSettings.palette.card,
        shadowElevation = 1.dp
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            color = if (on) CardHomeSettings.palette.onSelected else CardHomeSettings.palette.text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CenterNote(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = CardHomeSettings.palette.sub, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun EmptyMine(title: String, body: String, button: String, pal: Color, onSeeAll: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = CardHomeSettings.palette.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, color = CardHomeSettings.palette.sub, fontSize = 13.sp, textAlign = TextAlign.Center)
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
    onOpenSettings: () -> Unit,
    searchActive: Boolean,
    onSearch: () -> Unit,
    onEdit: () -> Unit = {}
) {
    val today = remember { Calendar.getInstance() }
    val dateText = remember { SimpleDateFormat("yyyy. MMMM d.", Locale("hu", "HU")).format(Date()) }
    val listState = rememberLazyListState()
    // induláskor a mai nap körül kezdünk (a -7 … +7 sávban a mai a 8. elem)
    LaunchedEffect(Unit) { listState.scrollToItem((selectedOffset + 7 - 3).coerceAtLeast(0)) }

    Column(modifier = Modifier.fillMaxWidth().background(dark).padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    com.example.tippscores.ui.theme.SportStyle.caps("Foci"),
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = com.example.tippscores.ui.theme.SportStyle.fontStyle()
                )
                Text(
                    dateText + if (!lastUpdated.isNullOrBlank()) " · $lastUpdated" else "",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CARD_SEARCH)) IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Keresés", tint = if (searchActive) accent else Color.White) }
            IconButton(onClick = onEdit) { Text("✎", fontSize = 20.sp, color = Color.White) }
            IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "Frissítés", tint = Color.White) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Beállítások", tint = Color.White) }
        }
        if (com.example.tippscores.data.local.UiLayout.visible(com.example.tippscores.data.local.UiLayout.CARD_DAYS)) LazyRow(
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
                val sport = com.example.tippscores.ui.theme.SportStyle.on
                val spal = CardHomeSettings.palette
                // sportos témánál a kijelölt nap az oldalháttér színével „nyílik” a lista felé
                val chipBg = if (on) (if (sport) spal.page else accent) else Color.White.copy(alpha = 0.12f)
                val chipFg = if (on && sport) spal.text else Color.White
                Column(
                    modifier = Modifier
                        .width(50.dp)
                        .background(chipBg, com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(12.dp)))
                        .clickable { onDateSelected(off) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(letter, color = chipFg.copy(alpha = 0.85f), fontSize = 11.sp)
                    Text(
                        day.get(Calendar.DAY_OF_MONTH).toString(), color = chipFg, fontSize = 17.sp,
                        fontWeight = com.example.tippscores.ui.theme.SportStyle.weight(FontWeight.Bold),
                        fontStyle = com.example.tippscores.ui.theme.SportStyle.fontStyle()
                    )
                    Text(
                        if (off == 0) "MA" else off.toString(),
                        color = chipFg.copy(alpha = 0.75f),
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

/** Üveghatásnál vékony, világos szegély az áttetsző felületeken. */
private fun glassBorder(): androidx.compose.foundation.BorderStroke? =
    if (CardHomeSettings.glassOn) {
        val g = CardHomeSettings.glassGlint
        androidx.compose.foundation.BorderStroke(
            1.dp,
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (CardHomeSettings.dark) 0.12f + 0.22f * g else 0.20f + 0.70f * g),
                    Color.White.copy(alpha = if (CardHomeSettings.dark) 0.06f else 0.12f)
                )
            )
        )
    } else null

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

@Composable
private fun CardMatchRow(
    m: Match,
    dayOffset: Int,
    selectedOffset: Int,
    kickoff: String?,
    legs: List<MyLeg>,
    draftLeg: SlipLeg?,
    extras: RowExtras,
    actions: RowActions,
    onToggleFavorite: (String) -> Unit,
    alerts: Set<String>,
    onAlert: (Int) -> Unit,
    onQuickPick: (ListOdds, Int) -> Unit,
    onMarketPick: (ListMarketDef, Int, Double) -> Unit,
    onClick: () -> Unit
) {
    com.example.tippscores.ui.components.StyleFx(m, "card$selectedOffset") {
        CardMatchRowBody(m, dayOffset, selectedOffset, kickoff, legs, draftLeg, extras, actions, onToggleFavorite, alerts, onAlert, onQuickPick, onMarketPick, onClick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardMatchRowBody(
    m: Match,
    dayOffset: Int,
    selectedOffset: Int,
    kickoff: String?,
    legs: List<MyLeg>,
    draftLeg: SlipLeg?,
    extras: RowExtras,
    actions: RowActions,
    onToggleFavorite: (String) -> Unit,
    alerts: Set<String>,
    onAlert: (Int) -> Unit,
    onQuickPick: (ListOdds, Int) -> Unit,
    onMarketPick: (ListMarketDef, Int, Double) -> Unit,
    onClick: () -> Unit
) {
    val colors = LocalAppColors.current
    val finished = ListFilter.isFinished(m)
    val hasScore = m.homeScore != null && m.awayScore != null
    var menu by remember { mutableStateOf(false) }

    // Gól után ugyanaz, mint a klasszikus listán: zöld pulzáló keret + villogó „GÓL” felirat ~25 másodpercig
    val goalPulse = remember(m.id) {
        val elapsed = GoalPulseMemory.elapsedMs(m.id)
        Animatable(if (elapsed < GOAL_PULSE_MS) elapsed / GOAL_PULSE_MS.toFloat() else 1f)
    }
    var scorerSide by remember(m.id) {
        mutableStateOf(if (GoalPulseMemory.elapsedMs(m.id) < GOAL_PULSE_MS) GoalPulseMemory.side(m.id) else 0)
    }
    LaunchedEffect(m.id) {
        val v = goalPulse.value
        if (v < 1f) {
            goalPulse.animateTo(1f, tween(((1f - v) * GOAL_PULSE_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
        }
        scorerSide = 0
    }
    val scorePop = remember { Animatable(1f) }
    val seenScore = remember { intArrayOf(m.homeScore ?: -1, m.awayScore ?: -1) }
    LaunchedEffect(m.homeScore, m.awayScore) {
        val h = m.homeScore ?: -1
        val a2 = m.awayScore ?: -1
        val homeUp = h > seenScore[0] && seenScore[0] >= 0
        val changed = h != seenScore[0] || a2 != seenScore[1]
        val scored = h.coerceAtLeast(0) + a2.coerceAtLeast(0) >
            seenScore[0].coerceAtLeast(0) + seenScore[1].coerceAtLeast(0)
        seenScore[0] = h
        seenScore[1] = a2
        if (changed && m.isLive) {
            scorePop.snapTo(1f)
            if (scored) {
                val side = if (homeUp) 1 else 2
                GoalPulseMemory.mark(m.id, side)
                scorerSide = side
                goalPulse.snapTo(0f)
            }
            scorePop.animateTo(1.4f, tween(120))
            scorePop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
            if (scored) {
                goalPulse.animateTo(1f, tween(GOAL_PULSE_MS.toInt(), easing = LinearEasing))
                scorerSide = 0
            }
        }
    }
    val popModifier = Modifier.graphicsLayer {
        scaleX = scorePop.value
        scaleY = scorePop.value
        transformOrigin = TransformOrigin(1f, 0.5f)
    }
    val odds = extras.odds
    val tag = slipTag(m, legs, finished)
    val koText = when {
        m.isLive || finished -> kickoff?.let { if (dayOffset == -1 && selectedOffset != -1) "tegnap $it" else it }
        else -> null
    }

    // Bekapcsolt „Húzd a szelvényre” mellett a jobbra húzás gyors tippet tesz a szelvényre, a balra húzás a kedvenc
    val toSlip = com.example.tippscores.data.local.LookPrefs.swipe && !m.isLive && m.homeScore == null
    SwipeRow(
        rightLabel = if (toSlip) "🎟 Szelvényre" else if (m.isFavorite) "☆ Levétel a kedvencekből" else "★ Kedvenc",
        leftLabel = if (toSlip) (if (m.isFavorite) "☆ Nem kedvenc" else "★ Kedvenc") else if (extras.marks.pinned) "📌 Kitűzés vége" else "📌 Kitűzés",
        onRight = { if (toSlip) com.example.tippscores.ui.components.QuickPick.open(m) else onToggleFavorite(m.id) },
        onLeft = { if (toSlip) onToggleFavorite(m.id) else actions.onTogglePin(m) }
    ) {
    Box {
        val sportPal = CardHomeSettings.palette
        val stripeColor = when {
            m.isLive -> Color(0xFF22C55E)
            finished -> sportPal.sub
            else -> sportPal.mid
        }
        Column(modifier = Modifier.fillMaxWidth().sportStripe(stripeColor).goalPulseFrame(goalPulse.asState()).combinedClickable(onClick = onClick, onLongClick = { menu = true })) {
            if (CardHomeSettings.studioOn && m.isLive && hasScore) {
                val placed = legs.filter { it.placed }
                com.example.tippscores.ui.components.StudioLiveRow(
                    m = m,
                    league = (if (m.leagueCountry.isNotBlank()) "${m.leagueName}, ${m.leagueCountry}" else m.leagueName) +
                        (koText?.let { ", kezdés $it" } ?: ""),
                    good = placed.isNotEmpty() && placed.all {
                        val st = SlipLive.state(it.leg.market, it.leg.outcome, m.homeScore ?: 0, m.awayScore ?: 0, false)
                        st == LegLive.WINNING || st == LegLive.WON
                    },
                    scorerSide = scorerSide,
                    reds = com.example.tippscores.data.local.LiveReds.get(m.id),
                    pop = popModifier
                )
            } else Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = if (CardHomeSettings.compact) 4.dp else 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (finished) "Vége" else m.status,
                        color = if (m.isLive) Color(0xFFE5483A) else colors.primaryText,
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
                        Text(koText, color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        if (m.leagueCountry.isNotBlank()) "${m.leagueName} · ${m.leagueCountry}" else m.leagueName,
                        color = colors.secondaryText,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val reds = if (m.isLive && !finished) com.example.tippscores.data.local.LiveReds.get(m.id) else (0 to 0)
                    TeamLine(m.homeTeam, m.homeTeamLogo, m.homeTeamId, m.leagueCountry, scorerSide == 1, reds.first)
                    TeamLine(m.awayTeam, m.awayTeamLogo, m.awayTeamId, m.leagueCountry, scorerSide == 2, reds.second)
                }
                if (hasScore && (m.isLive || finished)) {
                    // élő állás: piros; zöld, ha a szelvényre tett piac(ok) a jelenlegi állásban teljesülnek
                    val scoreColor = if (m.isLive && !finished) {
                        val hs = m.homeScore ?: 0
                        val aws = m.awayScore ?: 0
                        val placed = legs.filter { it.placed }
                        val allGood = placed.isNotEmpty() && placed.all {
                            val st = SlipLive.state(it.leg.market, it.leg.outcome, hs, aws, false)
                            st == LegLive.WINNING || st == LegLive.WON
                        }
                        if (allGood) Color(0xFF12A150) else Color(0xFFD92D20)
                    } else colors.primaryText
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(28.dp)) {
                        Text("${m.homeScore}", modifier = popModifier, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = scoreColor)
                        Text("${m.awayScore}", modifier = popModifier, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = scoreColor)
                    }
                } else if (LIST_MARKETS.getOrElse(CardHomeSettings.listMarket) { LIST_MARKETS[0] }.line != null) {
                    val def = LIST_MARKETS[CardHomeSettings.listMarket]
                    val ver = ListOddsService.version
                    val book = remember(m.id, ver) { ListOddsService.book(m.id) }
                    val vals: List<Double>? = when {
                        def.line == "btts" -> book?.btts
                        def.line!!.startsWith("yo") -> book?.yesOver?.get(def.line.removePrefix("yo"))?.let { listOf(it) }
                        else -> book?.totals?.get(def.line)
                    }
                    if (vals == null) {
                        if (!finished && !m.isLive) TypedChips(m, def, draftLeg, actions)
                    } else {
                        CardMarketChips(
                            labels = def.labels,
                            values = vals,
                            selected = if (draftLeg != null && draftLeg.market == def.market) def.outcomes.indexOf(draftLeg.outcome).takeIf { it >= 0 } else null,
                            onPick = { idx -> onMarketPick(def, idx, vals[idx]) },
                            onOpen = onClick
                        )
                    }
                } else if (odds != null) {
                    CardOddsChips(
                        odds = odds,
                        move = extras.oddsMove,
                        edge = extras.edge,
                        selected = if (draftLeg != null && draftLeg.market == X12) {
                            when (draftLeg.outcome) { "Hazai" -> 0; "Döntetlen" -> 1; "Vendég" -> 2; else -> null }
                        } else null,
                        alerts = alerts,
                        onPick = { idx -> onQuickPick(odds, idx) },
                        onOpen = onAlert
                    )
                } else if (!finished && !m.isLive) {
                    TypedChips(m, LIST_MARKETS[0], draftLeg, actions)
                }
            }
            if (tag != null) {
                val (txt, tone) = tag
                val dk = colors.isDark
                val bg = when (tone) {
                    TONE_GOOD -> if (dk) Color(0xFF12341F) else Color(0xFFE3F4EA)
                    TONE_BAD -> if (dk) Color(0xFF3F1A17) else Color(0xFFFDE7E4)
                    else -> if (dk) Color(0xFF232B3A) else Color(0xFFEEF1F6)
                }
                val fg = when (tone) {
                    TONE_GOOD -> if (dk) Color(0xFF6EE7A0) else Color(0xFF116631)
                    TONE_BAD -> if (dk) Color(0xFFFCA5A0) else Color(0xFFA1281D)
                    else -> if (dk) Color(0xFFC3CBD9) else Color(0xFF444444)
                }
                Text(
                    txt,
                    modifier = Modifier
                        .padding(start = 62.dp, end = 10.dp, bottom = if (CardHomeSettings.compact) 5.dp else 8.dp)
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
}

/** Az 1 / X / 2 szorzók a vázlat szerinti „chip”-ekben: forrásjelzés (T/P), címke + eltérés / mozgás, szorzó; a favorit kiemelve. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardOddsChips(
    odds: ListOdds,
    move: OddsMove?,
    edge: Pair<Int, Int>?,
    selected: Int?,
    alerts: Set<String>,
    onPick: (Int) -> Unit,
    onOpen: (Int) -> Unit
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
            val sel = selected == index
            val dir = move?.at(index) ?: 0
            val textColor = if (sel) pal.onSelected else pal.text
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .height(if (CardHomeSettings.compact) 36.dp else 44.dp)
                    .background(if (sel) pal.selected else pal.tint, com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(10.dp)))
                    .combinedClickable(onClick = { onPick(index) }, onLongClick = { onOpen(index) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(label, color = if (sel) pal.onSelected else pal.sub, fontSize = 9.sp, lineHeight = 11.sp)
                    if (alerts.contains(when (index) { 0 -> "Hazai"; 1 -> "Döntetlen"; else -> "Vendég" })) {
                        Text("🔔", fontSize = 8.sp, lineHeight = 9.sp)
                    }
                    if (edge != null && edge.first == index) {
                        Text("+" + edge.second + "%", color = if (sel) pal.onSelected else if (CardHomeSettings.dark) Color(0xFF6EE7A0) else Color(0xFF157A3A), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    } else if (dir != 0) {
                        Text(
                            if (dir > 0) "▲" else "▼",
                            color = if (sel) pal.onSelected else if (dir > 0) Color(0xFF157A3A) else Color(0xFFB42318),
                            fontSize = 8.sp
                        )
                    }
                }
                Text(
                    if (value >= 10.0) String.format(Locale.US, "%.1f", value) else String.format(Locale.US, "%.2f", value),
                    color = if (fav && !sel) pal.accent else textColor,
                    fontSize = 14.sp,
                    fontWeight = if (fav || sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/** Csapatsor: (opcionális) kis logó + név. */
@Composable
private fun TeamLine(name: String, logo: String?, teamId: String?, country: String, justScored: Boolean = false, reds: Int = 0) {
    val colors = LocalAppColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (CardHomeSettings.showLogos) {
            TeamBadge(name = name, logoUrl = logo, size = 16.dp, country = country, teamId = teamId)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            com.example.tippscores.data.localization.TeamNames.display(name),
            modifier = Modifier.weight(1f, fill = false),
            color = colors.primaryText,
            fontSize = if (CardHomeSettings.compact) 13.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (reds > 0) {
            Spacer(Modifier.width(5.dp))
            Box(Modifier.size(width = 9.dp, height = 12.dp).background(Color(0xFFD92D20), RoundedCornerShape(2.dp)))
            if (reds > 1) Text("×$reds", color = Color(0xFFD92D20), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 2.dp))
        }
        if (justScored) {
            Spacer(Modifier.width(6.dp))
            CardGoalBadge()
        }
    }
}

/** Villogó „GÓL” felirat (ugyanaz, mint a klasszikus listán). */
@Composable
private fun CardGoalBadge() {
    val transition = rememberInfiniteTransition(label = "cardGoalFlash")
    val flashAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 550, easing = LinearEasing), repeatMode = RepeatMode.Reverse),
        label = "cardGoalFlashAlpha"
    )
    Surface(shape = RoundedCornerShape(5.dp), color = Color(0xFF16A34A).copy(alpha = flashAlpha)) {
        Text(
            "GÓL",
            color = Color.White.copy(alpha = flashAlpha),
            fontSize = 8.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

/**
 * Húzás a soron: jobbra ★ kedvenc, balra 📌 kitűzés. A sor csak a megfelelő küszöb után hajtja végre a műveletet,
 * majd visszaugrik; a húzás közben csak a pozíció változik (elrendezési fázis), a lista nem újrakomponálódik.
 */
@Composable
private fun SwipeRow(
    rightLabel: String,
    leftLabel: String,
    onRight: () -> Unit,
    onLeft: () -> Unit,
    content: @Composable () -> Unit
) {
    val pal = CardHomeSettings.palette
    val density = LocalDensity.current
    val threshold = with(density) { 88.dp.toPx() }
    val maxPull = with(density) { 140.dp.toPx() }
    var off by remember { mutableStateOf(0f) }
    val dir by remember { derivedStateOf { if (off > 1f) 1 else if (off < -1f) -1 else 0 } }
    val state = rememberDraggableState { d -> off = (off + d).coerceIn(-maxPull, maxPull) }

    Box(
        modifier = Modifier.fillMaxWidth().draggable(
            state = state,
            orientation = Orientation.Horizontal,
            onDragStopped = {
                val end = off
                if (end > threshold) onRight() else if (end < -threshold) onLeft()
                animate(initialValue = off, targetValue = 0f) { v, _ -> off = v }
            }
        )
    ) {
        if (dir != 0) {
            Box(
                modifier = Modifier.matchParentSize().background(if (dir > 0) pal.selected else pal.mid).padding(horizontal = 16.dp),
                contentAlignment = if (dir > 0) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Text(
                    if (dir > 0) rightLabel else leftLabel,
                    color = if (dir > 0) pal.onSelected else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Box(modifier = Modifier.offset { IntOffset(off.roundToInt(), 0) }.background(pal.card)) {
            content()
        }
    }
}

/** Szorzóriasztás egy kimenetelre: irány (eléri / leesik), határ léptetővel, a meglévők törlése. */
@Composable
private fun OddsAlertDialog(match: Match, idx: Int, odds: ListOdds, onDismiss: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val label = when (idx) { 0 -> "Hazai"; 1 -> "Döntetlen"; else -> "Vendég" }
    val cur = when (idx) { 0 -> odds.home; 1 -> odds.draw; else -> odds.away }
    fun suggest(up: Boolean): Double = (Math.round(cur * (if (up) 1.10 else 0.90) * 20.0) / 20.0).coerceAtLeast(1.01)
    var above by remember { mutableStateOf(true) }
    var thr by remember { mutableStateOf(suggest(true)) }
    var version by remember { mutableStateOf(0) }
    val existing = remember(version) { OddsAlertStore(context).forMatch(match.id).filter { it.outcomeLabel == label } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🔔 Szorzóriasztás") },
        text = {
            Column {
                Text(
                    "${com.example.tippscores.data.localization.TeamNames.display(match.homeTeam)} – ${com.example.tippscores.data.localization.TeamNames.display(match.awayTeam)}\n$label · most " + String.format(Locale.US, "%.2f", cur),
                    fontSize = 13.sp
                )
                Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip("📈 Eléri", above, CardHomeSettings.palette.selected) { above = true; thr = suggest(true) }
                    SmallChip("📉 Leesik", !above, CardHomeSettings.palette.selected) { above = false; thr = suggest(false) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(onClick = { thr = (Math.round((thr - 0.05) * 20.0) / 20.0).coerceAtLeast(1.01) }) { Text("−", fontSize = 20.sp) }
                    Text(
                        (if (above) "≥ " else "≤ ") + String.format(Locale.US, "%.2f", thr),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    TextButton(onClick = { thr = Math.round((thr + 0.05) * 20.0) / 20.0 }) { Text("+", fontSize = 20.sp) }
                }
                existing.forEach { a ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Aktív: " + (if (a.above) "≥ " else "≤ ") + String.format(Locale.US, "%.2f", a.threshold),
                            modifier = Modifier.weight(1f),
                            fontSize = 12.sp
                        )
                        Text(
                            "✕",
                            modifier = Modifier.clickable {
                                OddsAlertStore(context).remove(a.id)
                                version++
                                onChanged()
                            }.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                OddsAlertStore(context).add(
                    OddsAlert(
                        id = java.util.UUID.randomUUID().toString(),
                        matchId = match.id,
                        leagueId = match.leagueId,
                        homeTeam = match.homeTeam,
                        awayTeam = match.awayTeam,
                        outcomeLabel = label,
                        above = above,
                        threshold = thr,
                        createdAt = System.currentTimeMillis()
                    )
                )
                android.widget.Toast.makeText(context, "Riasztás beállítva: $label " + (if (above) "≥ " else "≤ ") + String.format(Locale.US, "%.2f", thr), android.widget.Toast.LENGTH_SHORT).show()
                onChanged()
                onDismiss()
            }) { Text("Mentés") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Bezár") } }
    )
}

/** Ha a választott piacra nincs szorzó: ugyanazok a mezők „+” jellel, kézi beíráshoz. A beírt szorzó megmarad. */
@Composable
private fun TypedChips(m: Match, def: ListMarketDef, draftLeg: SlipLeg?, actions: RowActions) {
    val context = LocalContext.current
    val pal = CardHomeSettings.palette
    val version = com.example.tippscores.ui.components.TypedOdds.version
    val typed = remember(m.id, version) { com.example.tippscores.ui.components.TypedOdds.of(context, m.id) }
    var asking by remember(m.id) { mutableStateOf<Int?>(null) }
    asking?.let { i ->
        com.example.tippscores.ui.components.TypeOddDialog(
            m, def.market, def.outcomes[i], if (def.line == null) def.outcomes[i] else def.label + ": " + def.labels[i], onDismiss = { asking = null }
        ) { actions.onAddManualLeg(m, def.market, def.outcomes[i], it) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        def.labels.forEachIndexed { i, label ->
            val v = typed[def.market + "|" + def.outcomes[i]]
            val sel = draftLeg != null && draftLeg.market == def.market && draftLeg.outcome == def.outcomes[i]
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .height(if (CardHomeSettings.compact) 36.dp else 44.dp)
                    .background(if (sel) pal.selected else pal.tint, com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(10.dp)))
                    .clickable { if (v == null || sel) asking = i else actions.onAddManualLeg(m, def.market, def.outcomes[i], v) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(label, color = if (sel) pal.onSelected else pal.sub, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1)
                Text(
                    v?.let { String.format(Locale.US, if (it >= 10.0) "%.1f" else "%.2f", it) } ?: "+",
                    color = if (sel) pal.onSelected else pal.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                )
            }
        }
    }
}

/** Két kimenetelű piac (G/G, gólvonal) chipjei: ugyanaz a megjelenés, mint az 1X2 chipeké. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardMarketChips(
    labels: List<String>,
    values: List<Double>,
    selected: Int?,
    onPick: (Int) -> Unit,
    onOpen: () -> Unit
) {
    val pal = CardHomeSettings.palette
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { index, value ->
            val sel = selected == index
            Column(
                modifier = Modifier
                    .width(46.dp)
                    .height(if (CardHomeSettings.compact) 36.dp else 44.dp)
                    .background(if (sel) pal.selected else pal.tint, com.example.tippscores.ui.theme.SportStyle.shape(RoundedCornerShape(10.dp)))
                    .combinedClickable(onClick = { onPick(index) }, onLongClick = onOpen),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(labels.getOrElse(index) { "" }, color = if (sel) pal.onSelected else pal.sub, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1)
                Text(
                    String.format(Locale.US, "%.2f", value),
                    color = if (sel) pal.onSelected else pal.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

private class LeagueRow(val key: String, val name: String, val country: String, val count: Int, val live: Int, val mine: Boolean)

/** Bajnokság-választó: keresés, többes kijelölés, rendezés (legtöbb meccs / ABC / ország), „Nálam” gyorsgomb. */
@Composable
private fun LeaguePickerDialog(rows: List<LeagueRow>, selected: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val pal = CardHomeSettings.palette
    var q by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(0) }   // 0 legtöbb meccs, 1 ABC, 2 ország
    val words = searchWords(q)
    val shown = remember(rows, q, sort) {
        val f = rows.filter { r -> words.isEmpty() || normText(r.name + " " + r.country).let { h -> words.all { h.contains(it) } } }
        when (sort) {
            1 -> f.sortedBy { normText(it.name) }
            2 -> f.sortedWith(compareBy<LeagueRow> { normText(it.country) }.thenBy { normText(it.name) })
            else -> f.sortedWith(compareByDescending<LeagueRow> { it.mine }.thenByDescending { it.count }.thenBy { normText(it.name) })
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(14.dp).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(20.dp),
            color = CardHomeSettings.solidCard()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bajnokságok", modifier = Modifier.weight(1f), color = pal.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Törlés",
                        color = pal.accent,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onChange(emptySet()) }.padding(8.dp)
                    )
                }
                Surface(modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(12.dp), color = pal.tint) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp)) {
                        if (q.isEmpty()) Text("Keresés: bajnokság vagy ország…", color = pal.sub, fontSize = 14.sp, maxLines = 1)
                        BasicTextField(
                            value = q,
                            onValueChange = { q = it },
                            singleLine = true,
                            textStyle = TextStyle(color = pal.text, fontSize = 14.sp),
                            cursorBrush = SolidColor(pal.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallChip("Legtöbb meccs", sort == 0, pal.selected) { sort = 0 }
                    SmallChip("ABC", sort == 1, pal.selected) { sort = 1 }
                    SmallChip("Ország", sort == 2, pal.selected) { sort = 2 }
                    val mineKeys = rows.filter { it.mine }.map { it.key }.toSet()
                    if (mineKeys.isNotEmpty()) {
                        SmallChip("⭐ Nálam (${mineKeys.size})", mineKeys.isNotEmpty() && selected == mineKeys, pal.selected) { onChange(mineKeys) }
                    }
                    SmallChip("Mind (${rows.size})", selected.isEmpty(), pal.selected) { onChange(emptySet()) }
                }
                Spacer(Modifier.height(6.dp))
                if (shown.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("Nincs találat.", color = pal.sub, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(shown, key = { it.key }) { r ->
                            val on = r.key in selected
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { onChange(if (on) selected - r.key else selected + r.key) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.Checkbox(checked = on, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.name, color = pal.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (r.country.isNotBlank()) Text(r.country, color = pal.sub, fontSize = 11.sp, maxLines = 1)
                                }
                                if (r.mine) Text("⭐", fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
                                if (r.live > 0) Text("🔴${r.live}", fontSize = 11.sp, color = pal.text, modifier = Modifier.padding(end = 6.dp))
                                Text("${r.count}", color = pal.sub, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (selected.isEmpty()) "Minden bajnokság látszik" else "${selected.size} bajnokság kijelölve",
                        modifier = Modifier.weight(1f),
                        color = pal.sub,
                        fontSize = 12.sp
                    )
                    androidx.compose.material3.Button(onClick = onDismiss) { Text("Kész") }
                }
            }
        }
    }
}
