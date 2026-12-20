package com.example.tippscores.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.tippscores.data.local.ApiPreferences
import com.example.tippscores.data.local.AppLog
import com.example.tippscores.data.local.ScanLearn
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipImages
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.data.repository.Scan
import com.example.tippscores.data.repository.SlipScanner
import com.example.tippscores.domain.BetMarkets
import com.example.tippscores.domain.MoreMarkets
import com.example.tippscores.domain.MatchStatRecord
import com.example.tippscores.domain.ReadLeg
import com.example.tippscores.domain.ReadSlip
import com.example.tippscores.domain.ReadTip
import com.example.tippscores.domain.SlipReader
import com.example.tippscores.domain.SlipRepair
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Egy meccs a mentés előtt. [unlisted]: a felhasználó szerint nincs a meccslistában, a szelvényen álló névvel mentjük. */
internal data class ScanLeg(val read: ReadLeg, val match: Match?, val sure: Boolean, val others: List<Match>, val odd: Double?, val tips: List<ReadTip>, val unlisted: Boolean = false, val taught: Boolean = false) {
    val home get() = if (sure && match != null) match.homeTeam else read.home
    val away get() = if (sure && match != null) match.awayTeam else read.away
    /** A szelvény lába úgy, ahogy mentésre kerül; befejezett meccsnél már kiértékelve. */
    fun build(id: String, records: Map<String, MatchStatRecord>): SlipLeg? {
        val o = odd ?: return null
        if (tips.isEmpty() || tips.any { it.part == null }) return null
        val (market, outcome) = SlipReader.marketOf(tips.map { it.part!! })
        val p = (1.0 / o).coerceIn(0.001, 0.999)
        val leg = SlipLeg(
            matchId = match?.id ?: id, homeTeam = home, awayTeam = away, leagueName = match?.leagueName.orEmpty(), market = market, outcome = outcome, odd = o,
            modelProb = p, marketProb = p, allOdds = if (market == BetMarkets.BUILDER) null else outcome + "=" + String.format(Locale.US, "%.2f", o), manual = true
        )
        if (!sure || match == null || !SlipScanner.isOver(match)) return leg
        return SlipStore.settledLeg(leg, match.homeScore!!, match.awayScore!!, records[match.id]) ?: leg
    }
    val problems get() = (if (sure || unlisted) 0 else 1) + tips.count { it.part == null } + (if (odd == null) 1 else 0) + (if (tips.isEmpty()) 1 else 0)
}

private sealed class ScanEdit {
    class Pick(val leg: Int) : ScanEdit()
    class Tip(val leg: Int, val tip: Int) : ScanEdit()
    class Odd(val leg: Int) : ScanEdit()
    object Stake : ScanEdit()
}

private val Warn = Color(0xFFFFEBC4)
private fun two(v: Double) = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun ft(v: Double) = String.format(Locale.US, "%,d", Math.round(v)).replace(',', ' ') + " Ft"
private fun clock(min: Int) = String.format(Locale.US, "%02d:%02d", min / 60, min % 60)

