package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.LeaguePlayerStat
import com.example.tippscores.data.model.LineupPlayer
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.MatchDetails
import com.example.tippscores.domain.LineupBoard
import com.example.tippscores.domain.MatchIntro

/** Egy csapat minden adata az oldalhoz. */
internal class LineupTeam(
    val name: String, val color: Color, val side: LineupBoard.Side, val bench: List<LineupPlayer>, val formation: String, val coach: String?, val coachId: String?,
    val squad: List<LeaguePlayerStat>, val home: Boolean
) {
    val mostMinutes = squad.maxOfOrNull { it.minutes } ?: 0
}

/** Az Összeállítás oldal: Pálya, Párharcok és Erőviszony. Az utóbbi kettő csak akkor látszik, ha van hozzá elég szezonadat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineupPage(
    match: Match,
    details: MatchDetails,
    playerStats: Map<String, LeaguePlayerStat>,
    /** A meccsről szóló hírek; ezekből derül ki, ha egy hiányzónak írt játékos visszatérhet. */
    news: List<String>,
    onPlayerClick: (LineupPlayer, String) -> Unit,
    onCoachClick: (String, String) -> Unit
) {
    val tone = PageTone.now()
    val (hc, ac) = teamColors(match)
    val everyone = remember(playerStats) { playerStats.values.toList() }
    val stat: (LineupPlayer) -> LeaguePlayerStat? = { p -> p.id?.let { playerStats[it] } }
    val home = remember(details.homeLineup, details.events, everyone, hc) {
        val l = details.homeLineup
        LineupTeam(
            TeamNames.display(match.homeTeam), Color(hc), LineupBoard.side(l, details.events, match.homeTeam, true), l.substitutePlayers, l.formation.orEmpty(), l.coach, l.coachId,
            MatchIntro.squad(everyone, match.homeTeam, match.homeTeamId), true
        )
    }
    val away = remember(details.awayLineup, details.events, everyone, ac) {
        val l = details.awayLineup
        LineupTeam(
            TeamNames.display(match.awayTeam), Color(ac), LineupBoard.side(l, details.events, match.awayTeam, false), l.substitutePlayers, l.formation.orEmpty(), l.coach, l.coachId,
            MatchIntro.squad(everyone, match.awayTeam, match.awayTeamId), false
        )
    }
    var now by rememberSaveable(match.id) { mutableStateOf(true) }
    val hs = if (now) home.side.now else home.side.shape
    val aw = if (now) away.side.now else away.side.shape
    val duels = remember(hs, aw, playerStats) { LineupBoard.duels(hs, aw, stat) to LineupBoard.duels(aw, hs, stat) }
    val parts = remember(hs, aw, playerStats) { LineupBoard.parts(hs, aw, stat) }
    val scorers = remember(hs, aw, playerStats) { LineupBoard.scorers(hs, aw, stat) }
    val gone = remember(details, news, home, away) {
        val (h, a) = MatchIntro.absents(details.injuries, match.homeTeam, match.awayTeam, news, home.squad, away.squad)
        (LineupBoard.missing(true, h, home.squad, details.homeLineup.startingPlayers) + LineupBoard.missing(false, a, away.squad, details.awayLineup.startingPlayers))
            .sortedByDescending { it.percent }
    }
    val pages = listOfNotNull(
        "Pálya", "Párharcok".takeIf { duels.first.isNotEmpty() || duels.second.isNotEmpty() }, "Erőviszony".takeIf { parts.size >= 2 || scorers.size >= 2 }
    )
    var page by rememberSaveable(match.id) { mutableStateOf("Pálya") }
    val shown = if (page in pages) page else "Pálya"
    var card by remember(match.id) { mutableStateOf<Pair<LineupPlayer, LineupTeam>?>(null) }
    val open: (LineupPlayer, LineupTeam) -> Unit = { p, t -> card = p to t }

    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tone.page)) {
        if (pages.size > 1) Box(Modifier.background(PageTone.NIGHT).padding(horizontal = 12.dp, vertical = 9.dp)) { NightTabs(pages, shown) { page = it } }
        if (details.homeLineup.isProjected || details.awayLineup.isProjected) Text(
            "Várható összeállítás, a hivatalos kezdő még változhat.", modifier = Modifier.fillMaxWidth().background(PageTone.GOLD).padding(horizontal = 14.dp, vertical = 8.dp),
            color = PageTone.NIGHT, fontSize = 14.sp, fontWeight = FontWeight.Bold
        )
        when (shown) {
            "Párharcok" -> DuelsView(home, away, duels, tone, open)
            "Erőviszony" -> PowerView(home, away, parts, gone, scorers, tone, open)
            else -> PitchView(home, away, now, { now = it }, details.hasEvents, stat, tone, open, onCoachClick)
        }
    }

    card?.let { (p, t) ->
        val rival = (duels.first + duels.second).firstNotNullOfOrNull { d -> if (d.a == p) d.b else if (d.b == p) d.a else null }
        ModalBottomSheet(onDismissRequest = { card = null }, containerColor = tone.box) {
            PlayerCard(p, t, stat(p), rival?.let { LineupBoard.lastName(it.name) }, tone) {
                card = null
                onPlayerClick(p, t.name)
            }
        }
    }
}

