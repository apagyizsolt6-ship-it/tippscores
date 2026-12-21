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
import com.example.tippscores.domain.LineCheck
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
internal fun ColumnScope.ScanReview(scan: Scan, result: SlipScanner.Result, place: String?, check: Boolean, tone: PageTone, onClose: () -> Unit, onRetry: () -> Unit, onNext: () -> Unit, onSaved: () -> Unit) {
    val slip = scan.slip
    val picture = scan.shown
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var legs by remember(slip, result) {
        mutableStateOf(slip.legs.mapIndexed { i, l -> result.found[i].let { f -> ScanLeg(l, f.item, f.sure, f.others, l.odd, l.tips) } })
    }
    var stake by remember(slip) { mutableStateOf(slip.stake) }
    val options = remember(slip, legs.size) { if (slip.sizes.isNotEmpty() && slip.bets > 1) listOf(slip.sizes) else SlipReader.sizesFor(legs.size, slip.bets) }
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
    // A szelvény fejléce („SZELVÉNY 4”) vagy az eredő szorzó elárulja, ha egy meccs kimaradt a leolvasásból
    val lost = (slip.missing - (legs.size - slip.legs.size)).coerceAtLeast(0)
    val rest = if (sum != null && allOdds && !system) sum / total else 0.0
    val maybeLost = lost > 0 || (agree == false && fixes.isEmpty() && rest >= 1.1 && legs.size == slip.legs.size)
    fun addLeg() {
        val odd = if (lost <= 1 && rest >= 1.01) Math.round(rest * 100) / 100.0 else null
        val i = legs.size
        legs = legs + ScanLeg(ReadLeg("", "", null, null, odd, emptyList(), 0, 0), null, false, emptyList(), odd, emptyList())
        edit = ScanEdit.Pick(i)
    }
    val questions = legs.sumOf { it.problems } + (if (stake == null) 1 else 0) + (if (system && sizes == null) 1 else 0)
    var asPicture by remember(slip) { mutableStateOf(mapped && (questions > 0 || maybeLost)) }
    // Ugyanaz a meccs többször is lehet a szelvényen, ha más a tipp (fogadáskészítő és mellette külön a lesszám); ugyanaz a tipp kétszer nem
    val twice = tipsTwice(legs)
    val built = remember(legs) { legs.mapIndexed { i, l -> l.build("scan-$i", result.records) } }
    val done = questions == 0 && built.all { it?.won != null }
    val saved = remember(slip) { SlipStore(context).slips() }
    val twin = remember(legs, stake) { twinOf(saved, legs, stake) }
    var separate by remember(slip) { mutableStateOf(false) }
    var answer by remember(slip) { mutableStateOf(check) }
    var report by remember(slip) { mutableStateOf(false) }
    val ready = questions == 0 && !twice && !saving
    val checks by androidx.compose.runtime.produceState(emptyMap<Pair<Int, Int>, LineCheck.Result>(), legs) {
        value = withContext(Dispatchers.Default) { lineChecks(context, legs) }
        // Ha a bajnokság szabálytalanság- és lesadata még hiányzik, egyszer letölti
        if (questions == 0 && LineData.fetch(context, legs)) value = withContext(Dispatchers.Default) { lineChecks(context, legs) }
    }

    fun store() {
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { save(context, scan.original, slip, legs, result.records, stake!!, if (system) sizes.orEmpty() else emptyList(), twin.takeIf { !separate }) }
                ScanSignal.saved++
                onSaved()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.warn("SlipScan", e)
                error = e.message ?: "Ismeretlen hiba."
                answer = false
            }
            saving = false
        }
    }

    if (answer && questions == 0 && !twice) {
        val whole = remember(legs, stake, sizes) { slipOf(slip, legs, result.records, stake!!, if (system) sizes.orEmpty() else emptyList()) }
        ScanVerdict(
            whole, legs.map { l ->
                val m = l.match?.takeIf { l.sure }
                if (m?.homeScore != null && m.awayScore != null) "${m.homeScore}–${m.awayScore}" else (m?.let { SlipScanner.minuteOf(it) } ?: l.read.minute)?.let(::clock) ?: "nincs eredmény"
            }, legs.map { l -> l.match?.let { l.sure && SlipScanner.isOver(it) } == true }, saving, onBack = { answer = false }, onNext = onNext, onSave = { store() }
        )
        return
    }

    ScanHeader(
        if (lost > 0) (if (lost == 1) "Egy meccs kimaradt" else "$lost meccs kimaradt") else if (questions == 0) "Minden megvan" else if (questions == 1) "Egy dologra rákérdezek" else "$questions dologra rákérdezek",
        (if (place != null) "$place. " else "") + (if (lost > 0) "A szelvény ${slip.count} tételt ír, ennyit találtam: ${legs.size}" else if (questions == 0) "${legs.size} meccs, ${legs.sumOf { it.tips.size }} tipp felismerve" else "A sárga részeknél várok választ"), onClose
    )
    Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (result.failed) Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Warn).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("A meccslistát nem sikerült teljesen letölteni.", modifier = Modifier.weight(1f), color = PageTone.NIGHT, fontSize = 15.sp, lineHeight = 20.sp)
            Text("Újra", modifier = Modifier.clickable(onClick = onRetry).padding(10.dp), color = PageTone.NIGHT, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
        if (maybeLost) Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Warn).padding(12.dp)) {
            Text(if (lost > 0) "Ezt a részt nem tudtam elolvasni" else "Lehet, hogy egy meccs kimaradt", color = PageTone.NIGHT, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                (if (lost > 0) "Nézd meg a képen, melyik meccs nincs megjelölve, és vedd fel kézzel." else "A szelvény eredő szorzója nagyobb, mint a megtalált meccseké. Ha hiányzik egy, vedd fel kézzel.") +
                    (if (lost <= 1 && rest >= 1.01) " A szorzója kb. ${two(rest)}, ezt már beírom." else ""),
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp), color = PageTone.NIGHT, fontSize = 15.sp, lineHeight = 20.sp
            )
            Choice("Meccs hozzáadása", true, tone) { addLeg() }
        }
        if (mapped) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Choice("A képen", asPicture, tone) { asPicture = true }
            Choice("Listában", !asPicture, tone) { asPicture = false }
        }
        if (scan.pages > 1) Text("${scan.pages} képből illesztettem össze, minden meccs egyszer szerepel.", color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
        if (asPicture && picture != null) {
            Text("Koppints arra, amit megnéznél vagy javítanál. A zöld biztos, a sárga kérdéses.", color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
            PictureMap(picture, legs.map { it.read }, legs.map { it.problems > 0 }) { zoom = it }
            // Ami nem a képről való, vagy nem tudni, hol áll rajta, az alatta látszik
            legs.forEachIndexed { i, l ->
                if (l.read.bottom <= l.read.top) LegCard(
                    l, built[i], true, tone, onToggle = {}, onYes = { change(i) { it.copy(sure = true, taught = true) } },
                    onPick = { edit = ScanEdit.Pick(i) }, onTip = { edit = ScanEdit.Tip(i, it) }, onOdd = { edit = ScanEdit.Odd(i) }
                )
            }
        } else legs.forEachIndexed { i, l ->
            LegCard(
                l, built[i], open == i || l.problems > 0, tone, onToggle = { open = if (open == i) -1 else i }, onYes = { change(i) { it.copy(sure = true, taught = true) } },
                onPick = { edit = ScanEdit.Pick(i) }, onTip = { edit = ScanEdit.Tip(i, it) }, onOdd = { edit = ScanEdit.Odd(i) }, picture = picture
            )
        }
        if (legs.size > slip.legs.size) Text(
            "A hozzáadott meccs törlése", modifier = Modifier.clickable { edit = null; zoom = null; legs = legs.dropLast(1) }.padding(horizontal = 12.dp, vertical = 9.dp), color = tone.soft, fontSize = 15.sp, fontWeight = FontWeight.Bold
        )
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
        if (checks.isNotEmpty()) LineCheckCard(legs, checks, tone)
        if (twice) Verdict(false, "Ugyanaz a tipp kétszer szerepel", "Egy meccsre több különböző tipp is lehet, de ez a kettő egyforma. Nézd meg, melyiknél rossz a meccs vagy a tipp, és javítsd ki.", tone)
        if (twin != null && questions == 0) TwinCard(twin, legs.sumOf { it.tips.size }, stake!!, if (system) null else total, separate, tone) { separate = !separate }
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
        ScanButton(
            when {
                saving -> "Mentem"
                questions > 0 -> "Még $questions kérdés van"
                twice -> "Előbb javítsd a dupla tippet"
                lost > 0 || agree == false -> "Mentés így is"
                twin != null && !separate -> "Frissítem a meglévőt"
                else -> "Szelvény mentése"
            }, if (ready) tone.pick else tone.line, if (ready) tone.onPick else tone.soft
        ) {
            if (ready) store()
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Rosszul olvasta?", modifier = Modifier.clickable { report = true }.padding(vertical = 12.dp), color = tone.soft, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (ready) Text("Nyertem-e?", modifier = Modifier.clickable { answer = true }.padding(vertical = 12.dp), color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
        }
    }

    if (report) ReportPanel(
        scan.lines, slip,
        legs.map { l -> l.read.home + " – " + l.read.away + " => " + l.home + " – " + l.away + ", szorzó: " + (l.odd ?: "nincs") + ", tippek: " + l.tips.joinToString("; ") { it.part ?: "nem értette" } }, tone
    ) { report = false }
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
        is ScanEdit.Tip -> TipPicker(TeamNames.display(legs[e.leg].home), TeamNames.display(legs[e.leg].away), legs[e.leg].tips.getOrNull(e.tip), picture, legs[e.leg].read, tone, onClose = { edit = null }) { p ->
            change(e.leg) { l -> l.copy(tips = if (e.tip < l.tips.size) l.tips.flatMapIndexed { k, t -> if (k == e.tip) p.map { t.copy(part = it) } else listOf(t) } else l.tips + p.map { ReadTip("", it) }) }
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

/** Már mentett szelvény: mi változott az új beolvasásban. */
@Composable
private fun TwinCard(old: Slip, tips: Int, stake: Int, odd: Double?, separate: Boolean, tone: PageTone, onSwitch: () -> Unit) {
    val rows = listOfNotNull(
        Triple("Tippek", "${old.legs.sumOf { if (it.market == BetMarkets.BUILDER) BetMarkets.parts(it.outcome).size else 1 }}", "$tips"),
        Triple("Tét", ft(old.stake.toDouble()), ft(stake.toDouble())),
        odd?.takeIf { !old.isSystem }?.let { Triple("Szorzó", two(old.legs.fold(1.0) { x, l -> x * (l.originalOdd ?: l.odd) }), two(it)) }
    )
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone.box).padding(12.dp)) {
        Text(if (separate) "Külön szelvényként mentem" else "Ez a szelvény már megvan", color = tone.ink, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            java.text.SimpleDateFormat("MMM d., HH:mm", Locale("hu")).format(java.util.Date(old.createdAt)) + (old.name?.let { ", $it" } ?: "") + ". " + (if (separate) "A statisztikában ez is számítani fog." else "Frissítem, így nem számít kétszer."),
            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp), color = tone.soft, fontSize = 15.sp, lineHeight = 20.sp
        )
        rows.forEach { (n, a, b) ->
            Row(modifier = Modifier.fillMaxWidth().background(if (a != b) Warn else tone.box).padding(horizontal = 6.dp, vertical = 7.dp)) {
                val ink = if (a != b) PageTone.NIGHT else tone.ink
                Text(n, modifier = Modifier.weight(1f), color = ink, fontSize = 15.sp)
                Text(if (a == b) "változatlan" else a, modifier = Modifier.weight(1f), color = ink, fontSize = 15.sp, textAlign = TextAlign.End)
                Text(b, modifier = Modifier.weight(1f), color = ink, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
            }
        }
        ScanButton(if (separate) "Mégis a meglévőt frissítem" else "Ez egy másik szelvény", tone.line, tone.ink, Modifier.padding(top = 10.dp), onSwitch)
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

private fun slipOf(read: ReadSlip, legs: List<ScanLeg>, records: Map<String, MatchStatRecord>, stake: Int, sizes: List<Int>): Slip {
    val now = System.currentTimeMillis()
    return Slip(
        id = "slip-$now", createdAt = placedAt(read, now), stake = stake, system = if (sizes.isEmpty()) null else "Kombináció", systemSizes = sizes, bookmaker = if (read.pro) "TippmixPro" else "Tippmix",
        legs = legs.mapIndexed { i, l -> l.build("scan-$now-$i", records)!! }
    )
}

private fun tipsTwice(legs: List<ScanLeg>) = SlipRepair.repeated(legs.filter { it.sure && it.match != null }.map { l -> l.match!!.id to l.tips.mapNotNull { it.part } })

private fun nameKey(home: String, away: String) = SlipReader.squash(home) + "-" + SlipReader.squash(away)

/** Egy korábban mentett szelvény ugyanezekkel a meccsekkel, ha a tétje vagy a tippjei nagy része is egyezik. */
private fun twinOf(slips: List<Slip>, legs: List<ScanLeg>, stake: Int?): Slip? {
    fun mine(l: ScanLeg) = if (l.sure && l.match != null) l.match.id else nameKey(l.home, l.away)
    fun theirs(l: SlipLeg) = if (l.matchId.startsWith("scan-")) nameKey(l.homeTeam, l.awayTeam) else l.matchId
    // Párokban hasonlít, mert egy meccs más tippel többször is szerepelhet
    val tips = legs.map { mine(it) to SlipReader.marketOf(it.tips.mapNotNull { t -> t.part }).second }
    val matches = tips.map { it.first }.sorted()
    val clear = legs.all { it.sure && it.problems == 0 && it.tips.isNotEmpty() && it.tips.all { t -> t.part != null } }
    return slips.filter { s -> s.legs.size == legs.size && s.legs.map(::theirs).sorted() == matches }
        .map { s -> s to s.legs.count { (theirs(it) to it.outcome) in tips } }
        // Ha minden tipp tisztán olvasható és egyik sem egyezik, az egy másik fogadás ugyanazokra a meccsekre, nem ugyanaz a szelvény
        .filter { (s, same) -> same * 2 >= legs.size || (s.stake == stake && (same > 0 || !clear)) }.maxByOrNull { it.second }?.first
}

/** [twin]: ezt a korábban mentett szelvényt frissíti, új szelvény helyett. */
private fun save(context: android.content.Context, picture: Bitmap?, read: ReadSlip, legs: List<ScanLeg>, records: Map<String, MatchStatRecord>, stake: Int, sizes: List<Int>, twin: Slip?, wake: Boolean = true) {
    val store = SlipStore(context)
    val slip = slipOf(read, legs, records, stake, sizes).let { if (twin == null) it else it.copy(id = twin.id) }
    if (twin == null) store.add(slip) else store.refresh(twin.id, slip)
    // Amit a felhasználó javított, arra a következő szelvénynél már nem kérdez rá
    legs.forEach { l ->
        if (l.taught && l.match != null) ScanLearn.team(context, l.read, l.match)
        if (l.tips.size == l.read.tips.size) l.read.tips.forEachIndexed { k, t -> l.tips[k].part?.let { ScanLearn.tip(context, l.read, t, it) } }
    }
    // A kép csak ráadás: ha nem fér el, a szelvény attól még mentve van
    try {
        picture?.let { SlipImages.save(context, slip.id, it) }
        SlipImages.clean(context, store.slips())
    } catch (e: Exception) {
        AppLog.warn("SlipImages", e)
    }
    if (wake) wakeTracker(context)
}

private fun wakeTracker(context: android.content.Context) {
    try {
        com.example.tippscores.notifications.OddsAlertChecker.ensureScheduled(context)
        if (ApiPreferences(context).slipTrackerOn) com.example.tippscores.notifications.LiveScoreService.start(context)
    } catch (e: Exception) {
        AppLog.warn("SlipScan", e)
    }
}

// ================================================================ sok szelvény egyszerre

/** Egy szelvény a tömeges beolvasásból. [questions]: ennyi dologra kellene rákérdezni; 0, ha magától menthető. */
internal class BulkItem(val scan: Scan, val result: SlipScanner.Result, val questions: Int, val known: Boolean) {
    val legs = scanLegs(scan, result)
    val sure get() = questions == 0 && !known
}

private fun scanLegs(scan: Scan, result: SlipScanner.Result) = scan.slip.legs.mapIndexed { i, l -> result.found[i].let { f -> ScanLeg(l, f.item, f.sure, f.others, l.odd, l.tips) } }

/** Magától csak az menthető, ahol minden megvan és a számok is egyeznek; a több képből illesztettet is látni kell. */
internal fun bulkItem(scan: Scan, result: SlipScanner.Result, saved: List<Slip>): BulkItem {
    val s = scan.slip
    val legs = scanLegs(scan, result)
    val odds = legs.mapNotNull { it.odd }
    val questions = legs.sumOf { it.problems } + (if (s.stake == null) 1 else 0) + (if (s.bets > 1) 1 else 0) + s.missing + (if (scan.pages > 1) 1 else 0) +
        (if (tipsTwice(legs)) 1 else 0) + (if (s.odd != null && odds.size == legs.size && s.bets <= 1 && !SlipReader.oddsAgree(odds, s.odd)) 1 else 0)
    return BulkItem(scan, result, questions, twinOf(saved, legs, s.stake) != null)
}

/** A biztos szelvények mentése egymás után. A mentettek száma; ugyanazt a szelvényt két képről csak egyszer veszi fel. */
internal suspend fun saveBulk(context: android.content.Context, items: List<BulkItem>, onStep: (Int) -> Unit): Int = withContext(Dispatchers.IO) {
    var n = 0
    items.filter { it.sure }.forEachIndexed { i, b ->
        withContext(Dispatchers.Main) { onStep(i + 1) }
        val stake = b.scan.slip.stake ?: return@forEachIndexed
        if (twinOf(SlipStore(context).slips(), b.legs, stake) != null) return@forEachIndexed
        val picture = try { b.scan.source.firstOrNull()?.let { SlipScanner.load(context, it) } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { null }
        save(context, picture, b.scan.slip, b.legs, b.result.records, stake, emptyList(), null, wake = false)
        n++
        // Az azonosító ezredmásodperces
        kotlinx.coroutines.delay(3)
    }
    wakeTracker(context)
    n
}

// ================================================================ mennyire reális

private fun lineChecks(context: android.content.Context, legs: List<ScanLeg>): Map<Pair<Int, Int>, LineCheck.Result> {
    com.example.tippscores.data.local.TeamStatsStore.ensureLoaded(context)
    val out = LinkedHashMap<Pair<Int, Int>, LineCheck.Result>()
    legs.forEachIndexed { i, l ->
        if (l.match == null || !l.sure || SlipScanner.isOver(l.match)) return@forEachIndexed
        l.tips.forEachIndexed { k, t ->
            val m = l.match
            t.part?.let { LineCheck.of(it, com.example.tippscores.domain.TeamStatPriors.get(m.leagueId), m.homeTeam, m.awayTeam, m.homeTeamId, m.awayTeamId, l.odd.takeIf { l.tips.size == 1 }) }?.let { out[i to k] = it }
        }
    }
    return out
}

/** A les- és szabálytalanságadat letöltése azokhoz a bajnokságokhoz, amelyekre a szelvényen ilyen tipp van; naponta egyszer. */
private object LineData {
    private val asked = HashMap<String, Long>()

    suspend fun fetch(context: android.content.Context, legs: List<ScanLeg>): Boolean {
        val now = System.currentTimeMillis()
        val ids = legs.filter { l -> l.sure && l.match != null && !SlipScanner.isOver(l.match) && l.tips.any { t -> t.part?.let { MoreMarkets.line(it)?.kind } in WANTED } }
            .mapNotNull { it.match?.leagueId }.distinct().filter { now - (asked[it] ?: 0L) > 24 * 3_600_000L }.take(2)
        if (ids.isEmpty()) return false
        ids.forEach { asked[it] = now }
        return try {
            com.example.tippscores.data.repository.TeamStatsService.refreshIfDue(context, ids, maxCalls = 20, withCounts = true) > 0
        } catch (e: kotlinx.coroutines.CancellationException) {
            ids.forEach { asked.remove(it) }
            throw e
        } catch (e: Exception) {
            AppLog.warn("LineData", e)
            false
        }
    }

    private val WANTED = setOf(MoreMarkets.Kind.FOUL, MoreMarkets.Kind.OFFSIDE, MoreMarkets.Kind.ON_TARGET)
}

@Composable
private fun LineCheckCard(legs: List<ScanLeg>, checks: Map<Pair<Int, Int>, LineCheck.Result>, tone: PageTone) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(tone.box).padding(12.dp)) {
        Text("Mennyire reális?", color = tone.ink, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        checks.forEach { (at, r) ->
            val l = legs.getOrNull(at.first) ?: return@forEach
            val part = l.tips.getOrNull(at.second)?.part ?: return@forEach
            Text(
                TeamNames.display(l.home) + " – " + TeamNames.display(l.away) + "\n" + BetMarkets.describePart(part, TeamNames.display(l.home), TeamNames.display(l.away)),
                modifier = Modifier.padding(top = 10.dp), color = tone.ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold
            )
            Text(r.text, modifier = Modifier.padding(top = 2.dp), color = if (r.risky) (if (tone.dark) Color(0xFFFFC56B) else Color(0xFF9A5B00)) else tone.soft, fontSize = 15.sp, lineHeight = 20.sp)
        }
        Text("Becslés, nem biztos adat.", modifier = Modifier.padding(top = 10.dp), color = tone.soft, fontSize = 14.sp)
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
                Text(if (l.home.isBlank()) "Válassz meccset" else TeamNames.display(l.home) + " – " + TeamNames.display(l.away), color = ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                if (l.read.home.isBlank()) "A csapatok nevét nem tudtam elolvasni, keresd meg a meccset." else "A szelvényen ez áll: ${l.read.home} – ${l.read.away}" + (l.read.minute?.let { ", " + clock(it) } ?: "") + ". " + (if (m == null) "Nem találtam ilyen meccset." else "Erre gondolsz?"),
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
internal fun LegPicture(picture: Bitmap, l: ReadLeg) {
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
internal fun Choice(text: String, on: Boolean, tone: PageTone, onClick: () -> Unit) {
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
internal fun Panel(title: String, tone: PageTone, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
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
        if (l.read.home.isNotBlank()) ScanButton("Nincs a listában, így mentem", tone.line, tone.ink, onClick = onNone)
    }
}

@Composable
internal fun Stepper(label: String, value: String, tone: PageTone, onLess: () -> Unit, onMore: () -> Unit) {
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
