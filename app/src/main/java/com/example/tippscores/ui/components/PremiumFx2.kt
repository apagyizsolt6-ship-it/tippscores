package com.example.tippscores.ui.components

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.TipEngine
import com.example.tippscores.data.repository.ValueScanService
import com.example.tippscores.domain.DailyPicks
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.SlipLive
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val HUL = Locale("hu", "HU")
private fun o2(v: Double) = String.format(HUL, "%.2f", v)

/** A tippmotor mai, szorzós tippjei (a háttérben számolja; hiba esetén üres). */
internal suspend fun enginePicks(context: Context, matches: List<Match>): List<DailyPicks.Pick> = try {
    withContext(Dispatchers.Default) {
        val tips = ValueScanService.cached(matches)?.tips ?: ValueScanService.lastTips().takeIf { it.isNotEmpty() }
        TipEngine.run(context, matches, tips).day.picks.map { it.pick }.filter { it.odd != null }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    AppLog.warn("EnginePicks", e)
    emptyList()
}

// ======================================================================== gólkommentátor

/**
 * Gólkommentátor: gólnál felolvassa az állást és azt, hogyan áll a tipped. Csak akkor szól, ha be van kapcsolva,
 * és a meccs a szelvényeden van, vagy kedvenc.
 */
object GoalVoice {
    private const val PREFS = "tippscores_goal_voice"
    private var tts: TextToSpeech? = null
    private var ready = false

    var on by mutableStateOf(false)
        private set
    var all by mutableStateOf(false)
        private set
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        on = p.getBoolean("on", false)
        all = p.getBoolean("all", false)
    }

    fun setOn(context: Context, v: Boolean) {
        on = v
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", v).apply()
        if (v) speak(context, "A gólkommentátor bekapcsolva.")
    }

    fun setAll(context: Context, v: Boolean) {
        all = v
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("all", v).apply()
    }

    fun speak(context: Context, text: String) {
        try {
            val t = tts
            if (t != null && ready) {
                t.speak(text, TextToSpeech.QUEUE_ADD, null, "gol" + System.nanoTime())
                return
            }
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    tts?.setLanguage(HUL)
                    tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "gol" + System.nanoTime())
                }
            }
        } catch (e: Exception) {
            AppLog.warn("GoalVoice", e)
        }
    }

    /** Egy gól mondata: ki rúgta, mi az állás, és mit jelent a tippjeidre. */
    fun sentence(context: Context, m: Match, side: Int): String? {
        val h = m.homeScore ?: return null
        val a = m.awayScore ?: return null
        val legs = try {
            SlipStore(context).slips().filter { it.status == SlipStatus.OPEN && !it.isCashedOut }.flatMap { it.legs }.filter { it.matchId == m.id && it.won == null }
        } catch (_: Exception) {
            emptyList()
        }
        if (legs.isEmpty() && !all && !m.isFavorite) return null
        val team = TeamNames.display(if (side == 2) m.awayTeam else m.homeTeam)
        val sb = StringBuilder("Gól! ").append(team).append(". ")
            .append(TeamNames.display(m.homeTeam)).append(" ").append(h).append(", ").append(TeamNames.display(m.awayTeam)).append(" ").append(a).append(". ")
        if (legs.isNotEmpty()) {
            val st = legs.map { SlipLive.state(it.market, it.outcome, h, a, false) }
            sb.append(
                when {
                    st.all { it == LegLive.WON } -> if (legs.size == 1) "A tipped bejött!" else "A tippjeid bejöttek!"
                    st.all { it == LegLive.WON || it == LegLive.WINNING } -> if (legs.size == 1) "A tipped nyerésre áll." else "A tippjeid nyerésre állnak."
                    st.any { it == LegLive.LOST } -> "Sajnos ez a tipped elbukott."
                    st.any { it == LegLive.LOSING } -> "A tipped most bukásra áll."
                    else -> "A tipped még nem dőlt el."
                }
            )
        }
        return sb.toString()
    }
}

