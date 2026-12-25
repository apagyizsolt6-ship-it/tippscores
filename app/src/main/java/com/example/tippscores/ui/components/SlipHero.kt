package com.example.tippscores.ui.components

import com.example.tippscores.data.localization.TeamNames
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.AddSuggestion
import com.example.tippscores.domain.AdviceKind
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.RiskLevel
import com.example.tippscores.domain.SlipAdvice
import com.example.tippscores.domain.SlipAssistant
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.domain.SystemHint
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale
import kotlin.math.roundToInt

private val HGood = Color(0xFF16A34A)
private val HBad = Color(0xFFDC2626)
private val HWarn = Color(0xFFD97706)
private val HPending = Color(0xFF6B7280)

private fun fmtOdd(v: Double) = String.format(Locale.US, "%.2f", v)
private fun pctText(v: Double) = "${(v * 100).roundToInt()}%"
private fun signedPctText(v: Double) = (if (v >= 0) "+" else "") + "${(v * 100).roundToInt()}%"

private fun hMoney(v: Double): String =
    String.format(Locale("hu", "HU"), "%,.0f", v) + " Ft"

// ============================================================
// HERO: a készülő szelvény fő számai egy pillantásra
// ============================================================

/** A készülő szelvény „hero” kártyája: nagy szorzó, esély-mérő, kockázati szint és hozam. */
@Composable
fun SlipHeroCard(
    combinedOdd: Double,
    blendedChance: Double,
    modelChance: Double,
    marketChance: Double,
    cautiousChance: Double,
    expected: Double,
    legCount: Int,
    stake: Int
) {
    val risk = SlipAssistant.riskLevel(blendedChance)
    val dark = Color(0xFF10182E)
    val brush = skinHeroBrush(Brush.linearGradient(listOf(dark, lerp(dark, ThemeSettings.accent, 0.55f))))

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = skinHeroShape(RoundedCornerShape(20.dp)),
        color = dark,
        border = if (com.example.tippscores.data.local.SlipCardStyle.style == 7) androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFFFB000)) else null
    ) {
        Column(
            modifier = Modifier
                .background(brush)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChanceGauge(chance = blendedChance, diameter = 84.dp)
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "KOMBINÁLT SZORZÓ • $legCount TIPP",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        "×" + fmtOdd(combinedOdd),
                        color = Color.White,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HeroChip(
                            "Hozam " + signedPctText(expected),
                            if (expected >= 0) Color(0xFF22C55E) else Color(0xFFEF4444)
                        )
                        HeroChip("Kockázat: " + risk.label, riskColor(risk))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            HeroBar("Modell", modelChance, Color(0xFF60A5FA))
            HeroBar("Piac", marketChance, Color(0xFFA78BFA))
            HeroBar("Óvatos (összefüggéssel)", cautiousChance, Color(0xFFFBBF24))

            if (stake > 0) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Lehetséges nyeremény (${hMoney(stake.toDouble())} tétnél)",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 12.sp
                    )
                    Text(
                        hMoney(stake * combinedOdd),
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
            }

            Text(
                "Az esély a modell és a piac átlagával számolt, nem garantált érték.",
                modifier = Modifier.padding(top = 8.dp),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp
            )
        }
    }
}

private fun riskColor(risk: RiskLevel): Color = when (risk) {
    RiskLevel.LOW -> Color(0xFF22C55E)
    RiskLevel.MEDIUM -> Color(0xFFFBBF24)
    RiskLevel.HIGH -> Color(0xFFF97316)
    RiskLevel.VERY_HIGH -> Color(0xFFEF4444)
}

@Composable
private fun HeroChip(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.22f)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun HeroBar(label: String, value: Double, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.width(128.dp),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 12.sp,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.15f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction = value.toFloat().coerceIn(0.02f, 1f))
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
        Text(
            pctText(value),
            modifier = Modifier.width(40.dp),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            textAlign = TextAlign.End
        )
    }
}

