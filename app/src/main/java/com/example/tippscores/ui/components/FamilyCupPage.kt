package com.example.tippscores.ui.components

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.CupStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.CupData
import com.example.tippscores.domain.CupGame
import com.example.tippscores.domain.CupTip
import com.example.tippscores.domain.EveningPlan
import com.example.tippscores.domain.FamilyCup
import com.example.tippscores.domain.ListFilter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val HU = Locale("hu", "HU")

/** A bajnokság adatai a képernyőnek; minden változás rögtön mentődik. */
internal object CupBook {
    var version by mutableStateOf(0)
        private set

    @Synchronized
    fun change(context: Context, edit: (CupData) -> CupData): CupData {
        val store = CupStore(context)
        val old = store.data()
        val new = edit(old)
        if (new != old) {
            store.save(new)
            version++
        }
        return new
    }

    /** Beírja a véget ért meccsek eredményét. */
    fun results(context: Context, matches: List<Match>) {
        val done = matches.filter { ListFilter.isFinished(it) && it.homeScore != null && it.awayScore != null }.associateBy { it.id }
        if (done.isEmpty()) return
        change(context) { d ->
            d.copy(games = d.games.map { g ->
                val m = done[g.id]
                if (m == null || g.done) g else g.copy(homeGoals = m.homeScore, awayGoals = m.awayScore)
            })
        }
    }
}

private fun dayKey(at: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(at))

