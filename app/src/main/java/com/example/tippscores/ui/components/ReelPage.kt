package com.example.tippscores.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.EveningPlan
import com.example.tippscores.domain.EveningReel
import com.example.tippscores.domain.GoalScene
import com.example.tippscores.domain.ListFilter
import com.example.tippscores.domain.StudioColors
import com.example.tippscores.notifications.SpeechCommentator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Ennyi meccs fér a műsorba. */
internal const val REEL_GAMES = 6

private class Reel(val parts: List<EveningReel.Part>, val looks: Map<String, ShowLook>, val date: String)

/** Az Esti összefoglaló: az este góljai egymás után. Jobb szélre koppintva előre, balra vissza lép. */
@Composable
internal fun ReelPage(today: List<Match>, slips: List<Slip>, dayLoader: suspend (Int, Boolean) -> List<Match>) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val ready = today.isNotEmpty()
    // Megnyitáskor áll össze; közben nem változik a műsor
    val reel by produceState<Reel?>(initialValue = null, ready) {
        // Mai meccsek nélkül is várunk egy kicsit, hátha csak a lista tölt még
        if (!ready) delay(4_000L)
        try {
            value = load(context, today, slips, dayLoader)
            failed = value == null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("Reel", e)
            failed = true
        }
    }
    val now = reel
    if (now != null) key(now) { Player(now) }
    else Column(modifier = Modifier.fillMaxSize()) {
        PageTitle("Esti összefoglaló")
        Text(
            if (failed) "Még nincs miből összefoglalót vágni. Nézz vissza, ha véget ért néhány meccs!" else "Vágjuk össze az este góljait…",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 120.dp),
            color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center
        )
    }
}

private suspend fun load(
    context: Context, today: List<Match>, slips: List<Slip>, dayLoader: suspend (Int, Boolean) -> List<Match>
): Reel? {
    val mine = slips.flatMap { it.legs }.map { it.matchId }.toSet()
    fun done(list: List<Match>) = list.filter { ListFilter.isFinished(it) && it.homeScore != null && it.awayScore != null }
    var offset = 0
    var list = done(today)
    // Délelőtt, vagy amíg ma még alig ért véget valami, a tegnapi este jön
    if (list.size < 3) {
        val before = done(dayLoader(-1, false))
        if (before.size > list.size) {
            list = before
            offset = -1
        }
    }
    if (list.isEmpty()) return null
    val top = list.sortedWith(
        compareBy({ -EveningPlan.weight(it, mine) }, { -((it.homeScore ?: 0) + (it.awayScore ?: 0)) })
    ).take(REEL_GAMES)
    val looks = HashMap<String, ShowLook>()
    val games = top.map { m ->
        val events = try {
            withContext(Dispatchers.IO) { TvExtras.events?.invoke(m) }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Góllista nélkül is bekerül az eredménye
            AppLog.warn("Reel", e)
            emptyList()
        }
        val (home, away) = StudioColors.pair(TeamTints.load(context, m.homeTeamId), TeamTints.load(context, m.awayTeamId))
        looks[m.id] = ShowLook(home, away)
        EveningReel.Game(
            m, TeamNames.display(m.homeTeam), TeamNames.display(m.awayTeam), m.homeScore ?: 0, m.awayScore ?: 0,
            EveningReel.goals(m, events), m.id in mine || m.isFavorite
        )
    }
    val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
    return Reel(EveningReel.build(games), looks, SimpleDateFormat("yyyy. MMMM d.", Locale("hu", "HU")).format(day.time))
}

