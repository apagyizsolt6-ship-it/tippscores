package com.example.tippscores.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AlbumStore
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.CupStore
import com.example.tippscores.data.local.EveningStore
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.FamilyCup
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.ui.screens.LivePitchesRequest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal object Evening {
    val Ground = Color(0xFF081C14)
    val Plate = Color(0xFF12301F)
    val Pale = Color(0xFFC9DAD1)
    val Gold = Color(0xFFFFB020)
    val Night = Color(0xFF0B1A14)
}

/** A Meccsest oldalai; a MainActivity rajzolja ki minden lista fölé. */
object Matchday {
    enum class Page { HUB, GUIDE, REEL, CUP, ALBUM }

    var page: Page? by mutableStateOf(null)
        private set
    private var fromHub = false

    fun open(which: Page) {
        fromHub = page == Page.HUB
        page = which
    }

    fun back() {
        page = if (fromHub && page != Page.HUB) Page.HUB else null
        fromHub = false
    }

    fun close() {
        page = null
        fromHub = false
    }

    /** A Rendező a kiválasztott nap meccseiből dolgozik, ezért más napról előbb a mára váltunk. */
    internal var goToday: (() -> Unit)? = null

    fun direct(only: Set<String>? = null) {
        goToday?.invoke()
        LivePitchesRequest.show(all = true, director = true, only = only)
        close()
    }
}

/** Két gomb a meccslista fölött: a Meccsest, és ami ahhoz a fülhöz illik. */
@Composable
internal fun MatchdayStrip(tab: Int, anyLive: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        PlateButton("Meccsest", true, Modifier.weight(1f)) { Matchday.open(Matchday.Page.HUB) }
        when {
            tab == 1 && anyLive ->
                PlateButton("Rendező mód", false, Modifier.weight(1f)) { LivePitchesRequest.show(all = true, director = true) }
            tab == 2 -> PlateButton("Összefoglaló", false, Modifier.weight(1f)) { Matchday.open(Matchday.Page.REEL) }
            tab == 3 -> PlateButton("Meccsalbum", false, Modifier.weight(1f)) { Matchday.open(Matchday.Page.ALBUM) }
            else -> PlateButton("Esti műsor", false, Modifier.weight(1f)) { Matchday.open(Matchday.Page.GUIDE) }
        }
    }
}

