package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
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
import kotlin.random.Random

private val TicketGood = Color(0xFF16A34A)
private val TicketBad = Color(0xFFDC2626)

/**
 * Szelvény-forma: lekerekített (20 dp) sarkú jegy. A korábbi cikkcakkos szélt prémium, letisztult forma váltotta;
 * a „leszakítás” bevágásait a [TicketTotals] rajzolja a lábléc tetején. A [tooth] paraméter csak a régi hívások miatt maradt.
 */
class TicketEdgeShape(@Suppress("unused") private val tooth: Dp = 6.dp, private val corner: Dp = 20.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { corner.toPx() }.coerceAtMost(minOf(size.width, size.height) / 2f)
        return Outline.Rounded(
            androidx.compose.ui.geometry.RoundRect(
                0f, 0f, size.width, size.height,
                androidx.compose.ui.geometry.CornerRadius(r, r)
            )
        )
    }
}

/** Sötétebb árnyalat (0..1 szorzó), a színátmenetekhez. */
private fun Color.darken(f: Float) = Color(red * f, green * f, blue * f, alpha)

/** Világosabb árnyalat (a fehér felé), a színátmenetekhez. */
private fun Color.lighten(f: Float) = Color(red + (1f - red) * f, green + (1f - green) * f, blue + (1f - blue) * f, alpha)

/** A színes jegyfej háttere: átlós színátmenet a hangulatszínből, finom fényfolttal. */
fun Modifier.ticketHeaderBackground(accent: Color): Modifier = background(
    Brush.linearGradient(
        colors = listOf(accent.lighten(0.12f), accent, accent.darken(0.78f)),
        start = Offset(0f, 0f),
        end = Offset(900f, 260f)
    )
)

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

/** A szelvény fejléce: embléma, nagybetűs betűközös felirat, jobbra állapot-pirula, alatta színátmenetes „fólia” vonal. */
@Composable
fun TicketTitle(title: String, right: String, colors: AppColorScheme, rightColor: Color = colors.secondaryText) {
    val accent = ThemeSettings.accent
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(Brush.linearGradient(listOf(accent.lighten(0.2f), accent.darken(0.75f))), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("⚽", fontSize = 13.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                modifier = Modifier.weight(1f),
                color = colors.primaryText,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                letterSpacing = 2.sp
            )
            Text(
                right,
                modifier = Modifier
                    .background(rightColor.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
                color = rightColor,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.35f), Color.Transparent)),
                    RoundedCornerShape(1.dp)
                )
        )
    }
}

private fun fmtOdd(v: Double) = String.format(Locale.US, "%.2f", v)

