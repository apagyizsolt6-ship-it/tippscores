package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.data.model.PitchPhase
import com.example.tippscores.data.model.PitchResult
import com.example.tippscores.data.remote.StatpalLogoCache
import com.example.tippscores.domain.LiveComfort
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.StudioColors
import com.example.tippscores.domain.TvMatch
import com.example.tippscores.domain.TvWeather
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.LogoHue
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Honnan jön az élő pályaadat; a MainActivity adja meg. */
object PitchSource {
    var fetch: (suspend (Match) -> PitchResult)? = null

    /** Az összes élő meccs egy kérésből (a Rendezőnek); null, ha nem sikerült. */
    var fetchAll: (suspend (List<Match>) -> Map<String, PitchFrame>?)? = null
}

/** A csapatok színe a címerükből; csapatonként egyszer számolódik ki, és megmarad. */
object TeamTints {
    private const val PREFS = "tippscores_team_tints"
    private const val NONE = -1f
    private val hues = ConcurrentHashMap<String, Float>()
    private val gate = Semaphore(2)

    @Volatile
    private var loaded = false

    /** Amit már tudunk, várakozás nélkül. */
    fun known(teamId: String?): Float? = teamId?.let { hues[it] }?.takeIf { it >= 0f }

    suspend fun load(context: Context, teamId: String?): Float? {
        val id = teamId?.takeIf { it.isNotBlank() } ?: return null
        hues[id]?.let { return it.takeIf { h -> h >= 0f } }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (!loaded) {
                    prefs.all.forEach { (k, v) -> if (v is Float) hues.putIfAbsent(k, v) }
                    loaded = true
                }
                val old = hues[id]
                if (old != null) old.takeIf { it >= 0f }
                else {
                    val file = StatpalLogoCache.cachedFile(context, id) ?: StatpalLogoCache.fetch(context, id)
                    val hue = file?.let { LogoHue.of(it) }
                    hues[id] = hue ?: NONE
                    // Címer nélkül legközelebb újra megpróbáljuk
                    if (file != null) prefs.edit().putFloat(id, hue ?: NONE).apply()
                    hue
                }
            }
        }
    }
}

