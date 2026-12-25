package com.example.tippscores.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tippscores.data.localization.TeamNames
import com.example.tippscores.data.model.MatchEvent
import com.example.tippscores.domain.CurveEvent
import com.example.tippscores.domain.CurveKind
import com.example.tippscores.domain.WinProbCurveBuilder
import com.example.tippscores.ui.theme.LocalAppColors
import kotlin.math.max
import kotlin.math.roundToInt

private val WpHome = Color(0xFF2563EB)
private val WpAway = Color(0xFFDC2626)
private val WpDraw = Color(0xFF94A3B8)
private val WpGoal = Color(0xFF16A34A)
private val WpRed = Color(0xFF7F1D1D)

/**
 * Esélygörbe: a meccs menetén végigfutó, percenkénti győzelmi esély (hazai / döntetlen / vendég),
 * a gólok és piros lapok hatásával, plusz az élő 2,5 gól fölött és a „mindkét csapat betalál" esély.
 * A számítás helyi (a modell várható góljaiból), nincs hálózati lekérés.
 *
 * @param expectedHome / expectedAway a meccs előtti várható gólok; null esetén átlagos értékekkel számol
 * @param cursorMinute a visszajátszás aktuális perce (vonalként látszik), null = nincs
 */
@Composable
fun WinProbCard(
    events: List<MatchEvent>,
    homeTeam: String,
    awayTeam: String,
    status: String,
    isLive: Boolean,
    isFinished: Boolean,
    expectedHome: Double?,
    expectedAway: Double?,
    cursorMinute: Float? = null
) {
    val colors = LocalAppColors.current
    val usedModel = expectedHome != null && expectedAway != null
    val eh = expectedHome ?: 1.45
    val ea = expectedAway ?: 1.15

    val curveEvents = remember(events, homeTeam, awayTeam) {
        events.mapNotNull { e ->
            val m = toMark(e, homeTeam, awayTeam) ?: return@mapNotNull null
            when (m.mark) {
                Mark.GOAL -> CurveEvent(m.minute, CurveKind.GOAL, m.home, m.player)
                Mark.OWN_GOAL -> CurveEvent(m.minute, CurveKind.GOAL, !m.home, m.player)
                Mark.RED -> CurveEvent(m.minute, CurveKind.RED, m.home, m.player)
                else -> null
            }
        }
    }

    val lastEvent = curveEvents.maxOfOrNull { it.minute }?.toInt() ?: 0
    val end = when {
        isLive -> max(currentMinuteOf(status) ?: 1, 1)
        isFinished -> max(90, lastEvent)
        else -> return
    }

    val homeName = TeamNames.display(homeTeam)
    val awayName = TeamNames.display(awayTeam)
    val curve = remember(eh, ea, curveEvents, end, homeName, awayName) {
        WinProbCurveBuilder.build(eh, ea, curveEvents, end, homeName, awayName)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBackground,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.divider.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("📈 Esélygörbe", color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                "Percenként újraszámolt győzelmi esély a modell várható góljaiból, az állás és a piros lapok szerint. Tájékoztató becslés." +
                    if (usedModel) "" else " (Most átlagos várható gólokkal számol: nincs elég adat a csapatokról.)",
                color = colors.secondaryText,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(10.dp))

            // Mostani esélyek
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "$homeName ${pctOf(curve.nowHome)}",
                    modifier = Modifier.weight(1f),
                    color = WpHome, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1
                )
                Text(
                    "Döntetlen ${pctOf(curve.nowDraw)}",
                    color = colors.secondaryText, fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1
                )
                Text(
                    "${pctOf(curve.nowAway)} $awayName",
                    modifier = Modifier.weight(1f),
                    color = WpAway, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End
                )
            }

            Spacer(Modifier.height(6.dp))

            val axis = colors.divider
            val maxMinute = max(90, curve.endMinute)
            val goalMarks = curve.impacts

            // Első megjelenéskor balról jobbra „rajzolódik”
            val reveal = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(if (ListFx.on(com.example.tippscores.data.local.UiLayout.FX_STATS)) 0f else 1f) }
            androidx.compose.runtime.LaunchedEffect(Unit) { if (reveal.value < 1f) reveal.animateTo(1f, androidx.compose.animation.core.tween(1200)) }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val w = size.width
                val h = size.height
                val n = curve.points.size
                val step = w / maxMinute.toFloat()
                val barW = max(1.5f, step + 0.6f)

                // Halmozott sávok: alul hazai (kék), középen döntetlen (szürke), felül vendég (piros)
                val revealX = w * reveal.value
                curve.points.forEach { p ->
                    val x = p.minute * step
                    if (x > revealX) return@forEach
                    val homeH = (p.home * h).toFloat()
                    val drawH = (p.draw * h).toFloat()
                    val awayH = h - homeH - drawH
                    drawRect(WpHome.copy(alpha = 0.78f), Offset(x, h - homeH), Size(barW, homeH))
                    drawRect(WpDraw.copy(alpha = 0.55f), Offset(x, h - homeH - drawH), Size(barW, drawH))
                    drawRect(WpAway.copy(alpha = 0.78f), Offset(x, 0f), Size(barW, max(0f, awayH)))
                }

                // Félidő és 50%-os vonal
                val ht = 45f * step
                drawLine(axis, Offset(ht, 0f), Offset(ht, h), strokeWidth = 1.5f)

                // Gólok és piros lapok jelölése
                goalMarks.forEach { imp ->
                    val x = (imp.minute.coerceAtMost(maxMinute.toFloat())) * step
                    if (x > revealX) return@forEach
                    val color = if (imp.kind == CurveKind.GOAL) WpGoal else WpRed
                    drawLine(color, Offset(x, 0f), Offset(x, h), strokeWidth = 2.5f)
                    drawCircle(color, radius = 5f, center = Offset(x, if (imp.home) h - 6f else 6f))
                }

                cursorMinute?.let { c ->
                    val x = c.coerceIn(0f, maxMinute.toFloat()) * step
                    drawLine(Color.White, Offset(x, 0f), Offset(x, h), strokeWidth = 3f)
                }
                if (n == 0) drawLine(axis, Offset(0f, h / 2), Offset(w, h / 2), strokeWidth = 2f)
            }

            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("0'", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("45'", color = colors.tertiaryText, fontSize = 10.sp, modifier = Modifier.weight(1f))
                Text("${maxMinute}'", color = colors.tertiaryText, fontSize = 10.sp)
            }
            Text(
                "Kék: $homeName · szürke: döntetlen · piros: $awayName · zöld vonal: gól · sötétpiros: piros lap",
                color = colors.tertiaryText,
                fontSize = 9.sp
            )

            Spacer(Modifier.height(10.dp))

            // Élő piacok az aktuális állásból
            val label = if (isLive) "Most (${curve.endMinute}'. perc, ${curve.homeGoals}–${curve.awayGoals})" else "A meccs végén (${curve.homeGoals}–${curve.awayGoals})"
            if (isLive) {
                Text(label, color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(
                    "2,5 gól fölött: ${pctOf(curve.over25)} · Mindkét csapat betalál: ${pctOf(curve.bothScore)}",
                    color = colors.secondaryText,
                    fontSize = 11.sp
                )
            }

            if (curve.impacts.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Fordulópontok", color = colors.primaryText, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                curve.impacts.forEach {
                    Text(
                        it.text,
                        color = colors.secondaryText,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

private fun pctOf(v: Double): String = "${(v * 100).roundToInt()}%"