/** [matches]: a kiválasztott nap ([offset]) meccsei; a Meccsest mindig a mai nappal dolgozik. */
@Composable
fun MatchdayScreen(
    matches: List<Match>, offset: Int, dayLoader: suspend (Int, Boolean) -> List<Match>, onToday: () -> Unit
) {
    val page = Matchday.page
    if (page != null) {
        val context = LocalContext.current
        BackHandler { Matchday.back() }
        SideEffect { Matchday.goToday = if (offset != 0) onToday else null }
        val other by produceState(initialValue = emptyList<Match>(), offset) {
            while (offset != 0) {
                value = try {
                    dayLoader(0, false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.warn("Matchday", e)
                    value
                }
                delay(60_000L)
            }
        }
        val today = if (offset == 0) matches else other
        val slips by produceState(initialValue = emptyList<Slip>(), page, matches) {
            value = try {
                withContext(Dispatchers.IO) { SlipStore(context).slips() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("Matchday", e)
                value
            }
        }
        val slipIds = remember(slips) { slips.filter { it.status == SlipStatus.OPEN }.flatMap { it.legs }.map { it.matchId }.toSet() }
        LaunchedEffect(today) {
            try {
                AlbumKeeper.settle(context, today)
                withContext(Dispatchers.IO) { CupBook.results(context, today) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("Matchday", e)
            }
        }
        Surface(modifier = Modifier.fillMaxSize().clickable(enabled = false) { }, color = Evening.Ground) {
            when (page) {
                Matchday.Page.HUB -> Hub(today)
                Matchday.Page.GUIDE -> EveningGuide(today, slipIds)
                Matchday.Page.REEL -> ReelPage(today, slips, dayLoader)
                Matchday.Page.CUP -> FamilyCupPage(today, slipIds, dayLoader)
                Matchday.Page.ALBUM -> AlbumPage()
            }
        }
    }
}

@Composable
internal fun PageTitle(title: String, note: String? = null) {
    Row(modifier = Modifier.fillMaxWidth().padding(end = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "‹", modifier = Modifier.clickable { Matchday.back() }.padding(horizontal = 20.dp, vertical = 10.dp)
                .semantics { contentDescription = "Vissza" },
            color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold
        )
        Text(title, modifier = Modifier.weight(1f), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black, maxLines = 1)
        if (note != null) Text(note, color = Evening.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private class HubFacts(val plan: Int, val cards: Int, val cup: String)

@Composable
private fun Hub(today: List<Match>) {
    val context = LocalContext.current
    val live = today.count { it.isLive }
    val done = today.count { ListFilter.isFinished(it) }
    val facts by produceState<HubFacts?>(initialValue = null, AlbumKeeper.version, CupBook.version) {
        value = try {
            withContext(Dispatchers.IO) {
                val month = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                val rows = FamilyCup.table(CupStore(context).data(), month).take(3)
                HubFacts(
                    EveningStore(context).ids().size, AlbumStore(context).all().count { it.tier != null },
                    if (rows.isEmpty()) "Pénz nélkül, csak a dicsőségért" else rows.joinToString(", ") { "${it.player} ${it.points}" }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("Hub", e)
            null
        }
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        PageTitle("Meccsest", SimpleDateFormat("MMMM d.", Locale("hu", "HU")).format(Date()))
        Tile(
            "Rendező mód", if (live > 0) "$live élő meccs közül oda kapcsol, ahol történik valami" else "Most nincs élő meccs",
            Color(0xFFFFB020), big = true
        ) {
            Matchday.direct()
        }
        Tile(
            "Esti műsor", facts?.plan?.takeIf { it > 0 }?.let { "$it meccs a mai műsorodban" } ?: "Állítsd össze a mai estédet",
            Color(0xFF3D7BFF)
        ) { Matchday.open(Matchday.Page.GUIDE) }
        Tile(
            "Esti összefoglaló", if (done > 0) "$done véget ért meccs közül a legjobb ${minOf(done, REEL_GAMES)} góljai" else "A tegnap este legjobb meccseinek góljai", Color(0xFFE23A43)
        ) { Matchday.open(Matchday.Page.REEL) }
        Tile("Tippbajnokság", facts?.cup ?: "", Color(0xFF17924F)) { Matchday.open(Matchday.Page.CUP) }
        Tile(
            "Meccsalbum", facts?.cards?.takeIf { it > 0 }?.let { "$it kártya az albumodban" } ?: "Minden végignézett meccs egy kártya", Color(0xFFB07AE8)
        ) { Matchday.open(Matchday.Page.ALBUM) }

        Text(
            "Élő csapatszínek", modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp),
            color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold
        )
        Text(
            "A meccs oldala a két csapat színébe öltözik, támadásnál felizzik, gólnál felvillan.",
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp), color = Evening.Pale, fontSize = 14.sp
        )
        Row(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            PlateButton("Be", TeamSkinSetting.on, Modifier.width(110.dp)) { TeamSkinSetting.choose(context, true) }
            PlateButton("Ki", !TeamSkinSetting.on, Modifier.width(110.dp)) { TeamSkinSetting.choose(context, false) }
        }
    }
}

@Composable
private fun Tile(title: String, line: String, tone: Color, big: Boolean = false, onClick: () -> Unit) {
    val tall = if (big) 112.dp else 80.dp
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).height(tall).clip(Skewed(if (big) 20.dp else 14.dp))
            .background(if (big) tone else Evening.Plate).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!big) Spacer(Modifier.width(28.dp).height(tall).background(tone))
        Column(modifier = Modifier.weight(1f).padding(start = if (big) 30.dp else 16.dp, end = 26.dp)) {
            Text(
                title, color = if (big) Evening.Night else Color.White, fontSize = if (big) 30.sp else 21.sp,
                fontWeight = FontWeight.Black, maxLines = 1
            )
            Text(
                line, color = if (big) Evening.Night else Evening.Pale, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