// ================================================================ Pálya

private val MODES = listOf("Mez", "Értékelés", "Gól", "Játékidő")

@Composable
private fun PitchView(
    home: LineupTeam, away: LineupTeam, now: Boolean, onNow: (Boolean) -> Unit, events: Boolean, stat: (LineupPlayer) -> LeaguePlayerStat?, tone: PageTone,
    open: (LineupPlayer, LineupTeam) -> Unit, onCoach: (String, String) -> Unit
) {
    var view by rememberSaveable { mutableStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(0) }
    SlantTabs(listOf(home.name, away.name, "Együtt"), view, tone, Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) { view = it }

    val marked = events && (home.side.tags.isNotEmpty() || away.side.tags.isNotEmpty())
    val starters = remember(home, away) { home.side.shape.rows.flatten() + away.side.shape.rows.flatten() }
    // Csak az a jelzés választható, amelyikhez legalább a kezdők felénél van adat
    val modes = remember(starters, stat(starters.firstOrNull() ?: LineupPlayer(name = "")), home, away) {
        val half = starters.size / 2
        val rated = starters.count { (stat(it)?.rating ?: 0.0) > 0 } >= half
        val played = starters.count { stat(it) != null } >= half && half > 0
        listOfNotNull(0, 1.takeIf { rated && played }, 2.takeIf { played }, 3.takeIf { played })
    }
    val m = if (mode in modes) mode else 0
    val tags: (LineupPlayer, LineupTeam) -> List<LineupBoard.Tag> = { p, t ->
        when (m) {
            1 -> listOfNotNull(LineupBoard.ratingTag(stat(p)))
            2 -> listOfNotNull(LineupBoard.goalTag(stat(p)))
            3 -> listOfNotNull(LineupBoard.timeTag(stat(p), t.mostMinutes))
            else -> if (marked) t.side.tags[p].orEmpty() else listOfNotNull(p.number?.takeIf { it.isNotBlank() }?.let { LineupBoard.Tag(it, LineupBoard.TagKind.DARK) })
        }
    }
    val one = if (view == 1) away else home
    if (view < 2) TeamPitch(one, if (now) one.side.now else one.side.shape, now, onNow, { tags(it, one) }) { open(it, one) }
    else BothPitch(home, away, if (now) home.side.now else home.side.shape, if (now) away.side.now else away.side.shape, tags, open)

    if (modes.size > 1) SlantTabs(
        modes.map { if (it == 0 && marked) "Esemény" else MODES[it] }, modes.indexOf(m), tone, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)
    ) { mode = modes[it] }
    Text(
        when (m) {
            1 -> "Szezonátlag. Arany: 7,3 vagy jobb, sötét: 6,8 alatt."
            2 -> "Gólok ebben a szezonban. Arany: 5 vagy több."
            3 -> "A csapat legtöbbet játszó tagjához mérve. Sötét: keveset játszott."
            else -> if (marked) "Gól, lap és csere a játékoson. Koppints rá a számaiért." else "A jelzés a mezszám. Koppints egy játékosra a számaiért."
        }, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp
    )
    (if (view == 2) listOf(home, away) else listOf(one)).forEach { t -> Bench(t, if (view == 2) t.name else null, now, { tags(it, t) }, tone, { open(it, t) }, onCoach) }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Bench(
    t: LineupTeam, name: String?, now: Boolean, tags: (LineupPlayer) -> List<LineupBoard.Tag>, tone: PageTone, onOpen: (LineupPlayer) -> Unit, onCoach: (String, String) -> Unit
) {
    // A „Most” nézetben a lecserélt játékos a pad végére kerül, a beállt lekerül róla
    val field = (if (now) t.side.now else t.side.shape).rows.flatten()
    val list = (t.bench + t.side.shape.rows.flatten()).filter { it !in field }
    if (list.isNotEmpty()) {
        Text(
            listOfNotNull(name, "Kispad").joinToString(", "), modifier = Modifier.padding(start = 14.dp, top = 8.dp), color = tone.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 14.dp)) {
            list.forEach { p -> PlayerTile(p, t.color, 46.dp, 80.dp, 14, tone.ink, tags(p), false) { onOpen(p) } }
        }
    }
    val coach = t.coach?.takeIf { it.isNotBlank() } ?: return
    val id = t.coachId?.takeIf { it.isNotBlank() }
    Row(
        modifier = Modifier.fillMaxWidth().then(if (id != null) Modifier.clickable { onCoach(id, coach) } else Modifier).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Edző", modifier = Modifier.width(62.dp), color = tone.soft, fontSize = 15.sp)
        Text(coach, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (id != null) Text("›", color = tone.soft, fontSize = 22.sp)
    }
}