/**
 * A meccslista állásváltozásait figyeli: gólnál jelöli a csempe villanásához ([GoalPulseMemory]),
 * és ha be van kapcsolva, a gólkommentátor felolvassa.
 */
@Composable
fun GoalWatcher(matches: List<Match>) {
    val context = LocalContext.current
    GoalVoice.load(context)
    val last = remember { HashMap<String, Pair<Int, Int>>() }
    LaunchedEffect(matches) {
        for (m in matches) {
            val h = m.homeScore ?: continue
            val a = m.awayScore ?: continue
            val prev = last[m.id]
            last[m.id] = h to a
            if (prev == null || !m.isLive) continue
            val side = when {
                h > prev.first -> 1
                a > prev.second -> 2
                else -> 0
            }
            if (side == 0) continue
            GoalPulseMemory.mark(m.id, side)
            if (ListFx.on(com.example.tippscores.data.local.UiLayout.FX_NOTE)) {
                // Csak a TE meccseid: kedvenc, kitűzött, vagy nyitott / készülő szelvényen még élő tipp.
                // (Azonosító ÉS csapatnév alapján; a korábbi „élő számláló van hozzá” feltétel bármelyik
                // megnézett meccsre igaz volt, ezért jöttek idegen meccsek gól-értesítései.)
                val mine = m.isFavorite || withContext(Dispatchers.IO) {
                    runCatching {
                        com.example.tippscores.notifications.NotifyScope.load(context)
                            .watches(com.example.tippscores.domain.MatchIds.feedId(m.id), m.id, m.homeTeam, m.awayTeam)
                    }.getOrDefault(false)
                }
                if (mine) {
                    val scorer = com.example.tippscores.data.localization.TeamNames.display(if (side == 1) m.homeTeam else m.awayTeam)
                    InAppNote.show(
                        "⚽ GÓL! $scorer",
                        "${com.example.tippscores.data.localization.TeamNames.display(m.homeTeam)} $h–$a ${com.example.tippscores.data.localization.TeamNames.display(m.awayTeam)} · ${m.status}",
                        if (side == 1) 0xFF5B3DF5 else 0xFFF79009
                    )
                }
            }
            if (GoalVoice.on) {
                val text = withContext(Dispatchers.IO) { GoalVoice.sentence(context, m, side) }
                if (text != null) GoalVoice.speak(context, text)
            }
        }
    }
}

// ======================================================================== szelvény-recept

/** Mely piacokból válogasson a recept. */
private enum class RecipeKind(val label: String) { ANY("Mind"), GOALS("Gólok"), RESULT("1X2"), COUNTS("Szöglet, lap") }

private fun kindOf(p: DailyPicks.Pick): RecipeKind {
    val s = (p.market + " " + p.outcome + " " + p.label).lowercase(HUL)
    return when {
        s.contains("szöglet") || s.contains("lap") || s.contains("szabálytalan") || s.contains("les") -> RecipeKind.COUNTS
        s.contains("gól") || s.contains("több mint") || s.contains("kevesebb mint") || s.contains("mindkét") || s.contains("felett") || s.contains("alatt") -> RecipeKind.GOALS
        s.contains("1x2") || s.contains("kimenetel") || s.contains("hazai") || s.contains("vendég") || s.contains("döntetlen") -> RecipeKind.RESULT
        else -> RecipeKind.ANY
    }
}

