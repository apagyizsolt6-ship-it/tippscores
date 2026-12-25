package com.example.tippscores.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.example.tippscores.data.local.DeckItem
import com.example.tippscores.data.local.HomeDeckStore
import com.example.tippscores.data.local.KickoffClock
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipPatternStore
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.local.UiLayout
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.DailyPicks
import com.example.tippscores.ui.theme.LocalAppColors
import com.example.tippscores.ui.theme.ThemeSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

// =====================================================================
// Saját kezdőlap: a Meccslista tetején kártyákból összerakott „műszerfal”.
// Szerkesztő módban áthúzható, elrejthető, átméretezhető, és bővíthető a kártyatárból.
// =====================================================================

private class DeckInfo(val emoji: String, val title: String, val color: Color, val about: String)

private val DECK_INFO = mapOf(
    HomeDeckStore.FORYOU to DeckInfo("✨", "Ma neked", Color(0xFF5B3DF5), "élő szelvény, a nap meccse, heti mérleg"),
    HomeDeckStore.LIVE to DeckInfo("🔴", "Élő meccsek", Color(0xFFE63946), "a most zajló meccsek állása"),
    HomeDeckStore.BOMB to DeckInfo("💣", "Mai bombatipp", Color(0xFFF59E0B), "nagy szorzó, a vártnál nagyobb eséllyel"),
    HomeDeckStore.SLIPS to DeckInfo("🧾", "Szelvényeim", Color(0xFF7B2CBF), "nyitott és élő szelvények"),
    HomeDeckStore.BALANCE to DeckInfo("💰", "Egyenleg", Color(0xFF12B76A), "e havi eredmény"),
    HomeDeckStore.FAV to DeckInfo("⭐", "Kedvenceim", Color(0xFF1A73E8), "kedvenc és követett csapatok meccsei"),
    HomeDeckStore.NEXT to DeckInfo("⏭", "Következő meccs", Color(0xFF0891B2), "a következő kezdés"),
    HomeDeckStore.SAFE to DeckInfo("🛡", "Legbiztosabb tipp", Color(0xFF0E9F6E), "a nap legnagyobb esélyű tippje"),
    HomeDeckStore.PATTERNS to DeckInfo("🧱", "Mintáim", Color(0xFFDB2777), "szelvény-építőkockák")
)

private fun dMoney(v: Double) = (if (v > 0) "+" else "") + String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
private fun dOdd(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')

/** A kártyák adatai egyben (háttérszálon gyűjtve). */
private class DeckData(val slips: List<Slip>, val picks: List<DailyPicks.Pick>, val patterns: Int)

/** Igaz, ha a saját kezdőlap be van kapcsolva (ilyenkor a „Ma neked” sáv helyett ez látszik). */
val homeDeckOn: Boolean get() = UiLayout.visible(UiLayout.PR_HOMEDECK)

@Composable
fun HomeDeck(matches: List<Match>, onOpenSlip: () -> Unit, onMatch: (String) -> Unit) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    remember { HomeDeckStore.load(context); 0 }
    var edit by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf(false) }
    var patternsOpen by remember { mutableStateOf(false) }
    val types = HomeDeckStore.cards.map { it.type }
    val needPicks = HomeDeckStore.BOMB in types || HomeDeckStore.SAFE in types
    val data by produceState<DeckData?>(null, matches, needPicks, com.example.tippscores.data.local.DraftSignal.version) {
        value = try {
            val slips = withContext(Dispatchers.IO) { SlipStore(context).slips() }
            val picks = if (needPicks) enginePicks(context, matches) else emptyList()
            val pats = withContext(Dispatchers.IO) { SlipPatternStore(context).all().size }
            DeckData(slips, picks, pats)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { DeckData(emptyList(), emptyList(), 0) }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (HomeDeckStore.collapsed) "▸ " else "▾ ") + "🎨 Kezdőlapom",
                color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f).clickable { HomeDeckStore.toggleCollapsed(context) }.padding(vertical = 4.dp)
            )
            if (!HomeDeckStore.collapsed) Text(
                if (edit) "✓ Kész" else "✎ Szerkesztés",
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (edit) ThemeSettings.accent else colors.chipBackground).clickable { edit = !edit }.padding(horizontal = 12.dp, vertical = 6.dp),
                color = if (edit) Color.White else colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold
            )
        }
        if (!HomeDeckStore.collapsed) {
            if (edit) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HomeDeckStore.PRESETS.forEach { (name, list) ->
                        Text(name, modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.chipBackground).clickable { HomeDeckStore.set(context, list) }.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            DeckList(edit, data, matches, onOpenSlip, onMatch, onPatterns = { patternsOpen = true })
            if (edit) {
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp)).border(2.dp, ThemeSettings.accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).clickable { library = true },
                    contentAlignment = Alignment.Center
                ) { Text("+ Kártya hozzáadása", color = ThemeSettings.accent, fontSize = 14.sp, fontWeight = FontWeight.Black) }
            }
            if (HomeDeckStore.cards.isEmpty() && !edit) {
                Text("Üres a kezdőlapod: koppints a ✎ Szerkesztésre, és adj hozzá kártyákat.", color = colors.secondaryText, fontSize = 12.sp)
            }
        }
    }
    if (library) DeckLibrary(onDismiss = { library = false }) { t -> HomeDeckStore.add(context, t); library = false }
    if (patternsOpen) SlipPatternsDialog(matches, emptyList(), false, onDismiss = { patternsOpen = false }) { patternsOpen = false; onOpenSlip() }
}

