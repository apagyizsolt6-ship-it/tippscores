package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.domain.CalendarDay
import com.example.tippscores.domain.ProfitCalendar
import com.example.tippscores.ui.theme.AppColorScheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val CalGood = Color(0xFF16A34A)
private val CalBad = Color(0xFFDC2626)

private val WEEKDAYS = listOf("H", "K", "Sz", "Cs", "P", "Sz", "V")

/** Rövid összeg a kis cellákhoz: +850, −1,2e. */
private fun compactFt(v: Double): String {
    val sign = if (v >= 0) "+" else "−"
    val a = abs(v)
    return if (a >= 1000) {
        val k = a / 1000.0
        val txt = if (k >= 10) k.roundToInt().toString() else String.format(Locale.US, "%.1f", k).replace('.', ',')
        "$sign${txt}e"
    } else {
        "$sign${a.roundToInt()}"
    }
}

/**
 * Profit naptár: a hónap napjai színezve a lezárt szelvények eredménye szerint (a leadás napján),
 * koppintásra a nap összesítése.
 */
@Composable
fun ProfitCalendarCard(slips: List<Slip>, colors: AppColorScheme) {
    var offset by rememberSaveable { mutableStateOf(0) }
    var selectedDay by rememberSaveable { mutableStateOf(0) }

    val cal = Calendar.getInstance().apply { add(Calendar.MONTH, offset) }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH)

    val earliest = remember(slips) { ProfitCalendar.earliest(slips) }
    val nowCal = Calendar.getInstance()
    val minOffset = earliest?.let { (y, m) ->
        (y - nowCal.get(Calendar.YEAR)) * 12 + (m - nowCal.get(Calendar.MONTH))
    } ?: 0

    val days = remember(slips, year, month) { ProfitCalendar.month(slips, year, month) }
    val total = days.values.sumOf { it.profit }
    val count = days.values.sumOf { it.slips }
    val maxAbs = max(days.values.maxOfOrNull { abs(it.profit) } ?: 0.0, 1.0)
    val daysInMonth = ProfitCalendar.daysIn(year, month)
    val blanks = ProfitCalendar.leadingBlanks(year, month)
    val monthLabel = SimpleDateFormat("yyyy. MMMM", Locale("hu", "HU")).format(cal.time)
        .replaceFirstChar { it.uppercase() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "PROFIT NAPTÁR",
                color = colors.tertiaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹",
                    modifier = Modifier
                        .clickable(enabled = offset > minOffset) {
                            offset--
                            selectedDay = 0
                        }
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    color = if (offset > minOffset) colors.primaryText else colors.tertiaryText.copy(alpha = 0.4f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(monthLabel, color = colors.primaryText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(
                        if (count > 0) "$count szelvény • " + signedFt(total) else "Nincs lezárt szelvény",
                        color = if (count == 0) colors.tertiaryText else if (total >= 0) CalGood else CalBad,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "›",
                    modifier = Modifier
                        .clickable(enabled = offset < 0) {
                            offset++
                            selectedDay = 0
                        }
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    color = if (offset < 0) colors.primaryText else colors.tertiaryText.copy(alpha = 0.4f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAYS.forEach {
                    Text(
                        it,
                        modifier = Modifier.weight(1f),
                        color = colors.tertiaryText,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }

            val cells = blanks + daysInMonth
            val rows = (cells + 6) / 7
            for (r in 0 until rows) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (c in 0 until 7) {
                        val day = r * 7 + c - blanks + 1
                        val info = if (day in 1..daysInMonth) days[day] else null
                        CalendarCell(
                            day = if (day in 1..daysInMonth) day else 0,
                            info = info,
                            maxAbs = maxAbs,
                            selected = day == selectedDay && day > 0,
                            colors = colors,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (info != null) selectedDay = if (selectedDay == day) 0 else day
                        }
                    }
                }
            }

            val chosen = days[selectedDay]
            if (chosen != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "$monthLabel ${chosen.day}.: ${chosen.slips} szelvény, " + signedFt(chosen.profit),
                    color = if (chosen.profit >= 0) CalGood else CalBad,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
            Text(
                "A szelvények a leadásuk napján számítanak, csak a lezárt szelvények látszanak.",
                modifier = Modifier.padding(top = 6.dp),
                color = colors.tertiaryText,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun CalendarCell(
    day: Int,
    info: CalendarDay?,
    maxAbs: Double,
    selected: Boolean,
    colors: AppColorScheme,
    modifier: Modifier,
    onClick: () -> Unit
) {
    if (day == 0) {
        Spacer(modifier = modifier.aspectRatio(1f))
    } else {
        val tone = when {
            info == null -> null
            info.profit >= 0 -> CalGood
            else -> CalBad
        }
        val alpha = if (info == null) 0f else (0.18f + 0.62f * (abs(info.profit) / maxAbs).toFloat())
        Box(
            modifier = modifier
                .aspectRatio(1f)
                .background(
                    tone?.copy(alpha = alpha) ?: colors.statusChipBackground,
                    RoundedCornerShape(8.dp)
                )
                .then(
                    if (selected) Modifier.border(2.dp, colors.primaryText, RoundedCornerShape(8.dp)) else Modifier
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$day",
                    color = if (tone != null) Color.White else colors.tertiaryText,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                )
                if (info != null) {
                    Text(
                        compactFt(info.profit),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
