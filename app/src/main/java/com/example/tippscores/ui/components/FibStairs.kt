package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.ui.theme.AppColorScheme

private val StairGood = Color(0xFF2E9E5B)
private val StairBad = Color(0xFFD64545)
private val StairBlue = Color(0xFF2563EB)

/**
 * Fibonacci-lépcső: a szintek oszlopai (1, 2, 3, 5, 8, 13 egység…), az aktuális szint kiemelve.
 * Legfeljebb 7 szintet mutat: az aktuális köré igazított ablakot.
 */
@Composable
fun FibStairs(level: Int, colors: AppColorScheme, modifier: Modifier = Modifier, stakes: List<Long>? = null) {
    val shown = if (stakes != null) stakes.size.coerceAtMost(10) else 7
    val first = if (stakes != null) (level - shown + 2).coerceIn(1, (stakes.size - shown + 1).coerceAtLeast(1)) else (level - shown + 2).coerceAtLeast(1)
    val levels = (first until first + shown).toList()
    fun amount(lv: Int): Long = if (stakes != null) stakes[(lv - 1).coerceIn(0, stakes.size - 1)] else FibSeries.units(lv)
    fun label(lv: Int): String {
        val a = amount(lv)
        return if (stakes != null) (if (a % 1000L == 0L) "${a / 1000}k" else a.toString()) else a.toString()
    }
    val maxUnits = levels.maxOf { amount(it) }.toFloat()
    val cur = skinAccent(StairBlue, colors)
    val barShape = skinShape(RoundedCornerShape(4.dp))
    val mono = slipSkinFont()
    Row(
        modifier = modifier.fillMaxWidth().height(64.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        levels.forEach { lv ->
            val u = amount(lv)
            val frac = (u / maxUnits).coerceIn(0.12f, 1f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    label(lv),
                    color = if (lv == level) colors.primaryText else colors.tertiaryText,
                    fontSize = 9.sp,
                    fontFamily = mono,
                    fontWeight = if (lv == level) FontWeight.ExtraBold else FontWeight.Normal
                )
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((38f * frac).dp.coerceAtLeast(5.dp))
                        .clip(barShape)
                        .background(
                            when {
                                lv == level -> cur
                                lv < level -> StairBad.copy(alpha = 0.35f)
                                else -> colors.tertiaryText.copy(alpha = 0.25f)
                            }
                        )
                )
                Text(
                    lv.toString(),
                    color = if (lv == level) cur else colors.tertiaryText,
                    fontFamily = mono,
                    fontSize = 9.sp,
                    fontWeight = if (lv == level) FontWeight.ExtraBold else FontWeight.Normal
                )
            }
        }
    }
}

/** A három számot egymás mellett mutató sor: függő tét / ha nyer / ha veszít. */
@Composable
fun FibOutcomeRow(pending: Double, onWin: Double, onLose: Double, colors: AppColorScheme, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FibOutcomeCell("Függő tét", FibSeries.money(pending), colors.primaryText, colors, Modifier.weight(1f))
        FibOutcomeCell("Ha nyer", FibSeries.money(onWin), StairGood, colors, Modifier.weight(1f))
        FibOutcomeCell("Ha veszít", FibSeries.money(onLose), StairBad, colors, Modifier.weight(1f))
    }
}

@Composable
private fun FibOutcomeCell(label: String, value: String, valueColor: Color, colors: AppColorScheme, modifier: Modifier) {
    Column(
        modifier = modifier.clip(skinShape(RoundedCornerShape(10.dp)))
            .background(if (skinOn()) androidx.compose.ui.graphics.Color.Transparent else colors.cardBackground)
            .then(if (skinOn()) Modifier.border(1.dp, colors.secondaryText.copy(alpha = 0.5f), skinShape(RoundedCornerShape(10.dp))) else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Text(label, color = colors.tertiaryText, fontSize = 10.sp, fontFamily = slipSkinFont())
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, fontFamily = slipSkinFont())
    }
}