@Composable
private fun DeckList(edit: Boolean, data: DeckData?, matches: List<Match>, onOpenSlip: () -> Unit, onMatch: (String) -> Unit, onPatterns: () -> Unit) {
    val context = LocalContext.current
    var dragType by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val heights = remember { HashMap<String, Int>() }
    val wiggle = rememberInfiniteTransition(label = "wig").animateFloat(-0.6f, 0.6f, infiniteRepeatable(tween(140), RepeatMode.Reverse), label = "w")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HomeDeckStore.cards.toList().forEachIndexed { index, item ->
            key(item.type) {
                val dragging = dragType == item.type
                Box(
                    Modifier.zIndex(if (dragging) 1f else 0f)
                        .onSizeChanged { heights[item.type] = it.height }
                        .graphicsLayer {
                            translationY = if (dragging) dragY else 0f
                            rotationZ = if (edit && !dragging) wiggle.value * (if (index % 2 == 0) 1f else -1f) else 0f
                            val s = if (dragging) 1.04f else 1f; scaleX = s; scaleY = s
                        }
                        .then(if (edit) Modifier.pointerInput(item.type, HomeDeckStore.cards.size) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragType = item.type; dragY = 0f },
                                onDragEnd = {
                                    val h = (heights[item.type] ?: 1).coerceAtLeast(1) + 8.dp.toPx()
                                    val to = (index + (dragY / h).roundToInt()).coerceIn(0, HomeDeckStore.cards.size - 1)
                                    HomeDeckStore.move(context, index, to)
                                    dragType = null; dragY = 0f
                                },
                                onDragCancel = { dragType = null; dragY = 0f }
                            ) { change, amount -> change.consume(); dragY += amount.y }
                        } else Modifier)
                ) {
                    DeckCard(item, data, matches, edit, onOpenSlip, onMatch, onPatterns)
                }
            }
        }
    }
}

