package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.FormMatch
import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.data.model.MatchPreview
import com.example.tippscores.data.model.OddsInfo
import com.example.tippscores.data.model.StandingRow
import com.example.tippscores.data.repository.TippmixOddsService
import com.example.tippscores.domain.MatchIntro
import com.example.tippscores.domain.MatchPreviewText
import com.example.tippscores.domain.Meetings
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Felvezető: a meccs előtti tudnivalók egy oldalon. A mondatokat és az ábrákat az app a számokból készíti;
 * a fordított hírek és a hosszabb táblázatok a lap alján, külön oldalon nyílnak.
 */
@Composable
internal fun MatchIntroPage(
    match: Match, details: MatchDetails?, loading: Boolean, preview: MatchPreview?, standings: List<StandingRow>?,
    players: List<LeaguePlayerStat>, onOpen: (Int) -> Unit, links: List<PageLink>
) {
    val tone = PageTone.now()
    val (h, a) = teamColors(match)
    val home = TeamNames.display(match.homeTeam)
    val away = TeamNames.display(match.awayTeam)
    val form = details?.form
    val meetings = remember(details?.headToHead, match.id) { Meetings.of(details?.headToHead.orEmpty(), match.homeTeam, match.awayTeam).take(10) }
    val squads = remember(players, match.id) {
        MatchIntro.squad(players, match.homeTeam, match.homeTeamId) to MatchIntro.squad(players, match.awayTeam, match.awayTeamId)
    }
    val out = remember(details?.injuries, preview, squads) {
        MatchIntro.absents(details?.injuries.orEmpty(), match.homeTeam, match.awayTeam, preview?.storylines.orEmpty().map { it.text }, squads.first, squads.second)
    }
    val says = remember(form, meetings, out, squads, home, away) {
        MatchIntro.sentences(home, away, meetings, form?.home?.overall.orEmpty(), form?.away?.overall.orEmpty(), out.first, out.second, squads.first, squads.second, java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))
    }
    val rows = remember(standings, match.id) {
        val x = MatchPreviewText.findRow(standings, match.homeTeam, match.homeTeamId)
        val y = MatchPreviewText.findRow(standings, match.awayTeam, match.awayTeamId)
        if (x != null && y != null && x.position > 0 && y.position > 0) Triple(x.position, y.position, standings.orEmpty().size) else null
    }
    var venue by remember(match.id) { mutableStateOf(false) }
    val canVenue = form != null && form.home.venue.isNotEmpty() && form.away.venue.isNotEmpty()
    val hf = (if (venue) form?.home?.venue else form?.home?.overall).orEmpty().take(5)
    val af = (if (venue) form?.away?.venue else form?.away?.overall).orEmpty().take(5)
    val weather = preview?.weather
    val sky = rememberHu(weather?.condition)

    PagePanel(tone) {
        if (details == null && loading) {
            Text("A meccs adatai töltődnek…", color = tone.soft, fontSize = 15.sp)
        } else if (says.isEmpty() && hf.isEmpty() && af.isEmpty() && meetings.isEmpty() && out.first.isEmpty() && out.second.isEmpty()) {
            Text("Ehhez a meccshez még nincs forma, egymás elleni eredmény vagy hiányzólista.", color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp)
        }
        if (says.isNotEmpty()) {
            Text(says.joinToString(" "), color = tone.ink, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        }
        val air = listOfNotNull(weather?.temperature, sky).filter { it.isNotBlank() }.joinToString(", ")
        if (air.isNotEmpty()) {
            Text("Időjárás a kezdéskor: " + air.lowercase(Locale("hu", "HU")).replace("°c", "°C"), modifier = Modifier.padding(top = 8.dp), color = tone.soft, fontSize = 14.sp)
        }
        if (hf.isNotEmpty() || af.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Utolsó 5 meccs", modifier = Modifier.weight(1f), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.Black)
                if (canVenue) Text(
                    if (venue) "Minden meccs" else "Csak otthon, idegenben",
                    modifier = Modifier.clip(Skewed(7.dp)).background(tone.line).clickable { venue = !venue }.padding(horizontal = 16.dp, vertical = 10.dp),
                    color = tone.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
            Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FormChart(hf, Color(h), tone, Modifier.weight(1f))
                FormChart(af, Color(a), tone, Modifier.weight(1f))
            }
            Text("Felfelé a lőtt, lefelé a kapott gólok. Koppints egy meccsre!", modifier = Modifier.padding(top = 4.dp), color = tone.soft, fontSize = 13.sp)
        }
        val compare = MatchIntro.compare(hf, af, rows)
        if (compare.isNotEmpty()) {
            PageTitle("Mérlegen", if (hf.isEmpty() || af.isEmpty()) "" else if (rows != null) "tabella és az 5 meccs" else "az 5 meccs alapján", tone)
            compare.forEach { TugRow(it, Color(h), Color(a), tone) }
        }
        if (meetings.isNotEmpty()) {
            val w = meetings.count { it.home > it.away }
            val l = meetings.count { it.home < it.away }
            PageTitle("Egymás ellen", "$w hazai, ${meetings.size - w - l} döntetlen, $l vendég siker", tone, first = compare.isEmpty() && hf.isEmpty() && af.isEmpty() && says.isEmpty())
            val lastYear = meetings.maxOf { Meetings.yearOf(it) }
            if (lastYear > 0 && java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - lastYear > 5) {
                Text("Legutóbbi meccsük éve: $lastYear. Ebből ma már keveset érdemes kiolvasni.", modifier = Modifier.padding(bottom = 4.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp)
            }
            MeetingChart(meetings.reversed(), home, away, Color(h), Color(a), tone)
        }
        if (out.first.isNotEmpty() || out.second.isNotEmpty()) {
            val doubt = (out.first + out.second).any { !it.sure }
            PageTitle("Ki hiányzik?", if (doubt) "halvány: kérdéses" else "", tone)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AbsentList(out.first, Color(h), TextAlign.Start, tone, Modifier.weight(1f))
                AbsentList(out.second, Color(a), TextAlign.End, tone, Modifier.weight(1f))
            }
        }
        PageLinks(links, tone, onOpen)
    }
}

