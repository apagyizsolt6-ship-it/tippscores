package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.SlipWarn

/** A „Csapatszínes” szelvénystílus sorszáma a SlipCardStyle.NAMES listában. Csak akkor látszik, ha kiválasztják. */
internal const val TEAM_SKIN = 11

/** A két csapat színe egy kis ferde jelben; ismeretlen meccsnél semleges szürke. */
@Composable
internal fun TeamFlag(match: Match?) {
    val pair = if (match != null) teamColors(match) else null
    Row(Modifier.width(20.dp).height(34.dp).clip(Skewed(6.dp))) {
        Box(Modifier.weight(1f).fillMaxHeight().background(pair?.let { Color(it.first) } ?: Color(0xFF8FA79B)))
        Box(Modifier.weight(1f).fillMaxHeight().background(pair?.let { Color(it.second) } ?: Color(0xFF5C7266)))
    }
}

/** A jegy jobb oldali, ferde szelvényrésze: szorzó, tét és a nyeremény vagy az eredmény. */
@Composable
internal fun TicketStub(odd: String, stake: String, result: String, color: Color, modifier: Modifier) {
    val ink = onTeam(color)
    Column(
        modifier = modifier.drawBehind {
            val s = 22.dp.toPx()
            drawPath(
                Path().apply {
                    moveTo(s, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                },
                color
            )
        }.padding(start = 24.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(odd, color = ink, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(stake, color = ink, fontSize = 13.sp, maxLines = 1)
        Text(result, color = ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A nyitott szelvények összege a Csapatszínes stílusban. */
@Composable
internal fun TeamSlipsHeader(stake: Double, best: Double, today: Double, bankroll: Double?) {
    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PageTone.NIGHT).padding(horizontal = 16.dp, vertical = 13.dp)) {
        Row {
            HeaderSum("Kint van", FibSeries.money(stake), Color.White, TextAlign.Start, Modifier.weight(1f))
            HeaderSum("Visszajöhet", FibSeries.money(best), PageTone.GOLD, TextAlign.End, Modifier.weight(1f))
        }
        val sign = if (today > 0.5) "+" else if (today < -0.5) "−" else ""
        Row(modifier = Modifier.padding(top = 9.dp)) {
            Text("Mai eredmény ", color = PageTone.PALE, fontSize = 14.sp)
            Text(
                sign + FibSeries.money(kotlin.math.abs(today)), modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1,
                color = if (today > 0.5) Color(0xFF6FDDA8) else if (today < -0.5) Color(0xFFFF9AA2) else Color.White
            )
            if (bankroll != null) Text("Keret " + FibSeries.money(bankroll), color = PageTone.PALE, fontSize = 14.sp, maxLines = 1)
        }
    }
}

/** Egy meccs több nyitott szelvényen: ha ott rosszul alakul, mind egyszerre bukhat. */
@Composable
internal fun SharedMatchRow(list: List<SlipWarn.Shared>) {
    val first = list.first()
    val tone = PageTone.now()
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(10.dp)).background(tone.box)) {
        Box(Modifier.width(6.dp).fillMaxHeight().background(PageTone.GOLD))
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text("Egy meccs, ${first.slips} szelvény", color = tone.ink, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                TeamNames.display(first.home) + " – " + TeamNames.display(first.away) + ": összesen " + FibSeries.money(first.stake) + " tét múlik rajta." +
                    if (list.size > 1) " További ${list.size - 1} meccs is több szelvényen szerepel." else "",
                modifier = Modifier.padding(top = 2.dp), color = tone.soft, fontSize = 13.sp, lineHeight = 18.sp
            )
        }
    }
}

@Composable
private fun HeaderSum(label: String, value: String, color: Color, align: TextAlign, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, modifier = Modifier.fillMaxWidth(), color = PageTone.PALE, fontSize = 14.sp, textAlign = align)
        Text(value, modifier = Modifier.fillMaxWidth(), color = color, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = align, maxLines = 1)
    }
}
