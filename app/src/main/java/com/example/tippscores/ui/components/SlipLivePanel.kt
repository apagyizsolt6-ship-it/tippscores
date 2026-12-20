package com.example.tippscores.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.local.Slip
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.Match
import com.example.tippscores.domain.LegLive
import com.example.tippscores.domain.LegInsight
import com.example.tippscores.domain.SlipInsight
import com.example.tippscores.domain.SlipLive
import com.example.tippscores.domain.SlipLiveInsights
import com.example.tippscores.ui.theme.AppColorScheme
import kotlinx.coroutines.delay

private val LGood = Color(0xFF16A34A)
private val LWarn = Color(0xFFD97706)
private val LBad = Color(0xFFDC2626)
private val LLive = Color(0xFFEF4444)

private fun probColor(p: Double): Color = when {
    p >= 0.6 -> LGood
    p >= 0.35 -> LWarn
    else -> LBad
}

/**
 * Kiemelt élő panel a nyitott szelvényen: a szelvény bejövésének esélye, a kritikus láb,
 * és gól esetén rövid, villanó jelzés.
 */
@Composable
fun SlipLivePanel(slip: Slip, insight: SlipInsight, matches: List<Match>, colors: AppColorScheme) {
    val chance = insight.chance ?: return

    // Gól-jelzés: ha egy szelvényen lévő meccs állása megváltozik, a panel felvillan és szöveget mutat.
    val scores = remember(slip, matches) {
        slip.legs.filter { it.won == null }.mapNotNull { leg ->
            val m = matches.firstOrNull { it.id == leg.matchId } ?: return@mapNotNull null
            val h = m.homeScore ?: return@mapNotNull null
            val a = m.awayScore ?: return@mapNotNull null
            if (!m.isLive) return@mapNotNull null
            leg.matchId to "$h-$a"
        }.distinct().toMap()
    }
    val previous = remember { mutableStateOf<Map<String, String>?>(null) }
    var alert by remember { mutableStateOf<String?>(null) }
    val flash = remember { Animatable(0f) }

    LaunchedEffect(scores) {
        val prev = previous.value
        previous.value = scores
        if (prev == null) return@LaunchedEffect
        val changedId = scores.entries.firstOrNull { (id, sc) -> prev[id] != null && prev[id] != sc }?.key
            ?: return@LaunchedEffect
        val m = matches.firstOrNull { it.id == changedId } ?: return@LaunchedEffect
        val idx = slip.legs.indexOfFirst { it.matchId == changedId && it.won == null }
        val leg = slip.legs.getOrNull(idx)
        val state = if (leg != null && m.homeScore != null && m.awayScore != null) {
            SlipLive.state(leg.market, leg.outcome, m.homeScore, m.awayScore, false)
        } else null
        alert = "⚡ GÓL! ${TeamNames.display(m.homeTeam)} ${m.homeScore}–${m.awayScore} ${TeamNames.display(m.awayTeam)}" +
            (state?.let { " • ${idx + 1}. láb: ${it.label.removePrefix("🟢 ").removePrefix("🔴 ")}" } ?: "")
        flash.snapTo(0f)
        flash.animateTo(1f, tween(180))
        flash.animateTo(0f, tween(900))
        delay(8000)
        alert = null
    }

    val tone = probColor(chance)
    val borderBrush = Brush.horizontalGradient(
        if (insight.anyLive) listOf(LLive, tone) else listOf(tone.copy(alpha = 0.7f), tone.copy(alpha = 0.25f))
    )

    if (skinOn()) {
        SkinLiveBox(slip, insight, colors, tone, alert)
        return
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground
    ) {
        Column(
            modifier = Modifier
                .border(1.5.dp, borderBrush, RoundedCornerShape(16.dp))
                .drawBehind {
                    // Gólnál a panel rövid ideig a tónus színében felvillan (rajzolási fázisban olvasva).
                    if (flash.value > 0f) drawRect(tone.copy(alpha = 0.22f * flash.value))
                }
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "SZELVÉNY ESÉLYE",
                            color = colors.secondaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )
                        if (insight.anyLive) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "🔴 ÉLŐ",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .background(LLive, RoundedCornerShape(50))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    CountUpText(
                        SlipLiveInsights.percent(chance),
                        style = TextStyle(color = tone, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    val reveal = rememberReveal()
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(colors.chipBackground)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(chance.toFloat().coerceIn(0.03f, 1f))
                                .fillMaxHeight()
                                .revealFromStart(reveal)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(tone.copy(alpha = 0.65f), tone)))
                        )
                    }
                    Text(
                        if (insight.anyLive) "élő állásból számolva" else "a feladáskori szorzókból",
                        modifier = Modifier.padding(top = 4.dp),
                        color = colors.tertiaryText,
                        fontSize = 12.sp
                    )
                }
            }

            insight.criticalIndex?.let { ci ->
                val leg = slip.legs.getOrNull(ci)
                val info = insight.legs.getOrNull(ci)
                if (leg != null && info != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "🔑 Kritikus láb: ${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}" +
                            (info.probability?.let { " • esély ${SlipLiveInsights.percent(it)}" } ?: ""),
                        color = colors.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    info.need?.let {
                        Text("🎯 $it", color = colors.secondaryText, fontSize = 12.sp)
                    }
                }
            }

            alert?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.horizontalGradient(listOf(LLive, tone)), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/** Az élő panel az új szelvénystílusokban: kompakt, a stílus keretével (az esély sávja a kártya tetején már látszik). */
