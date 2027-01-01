package com.example.tippscores.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.SlipNowResult
import com.example.tippscores.ui.theme.AppColorScheme
import java.util.Locale

private val SGood = Color(0xFF15803D)
private val SBad = Color(0xFFC62828)
private val SWait = Color(0xFFB45309)
private val StateGreen = Color(0xFF16A34A)
private val StateRed = Color(0xFFDC2626)
private val StateOrange = Color(0xFFF0A04B)
private val StateTeal = Color(0xFF0D9488)

private fun odd2(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')
private fun mny(v: Double): String = FibSeries.money(v)

private fun isFinished(m: Match): Boolean = com.example.tippscores.data.local.TipStore.isFinishedStatus(m.status)

/** A lábak állapotszíne. */
private fun legColor(st: LegNow?, colors: AppColorScheme): Color = when (st) {
    LegNow.WON, LegNow.WINNING -> SGood
    LegNow.LOST, LegNow.LOSING -> SBad
    else -> colors.tertiaryText
}

/**
 * A szelvény kártyája a választott stílusban (1 = Chip, 2 = Jegy, 3 = Színes fejléc, 4–11 = új stílusok: SlipSkins.kt).
 * A részletes tartalom (lábak jegyzettel, műveletek, kiszállás) a "Részletek és műveletek" alatt nyílik meg.
 */
@Composable
fun SlipStyledCard(
    style: Int,
    slip: Slip,
    matches: List<Match>,
    colors: AppColorScheme,
    now: SlipNowResult,
    legStates: List<LegNow>,
    next: NextEvent,
    chance: Double?,
    folded: Boolean,
    onFold: () -> Unit,
    detail: @Composable (Modifier) -> Unit
) {
    val open = slip.status == SlipStatus.OPEN && !slip.isCashedOut
    val single = slip.legs.size == 1
    // Ha a szelvénynek van saját neve, az jelenik meg az azonosító helyén
    val shortId = slip.name?.takeIf { it.isNotBlank() } ?: ("#" + slip.id.takeLast(5).uppercase())
    // Állapot: Élő (halvány narancs; ha jól áll, zöld) · Nyert (zöld) · Vesztett (piros) · Vár (türkiz)
    val liveNow = open && next.liveCount > 0
    val stateLabel = when {
        slip.isCashedOut -> "KISZÁLLT"
        slip.status == SlipStatus.WON -> "NYERT"
        slip.status == SlipStatus.LOST -> "VESZTETT"
        liveNow -> "ÉLŐ"
        else -> "VÁR"
    }
    val mood = when {
        slip.isCashedOut -> Color(0xFF64748B)
        slip.status == SlipStatus.WON -> StateGreen
        slip.status == SlipStatus.LOST -> StateRed
        liveNow -> if (now.mood == com.example.tippscores.domain.SlipMood.SAFE) StateGreen else StateOrange
        else -> StateTeal
    }

    // Cím és alcím
    val firstLeg = slip.legs.firstOrNull()
    val title = if (single && firstLeg != null) {
        "${TeamNames.display(firstLeg.homeTeam)} – ${TeamNames.display(firstLeg.awayTeam)}"
    } else {
        "${slip.legs.size} tipp · @${odd2(slip.combinedOdd)}"
    }
    val tag = slip.name?.takeIf { it.isNotBlank() } ?: slip.tags.firstOrNull()?.let { "#$it" } ?: shortId
    val sub = if (single && firstLeg != null) {
        firstLeg.market.substringBefore(" (").ifBlank { firstLeg.market } + " · " + firstLeg.outcome + " · @" + odd2(firstLeg.odd)
    } else {
        val done = now.won
        "$done / ${slip.legs.size} nyert" + (next.nextText?.let { " · " + it.removePrefix("Következő: ") } ?: "")
    }

    // Jobb oldali állapot: élő állás / kezdés / eredmény
    val firstOpenLeg = slip.legs.firstOrNull { it.won == null }
    val openMatch = firstOpenLeg?.let { l -> matches.firstOrNull { it.id == l.matchId } }
    val liveText: String? = openMatch?.let { m ->
        val h = m.homeScore
        val a = m.awayScore
        if (h != null && a != null && (m.isLive || isFinished(m))) "$h–$a · ${m.status}" else m.status.takeIf { it.isNotBlank() }
    }
    val stIdx = slip.legs.indexOf(firstOpenLeg)
    val liveColor = legColor(legStates.getOrNull(stIdx), colors).let { if (it == colors.tertiaryText) SWait else it }
    val rightMain: String
    val rightColor: Color
    val rightSub: String
    if (slip.status != SlipStatus.OPEN || slip.isCashedOut) {
        val p = slip.profit ?: 0.0
        rightMain = (if (p >= 0) "+" else "−") + mny(Math.abs(p))
        rightColor = if (p >= 0) SGood else SBad
        rightSub = "tét " + mny(slip.stake.toDouble())
    } else {
        rightMain = liveText ?: "vár"
        rightColor = liveColor
        rightSub = mny(slip.stake.toDouble()) + " → " + mny(slip.stake * slip.combinedOdd)
    }

    when (style) {
        1 -> ChipCard(
            slip, matches, colors, now, legStates, chance, folded, onFold, detail, mood, open,
            title, tag, sub, rightMain, rightColor, rightSub
        )
        2 -> TicketCard(
            slip, matches, colors, now, legStates, chance, folded, onFold, detail, mood, open,
            title, sub, stateLabel, shortId, rightMain, rightColor, rightSub
        )
        3 -> HeaderCard(
            slip, matches, colors, now, legStates, chance, folded, onFold, detail, mood, open,
            title, sub, stateLabel, shortId, rightMain, rightColor, rightSub
        )
        else -> SkinnedSlipCard(
            style, slip, matches, colors, now, legStates, chance, folded, onFold, detail, mood, open,
            title, sub, stateLabel, shortId, rightMain, rightColor, rightSub
        )
    }
}

// ---------------------------------------------------------------- közös építőelemek

@Composable
private fun StatePill(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(8.dp), color = color) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
        )
    }
}

