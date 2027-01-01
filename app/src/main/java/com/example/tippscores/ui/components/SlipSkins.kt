package com.example.tippscores.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.local.SlipCardStyle
import com.example.tippscores.data.local.SlipHeaderColor
import com.example.tippscores.data.local.SlipLeg
import com.example.tippscores.data.local.SlipStatus
import com.example.tippscores.data.local.TipStore
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.CashOut
import com.example.tippscores.domain.FibSeries
import com.example.tippscores.domain.LegMatch
import com.example.tippscores.domain.LegNow
import com.example.tippscores.domain.SlipNowResult
import com.example.tippscores.ui.theme.AppColorScheme
import com.example.tippscores.ui.theme.CardHomeSettings
import com.example.tippscores.ui.theme.SportStyle
import com.example.tippscores.ui.theme.ThemeSettings
import java.util.Locale

/**
 * Az új szelvénystílusok („skinek”): 4 = Nyugta, 5 = Lottó, 6 = Prémium, 7 = LED, 8 = Minimal, 9 = Idővonal.
 * A 0–3. stílus (Klasszikus, Chip, Jegy, Színes fejléc) érintetlen, a mentett választás is érvényben marad.
 * A színek a téma kártyaszínéből jönnek (sötét módban is olvashatók); a stílus a szerkezetben és a hangsúlyokban tér el.
 */
object SlipSkins {
    const val FIRST = 4
    fun isSkin(style: Int) = style >= FIRST
}

private val SkGood = Color(0xFF15803D)
private val SkBad = Color(0xFFC62828)
private val SkAmber = Color(0xFFFFB000)
private val SkLedBg = Color(0xFF07090D)
private val SkLedLine = Color(0xFF3B3F46)
private val SkLedMuted = Color(0xFF8B93A1)
private val SkLedGreen = Color(0xFF4ADE80)
private val SkLedRed = Color(0xFFF87171)
private val SkTeal = Color(0xFF0F766E)
private val SkBlue = Color(0xFF0369A1)
private val SkNavy = Color(0xFF0F172A)
private val SkGold = Color(0xFFE9B949)

private fun skMoney(v: Double): String = FibSeries.money(v)
private fun skOdd(v: Double): String = String.format(Locale.US, "%.2f", v).replace('.', ',')

// ---------------------------------------------------------------- adatok

/** kind: 0 vár · 1 nyert · 2 élő, jól áll · 3 élő, most nem nyerő · 4 vesztett · 5 érvénytelen */
private class SkLeg(
    val no: Int, val title: String, val market: String, val odd: String,
    val kind: Int, val text: String, val cell: String,
    /** A Csapatszínes stílushoz: a meccs (ha a listában van), és a tipp hétköznapi szövege. */
    val match: Match? = null, val plain: String = "", val score: String = "",
    /** Most nyerő, de a következő gól elviszi. */
    val edge: Boolean = false
)

private fun skMark(kind: Int): String = when (kind) {
    1 -> "✓"
    2, 3 -> "●"
    4 -> "✗"
    5 -> "↩"
    else -> "○"
}

private fun skKindLabel(kind: Int): String = when (kind) {
    1 -> "NYERT"
    2 -> "ÉLŐ · NYERŐ ÁLLÁS"
    3 -> "ÉLŐ · MOST NEM NYERŐ"
    4 -> "VESZTETT"
    5 -> "ÉRVÉNYTELEN"
    else -> "VÁR"
}

private fun skKindColor(kind: Int, muted: Color): Color = when (kind) {
    1, 2 -> SkGood
    3, 4 -> SkBad
    else -> muted
}

private fun skLegOf(i: Int, leg: SlipLeg, st: LegNow?, matches: List<Match>): SkLeg {
    val m = LegMatch.find(leg, matches)
    val h = m?.homeScore
    val a = m?.awayScore
    val score = if (h != null && a != null) "$h–$a" else null
    val fin = m != null && TipStore.isFinishedStatus(m.status)
    val live = m != null && m.isLive
    val kind = when {
        leg.voided -> 5
        leg.won == true -> 1
        leg.won == false -> 4
        st == LegNow.WON -> 1
        st == LegNow.LOST -> 4
        st == LegNow.WINNING -> 2
        st == LegNow.LOSING -> 3
        live -> 2
        else -> 0
    }
    val text = when {
        kind == 5 -> "érvénytelen"
        kind == 1 -> "nyert" + (score?.let { " · $it" } ?: "")
        kind == 4 -> "vesztett" + (score?.let { " · $it" } ?: "")
        (live || fin) && score != null && m != null -> "$score · ${m.status}"
        else -> m?.status.orEmpty()
    }
    return SkLeg(
        no = i + 1,
        title = "${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}",
        market = leg.market.substringBefore(" (").ifBlank { leg.market } + " · " + leg.outcome,
        odd = skOdd(leg.odd),
        kind = kind,
        text = text,
        cell = score ?: m?.status.orEmpty().ifBlank { "–" },
        match = m,
        plain = com.example.tippscores.domain.LegText.of(leg, TeamNames.display(leg.homeTeam), TeamNames.display(leg.awayTeam)),
        score = score?.takeIf { live || fin }.orEmpty(),
        edge = kind == 2 && h != null && a != null && com.example.tippscores.domain.SlipWarn.oneGoalAway(leg.market, leg.outcome, h, a)
    )
}

private class SkData(
    val style: Int,
    val slip: Slip,
    val colors: AppColorScheme,
    val legs: List<SkLeg>,
    val open: Boolean,
    val mood: Color,
    val stateLabel: String,
    val shortId: String,
    val title: String,
    val sub: String,
    val rightMain: String,
    val rightColor: Color,
    val rightSub: String,
    val heroLabel: String,
    val heroValue: String,
    val heroSub: String,
    val chance: Float?,
    val trio: List<Pair<String, String>>,
    val folded: Boolean,
    val onFold: () -> Unit
)

// ---------------------------------------------------------------- kis építőelemek

@Composable
private fun SkText(
    t: String, c: Color, sp: Int, w: FontWeight = FontWeight.Normal, mono: Boolean = false,
    modifier: Modifier = Modifier, letter: Float = 0f, maxLines: Int = Int.MAX_VALUE, align: TextAlign? = null,
    italic: Boolean = false
) {
    Text(
        t, modifier = modifier, color = c, fontSize = sp.sp, fontWeight = w,
        fontStyle = if (italic) FontStyle.Italic else null,
        fontFamily = if (mono) FontFamily.Monospace else null,
        letterSpacing = letter.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = align
    )
}

/** A szelvény címe: több tippnél elöl a színes típus-jelvény (KÖTÉS 8/8, RENDSZER 3/8, TRIXIE…). */
@Composable
private fun SkTitle(d: SkData, ink: Color, sp: Int, upper: Boolean = false, modifier: Modifier = Modifier) {
    val t = if (upper) d.title.uppercase() else d.title
    if (d.slip.legs.size > 1) SlipTypeTitle(d.slip, t, ink, sp, modifier)
    else SkText(t, ink, sp, FontWeight.ExtraBold, maxLines = 1, modifier = modifier)
}

private fun Modifier.skDashed(color: Color): Modifier = drawBehind {
    drawLine(
        color, Offset(0f, size.height), Offset(size.width, size.height),
        strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f))
    )
}

@Composable
private fun SkBar(p: Float, fill: Color, track: Color, h: Int, cells: Int = 0, round: Boolean = false) {
    val sh: Shape = if (round) RoundedCornerShape(50) else RectangleShape
    if (cells > 0) {
        val on = Math.round(p * cells)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (i in 0 until cells) {
                Box(modifier = Modifier.weight(1f).height(h.dp).background(if (i < on) fill else track, sh))
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxWidth().height(h.dp).background(track, sh)) {
            Box(modifier = Modifier.fillMaxWidth(p.coerceIn(0.02f, 1f)).height(h.dp).background(fill, sh))
        }
    }
}

@Composable
private fun SkRing(p: Float, sizeDp: Int, color: Color, track: Color, textColor: Color) {
    Box(modifier = Modifier.size(sizeDp.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sw = 8.dp.toPx()
            val arc = Size(size.width - sw, size.height - sw)
            val tl = Offset(sw / 2f, sw / 2f)
            drawArc(track, 0f, 360f, false, tl, arc, style = Stroke(sw))
            drawArc(color, -90f, 360f * p.coerceIn(0f, 1f), false, tl, arc, style = Stroke(sw, cap = StrokeCap.Round))
        }
        SkText("${Math.round(p * 100)}%", textColor, 15, FontWeight.ExtraBold)
    }
}

