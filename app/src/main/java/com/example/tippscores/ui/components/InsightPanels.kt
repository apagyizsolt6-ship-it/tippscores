package com.example.tippscores.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.model.PitchEventKind
import com.example.tippscores.data.model.PitchFrame
import com.example.tippscores.domain.BallMap
import com.example.tippscores.domain.LiveInsight
import com.example.tippscores.domain.LivePitch
import com.example.tippscores.domain.PitchHeat
import com.example.tippscores.domain.SignalCheck
import com.example.tippscores.ui.theme.AppColorScheme
import kotlin.math.abs

private val Gold = Color(0xFFFFB020)
private val Night = Color(0xFF0B1A14)

/** Ferde (tévés) lap: a bal és a jobb éle [slant] távolságnyit dől. */
internal class Skewed(private val slant: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val s = with(density) { slant.toPx() }.coerceAtMost(size.width / 2f)
        return Outline.Generic(
            Path().apply {
                moveTo(s, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width - s, size.height)
                lineTo(0f, size.height)
                close()
            }
        )
    }
}

/** "Élő | Elemzés" váltó. */
@Composable
internal fun LiveTabs(analysis: Boolean, colors: AppColorScheme, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(false to "Élő", true to "Elemzés").forEach { (value, name) ->
            val on = value == analysis
            Text(
                name,
                modifier = Modifier.weight(1f).clip(Skewed(8.dp))
                    .background(if (on) Gold else colors.chipBackground)
                    .clickable { onChange(value) }.padding(vertical = 11.dp),
                color = if (on) Night else colors.primaryText,
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center
            )
        }
    }
}