@Composable
private fun SkinLiveBox(slip: Slip, insight: SlipInsight, colors: AppColorScheme, tone: Color, alert: String?) {
    val chance = insight.chance ?: return
    val mono = slipSkinFont()
    SlipSkinPanel(colors, RoundedCornerShape(12.dp), colors.cardBackground, Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "SZELVÉNY ESÉLYE", modifier = Modifier.weight(1f), color = colors.secondaryText, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, fontFamily = mono
                )
                if (insight.anyLive) {
                    Text("● ÉLŐ", color = LLive, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = mono)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    SlipLiveInsights.percent(chance), color = tone, fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold, fontFamily = mono
                )
            }
            Text(
                if (insight.anyLive) "élő állásból számolva" else "a feladáskori szorzókból",
                color = colors.tertiaryText, fontSize = 12.sp, fontFamily = mono
            )
            insight.criticalIndex?.let { ci ->
                val leg = slip.legs.getOrNull(ci)
                val info = insight.legs.getOrNull(ci)
                if (leg != null && info != null) {
                    Text(
                        "Kritikus láb: ${TeamNames.display(leg.homeTeam)} – ${TeamNames.display(leg.awayTeam)}" +
                            (info.probability?.let { " • esély ${SlipLiveInsights.percent(it)}" } ?: ""),
                        modifier = Modifier.padding(top = 6.dp),
                        color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = mono
                    )
                    info.need?.let { Text(it, color = colors.secondaryText, fontSize = 12.sp, fontFamily = mono) }
                }
            }
            alert?.let {
                Text(
                    it,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(LLive, skinShape(RoundedCornerShape(10.dp)))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = mono
                )
            }
        }
    }
}

/** Lábankénti sor: mi kell még, élő / feladáskori esély, és a kritikus láb jelölése. */
@Composable
fun LegInsightLine(info: LegInsight, colors: AppColorScheme) {
    if (info.need == null && info.probability == null && !info.critical) return
    Column(modifier = Modifier.padding(start = 24.dp, top = 3.dp, bottom = 2.dp)) {
        info.need?.let {
            Text(
                "🎯 $it",
                color = info.probability?.let { p -> probColor(p) } ?: colors.secondaryText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            modifier = Modifier.padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            info.probability?.let { p ->
                val c = probColor(p)
                Text(
                    (if (info.live) "élő esély " else "esély ") + SlipLiveInsights.percent(p),
                    color = c,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(c.copy(alpha = 0.12f), skinShape(RoundedCornerShape(50)))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            if (info.critical) {
                Text(
                    "🔑 ez dönt",
                    color = Color(0xFF7C3AED),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .background(Color(0xFF7C3AED).copy(alpha = 0.12f), skinShape(RoundedCornerShape(50)))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}