/** A mai „20:45” kezdés időpontja; null, ha nem időpont. */
private fun kickoff(m: Match): Long? {
    val p = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(m.status.trim()) ?: return null
    return Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, p.groupValues[1].toInt())
        set(Calendar.MINUTE, p.groupValues[2].toInt())
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** Családi tippbajnokság: pénz nélkül, kóddal átküldve egyik telefonról a másikra. */
@Composable
internal fun FamilyCupPage(today: List<Match>, slipIds: Set<String>, dayLoader: suspend (Int, Boolean) -> List<Match>) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var me by remember { mutableStateOf(CupStore(context).me) }
    var editing by remember { mutableStateOf(false) }
    val version = CupBook.version
    val data = remember(version) { CupStore(context).data() }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        // Az elmúlt napok még hiányzó eredményei
        try {
            val open = CupStore(context).data().games.filter { !it.done && it.kickoff < now - 6_000_000L }.map { it.day }.distinct()
            for (back in -1 downTo -7) {
                val day = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, back) }
                if (dayKey(day.timeInMillis) in open) CupBook.results(context, dayLoader(back, false))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.warn("FamilyCup", e)
        }
        while (true) {
            delay(20_000L)
            now = System.currentTimeMillis()
        }
    }
    val todayKey = dayKey(now)
    val month = todayKey.take(7)

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        PageTitle("Tippbajnokság", SimpleDateFormat("LLLL", HU).format(Date(now)))
        if (me.isBlank()) {
            NameForm { name ->
                CupStore(context).me = name
                me = name.trim()
            }
        } else {
            Table(FamilyCup.table(data, month), me)
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                PlateButton("Küldés", true, Modifier.weight(1f)) { send(context, data, me) }
                PlateButton("Beolvasás", false, Modifier.weight(1f)) {
                    val got = clipboard.getText()?.text?.let { FamilyCup.decode(it) }
                    if (got == null) {
                        Toast.makeText(context, "Nem találtam kódot. Másold ki a kapott üzenetet egészben, aztán nyomd meg újra.", Toast.LENGTH_LONG).show()
                    } else {
                        val others = got.tips.map { it.player }.distinct().filter { it != me }
                        CupBook.change(context) { FamilyCup.merge(it, got) }
                        Toast.makeText(
                            context, if (others.isEmpty()) "Beolvasva." else "Beolvasva: ${others.joinToString(" és ")} tippjei.", Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            val round = data.games.filter { it.day == todayKey }
            if (round.isEmpty() || editing) {
                Compose(today, round, slipIds) { games ->
                    // Ami már elkezdődött, az marad a körben
                    CupBook.change(context) { d ->
                        val keep = d.games.filter { it.day != todayKey || it.kickoff <= System.currentTimeMillis() }
                        d.copy(games = (keep + games.filter { g -> keep.none { it.id == g.id } }).sortedBy { it.kickoff })
                    }
                    editing = false
                }
            } else {
                Head("A mai kör")
                Text(
                    "A másik tippje csak a kezdés után látszik. Kezdésig bármikor módosíthatsz.",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp), color = Evening.Pale, fontSize = 14.sp
                )
                round.forEach { g ->
                    key(g.id) {
                        GameRow(g, data, me, now) { h, a ->
                            // Másodpercre kerekítve, ahogy a kódban is utazik
                            val at = System.currentTimeMillis() / 1000 * 1000
                            CupBook.change(context) { FamilyCup.tip(it, CupTip(me, g.id, h, a, at)) }
                        }
                    }
                }
                if (round.any { it.kickoff > now }) {
                    PlateButton("Meccsek cseréje", false, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) { editing = true }
                }
            }
            val past = data.games.filter { it.day != todayKey && it.kickoff > now - 4L * 24 * 3600 * 1000 && it.kickoff < now }.sortedByDescending { it.kickoff }.take(12)
            if (past.isNotEmpty()) {
                Head("Az előző körök")
                past.forEach { g -> key(g.id) { GameRow(g, data, me, now) { _, _ -> } } }
            }
            val cups = FamilyCup.trophies(data, month)
            if (cups.isNotEmpty()) {
                Head("Havi kupák")
                cups.take(12).forEach { (m, who) ->
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 5.dp)) {
                        Text(m.replace("-", ". ") + ".", modifier = Modifier.weight(1f), color = Evening.Pale, fontSize = 16.sp)
                        Text(who.joinToString(" és "), color = Evening.Gold, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Head("Így számol")
            Text(
                "Pontos eredmény: ${FamilyCup.EXACT} pont. Jó gólkülönbség: ${FamilyCup.DIFFERENCE} pont. Jó győztes: ${FamilyCup.WINNER} pont. " +
                    "A Küldés egy kódot ad, azt küldd át Viberen vagy Messengeren. A másik telefonon másolja ki, és nyomjon a Beolvasásra.",
                modifier = Modifier.padding(horizontal = 20.dp), color = Evening.Pale, fontSize = 14.sp, lineHeight = 20.sp
            )
        }
    }
}

private fun send(context: Context, data: CupData, me: String) {
    val text = "$me tippjei a családi tippbajnokságban! Másold ki ezt az egész üzenetet, aztán a Tippscoresban: " +
        "Meccsest, Tippbajnokság, Beolvasás.\n\n" + FamilyCup.encode(data, System.currentTimeMillis())
    try {
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"
        intent.putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(intent, "Tippek küldése"))
    } catch (e: Exception) {
        AppLog.warn("FamilyCup", e)
        Toast.makeText(context, "Nem sikerült megnyitni a küldést.", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun Head(text: String) {
    Text(
        text, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black
    )
}

@Composable
private fun NameForm(onDone: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
        Text("Hogy hívnak a tabellán?", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            "Minden telefonon más nevet adjatok meg. A nevet később nem lehet átírni.",
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp), color = Evening.Pale, fontSize = 14.sp
        )
        BasicTextField(
            value = name, onValueChange = { name = it.take(16) }, singleLine = true,
            textStyle = TextStyle(color = Evening.Night, fontSize = 20.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 16.dp, vertical = 14.dp)
                .semantics { contentDescription = "A neved" }
        )
        PlateButton("Kezdjük!", name.isNotBlank(), Modifier.fillMaxWidth().padding(top = 12.dp)) { if (name.isNotBlank()) onDone(name) }
    }
}

@Composable
private fun Table(rows: List<FamilyCup.Row>, me: String) {
    if (rows.isEmpty()) {
        Text(
            "Ebben a hónapban még nincs tipp. Állíts össze egy kört, tippelj, és küldd át a kódot!",
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Evening.Pale, fontSize = 15.sp
        )
    }
    rows.forEachIndexed { i, r ->
        val first = i == 0 && r.points > 0
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).height(if (first) 72.dp else 56.dp).clip(Skewed(12.dp))
                .background(if (first) Evening.Gold else Evening.Plate).padding(start = 26.dp, end = 26.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ink = if (first) Evening.Night else Color.White
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    r.player + if (r.player == me) " (te)" else "", color = ink, fontSize = if (first) 24.sp else 19.sp,
                    fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text("${r.tips} tipp, ${r.exact} telitalálat", color = if (first) ink else Evening.Pale, fontSize = 13.sp, maxLines = 1)
            }
            Text("${r.points}", color = ink, fontSize = if (first) 40.sp else 28.sp, fontWeight = FontWeight.Black)
        }
    }
}