/** A felismert szelvény átnézése: ami biztos, csak látszik; amire kérdés van, az sárga, és addig nem menthető. */
@Composable
internal fun ColumnScope.ScanReview(scan: Scan, result: SlipScanner.Result, place: String?, tone: PageTone, onClose: () -> Unit, onRetry: () -> Unit, onSaved: () -> Unit) {
    val slip = scan.slip
    val picture = scan.shown
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var legs by remember(slip, result) {
        mutableStateOf(slip.legs.mapIndexed { i, l -> result.found[i].let { f -> ScanLeg(l, f.item, f.sure, f.others, l.odd, l.tips) } })
    }
    var stake by remember(slip) { mutableStateOf(slip.stake) }
    val options = remember(slip) { if (slip.sizes.isNotEmpty() && slip.bets > 1) listOf(slip.sizes) else SlipReader.sizesFor(slip.legs.size, slip.bets) }
    var sizes by remember(slip) { mutableStateOf(options.singleOrNull()) }
    var open by remember(slip) { mutableStateOf(if (slip.legs.size <= 2) 0 else -1) }
    var edit by remember(slip) { mutableStateOf<ScanEdit?>(null) }
    // Mentés után ugyanezen a helyen jöhet a következő szelvény, ezért minden az aktuális szelvényhez tartozik
    var saving by remember(slip) { mutableStateOf(false) }
    var printed by remember(slip) { mutableStateOf(slip.odd) }
    var zoom by remember(slip) { mutableStateOf<Int?>(null) }
    val mapped = picture != null && slip.legs.any { it.bottom > it.top }
    var error by remember(slip) { mutableStateOf<String?>(null) }
    fun change(i: Int, f: (ScanLeg) -> ScanLeg) { legs = legs.mapIndexed { k, l -> if (k == i) f(l) else l } }

    val system = slip.bets > 1
    val odds = legs.mapNotNull { it.odd }
    val total = odds.fold(1.0) { x, y -> x * y }
    val allOdds = odds.size == legs.size
    val sum = printed
    val agree = if (system || sum == null || !allOdds) null else SlipReader.oddsAgree(odds, sum)
    val fixes = remember(legs, printed) { if (agree == false && sum != null) SlipRepair.fixes(odds, sum).take(3) else emptyList() }
    val questions = legs.sumOf { it.problems } + (if (stake == null) 1 else 0) + (if (system && sizes == null) 1 else 0)
    var asPicture by remember(slip) { mutableStateOf(mapped && questions > 0) }
    // Ugyanaz a meccs kétszer nem kerülhet egy szelvényre
    val twice = legs.mapNotNull { if (it.sure) it.match?.id else null }.let { it.size != it.distinct().size }
    val built = remember(legs) { legs.mapIndexed { i, l -> l.build("scan-$i", result.records) } }
    val done = questions == 0 && built.all { it?.won != null }
    val known = remember(legs, stake) {
        val mine = legs.map { (it.match?.id ?: "") to SlipReader.marketOf(it.tips.mapNotNull { t -> t.part }).second }.toSet()
        SlipStore(context).slips().any { s -> s.stake == stake && s.legs.size == legs.size && s.legs.map { it.matchId to it.outcome }.toSet() == mine }
    }

    ScanHeader(
        if (questions == 0) "Minden megvan" else if (questions == 1) "Egy dologra rákérdezek" else "$questions dologra rákérdezek",
        (if (place != null) "$place. " else "") + (if (questions == 0) "${legs.size} meccs, ${legs.sumOf { it.tips.size }} tipp felismerve" else "A sárga részeknél várok választ"), onClose
    )
    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (result.failed) Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Warn).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("A meccslistát nem sikerült teljesen letölteni.", modifier = Modifier.weight(1f), color = PageTone.NIGHT, fontSize = 15.sp, lineHeight = 20.sp)
            Text("Újra", modifier = Modifier.clickable(onClick = onRetry).padding(10.dp), color = PageTone.NIGHT, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (mapped) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Choice("A képen", asPicture, tone) { asPicture = true }
            Choice("Listában", !asPicture, tone) { asPicture = false }
        }
        if (scan.pages > 1) Text("${scan.pages} képből illesztettem össze, minden meccs egyszer szerepel.", color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
        if (asPicture && picture != null) {
            Text("Koppints arra, amit megnéznél vagy javítanál. A zöld biztos, a sárga kérdéses.", color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
            PictureMap(picture, legs.map { it.read }, legs.map { it.problems > 0 }) { zoom = it }
        } else legs.forEachIndexed { i, l ->
            LegCard(
                l, built[i], open == i || l.problems > 0, tone, onToggle = { open = if (open == i) -1 else i }, onYes = { change(i) { it.copy(sure = true, taught = true) } },
                onPick = { edit = ScanEdit.Pick(i) }, onTip = { edit = ScanEdit.Tip(i, it) }, onOdd = { edit = ScanEdit.Odd(i) }, picture = picture
            )
        }
        if (system) Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (sizes == null) Warn else tone.box).padding(12.dp)) {
            val ink = if (sizes == null) PageTone.NIGHT else tone.ink
            Text("Kombinációs szelvény, ${slip.bets} fogadás", color = ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            if (options.isEmpty()) Text("Nem tudom, milyen kombinációk adják ki ezt a számot, ezért így nem menthető.", color = ink, fontSize = 15.sp, lineHeight = 20.sp)
            else Row(modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { o -> Choice(o.joinToString(" és ") + " meccses", sizes == o, tone) { sizes = o } }
            }
        }
        if (done && !system) {
            val won = built.all { it?.won == true }
            Verdict(
                won, if (won) "Nyertes szelvény" else "Vesztes szelvény",
                if (won) "A kifizetés " + ft(stake!! * built.fold(1.0) { x, l -> x * l!!.odd }) else "${built.count { it?.won == true }} tipp jött be a ${built.size} közül", tone
            )
        }
        if (agree != null) Verdict(
            agree, if (agree) "A szorzók kiadják a szelvényét" else "A szorzók nem adják ki a szelvényét",
            odds.joinToString(" × ") { two(it) } + " = " + two(total) + (if (agree) "" else ", a szelvényen ${two(sum!!)} áll." + (if (fixes.isEmpty()) " Nézd meg, melyik szorzó lett rosszul leolvasva: koppints rá, és írd át." else "")), tone
        )
        if (fixes.isNotEmpty()) Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone.box).padding(12.dp)) {
            Text(if (fixes.size == 1) "Megtaláltam, mi lehet a hiba" else "Ezek egyike lehet a hiba", color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            fixes.forEachIndexed { n, f ->
                val name = if (f.leg < 0) "Az eredő szorzó" else legs[f.leg].let { TeamNames.display(it.home) + " – " + TeamNames.display(it.away) }
                if (f.leg >= 0 && picture != null) LegPicture(picture, legs[f.leg].read)
                Text("$name: ${two(f.from)} helyett ${two(f.odd)}. Ezzel kijön a végösszeg.", modifier = Modifier.padding(top = 8.dp, bottom = 8.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 20.sp)
                ScanButton("Legyen ${two(f.odd)}", if (n == 0) tone.pick else tone.line, if (n == 0) tone.onPick else tone.ink) { if (f.leg < 0) printed = f.odd else change(f.leg) { it.copy(odd = f.odd) } }
            }
        }
        if (twice) Verdict(false, "Ugyanaz a meccs kétszer szerepel", "Nézd meg, melyiket találtam el rosszul, és válaszd ki a jó meccset.", tone)
        if (known && questions == 0) Verdict(false, "Ez a szelvény már megvan az appban", "Ha mégis mented, kétszer fog szerepelni.", tone)
        error?.let { Verdict(false, "A mentés nem sikerült", it, tone) }
    }
    Column(modifier = Modifier.fillMaxWidth().background(tone.box).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Amount("Tét", stake?.let { ft(it.toDouble()) } ?: "Beírom", tone, Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).background(if (stake == null) Warn else tone.box).clickable { edit = ScanEdit.Stake }, stake == null, TextAlign.Start)
            if (!system) {
                Amount("Szorzó", if (allOdds) two(total) else "?", tone, Modifier.weight(1f), false, TextAlign.Center)
                Amount("Nyeremény", stake?.takeIf { allOdds }?.let { ft(it * total) } ?: "?", tone, Modifier.weight(1.2f), false, TextAlign.End)
            }
        }
        Spacer(Modifier.height(10.dp))
        val ready = questions == 0 && !twice && !saving
        ScanButton(
            when {
                saving -> "Mentem"
                questions > 0 -> "Még $questions kérdés van"
                twice -> "Előbb válaszd ki a jó meccset"
                agree == false -> "Mentés így is"
                known -> "Mentés még egyszer"
                else -> "Szelvény mentése"
            }, if (ready) tone.pick else tone.line, if (ready) tone.onPick else tone.soft
        ) {
            if (ready) {
                saving = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { save(context, scan.original, slip, legs, result.records, stake!!, if (system) sizes.orEmpty() else emptyList()) }
                        ScanSignal.saved++
                        onSaved()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppLog.warn("SlipScan", e)
                        error = e.message ?: "Ismeretlen hiba."
                    }
                    saving = false
                }
            }
        }
    }

    zoom?.let { i ->
        Panel("A szelvény ${i + 1}. meccse", tone, { zoom = null }) {
            Column(modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                val l = legs[i]
                LegCard(
                    l, built[i], true, tone, onToggle = {}, onYes = { change(i) { it.copy(sure = true, taught = true) } }, onPick = { edit = ScanEdit.Pick(i) }, onTip = { edit = ScanEdit.Tip(i, it) }, onOdd = { edit = ScanEdit.Odd(i) },
                    picture = picture, always = true
                )
            }
            ScanButton("Rendben", tone.pick, tone.onPick, Modifier.padding(top = 12.dp)) { zoom = null }
        }
    }
    when (val e = edit) {
        is ScanEdit.Pick -> PickMatch(legs[e.leg], result.pool, tone, onClose = { edit = null }, onNone = { change(e.leg) { it.copy(sure = false, match = null, unlisted = true) }; edit = null }) { m ->
            change(e.leg) { it.copy(match = m, sure = true, unlisted = false, taught = true) }
            edit = null
        }
        is ScanEdit.Tip -> EditTip(legs[e.leg], e.tip, tone, onClose = { edit = null }) { p ->
            change(e.leg) { l -> l.copy(tips = if (e.tip < l.tips.size) l.tips.mapIndexed { k, t -> if (k == e.tip) t.copy(part = p) else t } else l.tips + ReadTip("", p)) }
            edit = null
        }
        is ScanEdit.Odd -> EditNumber("Szorzó", legs[e.leg].odd?.let(::two).orEmpty(), tone, { it.replace(',', '.').toDoubleOrNull()?.takeIf { v -> v in 1.01..1000.0 } != null }, { edit = null }) { v ->
            change(e.leg) { it.copy(odd = v.replace(',', '.').toDouble()) }
            edit = null
        }
        is ScanEdit.Stake -> EditNumber("Tét forintban", stake?.toString().orEmpty(), tone, { it.filter { c -> c != ' ' }.toIntOrNull()?.takeIf { v -> v > 0 } != null }, { edit = null }) { v ->
            stake = v.filter { it != ' ' }.toInt()
            edit = null
        }
        null -> Unit
    }
}

