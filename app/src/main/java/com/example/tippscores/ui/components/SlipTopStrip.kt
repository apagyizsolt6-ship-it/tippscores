package com.example.tippscores.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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

private val StripGood = Color(0xFF2E9E5B)
private val StripBad = Color(0xFFD64545)

private fun signedMoney(v: Double): String = (if (v >= 0) "+" else "−") + FibSeries.money(Math.abs(v))

/** A Szelvény fül tetején: keret, a nyitott szelvényekben kint lévő összeg és a mai lezárt eredmény. */
@Composable
fun SlipTopStrip(bankroll: Double?, outStake: Double, todayNet: Double, colors: AppColorScheme) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopStripCell("Keret", bankroll?.let { FibSeries.money(it) } ?: "–", colors.primaryText, colors, Modifier.weight(1f))
            TopStripCell("Kint van", FibSeries.money(outStake), colors.primaryText, colors, Modifier.weight(1f))
            TopStripCell(
                "Mai eredmény", signedMoney(todayNet),
                if (todayNet > 0.5) StripGood else if (todayNet < -0.5) StripBad else colors.primaryText,
                colors, Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun TopStripCell(label: String, value: String, color: Color, colors: AppColorScheme, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(label, color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
        Text(value, color = color, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** Csoportfejléc a nyitott szelvények között: színes pont, név, darabszám és a kint lévő összeg. */
@Composable
fun SlipGroupHeader(
    label: String, count: Int, right: String, dot: Color, colors: AppColorScheme,
    collapsed: Boolean = false, onToggle: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            .then(if (onToggle != null) Modifier.clickable { onToggle() }.padding(vertical = 6.dp) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(8.dp))
        Text("$label · $count", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        Text(right, color = colors.secondaryText, fontSize = 12.sp)
        if (onToggle != null) {
            Text(if (collapsed) "  ▸" else "  ▾", color = colors.secondaryText, fontSize = 14.sp)
        }
    }
}

/** „Lezárt ma” sor: a mai lezárt szelvények összegzése; koppintásra az Előzmény nézet nyílik. */
@Composable
fun SlipTodayClosedRow(count: Int, wins: Int, losses: Int, colors: AppColorScheme, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Lezárt ma · $count szelvény", color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("$wins nyert · $losses vesztett", color = if (wins > losses) StripGood else if (losses > wins) StripBad else colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("  ▸", color = colors.secondaryText, fontSize = 14.sp)
        }
    }
}