private fun word(m: FormMatch) = if (m.result == 'W') "GY" else if (m.result == 'D') "D" else "V"

@Composable
private fun FormChart(form: List<FormMatch>, color: Color, tone: PageTone, modifier: Modifier) {
    // Balról jobbra időrendben, a legfrissebb a jobb szélen
    val list = form.reversed()
    var pick by remember(form) { mutableStateOf(list.lastIndex) }
    Column(modifier = modifier) {
        if (list.isEmpty()) {
            Text("Nincs adat", color = tone.soft, fontSize = 14.sp)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                list.forEachIndexed { i, m ->
                    val where = if (m.atHome) "otthon" else "idegenben"
                    Column(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (i == pick) tone.box else Color.Transparent).clickable { pick = i }
                            .padding(bottom = 3.dp).semantics { contentDescription = "${m.goalsFor}–${m.goalsAgainst}, ${m.opponent}, $where" },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.fillMaxWidth().height(50.dp).padding(horizontal = 5.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth().height((m.goalsFor.coerceAtMost(6) * 7.5f).dp).background(color))
                        }
                        Box(Modifier.fillMaxWidth().height(2.dp).background(tone.soft))
                        Box(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 5.dp)) {
                            Box(Modifier.fillMaxWidth().height((m.goalsAgainst.coerceAtMost(6) * 7.5f).dp).background(tone.mute))
                        }
                        Text("${m.goalsFor}–${m.goalsAgainst}", color = tone.ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(word(m), color = tone.soft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            list.getOrNull(pick)?.let { m ->
                Text(
                    TeamNames.display(m.opponent) + (if (m.atHome) ", otthon" else ", idegenben"), modifier = Modifier.padding(top = 4.dp).height(36.dp),
                    color = tone.ink, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MeetingChart(list: List<Meetings.Meeting>, home: String, away: String, h: Color, a: Color, tone: PageTone) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        list.forEach { m ->
            val diff = (m.home - m.away).coerceIn(-5, 5)
            Column(
                modifier = Modifier.weight(1f).semantics { contentDescription = "${m.date}: $home ${m.home}, $away ${m.away}" },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 3.dp), contentAlignment = Alignment.BottomCenter) {
                    if (diff > 0) Box(Modifier.fillMaxWidth().height((diff * 8.5f).dp).background(h))
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(tone.soft))
                Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 3.dp)) {
                    if (diff < 0) Box(Modifier.fillMaxWidth().height((-diff * 8.5f).dp).background(a))
                }
                Text("${m.home}–${m.away}", color = tone.ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                Text(if (m.year.isEmpty()) "" else "’" + m.year, color = tone.soft, fontSize = 12.sp, maxLines = 1)
            }
        }
        // Kevés meccsnél se nyúljanak szélesre az oszlopok
        if (list.size < 8) Spacer(Modifier.weight((8 - list.size).toFloat()))
    }
}

@Composable
private fun AbsentList(list: List<MatchIntro.Absent>, color: Color, align: TextAlign, tone: PageTone, modifier: Modifier) {
    Column(modifier = modifier) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(Skewed(2.dp)).background(color))
        Spacer(Modifier.height(5.dp))
        if (list.isEmpty()) Text("Nincs jelentett hiányzó", modifier = Modifier.fillMaxWidth(), color = tone.soft, fontSize = 14.sp, textAlign = align)
        list.forEach { p ->
            Text(
                p.name + (if (p.sure) "" else "?") + (if (p.goals >= 3) "  ${p.goals} gól" else ""), modifier = Modifier.fillMaxWidth(),
                color = if (p.sure) tone.ink else tone.soft, fontSize = 15.sp, lineHeight = 22.sp,
                fontWeight = if (p.sure) FontWeight.Bold else FontWeight.Normal, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A Felvezető alsó sávja: a három fő szorzó. Koppintásra a Szorzók oldal nyílik, a tippel kiválasztva. */
@Composable
internal fun MatchIntroBar(state: OddsBoardState, odds: OddsInfo?, onPick: () -> Unit, fallback: @Composable () -> Unit) {
    val context = LocalContext.current
    val match = state.match
    var tm by remember(match.id) { mutableStateOf(TippmixOddsService.cached(match.id)) }
    LaunchedEffect(match.id) {
        if (tm == null && TippmixOddsService.available(context)) tm = withContext(Dispatchers.IO) { TippmixOddsService.get(context, match) }
    }
    val board = remember(tm, odds) { OddsBoard.of(tm, odds) }
    if (board.result.size != 3) {
        fallback()
    } else {
        val book = if (state.book in board.books) state.book else board.books.firstOrNull() ?: state.book
        val (h, a) = teamColors(match)
        val chances = OddsBoard.chances(board.result.map { it.odd(book) })
        Column(modifier = Modifier.fillMaxWidth().background(PageTone.NIGHT).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)) {
            if (chances != null) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    listOf(Color(h), Color(0xFF8FA79B), Color(a)).forEachIndexed { i, c ->
                        Box(Modifier.weight(chances[i].toFloat().coerceAtLeast(0.03f)).height(8.dp).clip(Skewed(2.dp)).background(c))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                board.result.forEachIndexed { i, c ->
                    val on = state.picks.size == 1 && state.has(c)
                    val ink = if (on) PageTone.NIGHT else Color.White
                    Row(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (on) PageTone.GOLD else Color(0xFF1F4A39)).clickable {
                            state.multi = false
                            state.together = null
                            state.picks.clear()
                            // Szorzó nélkül a beírás nyílik meg
                            if (state.odd(c) == null) state.asking = c else state.picks.add(c)
                            state.tab = BoardTab.MAIN
                            onPick()
                        }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(listOf("Hazai", "X", "Vendég")[i], color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            state.odd(c)?.let { String.format(Locale("hu", "HU"), "%.2f", it) } ?: "+", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