/** Régi szelvénynél a feladás ideje a rányomtatott idő, hogy a statisztikában a saját hónapjába kerüljön. */
private fun placedAt(read: ReadSlip, now: Long): Long {
    val (day, minute) = read.sent ?: read.legs.filter { it.day != null }.minByOrNull { it.day + clock(it.minute ?: 0) }?.let { it.day!! to (it.minute ?: 0) } ?: return now
    val p = day.split("-").mapNotNull { it.toIntOrNull() }
    if (p.size != 3) return now
    val at = java.util.Calendar.getInstance().apply { clear(); set(p[0], p[1] - 1, p[2], minute / 60, minute % 60) }.timeInMillis
    return if (at < now - 24 * 3_600_000L) at else now
}

private fun save(context: android.content.Context, picture: Bitmap?, read: ReadSlip, legs: List<ScanLeg>, records: Map<String, MatchStatRecord>, stake: Int, sizes: List<Int>) {
    val now = System.currentTimeMillis()
    val store = SlipStore(context)
    val slip = Slip(
        id = "slip-$now", createdAt = placedAt(read, now), stake = stake, system = if (sizes.isEmpty()) null else "Kombináció", systemSizes = sizes, bookmaker = if (read.pro) "TippmixPro" else "Tippmix",
        legs = legs.mapIndexed { i, l -> l.build("scan-$now-$i", records)!! }
    )
    store.add(slip)
    // Amit a felhasználó javított, arra a következő szelvénynél már nem kérdez rá
    legs.forEach { l ->
        if (l.taught && l.match != null) ScanLearn.team(context, l.read, l.match)
        l.read.tips.forEachIndexed { k, t -> l.tips.getOrNull(k)?.part?.let { ScanLearn.tip(context, l.read, t, it) } }
    }
    // A kép csak ráadás: ha nem fér el, a szelvény attól még mentve van
    try {
        picture?.let { SlipImages.save(context, slip.id, it) }
        SlipImages.clean(context, store.slips())
    } catch (e: Exception) {
        AppLog.warn("SlipImages", e)
    }
    try {
        com.example.tippscores.notifications.OddsAlertChecker.ensureScheduled(context)
        if (ApiPreferences(context).slipTrackerOn) com.example.tippscores.notifications.LiveScoreService.start(context)
    } catch (e: Exception) {
        AppLog.warn("SlipScan", e)
    }
}