/** Alsó képfelirat: mi történik, és egy mondat hozzá valódi számokból. */
@Composable
internal fun LowerThird(frame: PitchFrame, heat: PitchHeat.Heat?, home: String, away: String, modifier: Modifier) {
    val team = when (frame.homeSide) {
        true -> Color(frame.homeColor)
        false -> Color(frame.awayColor)
        null -> Stage.Ink
    }
    val text = LiveInsight.comment(frame, heat, home, away)
    Column(modifier = modifier) {
        Text(
            PitchHeat.caption(frame, home, away),
            modifier = Modifier.clip(Skewed(6.dp)).background(team).padding(start = 14.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            color = onTeam(team), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (text != null) {
            Text(
                text,
                modifier = Modifier.clip(Skewed(8.dp)).background(Night).padding(start = 16.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                color = Color.White, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A három kimenetel esélye egy sávban, és mellette a piac véleménye. */
@Composable
internal fun ChancePanel(frame: PitchFrame, home: String, away: String, colors: AppColorScheme, modifier: Modifier) {
    val c = LiveInsight.chances(frame)
    if (c != null) {
        val p = LiveInsight.percents(c)
        val homeColor = Color(LivePitch.onCard(frame.homeColor, colors.isDark))
        val awayColor = Color(LivePitch.onCard(frame.awayColor, colors.isDark))
        val h by animateFloatAsState(c.home, tween(900), label = "chanceHome")
        val a by animateFloatAsState(c.away, tween(900), label = "chanceAway")
        Column(modifier = modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PanelTitle("Így állnak az esélyek", colors, Modifier.weight(1f))
                val market = frame.market
                if (market != null) {
                    // A modell esélyesét hasonlítjuk a piachoz
                    val top = p.indices.maxByOrNull { p[it] } ?: 0
                    Text(
                        "a piac szerint ${LiveInsight.percent(market[top])}%",
                        color = colors.secondaryText, fontSize = 12.sp, maxLines = 1
                    )
                }
            }
            Canvas(
                modifier = Modifier.padding(top = 7.dp).fillMaxWidth().height(22.dp).clip(Skewed(7.dp))
                    .semantics { contentDescription = "$home ${p[0]}%, döntetlen ${p[1]}%, $away ${p[2]}%" }
            ) {
                val gap = 2.5.dp.toPx()
                val lean = 7.dp.toPx()
                val x1 = size.width * h.coerceIn(0.03f, 0.94f)
                val x2 = size.width * (1f - a.coerceIn(0.03f, 0.94f))
                fun part(from: Float, to: Float, color: Color) {
                    val path = Path().apply {
                        moveTo(from + lean / 2, 0f)
                        lineTo(to + lean / 2, 0f)
                        lineTo(to - lean / 2, size.height)
                        lineTo(from - lean / 2, size.height)
                        close()
                    }
                    drawPath(path, color)
                }
                part(-lean, x1 - gap / 2, homeColor)
                if (x2 > x1) part(x1 + gap / 2, x2 - gap / 2, if (colors.isDark) Color(0xFFE9F2EC) else Color(0xFFCBD5E1))
                part(x2 + gap / 2, size.width + lean, awayColor)
            }
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                ChanceLabel("${p[0]}%", home, colors, TextAlign.Start, Modifier.weight(1f))
                ChanceLabel("${p[1]}%", "döntetlen", colors, TextAlign.Center, Modifier.weight(0.8f))
                ChanceLabel("${p[2]}%", away, colors, TextAlign.End, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChanceLabel(value: String, name: String, colors: AppColorScheme, align: TextAlign, modifier: Modifier) {
    Column(modifier = modifier) {
        Text(
            value, modifier = Modifier.fillMaxWidth(), color = colors.primaryText, fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold, textAlign = align, maxLines = 1
        )
        Text(
            name, modifier = Modifier.fillMaxWidth(), color = colors.secondaryText, fontSize = 12.sp,
            textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun PanelTitle(text: String, colors: AppColorScheme, modifier: Modifier) {
    Text(text, modifier = modifier, color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
}

/** Esély a következő 10 percre: gól, szöglet, lap. */
@Composable
internal fun NextPanel(items: List<LiveInsight.Next>, colors: AppColorScheme, modifier: Modifier) {
    if (items.isNotEmpty()) {
        Column(modifier = modifier.fillMaxWidth()) {
            PanelTitle("A következő 10 percben", colors, Modifier)
            Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items.forEach { n ->
                    val fill by animateFloatAsState(n.chance.coerceIn(0f, 1f), tween(900), label = "next")
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "${LiveInsight.percent(n.chance)}%", color = colors.primaryText,
                                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                            )
                            Text(
                                n.label, modifier = Modifier.padding(start = 5.dp, bottom = 3.dp),
                                color = colors.secondaryText, fontSize = 12.sp, maxLines = 1
                            )
                        }
                        Canvas(modifier = Modifier.padding(top = 3.dp).fillMaxWidth().height(5.dp)) {
                            val r = CornerRadius(size.height / 2f, size.height / 2f)
                            drawRoundRect(colors.divider, Offset(0f, 0f), size, r)
                            drawRoundRect(Gold, Offset(0f, 0f), Size(size.width * fill, size.height), r)
                        }
                    }
                }
            }
        }
    }
}

/** Egy még nyitott, számolható tipp: esély gyűrűben, mellette az állás és a szükséges ütem. */
@Composable
internal fun ChanceTrack(track: LivePitch.Track, chance: Double, minute: Int?, colors: AppColorScheme) {
    val flash by rememberChangeFlash(track.status)
    val part by animateFloatAsState(chance.toFloat().coerceIn(0f, 1f), tween(900), label = "tipChance")
    val tone = when {
        chance >= PitchHeat.GOOD -> if (colors.isDark) Color(0xFF4ADE80) else Color(0xFF14703A)
        chance >= 0.35 -> if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
        else -> if (colors.isDark) Color(0xFFF87171) else Color(0xFFB91C1C)
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tone.copy(alpha = 0.25f * flash))
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(56.dp)) {
                val w = 6.5.dp.toPx()
                val box = Size(size.width - w, size.height - w)
                drawArc(colors.divider, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                drawArc(tone, -90f, 360f * part, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
            }
            Text(
                "${LiveInsight.percent(chance.toFloat())}%", color = colors.primaryText,
                fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                track.label, color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Text("Most ${track.status}.", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            LiveInsight.pace(track, minute)?.let { Text(it, color = colors.secondaryText, fontSize = 12.sp) }
        }
    }
}

// ================================================================
// ELEMZÉS FÜL
// ================================================================

@Composable
internal fun AnalysisTab(watch: PitchWatch, frame: PitchFrame, home: String, away: String, colors: AppColorScheme) {
    val map = watch.ball
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Text(
            map.headline(home, away), modifier = Modifier.padding(top = 12.dp),
            color = colors.primaryText, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold
        )
        Text(
            map.detail(home, away), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            color = colors.secondaryText, fontSize = 13.sp
        )
        HeatMap(map)
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("◄ $home kapuja", modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$away kapuja ►", modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp,
                textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "Minél világosabb egy mező, annál többet járt ott a labda (${map.count} valódi labdahely).",
            color = colors.secondaryText, fontSize = 11.sp
        )

        PanelTitle("A meccs története", colors, Modifier.padding(top = 14.dp, bottom = 4.dp))
        StoryChart(watch, frame, colors)
        Row(modifier = Modifier.fillMaxWidth()) {
            Text("fent $home, lent $away", modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("halvány: megnyitás előtti átlag", color = colors.secondaryText, fontSize = 11.sp, maxLines = 1)
        }

        PanelTitle("Mire figyelj?", colors, Modifier.padding(top = 14.dp, bottom = 4.dp))
        PitchHeat.insight(watch.heat, frame, home, away)?.let { text ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val level = watch.heat?.level ?: 0
                if (level > 0) {
                    HeatBars(level, 30.dp, 19.dp, colors.divider)
                    Spacer(Modifier.width(10.dp))
                }
                Text(text, color = colors.primaryText, fontSize = 13.sp)
            }
        }
        val goal = LiveInsight.next(frame, null).firstOrNull()
        if (goal != null) {
            Text(
                "Gól 10 percen belül: kb. ${LiveInsight.percent(goal.chance)}%. Ebből $home ${LiveInsight.percent(goal.home ?: 0f)}%, " +
                    "$away ${LiveInsight.percent(goal.away ?: 0f)}%.",
                modifier = Modifier.padding(top = 6.dp), color = colors.primaryText, fontSize = 13.sp
            )
        }
        Text(
            SignalCheck.text(watch.signals), modifier = Modifier.padding(top = 10.dp),
            color = colors.primaryText, fontSize = 13.sp
        )
        Text(
            "Az esélyek általános átlagokból és a meccs eddigi számaiból készült becslések, nem biztos adatok.",
            modifier = Modifier.padding(top = 8.dp), color = colors.secondaryText, fontSize = 11.sp
        )
    }
}

/** A pálya felülről, a labda valódi helyeinek sűrűségével. */
@Composable
private fun HeatMap(map: BallMap) {
    val heat = remember(map) { map.heat() }
    Canvas(
        modifier = Modifier.fillMaxWidth().aspectRatio(1.5f).clip(RoundedCornerShape(10.dp))
            .semantics { contentDescription = "Hőtérkép ${map.count} labdahelyből" }
    ) {
        drawRect(Color(0xFF1E5A3A))
        val m = 9.dp.toPx()
        val w = size.width - 2 * m
        val h = size.height - 2 * m
        val cw = w / BallMap.COLS
        val ch = h / BallMap.ROWS
        val gap = 0.8.dp.toPx()
        for (c in 0 until BallMap.COLS) for (r in 0 until BallMap.ROWS) {
            val v = heat[BallMap.index(c, r)]
            if (v > 0.06f) {
                val color = when {
                    v > 0.66f -> Color(0xFFFFD34D)
                    v > 0.36f -> Color(0xFFFF8A2B)
                    else -> Color(0xFFC4432F)
                }
                drawRoundRect(
                    color.copy(alpha = 0.22f + 0.72f * v), Offset(m + c * cw + gap, m + r * ch + gap),
                    Size(cw - 2 * gap, ch - 2 * gap), CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
            }
        }
        val line = Color.White.copy(alpha = 0.75f)
        val s = Stroke(1.4.dp.toPx())
        drawRect(line, Offset(m, m), Size(w, h), style = s)
        drawLine(line, Offset(m + w / 2, m), Offset(m + w / 2, m + h), s.width)
        drawCircle(line, h * 0.135f, Offset(m + w / 2, m + h / 2), style = s)
        for (left in listOf(true, false)) {
            for ((bw, bh) in listOf(0.157f to 0.592f, 0.052f to 0.27f)) {
                drawRect(
                    line, Offset(if (left) m else m + w * (1 - bw), m + h * (1 - bh) / 2), Size(w * bw, h * bh), style = s
                )
            }
        }
    }
}

/** Ki mikor nyomott, hol estek a gólok, és hol tart a meccs. */
@Composable
private fun StoryChart(watch: PitchWatch, frame: PitchFrame, colors: AppColorScheme) {
    val bars = remember(watch.samples) { LivePitch.momentum(watch.samples) }
    val goals = frame.events.filter { it.kind == PitchEventKind.GOAL }
    val home = Color(LivePitch.onCard(frame.homeColor, colors.isDark))
    val away = Color(LivePitch.onCard(frame.awayColor, colors.isDark))
    val end = maxOf(90, bars.lastOrNull()?.end ?: 0, goals.lastOrNull()?.minute ?: 0)
    Canvas(
        modifier = Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = "A nyomás alakulása percről percre" }
    ) {
        val dot = 5.dp.toPx()
        val mid = size.height / 2f
        val reach = mid - 2.4f * dot
        fun x(minute: Int) = minute / end.toFloat() * size.width
        drawLine(colors.divider, Offset(x(45), 0f), Offset(x(45), size.height), 1.dp.toPx())
        bars.forEach { b ->
            val h = abs(b.value) * reach
            val color = (if (b.value >= 0f) home else away).copy(alpha = if (b.average) 0.45f else 1f)
            drawRect(
                color, Offset(x(b.start), if (b.value >= 0f) mid - h else mid),
                Size((x(b.end) - x(b.start) - 1.2.dp.toPx()).coerceAtLeast(1f), h)
            )
        }
        drawLine(colors.secondaryText, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        goals.forEach { g ->
            val c = Offset(x(g.minute).coerceIn(dot, size.width - dot), if (g.home) dot else size.height - dot)
            drawCircle(colors.primaryText, dot, c)
            drawCircle(if (g.home) home else away, dot * 0.62f, c)
        }
        frame.minute?.let { drawLine(Gold, Offset(x(it), 0f), Offset(x(it), size.height), 2.dp.toPx()) }
    }
}

/** A fekvő, teljes képernyős kép oldalsó táblája. */
@Composable
internal fun SidePanel(watch: PitchWatch, frame: PitchFrame, home: String, away: String, matchId: String, modifier: Modifier) {
    val colors = Stage.colors
    val record = LivePitch.merge(frame.record, com.example.tippscores.domain.LiveCountsCache.get(matchId))
    val next = LiveInsight.next(frame, record)
    if (next.isNotEmpty()) {
        Column(
            modifier = modifier.width(236.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xF010261D))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            ChancePanel(frame, home, away, colors, Modifier)
            NextPanel(next, colors, Modifier.padding(top = 8.dp))
            val minute = if (frame.finished) null else frame.minute
            val tips = LivePitch.tracks(watch.slips, matchId, frame.homeGoals, frame.awayGoals, record)
            val tip = tips.firstOrNull { PitchHeat.forecast(it, minute)?.chance != null } ?: tips.firstOrNull()
            if (tip != null) {
                val chance = PitchHeat.forecast(tip, minute)?.chance
                Text(
                    tip.label + (if (chance != null) ": ${LiveInsight.percent(chance.toFloat())}%" else "") + ", " + tip.status,
                    modifier = Modifier.padding(top = 8.dp),
                    color = trackTone(tip, colors), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