// ================================================================ Párharcok

@Composable
private fun DuelsView(
    home: LineupTeam, away: LineupTeam, duels: Pair<List<LineupBoard.Duel>, List<LineupBoard.Duel>>, tone: PageTone, open: (LineupPlayer, LineupTeam) -> Unit
) {
    var turn by rememberSaveable { mutableStateOf(0) }
    var zone by rememberSaveable { mutableStateOf(LineupBoard.Zone.LEFT.name) }
    val homeTurn = if (duels.first.isEmpty()) false else duels.second.isEmpty() || turn == 0
    val list = if (homeTurn) duels.first else duels.second
    val (atk, def) = if (homeTurn) home to away else away to home
    if (duels.first.isNotEmpty() && duels.second.isNotEmpty()) SlantTabs(
        listOf("${home.name} támad", "${away.name} támad"), turn, tone, Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp)
    ) { turn = it }
    val d = list.firstOrNull { it.zone.name == zone } ?: list.first()
    ZonePitch(list.map { it.zone }, d.zone, Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) { zone = it.name }
    Column(modifier = Modifier.padding(horizontal = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Rival(d.a, atk, tone, Modifier.weight(1f)) { open(d.a, atk) }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (d.edge != 0) Text("Előnyben", color = tone.soft, fontSize = 14.sp)
                Text(
                    if (d.edge > 0) LineupBoard.lastName(d.a.name) else if (d.edge < 0) LineupBoard.lastName(d.b.name) else "Kiegyenlített", color = tone.ink,
                    fontSize = if (d.edge == 0) 16.sp else 20.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Rival(d.b, def, tone, Modifier.weight(1f)) { open(d.b, def) }
        }
        Spacer(Modifier.height(12.dp))
        d.lines.forEach { TugRow(MatchIntro.Compare(it.label, it.a, it.b, it.barA, it.barB), atk.color, def.color, tone) }
        Text(d.text, modifier = Modifier.padding(top = 6.dp), color = tone.ink, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
        Text(
            "A felállásból számolt becslés: a két csapat a pályán helyet is cserélhet. A számok a szezon átlagai.", modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
            color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
        )
    }
}

@Composable
private fun Rival(p: LineupPlayer, t: LineupTeam, tone: PageTone, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier = modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerPhoto(p, t.color, 70.dp, 76.dp)
        Text(LineupBoard.lastName(p.name), modifier = Modifier.padding(top = 5.dp), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.name, color = tone.soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ================================================================ Erőviszony

@Composable
private fun PowerView(
    home: LineupTeam, away: LineupTeam, parts: List<LineupBoard.Line>, gone: List<LineupBoard.Missing>, scorers: List<LineupBoard.Scorer>, tone: PageTone,
    open: (LineupPlayer, LineupTeam) -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
        val text = LineupBoard.summary(home.name, away.name, parts, gone)
        if (text.isNotEmpty()) Text(text, color = tone.ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
        if (parts.isNotEmpty()) {
            PageTitle("Csapatrészek", "átlagos értékelés", tone, text.isEmpty())
            parts.forEach { TugRow(MatchIntro.Compare(it.label, it.a, it.b, it.barA, it.barB), home.color, away.color, tone) }
        }
        if (gone.isNotEmpty()) {
            PageTitle("Akik hiányoznak", if (gone.size > 8) "${gone.size} játékos" else "", tone)
            gone.take(8).forEach { g ->
                val t = if (g.home) home else away
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(12.dp).height(38.dp).clip(Skewed(4.dp)).background(t.color))
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                        Text(g.name, color = tone.ink, fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${t.name}, ${g.note}", color = tone.soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(g.weight, color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
            }
        }
        if (scorers.isNotEmpty()) {
            PageTitle("Ki lőhet gólt?", "gól 90 percenként", tone)
            val top = scorers.first().per90
            scorers.forEach { s ->
                val t = if (s.home) home else away
                Row(modifier = Modifier.fillMaxWidth().clickable { open(s.player, t) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(LineupBoard.lastName(s.player.name), modifier = Modifier.width(104.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Box(Modifier.weight(1f).height(14.dp).clip(Skewed(3.dp)).background(tone.line)) {
                        Box(Modifier.fillMaxWidth((s.per90 / top).toFloat().coerceIn(0.04f, 1f)).height(14.dp).background(t.color))
                    }
                    Text(s.text, modifier = Modifier.width(54.dp), color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.End)
                }
            }
            Text("A szezon eddigi góljaiból, legalább 270 játszott perc után.", modifier = Modifier.padding(top = 4.dp), color = tone.soft, fontSize = 13.sp)
        }
    }
}

// ================================================================ a játékos kártyája

@Composable
private fun PlayerCard(p: LineupPlayer, t: LineupTeam, s: LeaguePlayerStat?, rival: String?, tone: PageTone, onProfile: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 30.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayerPhoto(p, t.color, 66.dp, 72.dp)
            Column(modifier = Modifier.weight(1f).padding(start = 16.dp)) {
                Text(p.name, color = tone.ink, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    t.name, LineupBoard.roleName(p.position ?: s?.position).takeIf { it.isNotEmpty() }, p.number?.takeIf { it.isNotBlank() }?.let { "$it. mez" }, "csapatkapitány".takeIf { p.isCaptain }
                )
                Text(facts.joinToString(", "), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
            }
        }
        val today = t.side.tags[p].orEmpty()
        if (today.isNotEmpty()) Text("Ezen a meccsen: " + today.joinToString(", ") { it.text }, modifier = Modifier.padding(top = 12.dp), color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (s != null) Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
            listOfNotNull(s.rating?.takeIf { it > 0 }?.let { LineupBoard.one(it) to "értékelés" }, "${s.goals}" to "gól", "${s.assists}" to "gólpassz", "${s.minutes}" to "perc").forEach { (v, n) ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(v, color = tone.ink, fontSize = 24.sp, lineHeight = 27.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    Text(n, color = tone.soft, fontSize = 14.sp, maxLines = 1)
                }
            }
        } else Text("Ehhez a játékoshoz itt nincs szezonadat.", modifier = Modifier.padding(top = 14.dp), color = tone.soft, fontSize = 15.sp)
        val about = LineupBoard.about(s, t.squad, rival)
        if (about.isNotEmpty()) Text(about, modifier = Modifier.padding(top = 14.dp), color = tone.ink, fontSize = 16.sp, lineHeight = 22.sp)
        Text(
            "Teljes profil", modifier = Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone.pick).clickable(onClick = onProfile).padding(vertical = 14.dp),
            color = tone.onPick, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
        )
    }
}