// ================================================================ egy meccs

@Composable
private fun LegCard(l: ScanLeg, built: SlipLeg?, open: Boolean, tone: PageTone, onToggle: () -> Unit, onYes: () -> Unit, onPick: () -> Unit, onTip: (Int) -> Unit, onOdd: () -> Unit, picture: Bitmap? = null, always: Boolean = false) {
    val bad = l.problems > 0
    val ask = !l.sure && !l.unlisted
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone.box)) {
        Row(
            modifier = Modifier.fillMaxWidth().background(if (bad) Warn else tone.box).clickable(onClick = onToggle).padding(start = 12.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ink = if (bad) PageTone.NIGHT else tone.ink
            val colors = if (l.sure && l.match != null) teamColors(l.match).let { Color(it.first) to Color(it.second) } else tone.mute to tone.line
            Row(Modifier.clip(Skewed(5.dp))) {
                Box(Modifier.width(13.dp).height(38.dp).background(colors.first))
                Box(Modifier.width(13.dp).height(38.dp).background(colors.second))
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(TeamNames.display(l.home) + " – " + TeamNames.display(l.away), color = ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (ask) "Melyik meccs ez?" else if (l.unlisted) "Nincs a listában, kézzel zárható le" else where(l.match, l.read), color = if (bad) Color(0xFF4A6157) else tone.soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                l.odd?.let(::two) ?: "Szorzó?", modifier = Modifier.clickable(onClick = onOdd).padding(horizontal = 12.dp, vertical = 9.dp), color = ink,
                fontSize = if (l.odd == null) 15.sp else 19.sp, fontWeight = FontWeight.Black
            )
        }
        // A kérdéses meccsnél ott a kép kinagyított része, hogy ne kelljen a szelvényt elővenni
        if (picture != null && (bad || always)) LegPicture(picture, l.read)
        val over = l.match?.takeIf { l.sure && SlipScanner.isOver(it) }
        if (over != null && built != null) Row(modifier = Modifier.fillMaxWidth().padding(start = 50.dp, end = 12.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Vége ${over.homeScore}–${over.awayScore}", color = tone.ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                when (built.won) {
                    true -> "Bejött"
                    false -> "Nem jött be"
                    null -> "Nincs hozzá adat, a szelvényen te zárhatod le"
                }, modifier = Modifier.padding(start = 12.dp), color = if (built.won == true && !tone.dark) ScanGreen else if (built.won == false && !tone.dark) Color(0xFFB8242C) else tone.ink,
                fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold
            )
        }
        if (ask) Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            val m = l.match
            Text(
                "A szelvényen ez áll: ${l.read.home} – ${l.read.away}" + (l.read.minute?.let { ", " + clock(it) } ?: "") + ". " + (if (m == null) "Nem találtam ilyen meccset." else "Erre gondolsz?"),
                color = tone.ink, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold
            )
            if (m != null) Text(TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam) + "\n" + where(m, null), modifier = Modifier.padding(top = 6.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 20.sp)
            Row(modifier = Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (m != null) Choice("Igen, ez az", true, tone, onYes)
                Choice(if (m != null) "Másik meccs" else "Megkeresem", m == null, tone, onPick)
            }
        }
        if (open) Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
            l.tips.forEachIndexed { k, t ->
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(if (t.part == null) Warn else tone.box).clickable { onTip(k) }.padding(horizontal = 6.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            t.part?.let { BetMarkets.describePart(it, TeamNames.display(l.home), TeamNames.display(l.away)) } ?: ("Ezt nem értem biztosan: " + t.raw),
                            color = if (t.part == null) PageTone.NIGHT else tone.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
                        )
                        if (t.part != null && MoreMarkets.byHand(t.part)) Text("Nincs hozzá adatforrás, a meccs után te zárod le", color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                    Text(if (t.part == null) "Megadom" else "Javítás", modifier = Modifier.padding(start = 10.dp), color = if (t.part == null) PageTone.NIGHT else tone.soft, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (l.tips.isEmpty()) Choice("Tipp megadása", true, tone) { onTip(0) }
            if (!ask) Text("Nem ez a meccs", modifier = Modifier.clickable(onClick = onPick).padding(horizontal = 6.dp, vertical = 9.dp), color = tone.soft, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** A szelvény képe a felismert meccsekkel; koppintásra a meccs sorszámát adja. */
@Composable
private fun PictureMap(picture: Bitmap, legs: List<ReadLeg>, asks: List<Boolean>, onPick: (Int) -> Unit) {
    val image = remember(picture) { picture.asImageBitmap() }
    Box(modifier = Modifier.fillMaxWidth().aspectRatio(picture.width / picture.height.toFloat())) {
        Image(bitmap = image, contentDescription = "A szelvény képe", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(modifier = Modifier.fillMaxSize().pointerInput(legs) {
            detectTapGestures { at ->
                val y = at.y * picture.height / size.height
                val i = legs.indexOfFirst { it.bottom > it.top && y >= it.top - 12 && y <= it.bottom + 12 }
                if (i >= 0) onPick(i)
            }
        }) {
            val k = size.height / picture.height
            legs.forEachIndexed { i, l ->
                if (l.bottom <= l.top) return@forEachIndexed
                val c = if (asks[i]) PageTone.GOLD else ScanGreen
                val top = l.top * k - 3.dp.toPx()
                val tall = (l.bottom - l.top) * k + 6.dp.toPx()
                drawRect(c.copy(alpha = if (asks[i]) 0.38f else 0.24f), Offset(0f, top), Size(size.width, tall))
                drawRect(c, Offset(0f, top), Size(7.dp.toPx(), tall))
            }
        }
    }
}

/** A képből csak az egy meccshez tartozó rész, a teljes szélességben. */
@Composable
private fun LegPicture(picture: Bitmap, l: ReadLeg) {
    if (l.bottom <= l.top) return
    val top = (l.top - 14).coerceIn(0, picture.height - 1)
    val tall = (l.bottom + 14 - top).coerceIn(1, picture.height - top)
    val part = remember(picture, l) { BitmapPainter(picture.asImageBitmap(), IntOffset(0, top), IntSize(picture.width, tall)) }
    Image(painter = part, contentDescription = "A meccs a szelvény képén", modifier = Modifier.fillMaxWidth().aspectRatio(picture.width / tall.toFloat()), contentScale = ContentScale.FillBounds)
}

private fun where(m: Match?, read: ReadLeg?): String {
    val min = m?.let { SlipScanner.minuteOf(it) } ?: read?.minute
    val day = m?.let { com.example.tippscores.data.local.KickoffClock.get(it.id) }?.let { java.text.SimpleDateFormat("MMM d.", Locale("hu")).format(java.util.Date(it)) }
    return listOfNotNull(listOfNotNull(day, min?.let(::clock)).joinToString(" ").takeIf { it.isNotEmpty() }, m?.leagueName?.takeIf { it.isNotBlank() }).joinToString(", ")
}

@Composable
private fun Choice(text: String, on: Boolean, tone: PageTone, onClick: () -> Unit) {
    Text(
        text, modifier = Modifier.clip(Skewed(8.dp)).background(if (on) tone.pick else tone.line).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        color = if (on) tone.onPick else tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
    )
}

@Composable
private fun Amount(label: String, value: String, tone: PageTone, modifier: Modifier, ask: Boolean, align: TextAlign) {
    Column(modifier = modifier.padding(vertical = 4.dp, horizontal = 4.dp)) {
        Text(label, modifier = Modifier.fillMaxWidth(), color = if (ask) PageTone.NIGHT else tone.soft, fontSize = 14.sp, textAlign = align)
        Text(value, modifier = Modifier.fillMaxWidth(), color = if (ask) PageTone.NIGHT else tone.ink, fontSize = 19.sp, fontWeight = FontWeight.Black, textAlign = align, maxLines = 1)
    }
}

@Composable
private fun Verdict(good: Boolean, title: String, text: String, tone: PageTone) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (good) ScanGreen else Warn).padding(start = 8.dp).background(if (good) tone.box else Warn).padding(12.dp)) {
        Text(title, color = if (good) tone.ink else PageTone.NIGHT, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(text, color = if (good) tone.soft else PageTone.NIGHT, fontSize = 14.sp, lineHeight = 19.sp)
    }
}

// ================================================================ javítás

@Composable
private fun Panel(title: String, tone: PageTone, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(modifier = Modifier.fillMaxWidth().imePadding().clip(RoundedCornerShape(12.dp)).background(tone.page).padding(16.dp)) {
            Text(title, modifier = Modifier.padding(bottom = 12.dp), color = tone.ink, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold)
            content()
        }
    }
}

@Composable
private fun PickMatch(l: ScanLeg, pool: List<Match>, tone: PageTone, onClose: () -> Unit, onNone: () -> Unit, onPick: (Match) -> Unit) {
    var text by remember { mutableStateOf("") }
    val list = remember(text, pool) {
        val q = SlipReader.squash(text)
        if (q.length >= 2) pool.filter { m -> listOf(m.homeTeam, m.awayTeam, TeamNames.display(m.homeTeam), TeamNames.display(m.awayTeam)).any { SlipReader.squash(it).contains(q) } }.take(40)
        else (listOfNotNull(l.match) + l.others + pool.filter { l.read.minute != null && SlipScanner.minuteOf(it) == l.read.minute }).distinctBy { it.id }.take(40)
    }
    Panel("Melyik meccs ez?", tone, onClose) {
        OutlinedTextField(value = text, onValueChange = { text = it.take(30) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Csapat neve") })
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            list.forEach { m ->
                Column(modifier = Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 10.dp)) {
                    Text(TeamNames.display(m.homeTeam) + " – " + TeamNames.display(m.awayTeam), color = tone.ink, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
                    Text(where(m, null), color = tone.soft, fontSize = 14.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(tone.line))
            }
            if (list.isEmpty()) Text("Nincs találat. Írd be az egyik csapat nevét.", modifier = Modifier.padding(vertical = 14.dp), color = tone.soft, fontSize = 15.sp)
        }
        Spacer(Modifier.height(10.dp))
        ScanButton("Nincs a listában, így mentem", tone.line, tone.ink, onClick = onNone)
    }
}

private val KINDS = listOf("1X2", "Kétesélyes", "Mindkét csapat gól", "Gólszám", "Szöglet", "Lap", "Pontos eredmény")

/** Tipp megadása kézzel: előbb a fajtája, aztán a kimenetele. */
@Composable
private fun EditTip(l: ScanLeg, at: Int, tone: PageTone, onClose: () -> Unit, onPart: (String) -> Unit) {
    val tip = l.tips.getOrNull(at)
    val start = tip?.part
    var kind by remember {
        mutableStateOf(
            when {
                start == null -> if (tip != null && SlipReader.near(SlipReader.squash(tip.raw), "szoglet")) 4 else if (tip != null && SlipReader.near(SlipReader.squash(tip.raw), "buntetolap", 3)) 5 else 3
                start == "Igen" || start == "Nem" -> 2
                start.startsWith(BetMarkets.CORNER) -> 4
                start.startsWith(BetMarkets.CARD) -> 5
                start.startsWith("Pontos eredmény") -> 6
                start.contains(" vagy ") -> 1
                start == "Hazai" || start == "Vendég" || start == "Döntetlen" -> 0
                else -> 3
            }
        )
    }
    var line by remember(kind) { mutableStateOf(Regex("(\\d{1,2}),5").find(start.orEmpty())?.groupValues?.get(1)?.toInt() ?: listOf(0, 0, 0, 2, 8, 3, 0)[kind]) }
    var h by remember { mutableStateOf(1) }
    var a by remember { mutableStateOf(0) }
    Panel("Mi volt a tipp?", tone, onClose) {
        if (!tip?.raw.isNullOrBlank()) Text("A szelvényen: " + tip!!.raw, modifier = Modifier.padding(bottom = 10.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
        if (tip != null && tip.raw.count { it.isLetter() } >= 4) ScanButton("Így mentem, én zárom le", tone.box, tone.ink, Modifier.padding(bottom = 12.dp)) { onPart(MoreMarkets.hand(tip.raw)) }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KINDS.forEachIndexed { i, n -> Choice(n, kind == i, tone) { kind = i } }
        }
        Spacer(Modifier.height(12.dp))
        val simple = when (kind) {
            0 -> listOf("Hazai", "Döntetlen", "Vendég")
            1 -> listOf(BetMarkets.DC_HOME, BetMarkets.DC_AWAY, BetMarkets.DC_NO_DRAW)
            2 -> listOf("Igen", "Nem")
            else -> emptyList()
        }
        simple.forEach { p ->
            ScanButton(if (p == "Döntetlen") p else BetMarkets.describePart(p, TeamNames.display(l.home), TeamNames.display(l.away)), tone.box, tone.ink, Modifier.padding(bottom = 6.dp)) { onPart(p) }
        }
        if (kind in 3..5) {
            Stepper("Vonal", "$line,5", tone, { if (line > 0) line-- }, { if (line < 29) line++ })
            val lead = if (kind == 4) BetMarkets.CORNER + ": " else if (kind == 5) BetMarkets.CARD + ": " else ""
            ScanButton("Több, mint $line,5", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { onPart(lead + "Több mint $line,5") }
            ScanButton("Kevesebb, mint $line,5", tone.box, tone.ink, Modifier.padding(top = 6.dp)) { onPart(lead + "Kevesebb mint $line,5") }
        }
        if (kind == 6) {
            Stepper(TeamNames.display(l.home), "$h", tone, { if (h > 0) h-- }, { if (h < 12) h++ })
            Stepper(TeamNames.display(l.away), "$a", tone, { if (a > 0) a-- }, { if (a < 12) a++ })
            ScanButton("Pontos eredmény $h:$a", tone.pick, tone.onPick, Modifier.padding(top = 10.dp)) { onPart(BetMarkets.scorePart(h, a)) }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, tone: PageTone, onLess: () -> Unit, onMore: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("–", modifier = Modifier.clickable(onClick = onLess).padding(horizontal = 18.dp, vertical = 10.dp), color = tone.ink, fontSize = 24.sp, fontWeight = FontWeight.Black)
        Text(value, modifier = Modifier.width(56.dp), color = tone.ink, fontSize = 22.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text("+", modifier = Modifier.clickable(onClick = onMore).padding(horizontal = 18.dp, vertical = 10.dp), color = tone.ink, fontSize = 24.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun EditNumber(title: String, start: String, tone: PageTone, valid: (String) -> Boolean, onClose: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(start) }
    Panel(title, tone, onClose) {
        OutlinedTextField(
            value = text, onValueChange = { v -> text = v.filter { it.isDigit() || it == ',' || it == '.' }.take(9) }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        val ok = valid(text)
        ScanButton("Rendben", if (ok) tone.pick else tone.line, if (ok) tone.onPick else tone.soft, Modifier.padding(top = 12.dp)) { if (ok) onDone(text) }
    }
}