/** Körös esély-mérő: a közepén a találati esély százalékban. */
@Composable
private fun ChanceGauge(chance: Double, diameter: Dp) {
    val sweep = (chance.coerceIn(0.0, 1.0) * 360.0).toFloat()
    val color = when {
        chance >= 0.35 -> Color(0xFF4ADE80)
        chance >= 0.15 -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
    }
    Box(
        modifier = Modifier.size(diameter),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 9.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(this.size.width - strokeWidth, this.size.height - strokeWidth)
            drawArc(
                color = Color.White.copy(alpha = 0.18f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = sweep.coerceAtLeast(4f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                pctText(chance),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
            Text("esély", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
        }
    }
}

// ============================================================
// LÁBAK ESÉLYE: sávok a szelvény minden tippjéhez
// ============================================================

@Composable
fun LegChanceStrip(legs: List<SlipLeg>, colors: AppColorScheme) {
    if (legs.size < 2) return
    val weakest = legs.minByOrNull { it.blendedProb }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Lábak esélye",
            color = colors.primaryText,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
        legs.forEach { leg ->
            val p = leg.blendedProb
            val barColor = when {
                p >= 0.60 -> HGood
                p >= 0.40 -> HWarn
                else -> HBad
            }
            Column(modifier = Modifier.padding(top = 6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (leg === weakest) "⚠ " else "") + "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                        modifier = Modifier.weight(1f),
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Text(
                        pctText(p),
                        color = barColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 3.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.statusChipBackground)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = p.toFloat().coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

// ============================================================
// OKOS ASSZISZTENS
// ============================================================

@Composable
fun SlipAssistantPanel(
    advice: List<SlipAdvice>,
    additions: List<AddSuggestion>,
    systemHint: SystemHint?,
    colors: AppColorScheme,
    onRemoveLeg: (String) -> Unit,
    onAddTip: (AddSuggestion) -> Unit,
    onTrySystem: (String) -> Unit
) {
    SlipSkinPanel(colors, RoundedCornerShape(14.dp), colors.statusChipBackground) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "🧠 Okos asszisztens",
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )

            advice.forEach { item ->
                val (icon, tint) = when (item.kind) {
                    AdviceKind.WARNING -> "⚠" to HBad
                    AdviceKind.TIP -> "💡" to HGood
                    AdviceKind.GOOD -> "✓" to HGood
                    AdviceKind.INFO -> "ℹ" to colors.secondaryText
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(icon, modifier = Modifier.width(22.dp), color = tint, fontSize = 13.sp)
                    Text(
                        item.text,
                        modifier = Modifier.weight(1f),
                        color = if (item.kind == AdviceKind.WARNING) HBad else colors.secondaryText,
                        fontSize = 12.sp
                    )
                    if (item.removeMatchId != null) {
                        Spacer(Modifier.width(8.dp))
                        SmallAction("Kihagyom") { onRemoveLeg(item.removeMatchId) }
                    }
                }
            }

            if (additions.isNotEmpty()) {
                Text(
                    "➕ Ajánlott kiegészítés",
                    modifier = Modifier.padding(top = 12.dp),
                    color = colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                additions.forEach { add ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${TeamNames.display(add.tip.homeTeam)} – ${TeamNames.display(add.tip.awayTeam)}: ${add.tip.outcome} @ ${fmtOdd(add.tip.odd)}",
                                color = colors.primaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                            Text(
                                "Új szorzó ${fmtOdd(add.newOdd)} • esély ${pctText(add.newChance)} • " +
                                    "hozam ${signedPctText(add.newEdge)}",
                                color = colors.tertiaryText,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        SmallAction("+ Hozzáad") { onAddTip(add) }
                    }
                }
            }

            if (systemHint != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "🎲 ${systemHint.system.name} rendszerként ${pctText(systemHint.anyWinChance)} eséllyel " +
                            "nyer legalább egy fogadás (egyben ${pctText(systemHint.combinedChance)}).",
                        modifier = Modifier.weight(1f),
                        color = colors.secondaryText,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.width(8.dp))
                    SmallAction("Kipróbálom") { onTrySystem(systemHint.system.name) }
                }
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = skinShape(RoundedCornerShape(8.dp)),
        color = skinAccent(ThemeSettings.accent, null)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}

// ============================================================
// LEADOTT SZELVÉNYEK: szegmentált haladássáv, eredmény-pöttyök, szűrő
// ============================================================

/** A láb színe a haladássávhoz: eldőlt (zöld/piros), élőben nyerésre/vesztésre álló, vagy várakozó. */
private fun legSegmentColor(leg: SlipLeg, matches: List<Match>): Color {
    when (leg.won) {
        true -> return HGood
        false -> return HBad
        null -> {}
    }
    val m = matches.firstOrNull { it.id == leg.matchId } ?: return HPending.copy(alpha = 0.45f)
    val h = m.homeScore
    val a = m.awayScore
    val finished = TipStore.isFinishedStatus(m.status)
    if (h == null || a == null || !(m.isLive || finished)) return HPending.copy(alpha = 0.45f)
    val rec = com.example.tippscores.domain.LiveCountsCache.get(leg.matchId)
    if (!finished && com.example.tippscores.domain.CountTracks.open(leg.market, leg.outcome, leg.homeTeam, leg.awayTeam, h, a, rec, m.status)) return HPending
    return when (SlipLive.state(leg.market, leg.outcome, h, a, finished, rec)) {
        LegLive.WON -> HGood
        LegLive.LOST -> HBad
        LegLive.WINNING -> HGood.copy(alpha = 0.55f)
        LegLive.LOSING -> HBad.copy(alpha = 0.55f)
        else -> HPending.copy(alpha = 0.45f)
    }
}

/** Szegmentált sáv: minden láb egy szakasz, a színe a láb állapota. */
@Composable
fun SegmentedLegBar(legs: List<SlipLeg>, matches: List<Match>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        legs.forEach { leg ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(legSegmentColor(leg, matches))
            )
        }
    }
}

/** Az utolsó lezárt szelvények pöttyökben (✓ nyert / ✗ vesztett) és az aktuális széria. */
@Composable
fun SlipResultDots(slips: List<Slip>, colors: AppColorScheme) {
    // A lista a legújabbal kezdődik
    val settled = slips.filter { it.status != SlipStatus.OPEN }.take(12)
    if (settled.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "Utolsó ${settled.size} lezárt szelvény",
            color = colors.tertiaryText,
            fontSize = 12.sp
        )
        Row(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            settled.reversed().forEach { s ->
                val won = s.status == SlipStatus.WON
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (won) HGood else HBad),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (won) "✓" else "✗",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

/** Szűrősáv a lezárt szelvényekhez: Mind / Nyert / Vesztes (darabszámmal). */
@Composable
fun SlipHistoryFilterRow(
    selected: Int,
    counts: List<Int>,
    colors: AppColorScheme,
    onSelect: (Int) -> Unit
) {
    val labels = listOf("Mind", "Nyert", "Vesztes")
    if (ListFx.on(com.example.tippscores.data.local.UiLayout.FX_SLIPS)) {
        SlidingFilterRow(labels, selected, counts, colors, onSelect)
    } else Row(modifier = Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            val chosen = selected == index
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = if (index < labels.lastIndex) 6.dp else 0.dp)
                    .clickable { onSelect(index) },
                shape = RoundedCornerShape(10.dp),
                color = if (chosen) ThemeSettings.accent else colors.cardBackground
            ) {
                Text(
                    "$label ${counts.getOrElse(index) { 0 }}",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    color = if (chosen) Color.White else colors.primaryText,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}


/** Csúszó kijelölő a szűrő-gombok alatt: a kiemelés átúszik az új szűrőre. */
@Composable
private fun SlidingFilterRow(labels: List<String>, selected: Int, counts: List<Int>, colors: AppColorScheme, onSelect: (Int) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().background(colors.cardBackground, RoundedCornerShape(12.dp)).padding(3.dp)
    ) {
        val seg = maxWidth / labels.size
        val x by androidx.compose.animation.core.animateDpAsState(
            seg * selected.coerceIn(0, labels.lastIndex),
            androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 420f), label = "filterX"
        )
        androidx.compose.foundation.layout.Box(
            Modifier.offset(x = x).width(seg).height(34.dp).background(ThemeSettings.accent, RoundedCornerShape(10.dp))
        )
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                val chosen = selected == index
                val tint by androidx.compose.animation.animateColorAsState(if (chosen) Color.White else colors.primaryText, label = "filterTint")
                Text(
                    "$label ${counts.getOrElse(index) { 0 }}",
                    modifier = Modifier.weight(1f).clickable { onSelect(index) },
                    color = tint, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1
                )
            }
        }
    }
}