/** A recept: [n] meccs, a szorzat legyen [target] körül, a megadott piacokból; a legesélyesebb ilyen összeállítás. */
private fun cook(picks: List<DailyPicks.Pick>, n: Int, target: Double, kind: RecipeKind): List<DailyPicks.Pick> {
    val pool = picks.filter { kind == RecipeKind.ANY || kindOf(it) == kind }.distinctBy { it.matchId }.sortedByDescending { it.prob }.take(16)
    if (pool.size < n) return emptyList()
    var best: List<DailyPicks.Pick> = emptyList()
    var bestScore = Double.MAX_VALUE
    val idx = IntArray(n) { it }
    while (true) {
        val combo = idx.map { pool[it] }
        val odd = combo.fold(1.0) { a, p -> a * (p.odd ?: 1.0) }
        val prob = combo.fold(1.0) { a, p -> a * p.prob }
        // a célszorzótól való eltérés (arányosan) és az esély együtt
        val score = abs(ln(odd / target)) * 2.0 - ln(prob.coerceAtLeast(1e-6)) * 0.35
        if (score < bestScore) { bestScore = score; best = combo }
        var i = n - 1
        while (i >= 0 && idx[i] == pool.size - n + i) i--
        if (i < 0) break
        idx[i]++
        for (j in i + 1 until n) idx[j] = idx[j - 1] + 1
    }
    return best
}