@Composable
private fun StyledLegRow(leg: SlipLeg, st: LegNow?, matches: List<Match>, colors: AppColorScheme) {
    val m = matches.firstOrNull { it.id == leg.matchId }
    val c = legColor(st, colors)
    val stateText = when {
        leg.voided -> "érvénytelen"
        leg.won == true -> "nyert ✓"
        leg.won == false -> "vesztett ✗"
        m != null && m.homeScore != null && m.awayScore != null && (m.isLive || isFinished(m)) ->
            "${m.homeScore}–${m.awayScore} · ${m.status}"
        else -> m?.status.orEmpty()
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(modifier = Modifier.padding(top = 4.dp).size(10.dp).background(c, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
                color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                leg.market.substringBefore(" (").ifBlank { leg.market } + " · " + leg.outcome,
                color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(odd2(leg.odd), color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            Text(stateText, color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun LegsBlock(slip: Slip, legStates: List<LegNow>, matches: List<Match>, colors: AppColorScheme) {
    slip.legs.forEachIndexed { i, leg ->
        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
        StyledLegRow(leg, legStates.getOrNull(i), matches, colors)
    }
}

@Composable
private fun FooterRow(slip: Slip, colors: AppColorScheme, ruled: Boolean) {
    val win = when (slip.status) {
        SlipStatus.OPEN -> mny(slip.stake * slip.combinedOdd)
        SlipStatus.WON -> "+" + mny(slip.profit ?: 0.0)
        SlipStatus.LOST -> "−" + mny(slip.stake.toDouble())
    }
    val winColor = when (slip.status) {
        SlipStatus.WON -> SGood
        SlipStatus.LOST -> SBad
        else -> colors.primaryText
    }
    if (ruled) Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(colors.primaryText))
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        FooterCell("Tét", mny(slip.stake.toDouble()), colors.primaryText, colors)
        FooterCell("Szorzó", odd2(slip.combinedOdd), colors.primaryText, colors)
        FooterCell(
            if (slip.status == SlipStatus.OPEN) "Nyer" else if (slip.status == SlipStatus.WON) "Nyeremény" else "Veszteség",
            win, winColor, colors
        )
    }
}

@Composable
private fun FooterCell(label: String, value: String, valueColor: Color, colors: AppColorScheme) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = colors.secondaryText, fontSize = 12.sp)
        Spacer(Modifier.width(4.dp))
        Text(value, color = valueColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun NowRow(now: SlipNowResult, chance: Double?, open: Boolean, colors: AppColorScheme) {
    if (open) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FooterCell(
                "Most állás szerint", mny(now.current),
                if (now.current > 0.0) SGood else SBad, colors
            )
            if (chance != null) {
                FooterCell("Esély", String.format(Locale.US, "%.0f", chance * 100.0) + "%", colors.primaryText, colors)
            }
            FooterCell("Még elérhető", mny(now.best), colors.primaryText, colors)
        }
    }
}

/** A "Részletek és műveletek" kapcsoló: alatta a régi, teljes tartalom (jegyzetek, Újra, szerkesztés, kiszállás…). */
@Composable
internal fun DetailsSection(slipId: String, colors: AppColorScheme, detail: @Composable (Modifier) -> Unit) {
    var shown by rememberSaveable(slipId) { mutableStateOf(false) }
    Text(
        if (shown) "Részletek és műveletek ▴" else "Részletek és műveletek ▾",
        modifier = Modifier.fillMaxWidth().clickable { shown = !shown }.padding(top = 12.dp, bottom = 2.dp),
        color = colors.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold
    )
    if (shown) detail(Modifier.padding(top = 4.dp))
}

@Composable
private fun OpenBody(
    slip: Slip, matches: List<Match>, colors: AppColorScheme, now: SlipNowResult, legStates: List<LegNow>,
    chance: Double?, open: Boolean, detail: @Composable (Modifier) -> Unit, ruled: Boolean
) {
    LegsBlock(slip, legStates, matches, colors)
    FooterRow(slip, colors, ruled)
    NowRow(now, chance, open, colors)
    DetailsSection(slip.id, colors, detail)
}

// ---------------------------------------------------------------- H1: chip

@Composable
private fun ChipCard(
    slip: Slip, matches: List<Match>, colors: AppColorScheme, now: SlipNowResult, legStates: List<LegNow>,
    chance: Double?, folded: Boolean, onFold: () -> Unit, detail: @Composable (Modifier) -> Unit,
    mood: Color, open: Boolean, title: String, tag: String, sub: String,
    rightMain: String, rightColor: Color, rightSub: String
) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = colors.cardBackground, shadowElevation = 2.dp) {
        Box(modifier = Modifier.animateContentSize()) {
            Box(modifier = Modifier.matchParentSize()) {
                Box(modifier = Modifier.width(5.dp).fillMaxHeight().background(mood))
            }
            Column(modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
                Row(modifier = Modifier.fillMaxWidth().clickable { onFold() }, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(6.dp), color = colors.chipBackground) {
                                Text(
                                    tag, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1
                                )
                            }
                            FibLevelChip(slip.id, colors.primaryText, Modifier.padding(start = 6.dp))
                            Spacer(Modifier.width(6.dp))
                            if (slip.legs.size > 1) SlipTypeTitle(slip, title, colors.primaryText) else Text(
                                title, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(sub, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                        if (open && chance != null) {
                            Box(modifier = Modifier.padding(top = 7.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(colors.divider)) {
                                Box(modifier = Modifier.fillMaxWidth((if (chance.isNaN()) 0.02f else chance.toFloat()).coerceIn(0.02f, 1f)).height(4.dp).background(mood))
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(rightMain, color = rightColor, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(
                            if (open && chance != null) "esély " + String.format(Locale.US, "%.0f", chance * 100.0) + "%" else rightSub,
                            color = colors.secondaryText, fontSize = 12.sp, maxLines = 1
                        )
                    }
                }
                if (!folded) OpenBody(slip, matches, colors, now, legStates, chance, open, detail, ruled = false)
            }
        }
    }
}

// ---------------------------------------------------------------- H3: jegy

@Composable
private fun TicketCard(
    slip: Slip, matches: List<Match>, colors: AppColorScheme, now: SlipNowResult, legStates: List<LegNow>,
    chance: Double?, folded: Boolean, onFold: () -> Unit, detail: @Composable (Modifier) -> Unit,
    mood: Color, open: Boolean, title: String, sub: String, stateLabel: String, shortId: String,
    rightMain: String, rightColor: Color, rightSub: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground, shadowElevation = if (folded) 1.dp else 4.dp
    ) {
        Column(modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 11.dp)) {
            if (folded) {
                Row(modifier = Modifier.fillMaxWidth().clickable { onFold() }, verticalAlignment = Alignment.CenterVertically) {
                    StatePill(stateLabel, mood)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (slip.legs.size > 1) SlipTypeTitle(slip, title, colors.primaryText) else Text(title, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(sub, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(rightMain, color = rightColor, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text(rightSub, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1)
                    }
                    Text("  ▾", color = colors.secondaryText, fontSize = 12.sp)
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth().clickable { onFold() }.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatePill(stateLabel, mood)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (slip.name ?: shortId) + (slip.tags.firstOrNull()?.let { " · #$it" } ?: ""),
                        color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    FibLevelChip(slip.id, colors.primaryText, Modifier.padding(start = 8.dp))
                    Spacer(Modifier.weight(1f))
                    Text("▴", color = colors.secondaryText, fontSize = 12.sp)
                }
                OpenBody(slip, matches, colors, now, legStates, chance, open, detail, ruled = true)
            }
        }
    }
}

// ---------------------------------------------------------------- H6: színes fejléc

@Composable
private fun HeaderCard(
    slip: Slip, matches: List<Match>, colors: AppColorScheme, now: SlipNowResult, legStates: List<LegNow>,
    chance: Double?, folded: Boolean, onFold: () -> Unit, detail: @Composable (Modifier) -> Unit,
    mood: Color, open: Boolean, title: String, sub: String, stateLabel: String, shortId: String,
    rightMain: String, rightColor: Color, rightSub: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground, shadowElevation = 3.dp
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onFold() }
                    .background(com.example.tippscores.data.local.SlipHeaderColor.resolve(slip.headerColor, mood) ?: mood)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stateLabel, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                    Text(
                        (slip.name ?: shortId) + (slip.tags.firstOrNull()?.let { " · #$it" } ?: ""),
                        color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                FibLevelChip(slip.id, Color.White, Modifier.padding(horizontal = 8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(mny(slip.stake.toDouble()), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    Text(if (folded) "▾" else "▴", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                }
            }
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                if (folded) {
                    Row(modifier = Modifier.fillMaxWidth().clickable { onFold() }, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            if (slip.legs.size > 1) SlipTypeTitle(slip, title, colors.primaryText) else Text(title, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(sub, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(rightMain, color = rightColor, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            Text(rightSub, color = colors.secondaryText, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                } else {
                    OpenBody(slip, matches, colors, now, legStates, chance, open, detail, ruled = false)
                }
            }
        }
    }
}
