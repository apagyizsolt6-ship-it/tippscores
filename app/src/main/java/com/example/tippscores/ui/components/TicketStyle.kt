package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.model.Match
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

private val TicketGood = Color(0xFF16A34A)
private val TicketBad = Color(0xFFDC2626)

/** Szelvény-forma: fent és lent cikkcakkos (perforált) szél, mint egy leszakított jegyen. */
class TicketEdgeShape(private val tooth: Dp = 6.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = with(density) { tooth.toPx() }
        val w = size.width
        val h = size.height
        val path = Path()
        path.moveTo(0f, t)
        var x = 0f
        while (x < w) {
            path.lineTo(minOf(x + t, w), 0f)
            val next = minOf(x + 2 * t, w)
            path.lineTo(next, t)
            x = next
        }
        path.lineTo(w, h - t)
        x = w
        while (x > 0f) {
            path.lineTo(maxOf(x - t, 0f), h)
            val next = maxOf(x - 2 * t, 0f)
            path.lineTo(next, h - t)
            x = next
        }
        path.close()
        return Outline.Generic(path)
    }
}

/** Szaggatott vonal a sor aljára (a jegyek kitöltő vonala). */
fun Modifier.dashedBottom(color: Color): Modifier = drawBehind {
    val y = size.height - 0.5f
    drawLine(
        color = color,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
    )
}

/** A szelvény fejléce: nagybetűs, betűközös felirat és jobbra egy rövid állapot. */
@Composable
fun TicketTitle(title: String, right: String, colors: AppColorScheme, rightColor: Color = colors.secondaryText) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            letterSpacing = 1.5.sp
        )
        Text(
            right,
            color = rightColor,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}

/** Rövid tipp-felirat 1X2 nélküli piacokra. */
private fun shortPick(leg: SlipLeg): String = when {
    leg.market.contains("Gólok") -> leg.outcome.replace("Több mint", "Több").replace("Kevesebb mint", "Kevesebb")
    leg.market.contains("Mindkét") -> "Mindkét csapat: " + leg.outcome
    else -> leg.outcome
}

private fun fmtOdd(v: Double) = String.format(Locale.US, "%.2f", v)

/** A kimenetel rövid jele a cellában: 1 / X / 2, egyébként a felirat rövidítve. */
private fun cellSymbol(market: String, outcome: String): String =
    if (market.contains("1X2")) {
        when (outcome) {
            "Hazai" -> "1"
            "Döntetlen" -> "X"
            "Vendég" -> "2"
            else -> outcome
        }
    } else {
        outcome.replace("Több mint", "Több").replace("Kevesebb mint", "Kevesebb")
    }

/**
 * Egy szelvénysor: sorszám, mérkőzés (hazai – vendég), bajnokság, kezdés, a piac neve, alatta a piac
 * kimenetelei egymás mellett (1 / X / 2 és szorzóik), a választott kitöltve. A leolvasott eredmény
 * színezi a választott cellát.
 */
@Composable
fun TicketLegRow(
    index: Int,
    leg: SlipLeg,
    matches: List<Match>,
    colors: AppColorScheme,
    onRemove: (() -> Unit)?
) {
    val accent = ThemeSettings.accent
    val match = matches.firstOrNull { it.id == leg.matchId }
    val statusText = match?.status?.takeIf { it.isNotBlank() }
    val resultColor = when (leg.won) {
        true -> TicketGood
        false -> TicketBad
        null -> accent
    }

    // A cellák: a piac összes kimenetele; ha nincs mentett adat, csak a választott
    val known = leg.marketOutcomes.take(3)
    val cells: List<Pair<String, Double>> =
        if (known.size >= 2 && known.any { it.first == leg.outcome }) known else listOf(leg.outcome to leg.odd)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .dashedBottom(colors.divider)
            .padding(vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                "$index.",
                modifier = Modifier.width(24.dp),
                color = colors.tertiaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Column(modifier = Modifier.weight(1f)) {
                val sub = listOfNotNull(
                    leg.leagueName.takeIf { it.isNotBlank() },
                    statusText
                ).joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(sub, color = colors.tertiaryText, fontSize = 10.sp)
                }
                Text(
                    "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                Text(
                    leg.market.substringBefore(" (").ifBlank { leg.market } +
                        (if (leg.manual) " • kézi tipp" else "") +
                        (leg.score?.let { " • eredmény: $it" } ?: ""),
                    color = colors.secondaryText,
                    fontSize = 10.sp
                )
            }
            when (leg.won) {
                true -> Text("✓", color = TicketGood, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                false -> Text("✗", color = TicketBad, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                null -> {}
            }
            if (onRemove != null) {
                Text(
                    "✕",
                    modifier = Modifier
                        .clickable(onClick = onRemove)
                        .padding(start = 12.dp, top = 0.dp, bottom = 2.dp),
                    color = colors.secondaryText,
                    fontSize = 15.sp
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            cells.forEach { (outcome, odd) ->
                val selected = outcome == leg.outcome
                val shownOdd = if (selected) leg.odd else odd
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .background(
                            if (selected) resultColor else Color.Transparent,
                            RoundedCornerShape(6.dp)
                        )
                        .then(
                            if (selected) Modifier else Modifier.drawBehind { drawRoundRectBorder(colors.divider) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            cellSymbol(leg.market, outcome),
                            color = if (selected) Color.White.copy(alpha = 0.9f) else colors.tertiaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                        Text(
                            fmtOdd(shownOdd),
                            color = if (selected) Color.White else colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoundRectBorder(color: Color) {
    drawRoundRect(
        color = color,
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx())
    )
}

/** A szelvény lábléce: összes szorzó, tét és a lehetséges nyeremény nagyban. */
@Composable
fun TicketTotals(
    combinedOdd: Double,
    stake: Int,
    colors: AppColorScheme,
    possibleLabel: String = "Lehetséges nyeremény",
    possibleValue: String,
    legCount: Int = 0,
    /** Rendszerszelvénynél a kötés neve (pl. "Trixie (4 fogadás)"); felülírja a kombi / egyes feliratot. */
    bindingLabel: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (bindingLabel != null) {
            TotalLine("Kötés", bindingLabel, colors)
        } else if (legCount > 0) {
            TotalLine("Kötés", if (legCount > 1) "Kombi ($legCount esemény)" else "Egyes", colors)
        }
        TotalLine("Összes szorzó", fmtOdd(combinedOdd), colors)
        if (stake > 0) TotalLine("Tét", "$stake Ft", colors)
        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                possibleLabel,
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Text(
                possibleValue,
                color = ThemeSettings.accent,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
private fun TotalLine(label: String, value: String, colors: AppColorScheme) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp)
        Text(value, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
    }
}