/** A két csapat egymástól jól elváló színe; amíg a címer nincs meg, semleges szürke. */
@Composable
internal fun teamColors(m: Match): Pair<Int, Int> {
    val context = LocalContext.current
    val hues by produceState(TeamTints.known(m.homeTeamId) to TeamTints.known(m.awayTeamId), m.id, m.homeTeamId, m.awayTeamId) {
        value = try {
            TeamTints.load(context, m.homeTeamId) to TeamTints.load(context, m.awayTeamId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("TeamTints", e)
            value
        }
    }
    return remember(hues) { StudioColors.pair(hues.first, hues.second) }
}

/** Élő meccs a Stúdió listában: a két csapat színe, középen az állás. */
@Composable
internal fun StudioLiveRow(m: Match, league: String, good: Boolean, scorerSide: Int, reds: Pair<Int, Int>, pop: Modifier) {
    val (home, away) = teamColors(m)
    val compact = CardHomeSettings.compact
    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 3.dp)) {
        Text(
            league, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp), color = CardHomeSettings.palette.sub,
            fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Row(modifier = Modifier.fillMaxWidth().height(if (compact) 50.dp else 60.dp)) {
            Half(m.homeTeam, m.homeTeamLogo, m.homeTeamId, m.leagueCountry, Color(home), true, scorerSide == 1, reds.first, Modifier.weight(1f))
            Column(
                modifier = Modifier.width(82.dp).fillMaxHeight().clip(Skewed(11.dp)).background(Color.White),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "${m.homeScore} : ${m.awayScore}", modifier = pop, color = if (good) Color(0xFF0B7A3B) else Color(0xFF0B1A14),
                    fontSize = if (compact) 20.sp else 23.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black, maxLines = 1
                )
                Text(m.status, color = Color(0xFF8A4B00), fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            Half(m.awayTeam, m.awayTeamLogo, m.awayTeamId, m.leagueCountry, Color(away), false, scorerSide == 2, reds.second, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Half(
    name: String, logo: String, teamId: String?, country: String, team: Color, left: Boolean, scored: Boolean, reds: Int, modifier: Modifier
) {
    val shown = TeamNames.display(name)
    Row(
        modifier = modifier.fillMaxHeight().background(team).padding(start = if (left) 10.dp else 4.dp, end = if (left) 4.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (left && CardHomeSettings.showLogos) {
            TeamBadge(name, logo, 24.dp, country = country, teamId = teamId)
            Spacer(Modifier.width(7.dp))
        }
        if (!left && reds > 0) RedCards(reds)
        Text(
            if (scored) "GÓL! $shown" else shown, modifier = Modifier.weight(1f), color = onTeam(team),
            fontSize = if (shown.length > 14) 13.sp else 15.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold,
            textAlign = if (left) TextAlign.Start else TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (left && reds > 0) RedCards(reds)
        if (!left && CardHomeSettings.showLogos) {
            Spacer(Modifier.width(7.dp))
            TeamBadge(name, logo, 24.dp, country = country, teamId = teamId)
        }
    }
}

@Composable
private fun RedCards(count: Int) {
    // Fehér keret, hogy piros mezen is látszódjon
    Box(Modifier.padding(horizontal = 3.dp).background(Color.White).padding(1.5.dp)) {
        Box(Modifier.size(width = 9.dp, height = 12.dp).background(Color(0xFFD92D20)))
    }
    if (count > 1) Text("$count", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
}

/**
 * A főképernyő tetején élőben futó meccs. Elsőként a szelvényen lévő, majd a kedvenc meccs kerül ide, ezek nélkül az első
 * olyan élő meccs, amelyhez van pályaadat. Csak egy meccset kérdez le, és csak amíg látszik.
 */
@Composable
internal fun StudioHero(matches: List<Match>, slips: List<Slip>, active: Boolean, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    var noData by remember { mutableStateOf<Set<String>>(emptySet()) }
    var kept by remember { mutableStateOf<String?>(null) }
    val choice = remember(matches, slips, noData) { LivePitch.choose(matches, slips, true, noData).filter { it.id !in noData } }
    // Amíg a meccs tart, nem ugrál másikra
    val match = choice.firstOrNull { it.id == kept } ?: choice.firstOrNull()
    val shownId = match?.id
    SideEffect { if (kept != shownId) kept = shownId }
    val fetch = PitchSource.fetch
    if (match != null && fetch != null) {
        val watch = remember(match.id, match.homeTeam) { PitchWatch(match, quiet = true) }
        LaunchedEffect(watch, active) { if (active) watch.run(context, fetch) }
        val empty = watch.failures >= 2 && watch.result?.frame == null
        LaunchedEffect(empty) { if (empty) noData = noData + match.id }
        val (homeTint, awayTint) = teamColors(match)
        val frame = watch.result?.frame
        val shown = frame ?: PitchFrame(
            clock = match.status, homeGoals = match.homeScore ?: 0, awayGoals = match.awayScore ?: 0, phase = PitchPhase.PAUSE,
            homeSide = null, title = "", homeColor = homeTint, awayColor = awayTint
        )
        val home = TeamNames.display(match.homeTeam)
        val away = TeamNames.display(match.awayTeam)
        val mine = slips.any { s -> s.status == SlipStatus.OPEN && s.legs.any { it.matchId == match.id } }
        Column(modifier = Modifier.fillMaxWidth().background(Color(0xFF0B2119)).clickable { onOpen(match.id) }) {
            Box(modifier = Modifier.fillMaxWidth().height(190.dp).background(Stage.Back).clipToBounds()) {
                if (frame != null) HeroScene(match, watch, frame, home, away, active)
                else Text("Élő kép betöltése…", modifier = Modifier.align(Alignment.Center), color = Color.White, fontSize = 14.sp)
            }
            ScoreBar(home, away, watch, shown, Modifier)
            Text(
                (if (mine) "A te meccsed" else if (match.isFavorite || match.isHomeTeamFollowed || match.isAwayTeamFollowed) "Kedvenc meccsed" else "Kiemelt élő meccs") +
                    (if (frame != null) ": " + PitchHeat.caption(frame, home, away) else ""),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HeroScene(match: Match, watch: PitchWatch, frame: PitchFrame, home: String, away: String, active: Boolean) {
    val sim = remember(match.id) { TvMatch() }
    SideEffect { sim.aim(TvMatch.spot(frame)) }
    val party = if (watch.alert == "Gól!") watch.goalSide else null
    val columns = remember(watch.samples) { PitchHeat.stand(LivePitch.momentum(watch.samples), 9) }
    val plain = remember { (1..11).map { it.toString() } }
    val look by rememberUpdatedState(
        TvLook(
            sky = TvWeather.sky(null, null, frame.minute, remember { Calendar.getInstance().get(Calendar.MONTH) + 1 }),
            home = frame.homeColor, away = frame.awayColor,
            homeCrowd = LivePitch.onCard(frame.homeColor, true), awayCrowd = LivePitch.onCard(frame.awayColor, true),
            stand = columns, live = !PitchHeat.paused(frame), attackHome = frame.homeSide,
            led = PitchHeat.caption(frame, home, away).uppercase() + "      ",
            party = party, empty = LivePitch.isSummary(frame), homeNumbers = plain, awayNumbers = plain
        )
    )
    val running = active && MatchShow.item == null && FullStadium.item == null
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(sim, running) {
        var last = 0L
        while (running) {
            withFrameNanos { now ->
                // A főképernyőn mindig elég a 30 kép másodpercenként
                if (last == 0L || now - last >= LiveComfort.frameGap(0L, true, look.empty)) {
                    val dt = if (last == 0L) 0.033f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    sim.step(dt, VIEW)
                    tick = now
                }
            }
        }
    }
    val holder = remember { RendererHolder() }
    Canvas(modifier = Modifier.fillMaxSize().semantics { contentDescription = "Élő kép: " + PitchHeat.caption(frame, home, away) }) {
        if (tick >= 0L) {
            val renderer = holder.of(size.width, size.height, 1.dp.toPx(), VIEW, 0.6f)
            drawIntoCanvas { renderer.draw(it.nativeCanvas, sim, look) }
        }
    }
}

/** Ennyi métert mutat a kép a pálya hosszából. */
private const val VIEW = 62f