@Composable
private fun SkTrio(items: List<Pair<String, String>>, ink: Color, muted: Color, line: Color, mono: Boolean, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        items.forEachIndexed { i, (l, v) ->
            if (i > 0) Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(line))
            Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                SkText(l, muted, 10, FontWeight.Bold, mono, letter = 1f, maxLines = 1)
                SkText(v, ink, 14, FontWeight.ExtraBold, mono, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SkCompactRow(d: SkData, ink: Color, muted: Color, mono: Boolean, lead: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { d.onFold() }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        lead()
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            SkTitle(d, ink, 13)
            SkText(d.sub, muted, 11, FontWeight.Normal, mono, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            SkText(d.rightMain, d.rightColor, 13, FontWeight.ExtraBold, mono, maxLines = 1)
            SkText(d.rightSub, muted, 10, FontWeight.Normal, mono, maxLines = 1)
        }
        SkText("  ▾", muted, 11)
    }
}

// ---------------------------------------------------------------- belépési pont

@Composable
internal fun SkinnedSlipCard(
    style: Int,
    slip: Slip,
    matches: List<Match>,
    colors: AppColorScheme,
    now: SlipNowResult,
    legStates: List<LegNow>,
    chance: Double?,
    folded: Boolean,
    onFold: () -> Unit,
    detail: @Composable (Modifier) -> Unit,
    mood: Color,
    open: Boolean,
    title: String,
    sub: String,
    stateLabel: String,
    shortId: String,
    rightMain: String,
    rightColor: Color,
    rightSub: String
) {
    val p: Float? = if (chance == null || chance.isNaN()) null else chance.toFloat().coerceIn(0f, 1f)
    val cashed = slip.isCashedOut
    val heroLabel = when {
        cashed -> "KISZÁLLÁS"
        slip.status == SlipStatus.WON -> "NYEREMÉNY"
        slip.status == SlipStatus.LOST -> "VESZTESÉG"
        else -> "MÉG ELÉRHETŐ"
    }
    val bind = when {
        slip.isSystem -> "${slip.system}"
        slip.legs.size == 1 -> "Szimpla"
        else -> "Kombi (${slip.legs.size})"
    }
    val legs = remember(slip, matches, legStates) {
        slip.legs.mapIndexed { i, leg -> skLegOf(i, leg, legStates.getOrNull(i), matches) }
    }
    val d = SkData(
        style = style, slip = slip, colors = colors,
        legs = legs,
        open = open, mood = mood, stateLabel = stateLabel, shortId = shortId, title = title, sub = sub,
        rightMain = rightMain, rightColor = rightColor, rightSub = rightSub,
        heroLabel = heroLabel,
        heroValue = if (open) skMoney(now.best) else rightMain,
        heroSub = if (open) "most állás szerint " + skMoney(now.current) else rightSub,
        chance = if (open) p else null,
        trio = listOf("TÉT" to skMoney(slip.stake.toDouble()), "SZORZÓ" to skOdd(slip.combinedOdd), "KÖTÉS" to bind),
        folded = folded, onFold = onFold
    )
    when (style) {
        4 -> SkReceipt(d, detail)
        5 -> SkLotto(d, detail)
        6 -> SkPremium(d, detail)
        7 -> SkLed(d, detail)
        8 -> SkMinimal(d, detail)
        10 -> SkSport(d, detail)
        TEAM_SKIN -> SkTeams(d, detail)
        CARD_SKIN -> SkFootballCard(d, detail)
        else -> SkTimeline(d, detail)
    }
}

// ---------------------------------------------------------------- 4 · Nyugta

@Composable
private fun SkReceipt(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), color = c.cardBackground, shadowElevation = 3.dp) {
        Column(modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (d.folded) {
                SkCompactRow(d, c.primaryText, c.secondaryText, true) {
                    Box(modifier = Modifier.border(1.5.dp, d.mood).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        SkText(d.stateLabel, d.mood, 10, FontWeight.Bold, true, letter = 1f, maxLines = 1)
                    }
                }
            } else {
                val hc = skHc(d)
                val onBand = hc != null
                Column(
                    modifier = Modifier.fillMaxWidth().clickable { d.onFold() }
                        .then(if (hc != null) Modifier.background(hc, RoundedCornerShape(4.dp)).padding(vertical = 10.dp) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SkText("TIPPSCORES", if (onBand) Color.White else c.primaryText, 12, FontWeight.Bold, true, letter = 4f)
                    SkText(skSlipLabel(d), if (onBand) Color.White.copy(alpha = 0.85f) else c.secondaryText, 11, mono = true, modifier = Modifier.padding(top = 3.dp))
                    FibLevelChip(d.slip.id, if (onBand) Color.White else c.primaryText, Modifier.padding(top = 6.dp))
                    Box(modifier = Modifier.padding(top = 10.dp).border(2.dp, if (onBand) Color.White else d.mood).padding(horizontal = 18.dp, vertical = 5.dp)) {
                        SkText(d.stateLabel, if (onBand) Color.White else d.mood, 14, FontWeight.Bold, true, letter = 4f)
                    }
                    SkText("▴", if (onBand) Color.White.copy(alpha = 0.85f) else c.secondaryText, 11, modifier = Modifier.padding(top = 6.dp))
                }
                Box(modifier = Modifier.fillMaxWidth().height(10.dp).skDashed(c.secondaryText))
                d.legs.forEach { l ->
                    Row(
                        modifier = Modifier.fillMaxWidth().skDashed(c.secondaryText).padding(vertical = 9.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        SkText("${l.no}.", c.secondaryText, 12, mono = true, modifier = Modifier.width(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            SkText(l.title, c.primaryText, 13, FontWeight.SemiBold, true)
                            SkText(l.market, c.secondaryText, 11, mono = true)
                            SkText(skMark(l.kind) + " " + l.text, skKindColor(l.kind, c.secondaryText), 11, mono = true)
                        }
                        Spacer(Modifier.width(8.dp))
                        SkText(l.odd, c.primaryText, 14, FontWeight.Bold, true)
                    }
                }
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    d.trio.forEach { (l, v) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            SkText(l, c.secondaryText, 12, mono = true)
                            SkText(v, c.primaryText, 12, FontWeight.Bold, true)
                        }
                    }
                }
                Box(modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(2.dp).background(c.primaryText))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkText(d.heroLabel, c.primaryText, 12, FontWeight.Bold, true)
                        SkText(d.heroSub, c.secondaryText, 10, mono = true)
                    }
                    SkText(d.heroValue, if (d.open) c.primaryText else d.rightColor, 21, FontWeight.Bold, true, maxLines = 1)
                }
                d.chance?.let { p ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        SkText("SZELVÉNY ESÉLYE", c.secondaryText, 11, mono = true)
                        SkText("${Math.round(p * 100)}%", c.primaryText, 11, FontWeight.Bold, true)
                    }
                    Box(modifier = Modifier.padding(top = 4.dp).border(1.dp, c.primaryText)) {
                        SkBar(p, c.primaryText, c.cardBackground, 9)
                    }
                }
                DetailsSection(d.slip.id, c, detail)
            }
        }
    }
}

// ---------------------------------------------------------------- 5 · Lottó