@Composable
private fun DeckCard(item: DeckItem, data: DeckData?, matches: List<Match>, edit: Boolean, onOpenSlip: () -> Unit, onMatch: (String) -> Unit, onPatterns: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val info = DECK_INFO[item.type] ?: return
    // a kártya tartalma: fő érték és sorok
    val lines = ArrayList<String>()
    var main = ""
    var tap: (() -> Unit)? = null
    when (item.type) {
        HomeDeckStore.FORYOU -> {
            val f = data?.let { ForYou.of(it.slips, matches, System.currentTimeMillis()) }
            f?.live?.let { (s, m) -> lines += "🔴 Élő szelvény: ${TeamNames.display(m.homeTeam)} ${m.homeScore ?: 0}–${m.awayScore ?: 0} ${TeamNames.display(m.awayTeam)}"; tap = { onOpenSlip() } }
            f?.next?.let { (m, n) -> lines += "⏭ ${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)} · $n tipped" }
            f?.week?.let { (p, wl) -> lines += "📅 Heti mérleg: ${dMoney(p)} (${wl.second}/${wl.first} nyert)"; main = dMoney(p) }
            if (lines.isEmpty()) lines += "Ma még nincs élő vagy közelgő tipped."
            if (tap == null) tap = onOpenSlip
        }
        HomeDeckStore.LIVE -> {
            val live = matches.filter { it.isLive }
            main = "${live.size}"
            live.take(4).forEach { m -> lines += "${TeamNames.display(m.homeTeam)} ${m.homeScore ?: 0}–${m.awayScore ?: 0} ${TeamNames.display(m.awayTeam)}  ${m.status}" }
            if (live.isEmpty()) lines += "Most nincs élő meccs."
            live.firstOrNull()?.let { m -> tap = { onMatch(m.id) } }
        }
        HomeDeckStore.BOMB -> {
            val b = data?.picks.orEmpty().filter { (it.odd ?: 0.0) >= 4.0 && (it.value ?: -1.0) > 0.08 }.maxByOrNull { it.value ?: 0.0 }
            if (b != null) {
                main = dOdd(b.odd ?: 0.0)
                lines += "${TeamNames.display(b.home)} – ${TeamNames.display(b.away)} · ${b.label}"
                lines += "esély ${(b.prob * 100).roundToInt()}% · ${b.league}"
                tap = { onMatch(b.matchId) }
            } else lines += if (data == null) "Keresés…" else "Ma nincs bombatipp."
        }
        HomeDeckStore.SAFE -> {
            val b = data?.picks.orEmpty().filter { (it.odd ?: 0.0) >= 1.2 }.maxByOrNull { it.prob }
            if (b != null) {
                main = "${(b.prob * 100).roundToInt()}%"
                lines += "${TeamNames.display(b.home)} – ${TeamNames.display(b.away)} · ${b.label}"
                lines += "szorzó ${dOdd(b.odd ?: 0.0)} · ${b.league}"
                tap = { onMatch(b.matchId) }
            } else lines += if (data == null) "Keresés…" else "Nincs még tipp a mai napra."
        }
        HomeDeckStore.SLIPS -> {
            val open = data?.slips.orEmpty().filter { it.status == SlipStatus.OPEN && !it.isCashedOut }
            val liveIds = matches.filter { it.isLive }.map { it.id }.toSet()
            val liveN = open.count { s -> s.legs.any { it.matchId in liveIds && it.won == null } }
            main = "${open.size}"
            lines += "${open.size} nyitott · $liveN élő"
            if (open.isNotEmpty()) lines += "Lehetséges nyeremény: ${dMoney(open.sumOf { it.stake * it.combinedOdd }).removePrefix("+")}"
            tap = onOpenSlip
        }
        HomeDeckStore.BALANCE -> {
            val cal = Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }
            val done = data?.slips.orEmpty().filter { it.status != SlipStatus.OPEN && it.createdAt >= cal.timeInMillis }
            val profit = done.sumOf { it.payout } - done.sumOf { it.stake.toDouble() }
            main = dMoney(profit)
            lines += "E hónapban: ${done.size} lezárt szelvény, ${done.count { it.status == SlipStatus.WON }} nyert"
            tap = onOpenSlip
        }
        HomeDeckStore.FAV -> {
            val fav = matches.filter { it.isFavorite || it.isHomeTeamFollowed || it.isAwayTeamFollowed }
            main = "${fav.size}"
            fav.take(4).forEach { m -> lines += "${TeamNames.display(m.homeTeam)} – ${TeamNames.display(m.awayTeam)} · " + if (m.isLive || m.homeScore != null) "${m.homeScore ?: 0}–${m.awayScore ?: 0} ${m.status}" else m.status }
            if (fav.isEmpty()) lines += "Ma nincs kedvenc vagy követett csapatod meccse."
            fav.firstOrNull()?.let { m -> tap = { onMatch(m.id) } }
        }
        HomeDeckStore.NEXT -> {
            val now = System.currentTimeMillis()
            val next = matches.filter { !it.isLive && it.homeScore == null }.mapNotNull { m -> KickoffClock.get(m.id)?.takeIf { it > now }?.let { m to it } }
                .sortedWith(compareByDescending<Pair<Match, Long>> { it.first.isFavorite || it.first.isHomeTeamFollowed || it.first.isAwayTeamFollowed }.thenBy { it.second }).firstOrNull()
            if (next != null) {
                val mins = ((next.second - now) / 60_000).toInt()
                main = if (mins < 60) "$mins p" else "${mins / 60} ó ${mins % 60} p"
                lines += "${TeamNames.display(next.first.homeTeam)} – ${TeamNames.display(next.first.awayTeam)}"
                lines += next.first.leagueName + " · " + next.first.status
                tap = { onMatch(next.first.id) }
            } else lines += "Ma már nincs hátra meccs."
        }
        HomeDeckStore.PATTERNS -> {
            val n = data?.patterns ?: 0
            main = "$n"
            lines += if (n == 0) "Még nincs mintád: a szelvényépítőben mentheted." else "$n minta · koppints, és összerakja a mai szelvényt"
            tap = onPatterns
        }
    }
    val maxLines = when (item.size) { 0 -> 0; 1 -> 2; else -> 4 }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.cardBackground)
            .border(1.dp, colors.divider.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
            .then(if (!edit && tap != null) Modifier.clickable { tap?.invoke() } else Modifier)
    ) {
        Box(Modifier.fillMaxWidth().height(5.dp).background(info.color))
        Column(Modifier.padding(horizontal = 14.dp, vertical = if (item.size == 0) 9.dp else 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${info.emoji} ${info.title}", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f), maxLines = 1)
                if (item.size == 0 && lines.isNotEmpty() && main.isEmpty()) Text(lines.first(), color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.4f))
                if (main.isNotEmpty()) Text(main, color = info.color, fontSize = if (item.size == 2) 20.sp else 16.sp, fontWeight = FontWeight.Black)
                if (edit) {
                    Text("⠿", color = colors.secondaryText, fontSize = 18.sp, modifier = Modifier.padding(start = 8.dp))
                    Box(Modifier.padding(start = 6.dp).size(24.dp).clip(CircleShape).background(Color(0xFFE63946)).clickable { HomeDeckStore.remove(context, item.type) }, contentAlignment = Alignment.Center) {
                        Text("–", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    }
                }
            }
            lines.take(maxLines).forEach { l -> Text(l, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)) }
            if (edit) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Kicsi", "Közepes", "Nagy").forEachIndexed { i, s ->
                        Text(s, modifier = Modifier.clip(RoundedCornerShape(50)).background(if (item.size == i) info.color else colors.chipBackground).clickable { HomeDeckStore.resize(context, item.type, i) }.padding(horizontal = 12.dp, vertical = 5.dp),
                            color = if (item.size == i) Color.White else colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DeckLibrary(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val colors = LocalAppColors.current
    val have = HomeDeckStore.cards.map { it.type }.toSet()
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(22.dp)).background(colors.cardBackground).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Kártyatár", color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.Black)
            HomeDeckStore.ALL.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { t ->
                        val info = DECK_INFO[t]
                        val on = t in have
                        Column(
                            Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(16.dp)).background(if (on) colors.chipBackground.copy(alpha = 0.5f) else colors.chipBackground)
                                .clickable(enabled = !on) { onPick(t) }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                        ) {
                            Text(info?.emoji ?: "", fontSize = 24.sp)
                            Text(info?.title ?: t, color = if (on) colors.tertiaryText else colors.primaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                            if (on) Text("✓ kint van", color = colors.tertiaryText, fontSize = 9.sp)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Text("Tabella és formatábla kártya később jöhet, ehhez még nincs letöltött adat.", color = colors.tertiaryText, fontSize = 10.sp)
            Text("Bezár", color = ThemeSettings.accent, fontSize = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.End).clickable(onClick = onDismiss).padding(6.dp))
        }
    }
}