/** Egyszerű szövegből a recept: „3 meccs, 5-ös szorzó, gólos” stb. */
private fun parse(text: String): Triple<Int?, Double?, RecipeKind?> {
    val s = text.lowercase(HUL)
    val nums = Regex("""\d+(?:[.,]\d+)?""").findAll(s).map { it.value.replace(',', '.').toDouble() }.toList()
    val n = Regex("""(\d+)\s*(meccs|tipp|esemény)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
    val odd = Regex("""(\d+(?:[.,]\d+)?)\s*(-?[aeö]s|×|x|szorz)""").find(s)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        ?: nums.firstOrNull { it >= 1.5 && it.toInt().toDouble() != (n ?: -1).toDouble() }
    val kind = when {
        s.contains("gól") -> RecipeKind.GOALS
        s.contains("szöglet") || s.contains("lap") -> RecipeKind.COUNTS
        s.contains("1x2") || s.contains("győz") || s.contains("nyer") -> RecipeKind.RESULT
        else -> null
    }
    return Triple(n?.coerceIn(2, 6), odd?.coerceIn(1.5, 200.0), kind)
}

@Composable
fun SlipRecipeDialog(matches: List<Match>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val t = colorTone()
    val picks by produceState<List<DailyPicks.Pick>?>(null, matches) { value = enginePicks(context, matches) }
    var n by remember { mutableIntStateOf(3) }
    var target by remember { mutableStateOf(5.0) }
    var kind by remember { mutableStateOf(RecipeKind.ANY) }
    var text by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val result = remember(picks, n, target, kind) { picks?.let { cook(it, n, target, kind) } }
    LaunchedEffect(result) { saved = false }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(t.bg).statusBarsPadding().navigationBarsPadding()) {
            ColorHead("Szelvény-recept", "mondd, milyet szeretnél, és összerakom") { ColorHeadButton("✕", onDismiss) }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                item {
                    OutlinedTextField(
                        value = text, onValueChange = { v ->
                            text = v
                            val (pn, po, pk) = parse(v)
                            pn?.let { n = it }; po?.let { target = it }; pk?.let { kind = it }
                        },
                        placeholder = { Text("pl. 3 meccs, kb. 5-ös szorzó, csak gólos", color = t.soft) },
                        shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()
                    )
                    RecipeRow("Meccsek", (2..5).map { "$it" to (n == it) }) { n = it + 2 }
                    RecipeRow("Szorzó kb.", listOf(2.0, 3.0, 5.0, 10.0, 20.0).map { (if (it % 1.0 == 0.0) it.toInt().toString() else o2(it)) + "×" to (abs(target - it) < 0.01) }) { target = listOf(2.0, 3.0, 5.0, 10.0, 20.0)[it] }
                    RecipeRow("Piacok", RecipeKind.values().map { it.label to (kind == it) }) { kind = RecipeKind.values()[it] }
                    Spacer(Modifier.height(10.dp))
                }
                val res = result
                when {
                    picks == null -> item { Text("A tippmotor számol…", modifier = Modifier.padding(20.dp), color = t.soft, fontSize = 15.sp) }
                    res.isNullOrEmpty() -> item {
                        Text(
                            "Ehhez a recepthez ma nincs elég jó tipp. Próbálj kevesebb meccset vagy más piacot.",
                            modifier = Modifier.fillMaxWidth().padding(20.dp), color = t.soft, fontSize = 15.sp, textAlign = TextAlign.Center
                        )
                    }
                    else -> {
                        items(res, key = { it.matchId + it.outcome }) { p -> PickRow(p) }
                        item {
                            val odd = res.fold(1.0) { a, p -> a * (p.odd ?: 1.0) }
                            val prob = res.fold(1.0) { a, p -> a * p.prob }
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(24.dp)).background(t.box).border(1.dp, t.line, RoundedCornerShape(24.dp)).padding(16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Eredő szorzó", color = t.soft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(o2(odd) + "×", color = t.accent, fontSize = 32.sp, fontWeight = FontWeight.Black)
                                Text("a motor szerint kb. ${Math.round(prob * 100)}% eséllyel jön be", color = t.soft, fontSize = 13.sp)
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    if (saved) "Szelvényre került ✓" else "Szelvényre teszem",
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (saved) t.good else t.accent).clickable(enabled = !saved) {
                                        res.forEach { p ->
                                            val m = matches.firstOrNull { it.id == p.matchId } ?: return@forEach
                                            try { TipEngine.add(context, m, p, p.odd ?: return@forEach) } catch (e: Exception) { AppLog.warn("Recipe", e) }
                                        }
                                        saved = true
                                        SlipBarSignal.version++
                                    }.padding(horizontal = 26.dp, vertical = 12.dp),
                                    color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold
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
private fun RecipeRow(title: String, items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    val t = colorTone()
    Text(title, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp), color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        items.forEachIndexed { i, (label, on) ->
            Text(
                label, modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) t.accent else t.box)
                    .border(1.dp, if (on) t.accent else t.line, RoundedCornerShape(50)).clickable { onPick(i) }.padding(vertical = 9.dp),
                color = if (on) t.onAccent else t.ink, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1
            )
        }
    }
}

@Composable
private fun PickRow(p: DailyPicks.Pick, extra: (@Composable () -> Unit)? = null) {
    val t = colorTone()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(22.dp)).background(t.box).border(1.dp, t.line, RoundedCornerShape(22.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(p.kickoff + " · " + p.league, color = t.soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(TeamNames.display(p.home) + " – " + TeamNames.display(p.away), color = t.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.label, color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("esély ${Math.round(p.prob * 100)}%", color = t.soft, fontSize = 12.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("@" + o2(p.odd ?: 0.0), color = t.ink, fontSize = 18.sp, fontWeight = FontWeight.Black)
            extra?.invoke()
        }
    }
}

// ======================================================================== bombatipp-radar

/** Naponta 2–3 nagyobb (4+) szorzós tipp, amelynek a motor szerint jóval nagyobb az esélye, mint a szorzó mutatja. */
@Composable
fun BombRadarDialog(matches: List<Match>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val t = colorTone()
    val picks by produceState<List<DailyPicks.Pick>?>(null, matches) { value = enginePicks(context, matches) }
    val bombs = remember(picks) {
        picks.orEmpty().filter { (it.odd ?: 0.0) >= 4.0 && (it.value ?: -1.0) > 0.08 }.sortedByDescending { it.value ?: 0.0 }.take(3)
    }
    val added = remember { mutableStateOf(setOf<String>()) }
    val sweep = rememberInfiniteTransition(label = "radar")
    val ang by sweep.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "ang")
    val pulse by sweep.animateFloat(0f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Restart), label = "pulse")

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1030)).statusBarsPadding().navigationBarsPadding()) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("💣 Bombatipp-radar", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("nagy szorzó, a vártnál nagyobb eséllyel", color = Color(0xFF9AA0C3), fontSize = 14.sp)
                }
                ColorHeadButton("✕", onDismiss)
            }
            Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(190.dp)) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val r = size.minDimension / 2
                    for (k in 1..3) drawCircle(Color(0xFF8B7BFF).copy(alpha = 0.3f), r * k / 3f, c, style = Stroke(1.5.dp.toPx()))
                    drawLine(Color(0xFF8B7BFF).copy(alpha = 0.3f), Offset(c.x - r, c.y), Offset(c.x + r, c.y))
                    drawLine(Color(0xFF8B7BFF).copy(alpha = 0.3f), Offset(c.x, c.y - r), Offset(c.x, c.y + r))
                    for (k in 0 until 20) {
                        val a = Math.toRadians((ang - k * 2.2).toDouble())
                        drawLine(Color(0xFFB23CF0).copy(alpha = 0.5f * (1f - k / 20f)), c, Offset(c.x + (cos(a) * r).toFloat(), c.y + (sin(a) * r).toFloat()), strokeWidth = 5.dp.toPx())
                    }
                    bombs.forEachIndexed { i, p ->
                        val a = Math.toRadians(40.0 + i * 120.0)
                        val d = r * (0.45f + 0.15f * i)
                        val pt = Offset(c.x + (cos(a) * d).toFloat(), c.y + (sin(a) * d).toFloat())
                        drawCircle(Color(0xFFFF5C8A), 7.dp.toPx(), pt)
                        drawCircle(Color(0xFFFF5C8A).copy(alpha = 1f - pulse), 7.dp.toPx() + 16.dp.toPx() * pulse, pt, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                when {
                    picks == null -> item { Text("Pásztázom a mai meccseket…", color = Color(0xFF9AA0C3), fontSize = 15.sp, modifier = Modifier.padding(12.dp)) }
                    bombs.isEmpty() -> item {
                        Text(
                            "Ma nincs olyan nagy szorzós tipp, amelyiket a motor jóval esélyesebbnek lát. Ez is jó hír: nem kell kockáztatni.",
                            color = Color(0xFFC9CEE6), fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(12.dp)
                        )
                    }
                    else -> items(bombs, key = { it.matchId + it.outcome }) { p ->
                        val key = p.matchId + p.outcome
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(24.dp)).background(Color.White).padding(14.dp)) {
                            Text(p.kickoff + " · " + p.league, color = Color(0xFF5F6782), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(TeamNames.display(p.home) + " – " + TeamNames.display(p.away), color = Color(0xFF141B34), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Text(p.label, modifier = Modifier.weight(1f), color = Color(0xFF5B3DF5), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text("@" + o2(p.odd ?: 0.0), color = Color(0xFFFF5C8A), fontSize = 22.sp, fontWeight = FontWeight.Black)
                            }
                            val fair = if (p.prob > 0) 1.0 / p.prob else 99.0
                            Text("A motor esélye ${Math.round(p.prob * 100)}% → reális szorzó ${o2(fair)}, a kínált ${o2(p.odd ?: 0.0)}.", color = Color(0xFF5F6782), fontSize = 13.sp)
                            if (p.why.isNotBlank()) Text(p.why, color = Color(0xFF5F6782), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                            Spacer(Modifier.height(8.dp))
                            val on = key in added.value
                            Text(
                                if (on) "Szelvényen ✓" else "Szelvényre teszem",
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFF12B76A) else Color(0xFF5B3DF5)).clickable(enabled = !on) {
                                    val m = matches.firstOrNull { it.id == p.matchId }
                                    if (m != null) try { TipEngine.add(context, m, p, p.odd ?: 0.0) } catch (e: Exception) { AppLog.warn("Bomb", e) }
                                    added.value = added.value + key
                                    SlipBarSignal.version++
                                }.padding(horizontal = 20.dp, vertical = 10.dp),
                                color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
                item {
                    Text(
                        "A bombatipp nagyobb kockázat: kis tétet tegyél rá, és ne építs rá nagy kötést.",
                        color = Color(0xFF9AA0C3), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                    )
                }
            }
        }
    }
}