@Composable
private fun SkLotto(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val hc = skHc(d)
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = c.cardBackground,
        border = BorderStroke(2.dp, c.primaryText), shadowElevation = 2.dp
    ) {
        Column(modifier = Modifier.animateContentSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(hc ?: SkNavy).clickable { d.onFold() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkText(
                    skSlipLabel(d) + (d.slip.tags.firstOrNull()?.let { " · #$it" } ?: ""),
                    Color.White, 12, FontWeight.Bold, letter = 1f, modifier = Modifier.weight(1f, fill = false), maxLines = 1
                )
                FibLevelChip(d.slip.id, Color.White, Modifier.padding(start = 10.dp))
                Spacer(Modifier.weight(1f))
                Box(modifier = Modifier.background(if (hc != null) Color.White.copy(alpha = 0.22f) else d.mood, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                    SkText(d.stateLabel, Color.White, 11, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
                }
                SkText(if (d.folded) "  ▾" else "  ▴", Color.White, 12)
            }
            if (d.folded) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { d.onFold() }.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkTitle(d, c.primaryText, 13)
                        SkText(d.sub, c.secondaryText, 11, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        SkText(d.rightMain, d.rightColor, 14, FontWeight.ExtraBold, maxLines = 1)
                        SkText(d.rightSub, c.secondaryText, 10, maxLines = 1)
                    }
                }
            } else {
                d.legs.forEach { l ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bc = skKindColor(l.kind, c.secondaryText)
                        Box(
                            modifier = Modifier.size(26.dp).border(2.dp, if (l.kind == 0) c.secondaryText else bc, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            SkText(if (l.kind == 0) "${l.no}" else skMark(l.kind), bc, 13, FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            SkText(l.title, c.primaryText, 13, FontWeight.Bold)
                            SkText(l.market, c.secondaryText, 11)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            SkText(l.odd, c.primaryText, 15, FontWeight.ExtraBold)
                            SkText(l.text, bc, 11, FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                }
                SkTrio(d.trio, c.primaryText, c.secondaryText, c.divider, false)
                d.chance?.let { p ->
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SkText("SZELVÉNY ESÉLYE", c.secondaryText, 11, FontWeight.Bold, letter = 1f)
                            SkText("${Math.round(p * 100)}%", c.primaryText, 11, FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(5.dp))
                        SkBar(p, c.primaryText, c.divider, 11, cells = 10, round = true)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().background(d.mood.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkText(d.heroLabel, c.primaryText, 12, FontWeight.ExtraBold, letter = 1f)
                        SkText(d.heroSub, c.secondaryText, 11)
                    }
                    SkText(d.heroValue, if (d.open) c.primaryText else d.rightColor, 22, FontWeight.ExtraBold, maxLines = 1)
                }
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                    DetailsSection(d.slip.id, c, detail)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 6 · Prémium

@Composable
private fun SkPremium(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = c.cardBackground, shadowElevation = 4.dp) {
        Column(modifier = Modifier.animateContentSize()) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(skHc(d)?.let { Brush.linearGradient(listOf(it, skDeep(it))) } ?: Brush.linearGradient(listOf(SkTeal, SkBlue)))
                    .clickable { d.onFold() }
                    .padding(horizontal = 16.dp, vertical = if (d.folded) 11.dp else 16.dp)
            ) {
                if (d.folded) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            SkText("TIPPSCORES · ${d.shortId}", Color.White.copy(alpha = 0.85f), 10, FontWeight.Bold, letter = 2f, maxLines = 1)
                            SkTitle(d, Color.White, 14)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            SkText(d.rightMain, Color.White, 15, FontWeight.ExtraBold, maxLines = 1)
                            Box(modifier = Modifier.padding(top = 2.dp).background(Color.White, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 1.dp)) {
                                SkText(d.stateLabel, d.mood, 9, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkText("TIPPSCORES", Color.White.copy(alpha = 0.9f), 11, FontWeight.Bold, letter = 3f, modifier = Modifier.weight(1f))
                        Box(modifier = Modifier.background(Color.White, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                            SkText(d.stateLabel, d.mood, 10, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
                        }
                    }
                    Row(modifier = Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            SkText((if (d.slip.name.isNullOrBlank()) "Szelvény ${d.shortId}" else d.shortId) + " · ${d.heroLabel.lowercase()}", Color.White.copy(alpha = 0.88f), 12, maxLines = 1)
                            SkText(d.heroValue, Color.White, 32, FontWeight.ExtraBold, maxLines = 1)
                            SkText(d.heroSub, Color.White.copy(alpha = 0.88f), 12, maxLines = 1)
                        }
                        d.chance?.let { p -> SkRing(p, 76, Color.White, Color.White.copy(alpha = 0.28f), Color.White) }
                    }
                }
            }
            if (!d.folded) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        d.trio.forEach { (l, v) ->
                            Column(modifier = Modifier.weight(1f).background(c.chipBackground, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 7.dp)) {
                                SkText(l, c.secondaryText, 10, FontWeight.SemiBold, letter = 0.8f, maxLines = 1)
                                SkText(v, c.primaryText, 14, FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                    }
                    d.legs.forEach { l ->
                        val bc = skKindColor(l.kind, c.secondaryText)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(46.dp).background(bc.copy(alpha = 0.14f), RoundedCornerShape(13.dp)),
                                contentAlignment = Alignment.Center
                            ) { SkText(l.cell, bc, 12, FontWeight.ExtraBold, maxLines = 1, align = TextAlign.Center) }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                SkText(l.title, c.primaryText, 14, FontWeight.Bold)
                                SkText(l.market, c.secondaryText, 11)
                                SkText(skMark(l.kind) + " " + skKindLabel(l.kind).lowercase(), bc, 10, FontWeight.SemiBold, maxLines = 1)
                            }
                            Spacer(Modifier.width(8.dp))
                            SkText(l.odd, c.primaryText, 16, FontWeight.ExtraBold)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(10.dp).skDashed(c.divider))
                    DetailsSection(d.slip.id, c, detail)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 7 · LED jelzőtábla

@Composable
private fun SkLed(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val hc = skHc(d)
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = c.cardBackground, shadowElevation = 3.dp) {
        Column(modifier = Modifier.animateContentSize()) {
            Column(
                modifier = Modifier.fillMaxWidth().background(hc?.let { skDeep(it, 0.3f) } ?: SkLedBg).clickable { d.onFold() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SkText("TIPPSCORES · ${d.shortId}", if (hc != null) Color.White else SkAmber, 11, FontWeight.Bold, true, letter = 2f, modifier = Modifier.weight(1f), maxLines = 1)
                    SkText(d.stateLabel + if (d.folded) "  ▾" else "  ▴", if (hc != null) Color.White else d.mood, 11, FontWeight.Bold, true, maxLines = 1)
                }
                if (d.folded) {
                    Row(modifier = Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            SkTitle(d, Color(0xFFE5E7EB), 13)
                            SkText(d.sub, SkLedMuted, 11, mono = true, maxLines = 1)
                        }
                        Spacer(Modifier.width(8.dp))
                        SkText(d.rightMain, SkAmber, 16, FontWeight.Bold, true, maxLines = 1)
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().border(1.dp, SkLedLine)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        SkText(d.heroLabel, SkLedMuted, 10, FontWeight.Bold, true, letter = 2f)
                        SkText(d.heroValue, SkAmber, 34, FontWeight.Bold, true, maxLines = 1)
                        SkText(d.heroSub.uppercase(), SkLedMuted, 11, mono = true, maxLines = 1)
                    }
                    d.chance?.let { p ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            SkText("SZELVÉNY ESÉLYE", SkLedMuted, 10, FontWeight.Bold, true, letter = 2f)
                            SkText("${Math.round(p * 100)}%", SkAmber, 11, FontWeight.Bold, true)
                        }
                        Spacer(Modifier.height(5.dp))
                        SkBar(p, SkAmber, Color(0xFF1B1F26), 12, cells = 20)
                    }
                    Spacer(Modifier.height(6.dp))
                    d.legs.forEach { l ->
                        val lc = when (l.kind) { 1 -> SkLedGreen; 2 -> SkLedGreen; 3, 4 -> SkLedRed; else -> SkLedMuted }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                SkText(l.title, Color(0xFFE5E7EB), 13, FontWeight.Normal, true)
                                SkText(l.market, SkLedMuted, 10, mono = true)
                                SkText(skKindLabel(l.kind), lc, 10, FontWeight.Bold, true)
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.border(1.dp, if (l.kind == 0) SkLedLine else lc).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                SkText(l.cell, if (l.kind == 0) SkLedMuted else if (l.kind == 1) SkAmber else lc, 15, FontWeight.Bold, true, maxLines = 1)
                            }
                            Spacer(Modifier.width(8.dp))
                            SkText(l.odd, SkLedGreen, 15, FontWeight.Bold, true)
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF23262D)))
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        d.trio.forEach { (l, v) -> SkText("$l $v", SkLedMuted, 11, mono = true, maxLines = 1) }
                    }
                }
            }
            if (!d.folded) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                    DetailsSection(d.slip.id, c, detail)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 8 · Minimal

@Composable
private fun SkMinimal(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), color = c.cardBackground,
        border = BorderStroke(1.dp, c.divider), shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.animateContentSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(modifier = Modifier.fillMaxWidth().clickable { d.onFold() }, verticalAlignment = Alignment.CenterVertically) {
                SkText("TIPPSCORES", c.primaryText, 11, FontWeight.Bold, letter = 2f, modifier = Modifier.weight(1f))
                SkText(d.shortId + if (d.folded) "  ▾" else "  ▴", c.secondaryText, 11)
            }
            Box(modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(2.dp).background(skHc(d) ?: c.primaryText))
            if (d.folded) {
                Spacer(Modifier.height(8.dp))
                SkCompactRow(d, c.primaryText, c.secondaryText, false) {
                    SkText(d.stateLabel, d.mood, 10, FontWeight.ExtraBold, letter = 1.2f, maxLines = 1)
                }
            } else {
                SkText(
                    d.stateLabel + " · " + d.trio[2].second, d.mood, 11, FontWeight.ExtraBold, letter = 1.5f,
                    modifier = Modifier.padding(top = 14.dp)
                )
                SkText(d.heroValue, if (d.open) c.primaryText else d.rightColor, 44, FontWeight.ExtraBold, letter = -1f, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                SkText(d.heroLabel.lowercase() + " · " + d.heroSub, c.secondaryText, 12, modifier = Modifier.padding(top = 2.dp))
                d.chance?.let { p ->
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        SkText("SZELVÉNY ESÉLYE", c.primaryText, 10, FontWeight.Bold, letter = 1.5f)
                        SkText("${Math.round(p * 100)}%", c.primaryText, 11, FontWeight.Bold)
                    }
                    Spacer(Modifier.height(5.dp))
                    SkBar(p, c.primaryText, c.divider, 3)
                }
                Box(modifier = Modifier.padding(top = 14.dp).fillMaxWidth().height(1.dp).background(c.primaryText))
                d.legs.forEach { l ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.Top) {
                        SkText("${l.no}", c.secondaryText, 11, modifier = Modifier.width(20.dp).padding(top = 3.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            SkText(l.title, c.primaryText, 15, FontWeight.Bold)
                            SkText(l.market, c.secondaryText, 12)
                            SkText(skKindLabel(l.kind) + (if (l.cell != "–" && l.kind != 0) " · ${l.cell}" else ""), skKindColor(l.kind, c.secondaryText), 10, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
                        }
                        Spacer(Modifier.width(8.dp))
                        SkText(l.odd, c.primaryText, 19, FontWeight.ExtraBold)
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                }
                SkTrio(d.trio, c.primaryText, c.secondaryText, c.divider, false, Modifier.padding(top = 4.dp))
                DetailsSection(d.slip.id, c, detail)
            }
        }
    }
}

// ---------------------------------------------------------------- 9 · Idővonal

@Composable
private fun SkNode(
    fill: Color, ring: Color?, symbol: String, symColor: Color, lineKind: Int, lineColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(modifier = Modifier.width(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(26.dp).background(fill, CircleShape).let { if (ring != null) it.border(2.dp, ring, CircleShape) else it },
                contentAlignment = Alignment.Center
            ) { SkText(symbol, symColor, 13, FontWeight.ExtraBold) }
            if (lineKind != 0) {
                Box(
                    modifier = Modifier.weight(1f).width(3.dp).drawBehind {
                        drawLine(
                            lineColor, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height),
                            strokeWidth = size.width,
                            pathEffect = if (lineKind == 2) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
                        )
                    }
                )
            }
        }
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp, bottom = 12.dp), content = content)
    }
}