/** A kimenetel rövid jele a cellában: 1 / X / 2, egyébként a felirat rövidítve. */
private fun cellSymbol(market: String, outcome: String): String =
    if (market == com.example.tippscores.domain.BetMarkets.BUILDER ||
        market == com.example.tippscores.domain.BetMarkets.DOUBLE_CHANCE
    ) {
        com.example.tippscores.domain.BetMarkets.parts(outcome).joinToString(" · ") { p ->
            when (p) {
                "Hazai" -> "1"
                "Döntetlen" -> "X"
                "Vendég" -> "2"
                com.example.tippscores.domain.BetMarkets.DC_HOME -> "1X"
                com.example.tippscores.domain.BetMarkets.DC_AWAY -> "X2"
                com.example.tippscores.domain.BetMarkets.DC_NO_DRAW -> "12"
                "Igen" -> "BTTS"
                "Nem" -> "BTTS nem"
                else -> p.replace("Több mint", "Több").replace("Kevesebb mint", "Kev.")
            }
        }
    } else if (market.contains("1X2")) {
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
 * Egy szelvénysor: sorszám-jelvény (az eredmény színével / pipával), mérkőzés (hazai – vendég), bajnokság,
 * kezdés, a piac neve, alatta a piac kimenetelei egymás mellett (1 / X / 2 és szorzóik); a választott
 * színátmenetesen kitöltve, a leolvasott eredmény színével.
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
            .padding(vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            // Sorszám-jelvény: az eredmény színével, lefutott lábnál pipával / kereszttel
            val legWon = leg.won
            if (legWon != null && ListFx.on(com.example.tippscores.data.local.UiLayout.FX_SLIPS)) {
                AnimatedCheck(legWon, "${leg.matchId}|${leg.market}|${leg.outcome}|$legWon", sizeDp = 24)
            } else {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(resultColor.copy(alpha = if (leg.won == null) 0.14f else 0.95f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    when (leg.won) {
                        true -> "✓"
                        false -> "✗"
                        null -> "$index"
                    },
                    color = if (leg.won == null) resultColor else Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                val sub = listOfNotNull(
                    leg.leagueName.takeIf { it.isNotBlank() },
                    statusText
                ).joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(
                        sub.uppercase(),
                        color = colors.tertiaryText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                    color = colors.primaryText,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
                Text(
                    leg.market.substringBefore(" (").ifBlank { leg.market } +
                        (if (leg.manual) " • kézi tipp" else "") +
                        (leg.score?.let { " • eredmény: $it" } ?: ""),
                    color = colors.secondaryText,
                    fontSize = 12.sp
                )
            }
            if (onRemove != null) {
                Text(
                    "✕",
                    modifier = Modifier
                        .bounceClickable(onClick = onRemove)
                        .padding(start = 12.dp, top = 0.dp, bottom = 2.dp),
                    color = colors.secondaryText,
                    fontSize = 15.sp
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 34.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            cells.forEach { (outcome, odd) ->
                val selected = outcome == leg.outcome
                val shownOdd = if (selected) leg.odd else odd
                val cellShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .then(
                            if (selected) {
                                Modifier.background(
                                    Brush.verticalGradient(listOf(resultColor.lighten(0.10f), resultColor.darken(0.82f))),
                                    cellShape
                                )
                            } else {
                                Modifier
                                    .background(colors.chipBackground.copy(alpha = 0.55f), cellShape)
                                    .border(BorderStroke(1.dp, colors.divider), cellShape)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            cellSymbol(leg.market, outcome),
                            color = if (selected) Color.White.copy(alpha = 0.92f) else colors.tertiaryText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                        Text(
                            fmtOdd(shownOdd),
                            color = if (selected) Color.White else colors.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * A szelvény lábléce: a „leszakítási” vonal bevágásokkal, három kis csempe (kötés / összes szorzó / tét),
 * a lehetséges nyeremény nagyban, színátmenetes számmal, és egy vonalkód-csík díszként.
 *
 * @param edgeInset a jegy belső oldalsó margója (a bevágások a jegy szélére kerülnek)
 */
@Composable
fun TicketTotals(
    combinedOdd: Double,
    stake: Int,
    colors: AppColorScheme,
    possibleLabel: String = "Lehetséges nyeremény",
    possibleValue: String,
    legCount: Int = 0,
    /** Rendszerszelvénynél a kötés neve (pl. "Trixie (4 fogadás)"); felülírja a kombi / egyes feliratot. */
    bindingLabel: String? = null,
    edgeInset: Dp = 14.dp,
    /** Igaz: a nyeremény a megjelenéskor / változáskor felszámol az új értékig (a készülő szelvényen). */
    animateValue: Boolean = false
) {
    if (skinOn()) {
        SkinTotals(combinedOdd, stake, legCount, bindingLabel, possibleLabel, possibleValue, colors)
        return
    }
    val accent = ThemeSettings.accent
    val notchColor = ThemeSettings.tabBackground(colors.screenBackground, colors.isDark)
    val tearColor = colors.divider
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .drawBehind {
                val inset = edgeInset.toPx()
                val r = 9.dp.toPx()
                val y = 0f
                // bevágások a jegy két szélén (a háttér színével „kivágva”)
                drawCircle(notchColor, r, Offset(-inset, y))
                drawCircle(notchColor, r, Offset(size.width + inset, y))
                // szaggatott leszakítási vonal
                drawLine(
                    color = tearColor,
                    start = Offset(r - inset + 6.dp.toPx(), y),
                    end = Offset(size.width + inset - r - 6.dp.toPx(), y),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f))
                )
            }
            .padding(top = 12.dp)
    ) {
        val binding = bindingLabel ?: when {
            legCount > 1 -> "Kombi ($legCount)"
            legCount == 1 -> "Egyes"
            else -> null
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (binding != null) TotalTile("KÖTÉS", binding, colors, Modifier.weight(1.3f))
            TotalTile("ÖSSZES SZORZÓ", fmtOdd(combinedOdd), colors, Modifier.weight(1f))
            if (stake > 0) TotalTile("TÉT", "$stake Ft", colors, Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))

        val payShape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(listOf(accent.copy(alpha = 0.18f), accent.copy(alpha = 0.05f))),
                    payShape
                )
                .border(BorderStroke(1.dp, accent.copy(alpha = 0.35f)), payShape)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                possibleLabel.uppercase(),
                modifier = Modifier.weight(1f),
                color = colors.secondaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 1.sp
            )
            val payStyle = TextStyle(
                brush = Brush.horizontalGradient(listOf(accent.lighten(0.15f), accent.darken(0.8f))),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp
            )
            if (animateValue) {
                CountUpText(possibleValue, style = payStyle)
            } else {
                Text(possibleValue, style = payStyle, maxLines = 1)
            }
        }

        Spacer(Modifier.height(12.dp))
        TicketBarcode(seed = (combinedOdd * 100).toInt() * 31 + stake * 17 + legCount, color = colors.tertiaryText)
        Text(
            "TIPPSCORES",
            modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
            color = colors.tertiaryText,
            fontSize = 10.sp,
            letterSpacing = 4.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TotalTile(label: String, value: String, colors: AppColorScheme, modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .background(colors.chipBackground.copy(alpha = 0.6f), shape)
            .padding(horizontal = 9.dp, vertical = 7.dp)
    ) {
        Text(label, color = colors.tertiaryText, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp, maxLines = 1)
        Text(
            value,
            color = colors.primaryText,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Dísz vonalkód: a szelvény adataiból képzett, mindig ugyanaz a minta (nem olvasható kód). */
@Composable
private fun TicketBarcode(seed: Int, color: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
    ) {
        val rnd = Random(seed)
        var x = 0f
        val unit = 1.2.dp.toPx()
        while (x < size.width) {
            val bar = (1 + rnd.nextInt(3)) * unit
            val gap = (1 + rnd.nextInt(2)) * unit
            if (x + bar > size.width) break
            drawRect(color.copy(alpha = 0.55f), Offset(x, 0f), Size(bar, size.height))
            x += bar + gap
        }
    }
}
