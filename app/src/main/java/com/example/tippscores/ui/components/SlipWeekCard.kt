package com.example.tippscores.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.ui.theme.AppColorScheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val WeekGood = Color(0xFF16A34A)
private val WeekBad = Color(0xFFDC2626)

private val DAY_LABELS = listOf("H", "K", "Sze", "Cs", "P", "Szo", "V")

private fun weekMoney(v: Double): String {
    val sign = if (v < 0) "-" else if (v > 0) "+" else ""
    return sign + String.format(Locale.US, "%,d", abs(v).roundToInt()).replace(',', ' ') + " Ft"
}

/** A hét hétfője 00:00 (ms), a mai hétől [weeksBack] héttel visszább. */
private fun weekStart(weeksBack: Int): Calendar {
    val c = Calendar.getInstance()
    c.firstDayOfWeek = Calendar.MONDAY
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    val diff = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // hétfő = 0
    c.add(Calendar.DAY_OF_YEAR, -diff - 7 * weeksBack)
    return c
}

/** Összecsukható heti szelvénynézet: napi tétek / eredmény és a hét összesítése. */
@Composable
fun SlipWeekSection(slips: List<Slip>, colors: AppColorScheme) {
    var open by rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var weeksBack by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier.fillMaxWidth().bounceClickable(onClick = { open = !open }),
            shape = RoundedCornerShape(14.dp),
            color = colors.cardBackground,
            border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "📅 Heti nézet",
                    modifier = Modifier.weight(1f),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text("Napi tétek és eredmény", color = colors.tertiaryText, fontSize = 10.sp)
                Text(if (open) "  ▴" else "  ▾", color = colors.secondaryText, fontSize = 14.sp)
            }
        }

        if (open) {
            Spacer(Modifier.height(10.dp))
            WeekBody(slips, weeksBack, { weeksBack = it }, colors)
        }
    }
}

@Composable
private fun WeekBody(slips: List<Slip>, weeksBack: Int, onWeek: (Int) -> Unit, colors: AppColorScheme) {
    val start = remember(weeksBack) { weekStart(weeksBack) }
    val startMs = start.timeInMillis
    val endMs = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 7) }.timeInMillis

    val inWeek = remember(slips, startMs) { slips.filter { it.createdAt in startMs until endMs } }

    // Napi összesítés: leadott tét + lezárt eredmény
    val dayStake = DoubleArray(7)
    val dayProfit = DoubleArray(7)
    val dayCount = IntArray(7)
    inWeek.forEach { s ->
        val c = Calendar.getInstance().apply { timeInMillis = s.createdAt }
        val idx = ((c.get(Calendar.DAY_OF_WEEK) + 5) % 7)
        dayStake[idx] += s.stake.toDouble()
        dayCount[idx] += 1
        s.profit?.let { dayProfit[idx] += it }
    }
    val settled = inWeek.filter { it.status != SlipStatus.OPEN }
    val won = settled.count { it.status == SlipStatus.WON }
    val staked = inWeek.sumOf { it.stake.toDouble() }
    val profit = settled.sumOf { it.profit ?: 0.0 }
    val openCount = inWeek.size - settled.size

    val fmt = SimpleDateFormat("MMM d.", Locale("hu"))
    val label = fmt.format(Date(startMs)) + " – " + fmt.format(Date(endMs - 1))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "◀",
                    modifier = Modifier.clickable { onWeek(weeksBack + 1) }.padding(8.dp),
                    color = colors.secondaryText
                )
                Text(
                    if (weeksBack == 0) "Ez a hét  ($label)" else label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    "▶",
                    modifier = Modifier
                        .clickable(enabled = weeksBack > 0) { onWeek(weeksBack - 1) }
                        .padding(8.dp),
                    color = if (weeksBack > 0) colors.secondaryText else colors.divider
                )
            }

            if (inWeek.isEmpty()) {
                Text(
                    "Ezen a héten nem adtál le szelvényt.",
                    modifier = Modifier.padding(vertical = 14.dp).fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    color = colors.tertiaryText,
                    fontSize = 12.sp
                )
                return@Column
            }

            Spacer(Modifier.height(8.dp))

            val maxAbs = (dayProfit.maxOf { abs(it) }).takeIf { it > 0.0 }
                ?: dayStake.max().takeIf { it > 0.0 } ?: 1.0

            Row(
                modifier = Modifier.fillMaxWidth().height(92.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in 0 until 7) {
                    val p = dayProfit[i]
                    val settledDay = p != 0.0
                    // Lezárt nap: nyereség/veszteség oszlop; ha még nincs lezárva: halvány tétoszlop
                    val value = if (settledDay) p else dayStake[i]
                    val color = when {
                        !settledDay -> colors.tertiaryText.copy(alpha = 0.45f)
                        p > 0 -> WeekGood
                        else -> WeekBad
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .drawBehind {
                                val h = (abs(value) / maxAbs).toFloat().coerceIn(0f, 1f) * size.height
                                if (h > 0f) {
                                    drawRect(
                                        color,
                                        topLeft = Offset(size.width * 0.18f, size.height - h),
                                        size = Size(size.width * 0.64f, h)
                                    )
                                }
                            }
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until 7) {
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(DAY_LABELS[i], color = colors.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (dayCount[i] > 0) "${dayCount[i]} db" else "–",
                            color = colors.tertiaryText,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            WeekLine("Leadott szelvény", "${inWeek.size} db" + if (openCount > 0) "  (nyitott: $openCount)" else "", colors)
            WeekLine("Összes tét", weekMoney(staked).removePrefix("+"), colors)
            if (settled.isNotEmpty()) {
                WeekLine("Nyertes / lezárt", "$won / ${settled.size}", colors)
                WeekLine(
                    "Eredmény",
                    weekMoney(profit),
                    colors,
                    valueColor = when {
                        profit > 0 -> WeekGood
                        profit < 0 -> WeekBad
                        else -> colors.primaryText
                    },
                    bold = true
                )
            }
            Text(
                "Az oszlopok a lezárt szelvények napi eredményét mutatják (zöld: nyereség, piros: veszteség); " +
                    "a halvány oszlop a még nem lezárt napi tét. A nap a szelvény leadásának napja.",
                modifier = Modifier.padding(top = 8.dp),
                color = colors.tertiaryText,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun WeekLine(label: String, value: String, colors: AppColorScheme, valueColor: Color? = null, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 12.sp)
        Text(
            value,
            color = valueColor ?: colors.primaryText,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold
        )
    }
}