@Composable
private fun SkTimeline(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val tl = skHc(d) ?: SkTeal
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = c.cardBackground, shadowElevation = 3.dp) {
        Column(modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().clickable { d.onFold() }, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    SkText("TIPPSCORES · ${d.shortId}", tl, 11, FontWeight.Bold, letter = 2f, maxLines = 1)
                    if (d.folded) SkTitle(d, c.primaryText, 13)
                    SkText(d.sub, c.secondaryText, 11, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Box(modifier = Modifier.background(d.mood.copy(alpha = 0.16f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                        SkText(d.stateLabel, d.mood, 10, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
                    }
                    if (d.folded) SkText(d.rightMain, d.rightColor, 13, FontWeight.ExtraBold, modifier = Modifier.padding(top = 3.dp), maxLines = 1)
                }
                SkText(if (d.folded) "  ▾" else "  ▴", c.secondaryText, 11)
            }
            if (!d.folded) {
                Spacer(Modifier.height(12.dp))
                val dash = c.secondaryText.copy(alpha = 0.45f)
                SkNode(tl.copy(alpha = 0.16f), null, "+", tl, 2, dash) {
                    SkText("TÉT", c.secondaryText, 10, FontWeight.Bold, letter = 1.5f)
                    SkText(d.trio[0].second, c.primaryText, 17, FontWeight.ExtraBold)
                }
                d.legs.forEach { l ->
                    val bc = skKindColor(l.kind, c.secondaryText)
                    SkNode(
                        if (l.kind == 0) c.chipBackground else bc.copy(alpha = 0.16f),
                        if (l.kind == 0) c.secondaryText.copy(alpha = 0.5f) else null,
                        skMark(l.kind), bc, 2, if (l.kind == 1) tl else dash
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().background(c.chipBackground, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                SkText(l.title, c.primaryText, 14, FontWeight.Bold, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                SkText(l.odd, c.primaryText, 15, FontWeight.ExtraBold)
                            }
                            SkText(l.market, c.secondaryText, 11)
                            SkText(skMark(l.kind) + " " + l.text.ifBlank { skKindLabel(l.kind).lowercase() }, bc, 11, FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                SkNode(Color.Transparent, SkGold, "+", Color(0xFFB45309), 0, dash) {
                    SkText(d.heroLabel, c.secondaryText, 10, FontWeight.Bold, letter = 1.5f)
                    SkText(d.heroValue, if (d.open) c.primaryText else d.rightColor, 28, FontWeight.ExtraBold, maxLines = 1)
                    SkText(
                        d.heroSub + (d.chance?.let { " · esély ${Math.round(it * 100)}%" } ?: ""),
                        c.secondaryText, 12
                    )
                }
                DetailsSection(d.slip.id, c, detail)
            }
        }
    }
}

// ---------------------------------------------------------------- 10 · Sportos

@Composable
private fun SkSport(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val hc = skHc(d)
    val head = hc ?: CardHomeSettings.palette.dark
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(4.dp), color = c.cardBackground,
        border = BorderStroke(1.dp, c.divider), shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.animateContentSize().drawWithContent {
                drawContent()
                // állapotszínű csík a kártya bal szélén (a tartalom fölé rajzolva)
                drawRect(d.mood, size = Size(5.dp.toPx(), size.height))
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().background(head).clickable { d.onFold() }
                    .padding(start = 17.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkText(
                    skSlipLabel(d) + (d.slip.tags.firstOrNull()?.let { " · #$it" } ?: ""),
                    Color.White, 12, FontWeight.ExtraBold, letter = 1f, modifier = Modifier.weight(1f, fill = false), maxLines = 1, italic = true
                )
                FibLevelChip(d.slip.id, Color.White, Modifier.padding(start = 10.dp))
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .background(if (hc != null) Color.White.copy(alpha = 0.22f) else d.mood, SportStyle.slant)
                        .padding(horizontal = 12.dp, vertical = 3.dp)
                ) {
                    SkText(d.stateLabel.uppercase(), Color.White, 10, FontWeight.ExtraBold, letter = 1f, maxLines = 1, italic = true)
                }
                SkText(if (d.folded) "  ▾" else "  ▴", Color.White, 12)
            }
            if (d.folded) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { d.onFold() }
                        .padding(start = 17.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkTitle(d, c.primaryText, 13)
                        SkText(d.sub, c.secondaryText, 11, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        SkText(d.rightMain, d.rightColor, 15, FontWeight.ExtraBold, maxLines = 1, italic = true)
                        SkText(d.rightSub, c.secondaryText, 10, maxLines = 1)
                    }
                }
            } else {
                d.legs.forEach { l ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 17.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val bc = skKindColor(l.kind, c.secondaryText)
                        Box(
                            modifier = Modifier.size(width = 30.dp, height = 24.dp).border(2.dp, if (l.kind == 0) c.secondaryText else bc, SportStyle.slant),
                            contentAlignment = Alignment.Center
                        ) {
                            SkText(if (l.kind == 0) "${l.no}" else skMark(l.kind), bc, 12, FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            SkText(l.title.uppercase(), c.primaryText, 12, FontWeight.ExtraBold)
                            SkText(l.market, c.secondaryText, 11)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            SkText(l.odd, c.primaryText, 15, FontWeight.ExtraBold, italic = true)
                            SkText(l.text, bc, 11, FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                }
                SkTrio(d.trio, c.primaryText, c.secondaryText, c.divider, false)
                d.chance?.let { p ->
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                    Column(modifier = Modifier.padding(start = 17.dp, end = 12.dp, top = 9.dp, bottom = 9.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SkText("SZELVÉNY ESÉLYE", c.secondaryText, 11, FontWeight.Bold, letter = 1f)
                            SkText("${Math.round(p * 100)}%", c.primaryText, 11, FontWeight.ExtraBold, italic = true)
                        }
                        Spacer(Modifier.height(5.dp))
                        SkBar(p, c.primaryText, c.divider, 8, cells = 10)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().background(d.mood.copy(alpha = 0.14f))
                        .padding(start = 17.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        SkText(d.heroLabel, c.primaryText, 12, FontWeight.ExtraBold, letter = 1f)
                        SkText(d.heroSub, c.secondaryText, 11)
                    }
                    SkText(d.heroValue, if (d.open) c.primaryText else d.rightColor, 22, FontWeight.ExtraBold, maxLines = 1, italic = true)
                }
                Column(modifier = Modifier.padding(start = 17.dp, end = 12.dp, top = 2.dp, bottom = 0.dp)) {
                    DetailsSection(d.slip.id, c, detail)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- 11 · Csapatszínes

@Composable
private fun SkTeams(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val live = d.legs.any { it.kind == 2 || it.kind == 3 }
    val stub = skHc(d) ?: when {
        d.slip.isCashedOut -> Color(0xFF64748B)
        d.slip.status == SlipStatus.WON -> Color(0xFF15803D)
        d.slip.status == SlipStatus.LOST -> Color(0xFFB4323D)
        live -> PageTone.GOLD
        else -> Color(0xFF1F4A39)
    }
    val head = when {
        !d.open -> d.stateLabel.lowercase().replaceFirstChar { it.uppercase() }
        live -> "Most megy"
        d.legs.any { it.kind == 1 } -> "Folyamatban"
        else -> "Még nem kezdődött"
    }
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = c.cardBackground, shadowElevation = 1.dp) {
        Column(modifier = Modifier.animateContentSize()) {
            Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable { d.onFold() }) {
                Column(modifier = Modifier.weight(1f).padding(start = 13.dp, end = 2.dp, top = 11.dp, bottom = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Az élő jelzés akkor is látszik, ha a szelvénynek saját fejlécszíne van
                        if (live) {
                            Box(Modifier.padding(end = 8.dp).background(PageTone.GOLD, SportStyle.slant).padding(horizontal = 10.dp, vertical = 2.dp)) {
                                SkText("ÉLŐ", PageTone.NIGHT, 12, FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                        SkText((d.slip.name?.takeIf { it.isNotBlank() } ?: head) + if (d.folded) "  ▾" else "  ▴", c.primaryText, 13, FontWeight.Bold, maxLines = 1)
                    }
                    val shown = if (d.folded) d.legs.take(3) else d.legs
                    shown.forEach { l ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            TeamFlag(l.match)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                SkText(l.plain, c.primaryText, 14, FontWeight.Bold, maxLines = 2)
                                SkText(l.title, c.secondaryText, 12, maxLines = if (d.folded) 1 else 2)
                                if (l.edge) SkText("még egy gól elviszi", if (c.isDark) PageTone.GOLD else Color(0xFF9A5B00), 12, FontWeight.Bold, maxLines = 1)
                            }
                            val mark = if (l.kind == 1 || l.kind == 4 || l.kind == 5) skMark(l.kind) else ""
                            val right = listOf(l.score.ifBlank { if (l.kind == 0) l.text.takeIf { it.length <= 6 }.orEmpty() else "" }, mark).filter { it.isNotBlank() }.joinToString(" ")
                            if (right.isNotEmpty()) SkText(right, if (l.kind == 0) c.secondaryText else if (l.edge) (if (c.isDark) PageTone.GOLD else Color(0xFF9A5B00)) else skKindColor(l.kind, c.secondaryText), 13, FontWeight.ExtraBold, modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                        }
                    }
                    if (shown.size < d.legs.size) SkText("és még ${d.legs.size - shown.size} tipp", c.secondaryText, 12, modifier = Modifier.padding(top = 8.dp))
                }
                TicketStub(
                    skOdd(d.slip.combinedOdd), skMoney(d.slip.stake.toDouble()), if (d.open) skMoney(d.slip.stake * d.slip.combinedOdd) else d.rightMain, stub,
                    Modifier.width(124.dp).fillMaxHeight()
                )
            }
            if (!d.folded) {
                Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                    d.chance?.let { p ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SkText("A szelvény esélye", c.secondaryText, 13)
                            SkText("${Math.round(p * 100)}%", c.primaryText, 13, FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.height(5.dp))
                        SkBar(p, c.primaryText, c.divider, 8)
                    }
                    if (d.open) SkText(d.heroSub.replaceFirstChar { it.uppercase() }, c.secondaryText, 13, modifier = Modifier.padding(top = 8.dp))
                    DetailsSection(d.slip.id, c, detail)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- stílusválasztó (a Szelvény és a Fibonacci nézetben is)

@Composable
fun SlipCardStylePicker(colors: AppColorScheme) {
    val ctx = LocalContext.current
    remember { SlipHeaderColor.load(ctx); 0 }
    var colorDialog by remember { mutableStateOf(false) }
    if (colorDialog) SlipHeaderColorDialog(colors = colors, onDismiss = { colorDialog = false })
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.clickable { colorDialog = true },
            shape = RoundedCornerShape(10.dp),
            color = colors.chipBackground
        ) {
            Text(
                "🎨 Fejléc",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
            )
        }
        SkText("Kártya:", colors.secondaryText, 11)
        // A Csapatszínes elöl van, mert a sor végén elveszett; a mentett sorszámok nem változnak
        (listOf(0, TEAM_SKIN) + SlipCardStyle.NAMES.indices.filter { it != 0 && it != TEAM_SKIN }).forEach { idx ->
            val name = SlipCardStyle.NAMES[idx]
            val sel = SlipCardStyle.style == idx
            Surface(
                modifier = Modifier.clickable { SlipCardStyle.set(ctx, idx) },
                shape = RoundedCornerShape(10.dp),
                color = if (sel) Color(0xFF2563EB) else colors.chipBackground
            ) {
                Text(
                    name,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    color = if (sel) Color.White else colors.primaryText,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1
                )
            }
        }
    }
}

// ---------------------------------------------------------------- készülő szelvény (építő) – keret, cím, tipp-sorok

@Composable
fun SlipBuilderSurface(colors: AppColorScheme, content: @Composable () -> Unit) {
    val st = SlipCardStyle.style
    when (st) {
        4 -> Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), color = colors.cardBackground, shadowElevation = 4.dp, content = content)
        5 -> Surface(
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = colors.cardBackground,
            border = BorderStroke(2.dp, colors.primaryText), shadowElevation = 2.dp, content = content
        )
        6 -> Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = colors.cardBackground, shadowElevation = 5.dp, content = content)
        7 -> Surface(
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = colors.cardBackground,
            border = BorderStroke(2.dp, SkAmber), shadowElevation = 3.dp, content = content
        )
        8 -> Surface(
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp), color = colors.cardBackground,
            border = BorderStroke(1.dp, colors.divider), shadowElevation = 0.dp, content = content
        )
        9 -> Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = colors.cardBackground, shadowElevation = 3.dp, content = content)
        TEAM_SKIN -> Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp), color = colors.cardBackground, shadowElevation = 2.dp, content = content)
        else -> Surface(modifier = Modifier.fillMaxWidth(), shape = TicketEdgeShape(), color = colors.cardBackground, shadowElevation = 5.dp, content = content)
    }
}

@Composable
fun SlipBuilderTitle(title: String, right: String, colors: AppColorScheme) {
    val st = SlipCardStyle.style
    if (st < SlipSkins.FIRST) {
        TicketTitle(title = title, right = right, colors = colors)
        return
    }
    val rowMod = Modifier.fillMaxWidth()
    when (st) {
        4 -> Column(modifier = rowMod, horizontalAlignment = Alignment.CenterHorizontally) {
            SkText("TIPPSCORES", colors.primaryText, 12, FontWeight.Bold, true, letter = 4f)
            Box(modifier = Modifier.padding(top = 8.dp).border(1.5.dp, colors.secondaryText).padding(horizontal = 14.dp, vertical = 4.dp)) {
                SkText(right.uppercase(), colors.secondaryText, 12, FontWeight.Bold, true, letter = 3f)
            }
        }
        5 -> Row(modifier = rowMod.background(SkNavy).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SkText("KÉSZÜLŐ SZELVÉNY", Color.White, 12, FontWeight.Bold, letter = 1f, modifier = Modifier.weight(1f))
            Box(modifier = Modifier.background(Color(0xFF475569), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                SkText(right, Color.White, 11, FontWeight.ExtraBold, maxLines = 1)
            }
        }
        6 -> Row(
            modifier = rowMod.background(Brush.linearGradient(listOf(SkTeal, SkBlue)), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkText("TIPPSCORES", Color.White, 11, FontWeight.Bold, letter = 3f, modifier = Modifier.weight(1f))
            SkText(right, Color.White, 11, FontWeight.ExtraBold, maxLines = 1)
        }
        7 -> Row(
            modifier = rowMod.background(SkLedBg, RoundedCornerShape(6.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkText("TIPPSCORES", SkAmber, 11, FontWeight.Bold, true, letter = 2f, modifier = Modifier.weight(1f))
            SkText(right.uppercase(), SkLedMuted, 11, FontWeight.Bold, true, maxLines = 1)
        }
        8 -> Column(modifier = rowMod) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SkText("TIPPSCORES", colors.primaryText, 11, FontWeight.Bold, letter = 2f, modifier = Modifier.weight(1f))
                SkText(right.uppercase(), colors.secondaryText, 11, FontWeight.Bold, letter = 1f, maxLines = 1)
            }
            Box(modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(2.dp).background(colors.primaryText))
        }
        else -> Row(modifier = rowMod, verticalAlignment = Alignment.CenterVertically) {
            SkText("TIPPSCORES", SkTeal, 11, FontWeight.Bold, letter = 2f, modifier = Modifier.weight(1f))
            Box(modifier = Modifier.background(colors.chipBackground, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)) {
                SkText(right, colors.secondaryText, 11, FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }
}

@Composable
fun SlipBuilderLegRow(
    index: Int, leg: SlipLeg, matches: List<Match>, colors: AppColorScheme, onRemove: (() -> Unit)?
) {
    val st = SlipCardStyle.style
    if (st < SlipSkins.FIRST) {
        TicketLegRow(index = index, leg = leg, matches = matches, colors = colors, onRemove = onRemove)
        return
    }
    val l = skLegOf(index - 1, leg, null, matches)
    val mono = st == 4 || st == 7
    val ink = colors.primaryText
    val muted = colors.secondaryText
    Row(
        modifier = Modifier.fillMaxWidth().let { if (st == 4) it.skDashed(muted) else it }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        when (st) {
            5 -> Box(modifier = Modifier.padding(top = 2.dp).size(26.dp).border(2.dp, ink, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                SkText("$index", ink, 13, FontWeight.ExtraBold)
            }
            6, 9 -> Box(modifier = Modifier.padding(top = 2.dp).size(28.dp).background(SkTeal.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                SkText("$index", SkTeal, 12, FontWeight.ExtraBold)
            }
            else -> SkText("$index.", muted, 12, mono = mono, modifier = Modifier.width(24.dp).padding(top = 2.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            SkText(l.title, ink, 13, FontWeight.Bold, mono)
            SkText(l.market, muted, 11, mono = mono)
            if (l.text.isNotBlank()) SkText(l.text, muted, 10, mono = mono, maxLines = 1)
        }
        Spacer(Modifier.width(6.dp))
        SkText(l.odd, if (st == 7) SkGood else ink, 15, FontWeight.ExtraBold, mono)
        if (onRemove != null) {
            Box(modifier = Modifier.size(44.dp).clickable { onRemove() }, contentAlignment = Alignment.Center) {
                SkText("✕", muted, 16, FontWeight.Bold)
            }
        }
    }
}

// ---------------------------------------------------------------- Fibonacci sorozat-fej: szint-címke a választott stílusban

@Composable
fun SlipSkinLevelTag(style: Int, level: Int, color: Color, modifier: Modifier = Modifier) {
    val t = "$level. SZINT"
    when (style) {
        4 -> Box(modifier = modifier.border(1.5.dp, color).padding(horizontal = 6.dp, vertical = 2.dp)) {
            SkText(t, color, 10, FontWeight.Bold, true, letter = 1f, maxLines = 1)
        }
        5 -> Box(modifier = modifier.background(SkNavy, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) {
            SkText(t, Color.White, 10, FontWeight.ExtraBold, letter = 1f, maxLines = 1)
        }
        6 -> Box(modifier = modifier.background(Brush.linearGradient(listOf(SkTeal, SkBlue)), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 3.dp)) {
            SkText(t, Color.White, 10, FontWeight.ExtraBold, maxLines = 1)
        }
        7 -> Box(modifier = modifier.background(SkLedBg, RoundedCornerShape(4.dp)).padding(horizontal = 7.dp, vertical = 3.dp)) {
            SkText(t, SkAmber, 10, FontWeight.Bold, true, letter = 1f, maxLines = 1)
        }
        8 -> SkText(t, color, 10, FontWeight.ExtraBold, letter = 1.2f, modifier = modifier, maxLines = 1)
        else -> Box(modifier = modifier.size(26.dp).background(color.copy(alpha = 0.18f), CircleShape).border(2.dp, color, CircleShape), contentAlignment = Alignment.Center) {
            SkText("$level", color, 11, FontWeight.ExtraBold)
        }
    }
}

// ---------------------------------------------------------------- készülő szelvény: alsó rész (tét-chipek, mezők, gombok, linkek)

/** Az aktuális stílus kiemelő színe a készülő szelvény alsó részén (a klasszikus stílusoknál a megadott [classic]). */
@Composable
fun slipSkinLink(colors: AppColorScheme, classic: Color): Color = when (SlipCardStyle.style) {
    4, 5, 8, 10, TEAM_SKIN -> colors.primaryText
    6, 9 -> SkTeal
    7 -> Color(0xFFB45309)
    else -> classic
}

@Composable
fun slipSkinFieldShape(): Shape = when (SlipCardStyle.style) {
    4 -> RoundedCornerShape(2.dp)
    5 -> RoundedCornerShape(12.dp)
    8 -> RectangleShape
    6, 9 -> RoundedCornerShape(14.dp)
    7 -> RoundedCornerShape(6.dp)
    10 -> RoundedCornerShape(4.dp)
    TEAM_SKIN -> RoundedCornerShape(10.dp)
    else -> OutlinedTextFieldDefaults.shape
}

@Composable
fun slipSkinFieldColors(colors: AppColorScheme): TextFieldColors {
    val st = SlipCardStyle.style
    if (st < SlipSkins.FIRST) return OutlinedTextFieldDefaults.colors()
    val a = slipSkinLink(colors, colors.primaryText)
    val idle = if (st == 5) colors.primaryText else if (st == 7) SkAmber.copy(alpha = 0.7f) else colors.secondaryText.copy(alpha = 0.55f)
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = a, unfocusedBorderColor = idle, focusedLabelColor = a, cursorColor = a
    )
}

@Composable
fun SlipSkinStakeChips(amounts: List<Int>, stake: Int, colors: AppColorScheme, onPick: (Int) -> Unit) {
    val st = SlipCardStyle.style
    val ink = colors.primaryText
    val fill: Color = when (st) {
        5 -> SkNavy
        6, 9 -> SkTeal
        7 -> SkAmber
        else -> ink
    }
    val onFill: Color = when (st) {
        7 -> SkLedBg
        4, 8 -> colors.cardBackground
        else -> Color.White
    }
    val shape: Shape = when (st) {
        4 -> RoundedCornerShape(2.dp)
        5 -> RoundedCornerShape(12.dp)
        8 -> RectangleShape
        6, 9 -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(4.dp)
    }
    val bw = if (st == 5) 2.dp else if (st == 8) 1.dp else 1.5.dp
    val bc = if (st == 6 || st == 9) colors.divider else if (st == 7) SkLedLine else ink
    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        amounts.forEach { amount ->
            val sel = stake == amount
            Surface(
                modifier = Modifier.weight(1f).height(44.dp).clickable { onPick(amount) },
                shape = shape,
                color = if (sel) fill else Color.Transparent,
                border = BorderStroke(bw, if (sel) fill else bc)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    SkText(
                        if (amount >= 1000) "${amount / 1000}e" else "$amount",
                        if (sel) onFill else ink, 13, FontWeight.ExtraBold, mono = st == 4 || st == 7
                    )
                }
            }
        }
    }
}

/** Rögzítés és Törlés a stílus szerint. */
@Composable
fun SlipSkinActions(label: String, enabled: Boolean, colors: AppColorScheme, onClear: () -> Unit, onPlace: () -> Unit) {
    val st = SlipCardStyle.style
    val mono = st == 4 || st == 7
    val upper = st == 4 || st == 5 || st == 7
    val shape: Shape = when (st) {
        4 -> RoundedCornerShape(2.dp)
        5 -> RoundedCornerShape(14.dp)
        8 -> RectangleShape
        6, 9 -> RoundedCornerShape(16.dp)
        else -> RoundedCornerShape(6.dp)
    }
    val txt = if (upper) label.uppercase() else label
    val onFill: Color = when (st) {
        7 -> SkLedBg
        4, 8 -> colors.cardBackground
        else -> Color.White
    }
    val bgBrush: Brush = when {
        !enabled -> Brush.linearGradient(listOf(colors.chipBackground, colors.chipBackground))
        st == 6 -> Brush.linearGradient(listOf(SkTeal, SkBlue))
        st == 5 -> Brush.linearGradient(listOf(SkNavy, SkNavy))
        st == 7 -> Brush.linearGradient(listOf(SkAmber, SkAmber))
        st == 9 -> Brush.linearGradient(listOf(SkTeal, SkTeal))
        else -> Brush.linearGradient(listOf(colors.primaryText, colors.primaryText))
    }
    Box(
        modifier = Modifier.fillMaxWidth().height(54.dp).clip(shape).background(bgBrush)
            .clickable(enabled = enabled) { onPlace() },
        contentAlignment = Alignment.Center
    ) {
        SkText(
            txt, if (enabled) onFill else colors.tertiaryText, if (st == 8) 15 else 14, FontWeight.ExtraBold, mono,
            letter = if (upper) 1.2f else 0f, maxLines = 1, align = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
    Spacer(Modifier.height(8.dp))
    val red = Color(0xFFB91C1C)
    if (st == 8) {
        Box(modifier = Modifier.fillMaxWidth().height(44.dp).clickable { onClear() }, contentAlignment = Alignment.Center) {
            SkText("Törlés", red, 13, FontWeight.Bold)
        }
    } else {
        Box(
            modifier = Modifier.fillMaxWidth().height(44.dp).clip(shape)
                .border(if (st == 5) 2.dp else 1.5.dp, red, shape).clickable { onClear() },
            contentAlignment = Alignment.Center
        ) {
            SkText(if (upper) "TÖRLÉS" else "Törlés", red, 13, FontWeight.ExtraBold, mono, letter = if (upper) 1.2f else 0f)
        }
    }
}

// ---------------------------------------------------------------- panelek és a rögzítés-megerősítő ablak

/** Panel-keret (asszisztens, rendszerfogadás, Fibonacci-sor): a klasszikus stílusoknál a megadott alak és szín, az újaknál a stílusé. */
@Composable
fun SlipSkinPanel(
    colors: AppColorScheme,
    classicShape: Shape,
    classicColor: Color,
    modifier: Modifier = Modifier.fillMaxWidth(),
    classicBorder: BorderStroke? = null,
    content: @Composable () -> Unit
) {
    when (SlipCardStyle.style) {
        4 -> Surface(
            modifier = modifier, shape = RoundedCornerShape(2.dp), color = Color.Transparent,
            border = classicBorder ?: BorderStroke(1.5.dp, colors.secondaryText), content = content
        )
        5 -> Surface(
            modifier = modifier, shape = RoundedCornerShape(14.dp), color = colors.cardBackground,
            border = classicBorder ?: BorderStroke(2.dp, colors.primaryText), content = content
        )
        6, 9 -> Surface(
            modifier = modifier, shape = RoundedCornerShape(16.dp), color = colors.chipBackground,
            border = classicBorder, content = content
        )
        7 -> Surface(
            modifier = modifier, shape = RoundedCornerShape(6.dp), color = Color.Transparent,
            border = classicBorder ?: BorderStroke(1.dp, SkAmber.copy(alpha = 0.7f)), content = content
        )
        8 -> Surface(
            modifier = modifier, shape = RectangleShape, color = Color.Transparent,
            border = classicBorder ?: BorderStroke(1.dp, colors.divider), content = content
        )
        else -> Surface(modifier = modifier, shape = classicShape, color = classicColor, border = classicBorder, content = content)
    }
}

@Composable
fun slipSkinDialogShape(): Shape = when (SlipCardStyle.style) {
    4 -> RoundedCornerShape(4.dp)
    5 -> RoundedCornerShape(20.dp)
    8 -> RectangleShape
    6, 9 -> RoundedCornerShape(24.dp)
    7 -> RoundedCornerShape(8.dp)
    else -> AlertDialogDefaults.shape
}

/** Monospace betű a Nyugta és a LED stílusnál. */
fun slipSkinFont(): FontFamily? = if (SlipCardStyle.style == 4 || SlipCardStyle.style == 7) FontFamily.Monospace else null

// ---------------------------------------------------------------- közös segédek a régi elemek stílus-ágaihoz

fun skinOn(): Boolean = SlipCardStyle.style >= SlipSkins.FIRST

/** Az új stílusok kis sugarú alakja (a klasszikus stílusoknál a megadott alak). */
fun skinShape(classic: Shape): Shape = when (SlipCardStyle.style) {
    4 -> RoundedCornerShape(2.dp)
    5 -> RoundedCornerShape(12.dp)
    8 -> RectangleShape
    6, 9 -> RoundedCornerShape(14.dp)
    7 -> RoundedCornerShape(6.dp)
    10 -> RoundedCornerShape(4.dp)
    TEAM_SKIN -> RoundedCornerShape(10.dp)
    else -> classic
}

/** Kiemelő szín: az új stílusoknál a stílusé, egyébként a megadott (téma) szín. */
fun skinAccent(classic: Color, colors: AppColorScheme?): Color = when (SlipCardStyle.style) {
    4, 5, 8, 10, TEAM_SKIN -> colors?.primaryText ?: classic
    6, 9 -> SkTeal
    7 -> Color(0xFFB45309)
    else -> classic
}

/** A [skinAccent]-re kerülő szöveg színe. */
fun skinOnAccent(colors: AppColorScheme): Color = when (SlipCardStyle.style) {
    4, 5, 8, 10, TEAM_SKIN -> colors.cardBackground
    else -> Color.White
}

/** A készülő szelvény felső (sötét) kártyájának háttere az új stílusoknál. */
fun skinHeroBrush(classic: Brush): Brush = when (SlipCardStyle.style) {
    4 -> Brush.verticalGradient(listOf(Color(0xFF111111), Color(0xFF2B2B2B)))
    5 -> Brush.linearGradient(listOf(SkNavy, SkNavy))
    TEAM_SKIN -> Brush.linearGradient(listOf(PageTone.NIGHT, PageTone.NIGHT))
    10 -> CardHomeSettings.palette.dark.let { Brush.linearGradient(listOf(it, it)) }
    6 -> Brush.linearGradient(listOf(SkTeal, SkBlue))
    7 -> Brush.linearGradient(listOf(SkLedBg, SkLedBg))
    8 -> Brush.linearGradient(listOf(Color(0xFF111111), Color(0xFF111111)))
    9 -> Brush.linearGradient(listOf(SkTeal, Color(0xFF115E59)))
    else -> classic
}

fun skinHeroShape(classic: Shape): Shape = when (SlipCardStyle.style) {
    4 -> RoundedCornerShape(6.dp)
    5 -> RoundedCornerShape(14.dp)
    8 -> RectangleShape
    10 -> RoundedCornerShape(4.dp)
    TEAM_SKIN -> RoundedCornerShape(10.dp)
    6 -> RoundedCornerShape(22.dp)
    7 -> RoundedCornerShape(8.dp)
    9 -> RoundedCornerShape(20.dp)
    else -> classic
}

/** A TicketTotals új stílusú változata: három csempe (kötés / szorzó / tét) és a nyeremény-sor. */
@Composable
fun SkinTotals(
    combinedOdd: Double, stake: Int, legCount: Int, bindingLabel: String?,
    possibleLabel: String, possibleValue: String, colors: AppColorScheme
) {
    val st = SlipCardStyle.style
    val mono = st == 4 || st == 7
    val bind = bindingLabel ?: when {
        legCount <= 0 -> "–"
        legCount == 1 -> "Egyes"
        else -> "Kombi ($legCount)"
    }
    val valueColor = when {
        possibleValue.startsWith("+") -> SkGood
        possibleValue.startsWith("−") -> SkBad
        else -> colors.primaryText
    }
    SlipSkinPanel(colors, RoundedCornerShape(12.dp), colors.chipBackground, Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column {
            SkTrio(
                listOf("KÖTÉS" to bind, "SZORZÓ" to skOdd(combinedOdd), "TÉT" to skMoney(stake.toDouble())),
                colors.primaryText, colors.secondaryText, colors.divider, mono
            )
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.divider))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkText(possibleLabel.uppercase(), colors.secondaryText, 11, FontWeight.Bold, mono, letter = 1f, modifier = Modifier.weight(1f), maxLines = 1)
                SkText(possibleValue, valueColor, 20, FontWeight.ExtraBold, mono, maxLines = 1)
            }
        }
    }
}

/** A leadott szelvény kártyájának „Részletek” felső része az új stílusoknál: csak az, ami a kártyán még nincs rajta. */
@Composable
fun SkinSummaryBlock(slip: Slip, matches: List<Match>, now: SlipNowResult, next: NextEvent, colors: AppColorScheme) {
    val mono = slipSkinFont() != null
    val muted = colors.secondaryText
    val open = slip.status == SlipStatus.OPEN
    if (slip.isCashedOut) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SkText("Kiszálláskor kifizetve", muted, 12, mono = mono)
            SkText(skMoney(slip.cashOut ?: 0.0), colors.primaryText, 12, FontWeight.ExtraBold, mono)
        }
    }
    if (!open) return
    if (next.liveCount > 0) SkText("● ${next.liveCount} láb élőben", SkBad, 11, FontWeight.SemiBold, mono, modifier = Modifier.padding(top = 2.dp))
    next.nextText?.let { SkText("⏱ $it", muted, 11, mono = mono, modifier = Modifier.padding(top = 2.dp)) }
    next.endText?.let { SkText("🏁 $it", muted, 11, mono = mono, modifier = Modifier.padding(top = 2.dp)) }
    next.overdueText?.let { SkText("⏳ $it", muted, 11, mono = mono, modifier = Modifier.padding(top = 2.dp)) }
    if (slip.isSystem) {
        val alive = com.example.tippscores.domain.SystemBets.aliveBets(slip.legs.map { it.won == false }, slip.systemSizes, slip.bankerMask)
        SkText(
            "Életben lévő fogadások: $alive / ${slip.betCount}", if (alive > 0) SkGood else SkBad, 11,
            FontWeight.SemiBold, mono, modifier = Modifier.padding(top = 2.dp)
        )
    }
    val states = legNowStates(slip, matches)
    val cash = CashOut.estimate(slip, states)
    if (cash != null && !slip.isSystem) {
        val wonLegs = states.count { it == LegNow.WON }
        val losingLegs = states.count { it == LegNow.LOSING }
        val full = slip.stake * slip.combinedOdd
        val hint: Pair<String, Color>? = when {
            wonLegs >= 1 && losingLegs == 0 && cash >= slip.stake * 1.2 && cash >= full * 0.45 ->
                "Megfontolható a kiszállás: becsült ${skMoney(cash)} (tét: ${skMoney(slip.stake.toDouble())}). Nézd meg az iroda ajánlatát!" to SkGood
            wonLegs >= 1 && losingLegs >= 1 && cash >= slip.stake * 0.5 ->
                "$losingLegs láb vesztésre áll: becsült kiszállás ${skMoney(cash)}. Ha az iroda ennyit ad, érdemes mérlegelni." to Color(0xFFB45309)
            else -> null
        }
        hint?.let { (text, c) ->
            SlipSkinPanel(colors, RoundedCornerShape(10.dp), c.copy(alpha = 0.12f), Modifier.fillMaxWidth().padding(top = 8.dp)) {
                SkText(text, c, 11, FontWeight.SemiBold, mono, modifier = Modifier.padding(10.dp))
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            SkText("Becsült cash-out", muted, 12, mono = mono)
            SkText(skMoney(cash), Color(0xFFB45309), 12, FontWeight.ExtraBold, mono)
        }
        SkText(
            "Az esélyekből és az élő állásból számolt becslés iroda-szerű levonással; az iroda tényleges ajánlata eltérhet.",
            colors.tertiaryText, 9, mono = mono
        )
    }
}


/** A fejléc választott színe (a szelvény saját, vagy a globális); null = a stílus saját színe. */
private fun skHc(d: SkData): Color? = SlipHeaderColor.resolve(d.slip.headerColor, d.mood)

/** Mélyebb árnyalat a színátmenet / sötét sáv végéhez. */
private fun skDeep(c: Color, t: Float = 0.35f): Color = Color(c.red * (1f - t), c.green * (1f - t), c.blue * (1f - t), c.alpha)

/** A jegyfej szelvénycíme: saját név, ha van, különben "SZELVÉNY #azonosító". */
private fun skSlipLabel(d: SkData): String =
    if (d.slip.name.isNullOrBlank()) "SZELVÉNY ${d.shortId}" else d.shortId

// ---------------------------------------------------------------- 12 · Focikártya

/** A „Focikártya” szelvénystílus sorszáma a SlipCardStyle.NAMES listában. */
internal const val CARD_SKIN = 12

/** A telefon oldalra döntése -1..1 között; a kártya fénycsíkja ezzel együtt mozog. Érzékelő nélkül lassan magától jár. */
@Composable
private fun rememberTilt(): androidx.compose.runtime.State<Float> {
    val context = LocalContext.current
    val tilt = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val sensors = remember { context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager }
    val gravity = remember { sensors?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) }
    if (gravity == null) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "fény")
        return t.animateFloat(-1f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4200), androidx.compose.animation.core.RepeatMode.Reverse), label = "fény")
    }
    androidx.compose.runtime.DisposableEffect(gravity) {
        val l = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val x = (-e.values[0] / 6f).coerceIn(-1f, 1f)
                // Simítva, hogy ne remegjen
                tilt.floatValue = tilt.floatValue * 0.8f + x * 0.2f
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        sensors?.registerListener(l, gravity, android.hardware.SensorManager.SENSOR_DELAY_UI)
        onDispose { sensors?.unregisterListener(l) }
    }
    return tilt
}

@Composable
private fun SkFootballCard(d: SkData, detail: @Composable (Modifier) -> Unit) {
    val c = d.colors
    val won = d.slip.status == SlipStatus.WON
    val lost = d.slip.status == SlipStatus.LOST
    val frame = when {
        won -> Brush.linearGradient(listOf(Color(0xFFFFF1B8), Color(0xFFE2A72E), Color(0xFFFFF6CF), Color(0xFFB9800F), Color(0xFFFFE38A)))
        lost -> Brush.linearGradient(listOf(Color(0xFFB7BBB9), Color(0xFF8E9391)))
        else -> Brush.linearGradient(listOf(Color(0xFFE9EDF0), Color(0xFFAEB7BE), Color(0xFFF4F6F7), Color(0xFF9AA4AB)))
    }
    val top = skHc(d)?.let { listOf(it, skDeep(it)) } ?: listOf(Color(0xFF1D63B5), Color(0xFF1592C8))
    val tilt by rememberTilt()
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Color.Transparent, shadowElevation = 6.dp) {
        Column(modifier = Modifier.background(frame).padding(10.dp).animateContentSize()) {
            Box(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(if (lost) Brush.linearGradient(listOf(Color(0xFF5E6A66), Color(0xFF3F4945))) else Brush.linearGradient(top))
                    .clickable { d.onFold() }
                    .drawWithContent {
                        drawContent()
                        if (!lost) {
                            // Szivárványos fólia és a dőléssel vándorló fénycsík
                            drawRect(Brush.linearGradient(listOf(Color(0x33FF5DA2), Color(0x33FFD25D), Color(0x335DFFB0), Color(0x335DC8FF), Color(0x33B45DFF)), Offset(0f, 0f), Offset(size.width, size.height)))
                            val x = size.width * (0.5f + tilt * 0.6f)
                            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.45f), Color.Transparent), Offset(x - 90f, 0f), Offset(x + 90f, size.height)))
                        }
                    }
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkTitle(d, Color.White, 13, upper = true, modifier = Modifier.weight(1f))
                        SkText(d.shortId, Color.White.copy(alpha = 0.85f), 12, FontWeight.Bold, maxLines = 1)
                    }
                    if (d.slip.legs.size > 1) {
                        SkText(slipTypeSub(d.slip), Color.White.copy(alpha = 0.9f), 12, FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(top = 5.dp))
                        SystemComboGrid(d.slip, Color.White, Modifier.padding(top = 4.dp))
                    }
                    if (!d.folded) {
                        SkText("eredő szorzó", Color.White.copy(alpha = 0.9f), 14, FontWeight.SemiBold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                        SkText(skOdd(d.slip.combinedOdd), Color.White, 58, FontWeight.ExtraBold, align = TextAlign.Center, modifier = Modifier.fillMaxWidth(), maxLines = 1)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(Color.Black.copy(alpha = 0.3f), RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SkText(d.stateLabel, Color.White, 14, FontWeight.ExtraBold, maxLines = 1, modifier = Modifier.weight(1f))
                        SkText((if (won) "+" else "") + d.heroValue, if (won) Color(0xFFFFE38A) else Color.White, 15, FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
            if (!d.folded) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    d.legs.forEachIndexed { i, l ->
                        val bc = skKindColor(l.kind, Color(0xFF4A6157))
                        if (i > 0) Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE0E4E2)))
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                SkText(l.title, Color(0xFF0B1A14), 15, FontWeight.Bold, maxLines = 1)
                                SkText(l.market + (if (l.text.isNotBlank()) " · " + l.text else ""), Color(0xFF4A6157), 13, maxLines = 2)
                            }
                            SkText(skMark(l.kind) + " " + l.odd, bc, 15, FontWeight.ExtraBold, maxLines = 1)
                        }
                    }
                }
                Column(modifier = Modifier.padding(top = 6.dp).background(c.cardBackground, RoundedCornerShape(8.dp))) { DetailsSection(d.slip.id, c, detail) }
            }
        }
    }
}