@Composable
private fun Player(reel: Reel) {
    val context = LocalContext.current
    val view = LocalView.current
    var index by remember { mutableStateOf(0) }
    var voice by remember { mutableStateOf(context.getSharedPreferences("tippscores_reel", Context.MODE_PRIVATE).getBoolean("voice", false)) }
    var spoken by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            if (spoken) SpeechCommentator.shutdown()
        }
    }
    val parts = reel.parts
    val part = parts[index.coerceIn(0, parts.lastIndex)]
    val time = sceneClock(index, null)
    LaunchedEffect(index, voice) {
        if (voice) {
            spoken = true
            SpeechCommentator.speak(context, EveningReel.speech(part))
        }
    }
    LaunchedEffect(index) {
        delay((part.seconds * 1000).toLong())
        if (index < parts.lastIndex) index++ else Matchday.back()
    }
    fun jump(to: Int) {
        // Átugráskor a bemondó ne a régi mondatot fejezze be
        if (voice) SpeechCommentator.shutdown()
        index = to
    }
    // A lövések helye gólonként más, de ugyanannál a gólnál mindig ugyanaz
    val scene = remember(index) {
        val goal = (part as? EveningReel.Part.Goal)?.goal
        val seed = ((goal?.minute ?: 0) * 31 + (goal?.player?.length ?: 0) * 7 + index * 13)
        if (goal?.penalty == true) GoalScene(94f, 34f, "") else GoalScene(82f + seed % 13, 19f + (seed / 3) % 30, "")
    }
    val holder = remember { MagazineHolder() }
    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize().semantics { contentDescription = EveningReel.speech(part) }) {
            val t = time.value
            val r = holder.of(size.width, size.height)
            drawIntoCanvas {
                val c = it.nativeCanvas
                fun look(m: Match) = reel.looks.getValue(m.id)
                when (part) {
                    is EveningReel.Part.Opening -> r.opening(c, t, part.title, part.line, reel.date)
                    is EveningReel.Part.Score -> r.score(
                        c, t, look(part.game.match), part.game.home, part.game.away, part.game.homeGoals, part.game.awayGoals,
                        part.game.match.leagueName, part.game.mine
                    )
                    is EveningReel.Part.Goal -> r.goal(
                        c, t, part.seconds - 0.5f, scene, index % 2 == 1, part.goal, look(part.game.match), part.game.home, part.game.away
                    )
                    is EveningReel.Part.Fact -> r.fact(
                        c, t, part.title, part.text, "${part.game.home} ${part.game.homeGoals} : ${part.game.awayGoals} ${part.game.away}",
                        look(part.game.match),
                        if (part.game.homeGoals == part.game.awayGoals) null else part.game.homeGoals > part.game.awayGoals
                    )
                    is EveningReel.Part.Closing -> r.closing(c, t, part.line)
                }
            }
            // A műsor állása a kép tetején
            val gap = 3.dp.toPx()
            val edge = 10.dp.toPx()
            val one = (size.width - 2 * edge - gap * (parts.size - 1)) / parts.size
            parts.indices.forEach { i ->
                val k = if (i < index) 1f else if (i == index) (t / part.seconds).coerceAtMost(1f) else 0f
                val x = edge + i * (one + gap)
                val y = 8.dp.toPx()
                val tall = 3.dp.toPx()
                drawRect(Color.White.copy(alpha = 0.35f), Offset(x, y), Size(one, tall))
                if (k > 0f) drawRect(Color.White, Offset(x, y), Size(one * k, tall))
            }
        }
        if (part is EveningReel.Part.Score) Crests(part.game.match)
        Row(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxHeight().clickable { if (index > 0) jump(index - 1) }.semantics { contentDescription = "Előző" })
            Box(Modifier.weight(2f).fillMaxHeight().clickable { if (index < parts.lastIndex) jump(index + 1) else Matchday.back() }.semantics { contentDescription = "Következő" })
        }
        Row(modifier = Modifier.align(Alignment.TopEnd).padding(top = 18.dp, end = 4.dp)) {
            Corner(if (voice) "Bemondó be" else "Bemondó ki") {
                voice = !voice
                context.getSharedPreferences("tippscores_reel", Context.MODE_PRIVATE).edit().putBoolean("voice", voice).apply()
                if (!voice) SpeechCommentator.shutdown()
            }
            Corner("Bezárás") { Matchday.back() }
        }
        if (part is EveningReel.Part.Goal) {
            Text(
                "Animáció, nem a valódi felvétel", modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 5.dp),
                color = Evening.Pale, fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun Corner(text: String, onClick: () -> Unit) {
    Text(
        text, modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun Crests(m: Match) {
    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(0.19f))
        TeamBadge(m.homeTeam, m.homeTeamLogo, 84.dp, country = m.leagueCountry, teamId = m.homeTeamId)
        Spacer(Modifier.weight(0.62f))
        TeamBadge(m.awayTeam, m.awayTeamLogo, 84.dp, country = m.leagueCountry, teamId = m.awayTeamId)
        Spacer(Modifier.weight(0.19f))
    }
}