@Composable
private fun GameRow(g: CupGame, data: CupData, me: String, now: Long, onTip: (Int, Int) -> Unit) {
    val open = FamilyCup.open(g, now)
    val tips = data.tips.filter { it.game == g.id }
    val mine = tips.firstOrNull { it.player == me }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).background(Evening.Plate).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                SimpleDateFormat(if (open) "MMM d. HH:mm" else "HH:mm", HU).format(Date(g.kickoff)), modifier = Modifier.weight(1f),
                color = Evening.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold
            )
            if (g.done) Text("Vége: ${g.homeGoals} : ${g.awayGoals}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            else if (open) Text("Elkezdődött", color = Evening.Pale, fontSize = 13.sp)
        }
        if (open) {
            Text("${g.home} – ${g.away}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            if (tips.isEmpty()) Text("Senki sem tippelt.", color = Evening.Pale, fontSize = 14.sp)
            tips.sortedBy { it.player.lowercase() }.forEach { t ->
                val points = FamilyCup.points(t, g)
                Row(modifier = Modifier.fillMaxWidth().padding(top = 3.dp)) {
                    Text(t.player, modifier = Modifier.weight(1f), color = Evening.Pale, fontSize = 15.sp, maxLines = 1)
                    Text("${t.home} : ${t.away}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (points == null) "" else "+$points", modifier = Modifier.width(48.dp), textAlign = TextAlign.End,
                        color = if ((points ?: 0) > 0) Evening.Gold else Evening.Pale, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        } else {
            Stepper(g.home, mine?.home) { v -> onTip(v, mine?.away ?: 0) }
            Stepper(g.away, mine?.away) { v -> onTip(mine?.home ?: 0, v) }
            val others = tips.filter { it.player != me }.map { it.player }
            Text(
                (if (mine == null) "Még nem tippeltél. " else "") +
                    if (others.isEmpty()) "A másik tippje még nem érkezett meg." else "${others.joinToString(" és ")} már tippelt.",
                modifier = Modifier.padding(top = 4.dp), color = Evening.Pale, fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun Stepper(team: String, value: Int?, onChange: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            team, modifier = Modifier.weight(1f), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Knob("−", "$team: eggyel kevesebb gól") { onChange(((value ?: 0) - 1).coerceAtLeast(0)) }
        Text(
            value?.toString() ?: "?", modifier = Modifier.width(44.dp), color = if (value == null) Evening.Pale else Evening.Gold,
            fontSize = 26.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
        )
        Knob("+", "$team: eggyel több gól") { onChange(((value ?: 0) + 1).coerceAtMost(20)) }
    }
}

@Composable
private fun Knob(sign: String, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(46.dp).clip(Skewed(7.dp)).background(Color(0xFF245040)).clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Text(sign, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black) }
}

/** A mai kör összeállítása: öt ajánlott meccs, koppintással cserélhető. */
@Composable
private fun Compose(today: List<Match>, round: List<CupGame>, slipIds: Set<String>, onSave: (List<CupGame>) -> Unit) {
    val now = System.currentTimeMillis()
    val free = remember(today, slipIds) {
        today.filter { ListFilter.isUpcoming(it) && (kickoff(it) ?: 0L) > now }
            .sortedWith(compareBy({ -EveningPlan.weight(it, slipIds) }, { kickoff(it) })).take(30)
    }
    var picked by remember(free.isEmpty()) {
        mutableStateOf(
            round.filter { it.kickoff > now }.map { it.id }.toSet().ifEmpty { free.take(5).map { it.id }.toSet() }
        )
    }
    Head("Mai kör összeállítása")
    if (free.isEmpty()) {
        Text("Ma már nincs olyan meccs, amire tippelni lehetne. Holnap új kör jöhet!", modifier = Modifier.padding(horizontal = 20.dp), color = Evening.Pale, fontSize = 15.sp)
    } else {
        Text(
            "Elég, ha egyikőtök állítja össze: a kóddal a másik is megkapja. Legfeljebb ${FamilyCup.GAMES_A_DAY} meccs.",
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 6.dp), color = Evening.Pale, fontSize = 14.sp
        )
        PlateButton("Kör mentése (${picked.size} meccs)", picked.isNotEmpty(), Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            val games = free.filter { it.id in picked }.mapNotNull { m ->
                kickoff(m)?.let { CupGame(m.id, dayKey(it), TeamNames.display(m.homeTeam), TeamNames.display(m.awayTeam), it) }
            }
            if (games.isNotEmpty()) onSave(games)
        }
        free.forEach { m ->
            val on = m.id in picked
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp).background(if (on) Color(0xFF1F5B3E) else Evening.Plate)
                    .clickable { picked = if (on) picked - m.id else if (picked.size < FamilyCup.GAMES_A_DAY) picked + m.id else picked }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(m.status, modifier = Modifier.width(56.dp), color = Evening.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), color = Color.White, fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(m.leagueName, color = Evening.Pale, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (on) "✓" else "+", color = if (on) Evening.Gold else Evening.Pale, fontSize = 20.sp, fontWeight = FontWeight.Black)
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}
