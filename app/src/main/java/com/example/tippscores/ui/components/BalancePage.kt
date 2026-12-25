package com.example.tippscores.ui.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.SlipStore
import com.example.tippscores.domain.Balance
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.ProfitCalendar
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MONTHS = listOf(
    "Január", "Február", "Március", "Április", "Május", "Június", "Július", "Augusztus", "Szeptember", "Október", "November", "December"
)
private val Up = Color(0xFF1E9A63)
private val Down = Color(0xFFC9404B)

private fun plus(v: Double) = (if (v > 0.5) "+" else if (v < -0.5) "−" else "") + FibSeries.money(abs(v))

/** Egyenleg: a hónap pénze napról napra, alatta hogy melyik piac, liga, szorzósáv vagy nap megy jól. */
@Composable
internal fun BalancePage(version: Int) {
    val context = LocalContext.current
    val tone = PageTone.now()
    var slips by remember { mutableStateOf<List<Slip>?>(null) }
    LaunchedEffect(version) { slips = withContext(Dispatchers.Default) { SlipStore(context).slips() } }
    val today = remember(version) { Calendar.getInstance() }
    val nowIndex = today.get(Calendar.YEAR) * 12 + today.get(Calendar.MONTH)
    var index by remember { mutableStateOf(nowIndex) }
    var by by remember { mutableStateOf(Balance.By.MARKET) }
    val all = slips

    Column(modifier = Modifier.fillMaxSize().background(tone.page).verticalScroll(rememberScrollState())) {
        if (all == null) {
            Text("Az egyenleg számolása…", modifier = Modifier.padding(18.dp), color = tone.soft, fontSize = 15.sp)
        } else {
            val year = index / 12
            val month = index % 12
            val first = remember(all) { ProfitCalendar.earliest(all)?.let { it.first * 12 + it.second } ?: nowIndex }
            val mine = remember(all, index) { Balance.inMonth(all, year, month) }
            val closed = mine.filter { it.profit != null }
            val last = if (index == nowIndex) today.get(Calendar.DAY_OF_MONTH) else ProfitCalendar.daysIn(year, month)
            val days = remember(all, index, last) { Balance.days(all, year, month, last) }
            val total = days.lastOrNull()?.total ?: 0.0

            // Színes kinézetben lekerekített, átmenetes kártya
            val roundHero = colorHeads
            Column(
                modifier = Modifier.fillMaxWidth()
                    .then(if (roundHero) Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp).clip(RoundedCornerShape(24.dp)) else Modifier)
                    .headBackground().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(MONTHS[month] + if (year == today.get(Calendar.YEAR)) "" else " $year", modifier = Modifier.weight(1f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Step("‹", "Előző hónap", index > first) { index-- }
                    Step("›", "Következő hónap", index < nowIndex) { index++ }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    // Felpörgő szám: hónapváltáskor és megnyitáskor nulláról fut fel
                    val spin = androidx.compose.runtime.remember(index) { androidx.compose.animation.core.Animatable(if (ListFx.on(com.example.tippscores.data.local.UiLayout.FX_SLIPS)) 0f else 1f) }
                    androidx.compose.runtime.LaunchedEffect(index) { if (spin.value < 1f) spin.animateTo(1f, androidx.compose.animation.core.tween(900)) }
                    Text(
                        plus(total * spin.value), modifier = Modifier.weight(1f), color = if (total < -0.5) Color(0xFFFFD0D6) else if (roundHero) Color(0xFFB9FFD9) else PageTone.GOLD, fontSize = 38.sp, lineHeight = 44.sp,
                        fontWeight = FontWeight.Black, maxLines = 1
                    )
                    Text(
                        "${closed.size} lezárt szelvény\n${closed.count { it.status == SlipStatus.WON }} nyert", modifier = Modifier.padding(bottom = 5.dp), color = headSoft,
                        fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.End
                    )
                }
                if (closed.isEmpty()) {
                    Text("Ebben a hónapban még nincs lezárt szelvény.", modifier = Modifier.padding(vertical = 14.dp), color = headSoft, fontSize = 15.sp)
                } else {
                    DayChart(days, index == nowIndex)
                    Row(modifier = Modifier.padding(top = 3.dp)) {
                        Text("1.", modifier = Modifier.weight(1f), color = headSoft, fontSize = 12.sp)
                        Text(if (index == nowIndex) "ma" else "$last.", color = headSoft, fontSize = 12.sp)
                    }
                    remember(all, index) { Balance.lucky(closed) }?.let { l ->
                        Text(
                            (if (l.wins == 1) "Egyetlen" else "${l.wins}") + " nagy nyerő hozta a pluszt, " + (if (l.wins == 1) "nélküle " else "nélkülük ") + plus(l.without) + " lenne.",
                            modifier = Modifier.padding(top = 8.dp), color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Kevés tippnél a hónap félrevezető lenne, ezért ilyenkor minden eddigi tipp számít
            val enough = Balance.legCount(mine) >= 15
            val base = if (enough) mine else all
            val tips = Balance.legCount(base)
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
                SlantTabs(Balance.By.values().map { it.label }, by.ordinal, tone) { by = Balance.By.values()[it] }
                PageTitle("Miben vagy jó?", if (enough) "$tips tipp ebben a hónapban" else "az összes eddigi $tips tipp", tone)
                val slices = remember(base, by) { Balance.slices(base, by) }
                if (slices.isEmpty()) {
                    Text("Az első lezárt tipped után itt látod, melyik piac hozza a pénzt.", color = tone.soft, fontSize = 15.sp, lineHeight = 21.sp)
                } else {
                    val top = slices.maxOf { abs(it.per100) }.coerceAtLeast(20.0)
                    var picked by remember(by) { mutableStateOf<String?>(null) }
                    if (by == Balance.By.MARKET) Text("Koppints egy piacra, és látod, melyik vonal hozza a pénzt.", modifier = Modifier.padding(bottom = 4.dp), color = tone.soft, fontSize = 14.sp, lineHeight = 19.sp)
                    slices.forEach { s ->
                        SliceRow(s, top, tone, if (by == Balance.By.MARKET) Modifier.clickable { picked = if (picked == s.label) null else s.label } else Modifier)
                        if (by == Balance.By.MARKET && picked == s.label) LineRows(remember(base, s.label) { Balance.lines(base, s.label) }, tone)
                    }
                    val say = remember(base) { Balance.verdict(Balance.slices(base, Balance.By.MARKET)) }
                    if (base.any { s -> s.legs.any { it.market == com.example.tippscores.domain.BetMarkets.BUILDER } }) Text(
                        "A „Több tipp egyben” sorban lehet becsült szorzó is, ezért a valódinál szebb képet mutathat.",
                        modifier = Modifier.padding(top = 10.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
                    )
                    if (say != null) Text(say, modifier = Modifier.padding(top = 14.dp), color = tone.ink, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "100 Ft tétre jutó haszon, minden tippet külön fogadásnak számolva. A halvány sorokban ${Balance.MIN}-nél kevesebb tipp van, azokból még ne vonj le következtetést.",
                        modifier = Modifier.padding(top = 12.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun Step(sign: String, what: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        sign, modifier = Modifier.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp).semantics { contentDescription = what },
        color = if (enabled) Color.White else Color.White.copy(alpha = 0.3f), fontSize = 26.sp, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun DayChart(days: List<Balance.Day>, current: Boolean) {
    val hi = days.maxOf { it.total }.coerceAtLeast(0.0)
    val lo = days.minOf { it.total }.coerceAtMost(0.0)
    val span = (hi - lo).coerceAtLeast(1.0)
    Canvas(Modifier.fillMaxWidth().height(104.dp).padding(top = 6.dp).semantics { contentDescription = "Az egyenleg napról napra" }) {
        val zero = (hi / span).toFloat() * size.height
        val step = size.width / days.size
        days.forEachIndexed { i, d ->
            val t = (abs(d.total) / span).toFloat() * size.height
            if (t > 0.5f) drawRect(
                if (current && i == days.lastIndex) PageTone.GOLD else if (d.total > 0) Color(0xFF5FC79A) else Color(0xFFE0626B),
                Offset(i * step, if (d.total > 0) zero - t else zero), Size((step - 2.dp.toPx()).coerceAtLeast(1f), t)
            )
        }
        drawLine(Color(0xFF8FA79B), Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
    }
}

/** Egy piac vonalai: hány tippből mennyi jött be, és 100 Ft-ra mennyit hozott. */
@Composable
private fun LineRows(lines: List<Balance.Slice>, tone: PageTone) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(Skewed(4.dp)).background(tone.box).padding(horizontal = 16.dp, vertical = 8.dp)) {
        lines.take(8).forEach { l ->
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(l.label, modifier = Modifier.weight(1f), color = tone.ink, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
                Text("${l.count} tippből ${l.won}", modifier = Modifier.padding(horizontal = 10.dp), color = tone.soft, fontSize = 14.sp)
                Text(
                    (if (l.per100 >= 0.5) "+" else if (l.per100 <= -0.5) "−" else "") + abs(l.per100.roundToInt()) + " Ft", color = if (l.count < Balance.MIN) tone.soft else if (l.per100 >= 0) Up else Down,
                    fontSize = 15.sp, fontWeight = FontWeight.Black
                )
            }
        }
        if (lines.size > 8) Text("és még ${lines.size - 8} féle", color = tone.soft, fontSize = 14.sp)
    }
}

@Composable
private fun SliceRow(s: Balance.Slice, top: Double, tone: PageTone, modifier: Modifier = Modifier) {
    val sure = s.count >= Balance.MIN
    val ink = if (sure) tone.ink else tone.soft
    val len = (abs(s.per100) / top).toFloat().coerceIn(0.02f, 1f)
    val color = (if (s.per100 >= 0) Up else Down).copy(alpha = if (sure) 1f else 0.4f)
    Row(modifier = modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.width(124.dp)) {
            Text(s.label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${s.count} tippből ${s.won}", color = tone.soft, fontSize = 13.sp, maxLines = 1)
        }
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.CenterEnd) {
                if (s.per100 < 0) Box(Modifier.fillMaxWidth(len).fillMaxHeight().clip(Skewed(3.dp)).background(color))
            }
            Box(Modifier.width(2.dp).height(32.dp).background(tone.soft))
            Box(Modifier.weight(1f).height(20.dp), contentAlignment = Alignment.CenterStart) {
                if (s.per100 > 0) Box(Modifier.fillMaxWidth(len).fillMaxHeight().clip(Skewed(3.dp)).background(color))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            (if (s.per100 >= 0.5) "+" else if (s.per100 <= -0.5) "−" else "") + abs(s.per100.roundToInt()), modifier = Modifier.width(48.dp), color = ink, fontSize = 17.sp,
            fontWeight = FontWeight.Black, textAlign = TextAlign.End, maxLines = 1
        )
    }
}

/** Az alsó sáv Egyenleg füle: az új oldal mellett a régi Áttekintő és Statisztika is itt van. */
@Composable
internal fun BalanceHost(start: Int, version: Int, dashboard: @Composable () -> Unit, report: @Composable () -> Unit) {
    val tone = PageTone.now()
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(start) }
    Column(modifier = Modifier.fillMaxSize()) {
        SlantTabs(listOf("Egyenleg", "Áttekintő", "Statisztika"), page, tone, Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { page = it }
        Box(modifier = Modifier.weight(1f)) {
            when (page) {
                0 -> BalancePage(version)
                1 -> dashboard()
                else -> report()
            }
        }
    }
}
